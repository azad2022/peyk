package com.example.ui.viewmodel

import android.content.Intent
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.media.ScreenCaptureForegroundService
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class CallStage {
    RINGING_OUTGOING,
    RINGING_INCOMING,
    CONNECTED,
    ENDED
}

data class CallUiState(
    val callId: String,
    val peerId: String,
    val peerName: String,
    val isVideo: Boolean,
    val isIncoming: Boolean,
    val stage: CallStage,
    val elapsedSeconds: Int = 0,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraOn: Boolean = true,
    val isFrontCamera: Boolean = true,
    val isScreenSharing: Boolean = false,
    val isRemoteMuted: Boolean = false,
    val isRemoteCameraOn: Boolean = true,
    val isRemoteScreenSharing: Boolean = false,
    val keepScreenOnInCalls: Boolean = true,
    val screenShareNotice: String? = null,
    val statusText: String = ""
)

class CallViewModel(
    private val callId: String,
    private val peerId: String,
    private val peerName: String,
    private val isVideo: Boolean,
    private val isIncoming: Boolean,
    private val autoAccept: Boolean,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CallUiState(
            callId = callId,
            peerId = peerId,
            peerName = peerName,
            isVideo = isVideo,
            isIncoming = isIncoming,
            stage = if (isIncoming) CallStage.RINGING_INCOMING else CallStage.RINGING_OUTGOING,
            isSpeakerOn = isVideo,
            isCameraOn = isVideo,
            statusText = if (isIncoming) "تماس ورودی از طریق Wi-Fi Direct..." else "در حال برقراری تماس..."
        )
    )
    val uiState: StateFlow<CallUiState> = _uiState.asStateFlow()

    val remoteVideoFrame: StateFlow<ImageBitmap?> = container.callMediaEngine.remoteVideoFrame

    private var timerJob: Job? = null

    private var noticeJob: Job? = null

    init {
        observeSignaling()
        observeScreenCaptureService()
        viewModelScope.launch {
            container.prefsRepository.settingsFlow.collect { prefs ->
                container.callMediaEngine.setVideoQuality(prefs.videoCallQuality)
                _uiState.update { it.copy(keepScreenOnInCalls = prefs.keepScreenOnInCalls) }
            }
        }
        if (autoAccept) {
            startActiveMediaSession()
        } else if (isIncoming) {
            container.soundEngine.startIncomingRingtone(isVideo = isVideo)
        } else {
            container.soundEngine.startOutgoingRingback(speakerOn = _uiState.value.isSpeakerOn)
            viewModelScope.launch {
                delay(45_000L)
                if (_uiState.value.stage == CallStage.RINGING_OUTGOING) {
                    finishCallInternal(sendSignal = true, status = CallStatus.MISSED)
                }
            }
        }
    }

    private fun observeScreenCaptureService() {
        viewModelScope.launch {
            ScreenCaptureForegroundService.isCapturing.collect { capturing ->
                val state = _uiState.value
                if (state.stage == CallStage.ENDED) {
                    if (capturing) {
                        ScreenCaptureForegroundService.stop(container.appContext)
                    }
                    return@collect
                }
                if (capturing != state.isScreenSharing) {
                    _uiState.update { it.copy(isScreenSharing = capturing) }
                    if (state.stage == CallStage.CONNECTED) {
                        sendMediaStatePacket()
                    }
                }
            }
        }
        viewModelScope.launch {
            ScreenCaptureForegroundService.lastError.collect { err ->
                if (!err.isNullOrBlank()) {
                    showNotice(err)
                    ScreenCaptureForegroundService.clearError()
                }
            }
        }
    }

    private fun showNotice(message: String) {
        noticeJob?.cancel()
        _uiState.update { it.copy(screenShareNotice = message) }
        noticeJob = viewModelScope.launch {
            delay(3200L)
            _uiState.update { it.copy(screenShareNotice = null) }
        }
    }

    private fun sendMediaStatePacket() {
        val st = _uiState.value
        container.transportEngine.sendPacketToPeer(
            peerId,
            P2pPacket.CallMediaState(
                callId = callId,
                isMuted = st.isMuted,
                isCameraOn = st.isCameraOn || st.isScreenSharing,
                isScreenSharing = st.isScreenSharing
            )
        )
    }

    private fun observeSignaling() {
        viewModelScope.launch {
            container.transportEngine.callEvents.collect { event ->
                when (event) {
                    is CallSignalingEvent.Accepted -> {
                        if (event.callId == callId) {
                            startActiveMediaSession()
                        }
                    }
                    is CallSignalingEvent.Rejected -> {
                        if (event.callId == callId) {
                            container.soundEngine.stopCallTone()
                            container.soundEngine.playCallEnded()
                            ScreenCaptureForegroundService.stop(container.appContext)
                            _uiState.update {
                                it.copy(
                                    stage = CallStage.ENDED,
                                    isScreenSharing = false,
                                    statusText = "تماس رد شد"
                                )
                            }
                            container.callMediaEngine.stopAll()
                        }
                    }
                    is CallSignalingEvent.Ended -> {
                        if (event.callId == callId) {
                            finishCallInternal(sendSignal = false, status = CallStatus.COMPLETED)
                        }
                    }
                    is CallSignalingEvent.MediaStateChanged -> {
                        if (event.callId == callId) {
                            val remoteVideoActive = event.isCameraOn || event.isScreenSharing
                            if (!remoteVideoActive) {
                                container.callMediaEngine.clearRemoteVideoFrame()
                            }
                            _uiState.update {
                                it.copy(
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

    fun acceptIncomingCall() {
        container.transportEngine.sendPacketToPeer(peerId, P2pPacket.CallAccept(callId))
        startActiveMediaSession()
    }

    fun rejectIncomingCall() {
        container.transportEngine.sendPacketToPeer(peerId, P2pPacket.CallReject(callId))
        finishCallInternal(sendSignal = false, status = CallStatus.REJECTED)
    }

    fun onPermissionsUpdated(hasAudio: Boolean, hasCamera: Boolean) {
        if (_uiState.value.stage != CallStage.CONNECTED) return
        val peerIp = container.transportEngine.getPeerIp(peerId)
        if (hasAudio) {
            container.callMediaEngine.setSpeakerphoneOn(_uiState.value.isSpeakerOn)
            container.callMediaEngine.startAudioCall(peerIp)
        }
        if (hasCamera && _uiState.value.isVideo) {
            container.callMediaEngine.startVideoStream(peerIp) {
                container.transportEngine.getPeerIp(peerId)
            }
        }
    }

    fun startActiveMediaSession() {
        if (_uiState.value.stage == CallStage.CONNECTED) return
        container.soundEngine.stopCallTone()
        container.soundEngine.playCallConnected()
        val peerIp = container.transportEngine.getPeerIp(peerId)
        container.callMediaEngine.setSpeakerphoneOn(_uiState.value.isSpeakerOn)
        container.callMediaEngine.startAudioCall(peerIp)
        if (_uiState.value.isVideo) {
            container.callMediaEngine.startVideoStream(peerIp) {
                container.transportEngine.getPeerIp(peerId)
            }
        }
        _uiState.update { it.copy(stage = CallStage.CONNECTED, statusText = "متصل • صدای HD آفلاین") }
        startTimer()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    fun toggleMute() {
        val next = !_uiState.value.isMuted
        _uiState.update { it.copy(isMuted = next) }
        container.callMediaEngine.setMuted(next)
        sendMediaStatePacket()
    }

    fun toggleSpeaker() {
        val next = !_uiState.value.isSpeakerOn
        _uiState.update { it.copy(isSpeakerOn = next) }
        container.callMediaEngine.setSpeakerphoneOn(next)
        if (_uiState.value.stage == CallStage.RINGING_OUTGOING) {
            container.soundEngine.updateOutgoingRingbackSpeaker(next)
        }
    }

    fun toggleCamera() {
        val wasScreenSharing = _uiState.value.isScreenSharing
        if (wasScreenSharing) {
            ScreenCaptureForegroundService.stop(container.appContext)
            _uiState.update { it.copy(isScreenSharing = false, isCameraOn = true) }
        } else {
            val next = !_uiState.value.isCameraOn
            _uiState.update { it.copy(isCameraOn = next) }
        }
        sendMediaStatePacket()
    }

    fun flipCamera() {
        _uiState.update { it.copy(isFrontCamera = !it.isFrontCamera) }
    }

    fun notifyScreenShareRequiresConnection() {
        showNotice("پس از برقراری تماس می‌توانید صفحه گوشی را به اشتراک بگذارید.")
    }

    fun onScreenSharePermissionResult(resultCode: Int, data: Intent?) {
        if (_uiState.value.stage != CallStage.CONNECTED || !_uiState.value.isVideo) return
        if (data == null) {
            showNotice("اشتراک‌گذاری صفحه لغو شد.")
            return
        }
        ScreenCaptureForegroundService.start(container.appContext, resultCode, data)
    }

    fun stopScreenShare() {
        ScreenCaptureForegroundService.stop(container.appContext)
        if (_uiState.value.isScreenSharing) {
            _uiState.update { it.copy(isScreenSharing = false) }
            sendMediaStatePacket()
        }
    }

    fun pushCameraFrame(imageProxy: ImageProxy) {
        val st = _uiState.value
        if (st.isVideo && st.isCameraOn && !st.isScreenSharing) {
            container.callMediaEngine.pushLocalVideoFrame(imageProxy, st.isFrontCamera)
        } else {
            imageProxy.close()
        }
    }

    fun endCall() {
        val wasConnected = _uiState.value.stage == CallStage.CONNECTED
        finishCallInternal(
            sendSignal = true,
            status = if (wasConnected) CallStatus.COMPLETED else CallStatus.MISSED
        )
    }

    private fun finishCallInternal(sendSignal: Boolean, status: CallStatus) {
        timerJob?.cancel()
        noticeJob?.cancel()
        container.soundEngine.stopCallTone()
        container.soundEngine.playCallEnded()
        ScreenCaptureForegroundService.stop(container.appContext)
        val duration = _uiState.value.elapsedSeconds
        if (sendSignal) {
            container.transportEngine.sendPacketToPeer(peerId, P2pPacket.CallEnd(callId, duration))
        }
        container.callMediaEngine.stopAll()
        _uiState.update {
            it.copy(
                stage = CallStage.ENDED,
                isScreenSharing = false,
                statusText = "تماس پایان یافت"
            )
        }

        viewModelScope.launch {
            container.chatRepository.insertCallLog(
                CallLogEntity(
                    id = callId,
                    peerId = peerId,
                    peerName = peerName,
                    isVideo = isVideo,
                    isOutgoing = !isIncoming,
                    status = status,
                    durationSec = duration
                )
            )
            if (peerId.isNotBlank()) {
                val label = when {
                    status == CallStatus.REJECTED -> if (isVideo) "📹 تماس تصویری رد شد" else "📞 تماس صوتی رد شد"
                    status == CallStatus.MISSED -> if (isVideo) "📹 تماس تصویری بی‌پاسخ" else "📞 تماس صوتی بی‌پاسخ"
                    isVideo -> "📹 تماس تصویری (${formatDuration(duration)})"
                    else -> "📞 تماس صوتی (${formatDuration(duration)})"
                }
                container.chatRepository.saveMessage(
                    MessageEntity(
                        id = UUID.randomUUID().toString(),
                        chatId = peerId,
                        senderId = if (isIncoming) peerId else "me",
                        senderName = if (isIncoming) peerName else "من",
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

    private fun formatDuration(sec: Int): String = "%02d:%02d".format(sec / 60, sec % 60)

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        noticeJob?.cancel()
        container.soundEngine.stopCallTone()
        ScreenCaptureForegroundService.stop(container.appContext)
        container.callMediaEngine.stopAll()
    }

    class Factory(
        private val callId: String,
        private val peerId: String,
        private val peerName: String,
        private val isVideo: Boolean,
        private val isIncoming: Boolean,
        private val autoAccept: Boolean,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CallViewModel(callId, peerId, peerName, isVideo, isIncoming, autoAccept, container) as T
    }
}
