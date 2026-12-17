package com.example.media

import android.content.Context
import android.content.Intent
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Application-scoped manager for active voice/video calls so calls remain connected, audible,
 * and controllable even when the user navigates to other screens inside Peyk or switches
 * to external apps.
 */
class CallSessionManager(
    context: Context,
    private val transportEngine: P2pTransportEngine,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val callMediaEngine: CallMediaEngine,
    private val soundEngine: PeykSoundEngine
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeCall = MutableStateFlow<CallUiState?>(null)
    val activeCall: StateFlow<CallUiState?> = _activeCall.asStateFlow()

    val remoteVideoFrame: StateFlow<ImageBitmap?> = callMediaEngine.remoteVideoFrame

    private var timerJob: Job? = null
    private var noticeJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var endedCleanupJob: Job? = null
    private var keepScreenOnPref: Boolean = true

    init {
        scope.launch {
            prefsRepository.settingsFlow.collect { prefs ->
                keepScreenOnPref = prefs.keepScreenOnInCalls
                callMediaEngine.setVideoQuality(prefs.videoCallQuality)
                _activeCall.update { current ->
                    current?.copy(keepScreenOnInCalls = prefs.keepScreenOnInCalls)
                }
            }
        }
        observeSignaling()
        observeScreenCaptureService()
    }

    fun startOrAttachCall(
        callId: String,
        peerId: String,
        peerName: String,
        isVideo: Boolean,
        isIncoming: Boolean,
        autoAccept: Boolean
    ) {
        val current = _activeCall.value
        if (current != null && current.callId == callId && current.stage != CallStage.ENDED) {
            _activeCall.update { it?.copy(isMinimized = false) }
            if (autoAccept && current.stage == CallStage.RINGING_INCOMING) {
                startActiveMediaSession()
            }
            return
        }

        if (current != null && current.stage != CallStage.ENDED) {
            finishCallInternal(
                sendSignal = true,
                status = if (current.stage == CallStage.CONNECTED) CallStatus.COMPLETED else CallStatus.MISSED,
                clearImmediately = false
            )
        }

        endedCleanupJob?.cancel()
        ringTimeoutJob?.cancel()
        timerJob?.cancel()
        noticeJob?.cancel()

        val initial = CallUiState(
            callId = callId,
            peerId = peerId,
            peerName = peerName,
            isVideo = isVideo,
            isIncoming = isIncoming,
            stage = if (isIncoming) CallStage.RINGING_INCOMING else CallStage.RINGING_OUTGOING,
            isSpeakerOn = isVideo,
            isCameraOn = isVideo,
            keepScreenOnInCalls = keepScreenOnPref,
            isMinimized = false,
            statusText = if (isIncoming) {
                if (isVideo) "تماس تصویری ورودی..." else "تماس صوتی ورودی..."
            } else {
                if (isVideo) "در حال برقراری تماس تصویری..." else "در حال برقراری تماس صوتی..."
            }
        )
        _activeCall.value = initial

        if (autoAccept) {
            startActiveMediaSession()
        } else if (isIncoming) {
            soundEngine.startIncomingRingtone(isVideo = isVideo)
        } else {
            soundEngine.startOutgoingRingback(speakerOn = isVideo, isVideo = isVideo)
            ringTimeoutJob = scope.launch {
                delay(45_000L)
                val st = _activeCall.value
                if (st != null && st.callId == callId && st.stage == CallStage.RINGING_OUTGOING) {
                    finishCallInternal(sendSignal = true, status = CallStatus.MISSED)
                }
            }
        }
    }

    fun minimizeCall() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) {
            _activeCall.value = null
            return
        }
        _activeCall.update { it?.copy(isMinimized = true) }
        syncForegroundNotificationIfNeeded()
    }

    fun restoreCall() {
        _activeCall.update { it?.copy(isMinimized = false) }
    }

    fun clearEndedCall() {
        if (_activeCall.value?.stage == CallStage.ENDED) {
            endedCleanupJob?.cancel()
            _activeCall.value = null
        }
    }

    fun acceptIncomingCall() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) return
        transportEngine.sendPacketToPeer(current.peerId, P2pPacket.CallAccept(current.callId))
        startActiveMediaSession()
    }

    fun rejectIncomingCall() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) return
        transportEngine.sendPacketToPeer(current.peerId, P2pPacket.CallReject(current.callId))
        finishCallInternal(sendSignal = false, status = CallStatus.REJECTED)
    }

    fun onPermissionsUpdated(hasAudio: Boolean, hasCamera: Boolean) {
        val st = _activeCall.value ?: return
        if (st.stage != CallStage.CONNECTED) return
        val peerIp = transportEngine.getPeerIp(st.peerId)
        if (hasAudio) {
            callMediaEngine.setSpeakerphoneOn(st.isSpeakerOn)
            callMediaEngine.startAudioCall(peerIp)
            syncForegroundNotificationIfNeeded()
        }
        if (hasCamera && st.isVideo) {
            callMediaEngine.startVideoStream(peerIp) {
                transportEngine.getPeerIp(st.peerId)
            }
        }
    }

    fun startActiveMediaSession() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.CONNECTED || current.stage == CallStage.ENDED) return
        ringTimeoutJob?.cancel()
        soundEngine.stopCallTone()
        soundEngine.playCallConnected()

        val peerIp = transportEngine.getPeerIp(current.peerId)
        callMediaEngine.setSpeakerphoneOn(current.isSpeakerOn)
        callMediaEngine.startAudioCall(peerIp)
        if (current.isVideo) {
            callMediaEngine.startVideoStream(peerIp) {
                transportEngine.getPeerIp(current.peerId)
            }
        }
        _activeCall.update {
            it?.copy(
                stage = CallStage.CONNECTED,
                statusText = "متصل • صدای HD آفلاین"
            )
        }
        syncForegroundNotificationIfNeeded()
        startTimer(current.callId)
    }

    fun toggleMute() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) return
        val next = !current.isMuted
        _activeCall.update { it?.copy(isMuted = next) }
        callMediaEngine.setMuted(next)
        sendMediaStatePacket()
        syncForegroundNotificationIfNeeded()
    }

    fun toggleSpeaker() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) return
        val next = !current.isSpeakerOn
        _activeCall.update { it?.copy(isSpeakerOn = next) }
        callMediaEngine.setSpeakerphoneOn(next)
        if (current.stage == CallStage.RINGING_OUTGOING) {
            soundEngine.updateOutgoingRingbackSpeaker(next)
        }
    }

    fun toggleCamera() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) return
        if (current.isScreenSharing) {
            ScreenCaptureForegroundService.stop(appContext)
            _activeCall.update { it?.copy(isScreenSharing = false, isCameraOn = true) }
        } else {
            _activeCall.update { it?.copy(isCameraOn = !current.isCameraOn) }
        }
        sendMediaStatePacket()
    }

    fun flipCamera() {
        _activeCall.update { it?.copy(isFrontCamera = !it.isFrontCamera) }
    }

    fun notifyScreenShareRequiresConnection() {
        showNotice("پس از برقراری تماس می‌توانید صفحه گوشی را به اشتراک بگذارید.")
    }

    fun onScreenSharePermissionResult(resultCode: Int, data: Intent?) {
        val current = _activeCall.value ?: return
        if (current.stage != CallStage.CONNECTED || !current.isVideo) return
        if (data == null) {
            showNotice("اشتراک‌گذاری صفحه لغو شد.")
            return
        }
        ScreenCaptureForegroundService.start(appContext, resultCode, data)
    }

    fun stopScreenShare() {
        ScreenCaptureForegroundService.stop(appContext)
        val current = _activeCall.value ?: return
        if (current.isScreenSharing) {
            _activeCall.update { it?.copy(isScreenSharing = false) }
            sendMediaStatePacket()
        }
    }

    fun pushCameraFrame(imageProxy: ImageProxy) {
        val st = _activeCall.value
        if (st != null && st.isVideo && st.isCameraOn && !st.isScreenSharing && st.stage != CallStage.ENDED) {
            callMediaEngine.pushLocalVideoFrame(imageProxy, st.isFrontCamera)
        } else {
            imageProxy.close()
        }
    }

    fun endCall() {
        val current = _activeCall.value ?: return
        if (current.stage == CallStage.ENDED) {
            _activeCall.value = null
            return
        }
        val wasConnected = current.stage == CallStage.CONNECTED
        finishCallInternal(
            sendSignal = true,
            status = if (wasConnected) CallStatus.COMPLETED else CallStatus.MISSED
        )
    }

    private fun startTimer(callId: String) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                var shouldSync = false
                _activeCall.update { st ->
                    if (st != null && st.callId == callId && st.stage == CallStage.CONNECTED) {
                        shouldSync = true
                        st.copy(elapsedSeconds = st.elapsedSeconds + 1)
                    } else {
                        st
                    }
                }
                if (!shouldSync) break
                syncForegroundNotificationIfNeeded()
            }
        }
    }

    private fun syncForegroundNotificationIfNeeded() {
        val st = _activeCall.value ?: return
        if (st.stage == CallStage.ENDED) return
        if (st.stage == CallStage.CONNECTED || st.isMinimized) {
            val label = when {
                st.stage == CallStage.CONNECTED && st.isMuted ->
                    "${formatDuration(st.elapsedSeconds)} • میکروفون بی‌صدا"
                st.stage == CallStage.CONNECTED ->
                    "متصل • ${formatDuration(st.elapsedSeconds)}"
                st.stage == CallStage.RINGING_OUTGOING ->
                    "در حال برقراری تماس..."
                else -> "تماس فعال"
            }
            OngoingCallForegroundService.sync(
                context = appContext,
                peerName = st.peerName,
                isVideo = st.isVideo,
                isMuted = st.isMuted,
                statusLabel = label
            )
        }
    }

    private fun observeScreenCaptureService() {
        scope.launch {
            ScreenCaptureForegroundService.isCapturing.collect { capturing ->
                val state = _activeCall.value ?: return@collect
                if (state.stage == CallStage.ENDED) {
                    if (capturing) {
                        ScreenCaptureForegroundService.stop(appContext)
                    }
                    return@collect
                }
                if (capturing != state.isScreenSharing) {
                    _activeCall.update { it?.copy(isScreenSharing = capturing) }
                    if (state.stage == CallStage.CONNECTED) {
                        sendMediaStatePacket()
                    }
                }
            }
        }
        scope.launch {
            ScreenCaptureForegroundService.lastError.collect { err ->
                if (!err.isNullOrBlank()) {
                    showNotice(err)
                    ScreenCaptureForegroundService.clearError()
                }
            }
        }
    }

    private fun observeSignaling() {
        scope.launch {
            transportEngine.callEvents.collect { event ->
                val active = _activeCall.value ?: return@collect
                when (event) {
                    is CallSignalingEvent.Accepted -> {
                        if (event.callId == active.callId) {
                            startActiveMediaSession()
                        }
                    }

                    is CallSignalingEvent.Rejected -> {
                        if (event.callId == active.callId) {
                            ringTimeoutJob?.cancel()
                            soundEngine.stopCallTone()
                            soundEngine.playCallEnded()
                            ScreenCaptureForegroundService.stop(appContext)
                            OngoingCallForegroundService.stop(appContext)
                            callMediaEngine.stopAll()
                            _activeCall.update {
                                it?.copy(
                                    stage = CallStage.ENDED,
                                    isScreenSharing = false,
                                    statusText = "تماس رد شد"
                                )
                            }
                            scheduleEndedClearIfMinimized(active.callId)
                        }
                    }

                    is CallSignalingEvent.Ended -> {
                        if (event.callId == active.callId) {
                            finishCallInternal(sendSignal = false, status = CallStatus.COMPLETED)
                        }
                    }

                    is CallSignalingEvent.MediaStateChanged -> {
                        if (event.callId == active.callId) {
                            val remoteVideoActive = event.isCameraOn || event.isScreenSharing
                            if (!remoteVideoActive) {
                                callMediaEngine.clearRemoteVideoFrame()
                            }
                            _activeCall.update {
                                it?.copy(
                                    isRemoteMuted = event.isMuted,
                                    isRemoteCameraOn = event.isCameraOn,
                                    isRemoteScreenSharing = event.isScreenSharing
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun showNotice(message: String) {
        noticeJob?.cancel()
        _activeCall.update { it?.copy(screenShareNotice = message) }
        noticeJob = scope.launch {
            delay(3200L)
            _activeCall.update { it?.copy(screenShareNotice = null) }
        }
    }

    private fun sendMediaStatePacket() {
        val st = _activeCall.value ?: return
        transportEngine.sendPacketToPeer(
            st.peerId,
            P2pPacket.CallMediaState(
                callId = st.callId,
                isMuted = st.isMuted,
                isCameraOn = st.isCameraOn || st.isScreenSharing,
                isScreenSharing = st.isScreenSharing
            )
        )
    }

    private fun finishCallInternal(
        sendSignal: Boolean,
        status: CallStatus,
        clearImmediately: Boolean = false
    ) {
        val snapshot = _activeCall.value ?: return
        timerJob?.cancel()
        noticeJob?.cancel()
        ringTimeoutJob?.cancel()
        soundEngine.stopCallTone()
        soundEngine.playCallEnded()
        ScreenCaptureForegroundService.stop(appContext)
        OngoingCallForegroundService.stop(appContext)

        val duration = snapshot.elapsedSeconds
        if (sendSignal) {
            transportEngine.sendPacketToPeer(
                snapshot.peerId,
                P2pPacket.CallEnd(snapshot.callId, duration)
            )
        }
        callMediaEngine.stopAll()

        if (clearImmediately || snapshot.isMinimized) {
            _activeCall.value = null
        } else {
            _activeCall.update {
                it?.copy(
                    stage = CallStage.ENDED,
                    isScreenSharing = false,
                    statusText = "تماس پایان یافت"
                )
            }
            scheduleEndedClearIfMinimized(snapshot.callId)
        }

        scope.launch {
            chatRepository.insertCallLog(
                CallLogEntity(
                    id = snapshot.callId,
                    peerId = snapshot.peerId,
                    peerName = snapshot.peerName,
                    isVideo = snapshot.isVideo,
                    isOutgoing = !snapshot.isIncoming,
                    status = status,
                    durationSec = duration
                )
            )
            if (snapshot.peerId.isNotBlank()) {
                val label = when {
                    status == CallStatus.REJECTED ->
                        if (snapshot.isVideo) "📹 تماس تصویری رد شد" else "📞 تماس صوتی رد شد"
                    status == CallStatus.MISSED ->
                        if (snapshot.isVideo) "📹 تماس تصویری بی‌پاسخ" else "📞 تماس صوتی بی‌پاسخ"
                    snapshot.isVideo -> "📹 تماس تصویری (${formatDuration(duration)})"
                    else -> "📞 تماس صوتی (${formatDuration(duration)})"
                }
                chatRepository.saveMessage(
                    MessageEntity(
                        id = UUID.randomUUID().toString(),
                        chatId = snapshot.peerId,
                        senderId = if (snapshot.isIncoming) snapshot.peerId else "me",
                        senderName = if (snapshot.isIncoming) snapshot.peerName else "من",
                        type = MessageType.CALL_EVENT,
                        content = label,
                        durationSec = duration,
                        status = MessageStatus.READ
                    ),
                    incrementUnread = false
                )
            }
        }
    }

    private fun scheduleEndedClearIfMinimized(callId: String) {
        endedCleanupJob?.cancel()
        endedCleanupJob = scope.launch {
            delay(1500L)
            if (_activeCall.value?.callId == callId && _activeCall.value?.stage == CallStage.ENDED) {
                _activeCall.value = null
            }
        }
    }

    private fun formatDuration(sec: Int): String = "%02d:%02d".format(sec / 60, sec % 60)
}
