package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.example.AppContainer
import com.example.data.local.ChatType
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.media.FileOpenResult
import com.example.media.InstalledAppItem
import com.example.media.InstalledAppsHelper
import com.example.p2p.P2pPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

internal class ChatMediaCoordinator(
    private val chatId: String,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val uiStateProvider: () -> ChatUiState,
    private val replyingTo: MutableStateFlow<MessageEntity?>,
    private val isSilentMode: MutableStateFlow<Boolean>,
    private val slowModeRemainingSec: MutableStateFlow<Int>,
    private val feedbackMessage: MutableStateFlow<String?>,
    private val installedApps: MutableStateFlow<List<InstalledAppItem>>,
    private val isLoadingInstalledApps: MutableStateFlow<Boolean>,
    private val canSendDirectSocket: () -> Boolean,
    private val triggerSlowModeIfNeeded: (PeerChatEntity?) -> Unit,
    private val snippetFor: (MessageEntity) -> String
) {
    fun sendMediaOrFile(uri: Uri, forcedType: MessageType?) {
        scope.launch {
            val copied = container.chatRepository.copyUriToMediaStorage(uri)
            if (copied == null) {
                feedbackMessage.value = "امکان خواندن فایل یا رسانه انتخاب‌شده وجود نداشت؛ لطفاً از مسیر دیگری امتحان کنید."
                return@launch
            }
            val ext = copied.fileName.substringAfterLast('.', "").lowercase()
            val detectedType = forcedType ?: when {
                copied.mimeType.startsWith("image/") -> MessageType.IMAGE
                copied.mimeType.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "3gp") -> MessageType.VIDEO
                else -> MessageType.FILE
            }
            dispatchFileMessage(
                filePath = copied.filePath,
                fileName = copied.fileName,
                fileSizeBytes = copied.fileSizeBytes,
                mimeType = copied.mimeType,
                type = detectedType,
                durationSec = copied.durationSec,
                waveformCsv = ""
            )
        }
    }

    fun loadInstalledApps(forceRefresh: Boolean) {
        if (isLoadingInstalledApps.value) return
        if (!forceRefresh && installedApps.value.isNotEmpty()) return
        scope.launch {
            isLoadingInstalledApps.value = true
            val loaded = runCatching { container.chatRepository.loadInstalledApps() }
                .getOrDefault(emptyList())
            installedApps.value = loaded
            isLoadingInstalledApps.value = false
        }
    }

    fun sendInstalledApp(app: InstalledAppItem) {
        scope.launch {
            val safeName = InstalledAppsHelper.buildSafeApkFileName(
                appName = app.appName,
                versionName = app.versionName,
                packageName = app.packageName
            )
            val copied = container.chatRepository.copyLocalApkToMediaStorage(
                sourceApkPath = app.apkPath,
                desiredFileName = safeName
            )
            if (copied == null) {
                feedbackMessage.value = "امکان خواندن فایل نصب برنامه «${app.appName}» وجود نداشت؛ می‌توانید فایل .apk را از حافظه انتخاب کنید."
                return@launch
            }
            dispatchFileMessage(
                filePath = copied.filePath,
                fileName = copied.fileName,
                fileSizeBytes = copied.fileSizeBytes,
                mimeType = "application/vnd.android.package-archive",
                type = MessageType.FILE,
                durationSec = 0,
                waveformCsv = ""
            )
        }
    }

    fun sendCapturedPhoto(file: File) {
        scope.launch {
            val saved = container.chatRepository.persistCapturedCameraFile(file, isVideo = false)
            if (saved == null) {
                feedbackMessage.value = "ذخیره عکس دوربین انجام نشد؛ لطفاً دوباره امتحان کنید."
                return@launch
            }
            dispatchFileMessage(
                filePath = saved.absolutePath,
                fileName = saved.name,
                fileSizeBytes = saved.length(),
                mimeType = "image/jpeg",
                type = MessageType.IMAGE,
                durationSec = 0,
                waveformCsv = ""
            )
        }
    }

    fun sendCapturedVideo(file: File) {
        scope.launch {
            val saved = container.chatRepository.persistCapturedCameraFile(file, isVideo = true)
            if (saved == null) {
                feedbackMessage.value = "ذخیره ویدیوی ضبط‌شده انجام نشد؛ لطفاً دوباره امتحان کنید."
                return@launch
            }
            val duration = container.chatRepository.extractMediaDurationSec(saved.absolutePath)
            dispatchFileMessage(
                filePath = saved.absolutePath,
                fileName = saved.name,
                fileSizeBytes = saved.length(),
                mimeType = "video/mp4",
                type = MessageType.VIDEO,
                durationSec = duration,
                waveformCsv = ""
            )
        }
    }

    fun startVoiceRecording(): Boolean {
        val started = container.voiceRecorderPlayer.startRecording(container.chatRepository.getMediaDir())
        if (started) sendVoiceRecordingState(isRecording = true)
        return started
    }

    fun stopAndSendVoiceRecording(): Boolean {
        val recorded = container.voiceRecorderPlayer.stopAndSaveRecording()
        sendVoiceRecordingState(isRecording = false)
        if (recorded == null) return false
        scope.launch {
            dispatchFileMessage(
                filePath = recorded.filePath,
                fileName = recorded.fileName,
                fileSizeBytes = recorded.fileSizeBytes,
                mimeType = "audio/mp4",
                type = MessageType.VOICE,
                durationSec = recorded.durationSec,
                waveformCsv = recorded.waveformCsv
            )
        }
        return true
    }

    fun cancelVoiceRecording() {
        container.voiceRecorderPlayer.cancelRecording()
        sendVoiceRecordingState(isRecording = false)
    }

    private fun sendVoiceRecordingState(isRecording: Boolean) {
        if (!canSendDirectSocket()) return
        scope.launch {
            if (container.prefsRepository.settingsFlow.first().shareTypingIndicator) {
                val pkt = P2pPacket.TypingState(isTyping = false, isRecordingVoice = isRecording, chatId = chatId)
                if (uiStateProvider().isGroupOrChannel) {
                    container.transportEngine.sendPacket(pkt)
                } else {
                    container.transportEngine.sendPacketToPeer(chatId, pkt)
                }
            }
        }
    }

    private suspend fun dispatchFileMessage(
        filePath: String,
        fileName: String,
        fileSizeBytes: Long,
        mimeType: String,
        type: MessageType,
        durationSec: Int,
        waveformCsv: String
    ) {
        val state = uiStateProvider()
        if (!state.canCurrentUserPost || slowModeRemainingSec.value > 0) return
        val chat = state.chat
        val settings = container.prefsRepository.settingsFlow.first()
        val reply = replyingTo.value
        val isSaved = chatId == PeykDatabase.SAVED_MESSAGES_ID
        val isRoom = state.isGroupOrChannel
        val directActive = canSendDirectSocket()
        val signature = if (chat?.chatType == ChatType.CHANNEL && chat.signMessages) settings.displayName else null
        val msg = MessageEntity(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            senderId = "me",
            senderName = settings.displayName,
            type = type,
            content = "",
            filePath = filePath,
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            mimeType = mimeType,
            durationSec = durationSec,
            waveformCsv = waveformCsv,
            isSilent = isSilentMode.value,
            authorSignature = signature,
            replyToMessageId = reply?.id,
            replyToSenderName = reply?.senderName,
            replyToSnippet = reply?.let(snippetFor),
            status = when {
                isSaved -> MessageStatus.READ
                directActive -> MessageStatus.SENDING
                else -> MessageStatus.FAILED
            },
            timestamp = System.currentTimeMillis()
        )
        container.chatRepository.saveMessage(msg, incrementUnread = false)
        replyingTo.value = null
        triggerSlowModeIfNeeded(chat)

        if (directActive) {
            container.transportEngine.sendFileToActivePeer(
                message = msg,
                targetRoomChatId = if (isRoom) chatId else "",
                targetDirectPeerId = if (isRoom) "" else chatId
            )
        } else if (!isSaved) {
            feedbackMessage.value = "ارسال فایل، تصویر و پیام صوتی فقط هنگام اتصال مستقیم دستگاه‌ها انجام می‌شود."
        }
    }

    fun openFileResult(message: MessageEntity, launchContext: Context?): FileOpenResult {
        val path = message.filePath ?: return FileOpenResult.FileMissingOrInvalid
        return if (launchContext != null) {
            container.chatRepository.openFileWithResult(path, message.mimeType, message.fileName, launchContext)
        } else {
            container.chatRepository.openFileWithResult(path, message.mimeType, message.fileName)
        }
    }

    fun approveAndDownloadFile(message: MessageEntity) {
        scope.launch {
            val started = container.transportEngine.approveAndRequestFileDownload(message)
            if (!started) {
                feedbackMessage.value = "برای دانلود این فایل، ارتباط Wi-Fi Direct با فرستنده باید برقرار باشد."
            }
        }
    }

    fun declinePendingFile(message: MessageEntity) {
        scope.launch {
            container.chatRepository.deleteMessage(message.id)
            feedbackMessage.value = "دریافت فایل لغو و از چت حذف شد."
        }
    }

    fun installGamePackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) {
        val path = message.filePath
        if (path.isNullOrBlank()) {
            onResult(Result.failure(IllegalArgumentException("فایل بسته بازی پیدا نشد")))
            return
        }
        scope.launch {
            val res = container.gamePackageManager.installFromArchiveFile(File(path))
            onResult(res.map { it.title })
        }
    }

    fun installBotPackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) {
        val path = message.filePath
        if (path.isNullOrBlank()) {
            onResult(Result.failure(IllegalArgumentException("فایل بسته ربات پیدا نشد")))
            return
        }
        scope.launch {
            val res = container.botPackageManager.installFromArchiveFile(File(path))
            onResult(res.map { it.name })
        }
    }

    fun createCameraTempFile(extension: String): File {
        val dir = container.chatRepository.getCameraCacheDir()
        return File(dir, "cam_${System.currentTimeMillis()}.$extension")
    }
}
