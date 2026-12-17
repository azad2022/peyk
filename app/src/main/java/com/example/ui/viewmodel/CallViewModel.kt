package com.example.ui.viewmodel

import android.content.Intent
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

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
    val isMinimized: Boolean = false,
    val screenShareNotice: String? = null,
    val statusText: String = ""
)

/**
 * Thin ViewModel facade backed by AppContainer.callSessionManager so active calls survive
 * exiting CallScreen, navigating inside Peyk, or moving the app to the background.
 */
class CallViewModel(
    private val callId: String,
    private val peerId: String,
    private val peerName: String,
    private val isVideo: Boolean,
    private val isIncoming: Boolean,
    autoAccept: Boolean,
    private val container: AppContainer
) : ViewModel() {

    private val manager = container.callSessionManager

    private val fallbackState = CallUiState(
        callId = callId,
        peerId = peerId,
        peerName = peerName,
        isVideo = isVideo,
        isIncoming = isIncoming,
        stage = CallStage.ENDED,
        isSpeakerOn = isVideo,
        isCameraOn = isVideo,
        statusText = "تماس پایان یافت"
    )

    val uiState: StateFlow<CallUiState> = manager.activeCall
        .map { active ->
            when {
                active != null && active.callId == callId -> active
                active != null -> active
                else -> fallbackState
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = manager.activeCall.value ?: CallUiState(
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

    val remoteVideoFrame: StateFlow<ImageBitmap?> = manager.remoteVideoFrame

    init {
        manager.startOrAttachCall(
            callId = callId,
            peerId = peerId,
            peerName = peerName,
            isVideo = isVideo,
            isIncoming = isIncoming,
            autoAccept = autoAccept
        )
    }

    fun acceptIncomingCall() = manager.acceptIncomingCall()

    fun rejectIncomingCall() = manager.rejectIncomingCall()

    fun onPermissionsUpdated(hasAudio: Boolean, hasCamera: Boolean) =
        manager.onPermissionsUpdated(hasAudio, hasCamera)

    fun startActiveMediaSession() = manager.startActiveMediaSession()

    fun toggleMute() = manager.toggleMute()

    fun toggleSpeaker() = manager.toggleSpeaker()

    fun toggleCamera() = manager.toggleCamera()

    fun flipCamera() = manager.flipCamera()

    fun notifyScreenShareRequiresConnection() = manager.notifyScreenShareRequiresConnection()

    fun onScreenSharePermissionResult(resultCode: Int, data: Intent?) =
        manager.onScreenSharePermissionResult(resultCode, data)

    fun stopScreenShare() = manager.stopScreenShare()

    fun pushCameraFrame(imageProxy: ImageProxy) = manager.pushCameraFrame(imageProxy)

    fun minimizeCall() = manager.minimizeCall()

    fun endCall() = manager.endCall()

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
