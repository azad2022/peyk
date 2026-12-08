package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.media.VoicePlaybackState
import com.example.media.VoiceRecorderState
import com.example.p2p.ActivePeerConnection
import com.example.p2p.P2pPacket
import com.example.ui.theme.ChatVisualStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class ChatUiState(
    val chat: PeerChatEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val members: List<GroupMemberEntity> = emptyList(),
    val allChats: List<PeerChatEntity> = emptyList(),
    val pinnedMessage: MessageEntity? = null,
    val connection: ActivePeerConnection = ActivePeerConnection(),
    val fileProgress: Map<String, Float> = emptyMap(),
    val voiceRecorderState: VoiceRecorderState = VoiceRecorderState(),
    val voicePlaybackState: VoicePlaybackState = VoicePlaybackState(),
    val replyingTo: MessageEntity? = null,
    val editingMessage: MessageEntity? = null,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val isSilentMode: Boolean = false,
    val slowModeRemainingSec: Int = 0
) {
    val isSavedMessages: Boolean
        get() = chat?.peerId == PeykDatabase.SAVED_MESSAGES_ID

    val isGroupOrChannel: Boolean
        get() = chat?.chatType == ChatType.GROUP || chat?.chatType == ChatType.CHANNEL

    val isChannel: Boolean
        get() = chat?.chatType == ChatType.CHANNEL

    val isGroup: Boolean
        get() = chat?.chatType == ChatType.GROUP

    val isPeerOnline: Boolean
        get() = connection.isSocketConnected && (connection.peerId == chat?.peerId || isGroupOrChannel)

    val canCurrentUserPost: Boolean
        get() {
            val c = chat ?: return true
            val isAdminOrOwner = c.myRole == MemberRole.OWNER || c.myRole == MemberRole.ADMIN
            val meMember = members.firstOrNull { it.memberId == "me" }
            if (meMember?.isMuted == true) return false
            return when (c.chatType) {
                ChatType.CHANNEL -> isAdminOrOwner
                ChatType.GROUP -> if (c.onlyAdminsCanPost) isAdminOrOwner else true
                else -> true
            }
        }
}

class ChatViewModel(
    private val chatId: String,
    private val container: AppContainer
) : ViewModel() {

    private val replyingTo = MutableStateFlow<MessageEntity?>(null)
    private val editingMessage = MutableStateFlow<MessageEntity?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isSearchActive = MutableStateFlow(false)
    private val isSilentMode = MutableStateFlow(false)
    private val slowModeRemainingSec = MutableStateFlow(0)

    private var lastTypingSentMs = 0L
    private var slowModeJob: Job? = null
    private val viewedMessageIds = mutableSetOf<String>()

    private data class ChatMetaBundle(
        val chat: PeerChatEntity?,
        val messages: List<MessageEntity>,
        val members: List<GroupMemberEntity>,
        val allChats: List<PeerChatEntity>,
        val pinned: MessageEntity?
    )

    private val metaFlow = combine(
        container.chatRepository.observeChat(chatId),
        container.chatRepository.observeMessages(chatId),
        container.chatRepository.observeMembers(chatId),
        container.chatRepository.allChats,
        container.chatRepository.observePinnedMessage(chatId)
    ) { chat, msgs, members, allChats, pinned ->
        ChatMetaBundle(chat, msgs, members, allChats, pinned)
    }

    private val mediaAndUiFlow = combine(
        container.transportEngine.connection,
        container.transportEngine.fileProgress,
        container.voiceRecorderPlayer.recorderState,
        container.voiceRecorderPlayer.playbackState,
        replyingTo,
        editingMessage,
        searchQuery,
        isSearchActive,
        isSilentMode,
        slowModeRemainingSec
    ) { values ->
        values
    }

    val uiState: StateFlow<ChatUiState> = combine(metaFlow, mediaAndUiFlow) { meta, ui ->
        val query = ui[6] as String
        val activeSearch = ui[7] as Boolean
        val filtered = if (activeSearch && query.isNotBlank()) {
            meta.messages.filter {
                it.content.contains(query, ignoreCase = true) ||
                    (it.fileName?.contains(query, ignoreCase = true) == true)
            }
        } else {
            meta.messages
        }
        @Suppress("UNCHECKED_CAST")
        ChatUiState(
            chat = meta.chat,
            messages = filtered,
            members = meta.members,
            allChats = meta.allChats,
            pinnedMessage = meta.pinned,
            connection = ui[0] as ActivePeerConnection,
            fileProgress = ui[1] as Map<String, Float>,
            voiceRecorderState = ui[2] as VoiceRecorderState,
            voicePlaybackState = ui[3] as VoicePlaybackState,
            replyingTo = ui[4] as MessageEntity?,
            editingMessage = ui[5] as MessageEntity?,
            searchQuery = query,
            isSearchActive = activeSearch,
            isSilentMode = ui[8] as Boolean,
            slowModeRemainingSec = ui[9] as Int
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState()
    )

    init {
        container.transportEngine.activeOpenChatId = chatId
        viewModelScope.launch {
            container.chatRepository.markChatRead(chatId)
            val conn = container.transportEngine.connection.value
            if (conn.isSocketConnected && conn.peerId == chatId) {
                container.transportEngine.sendPacket(P2pPacket.ChatRead)
            }
        }
        viewModelScope.launch {
            uiState.collect { state ->
                if (state.isChannel) {
                    state.messages.forEach { msg ->
                        if (msg.senderId != "me" && msg.type != MessageType.CALL_EVENT && viewedMessageIds.add(msg.id)) {
                            if (container.chatRepository.markChannelMessageViewedIfNeeded(msg.id)) {
                                container.transportEngine.sendPacket(P2pPacket.ChannelViewAck(chatId, msg.id))
                            }
                        }
                    }
                }
            }
        }
    }

    fun decodePoll(raw: String?): PollData? = container.chatRepository.decodePoll(raw)

    fun onComposeTextChanged(text: String) {
        val now = System.currentTimeMillis()
        if (text.isNotEmpty() && now - lastTypingSentMs > 1500L && canSendOverSocket()) {
            lastTypingSentMs = now
            container.transportEngine.sendPacket(P2pPacket.TypingState(isTyping = true, chatId = chatId))
        } else if (text.isEmpty() && canSendOverSocket()) {
            container.transportEngine.sendPacket(P2pPacket.TypingState(isTyping = false, chatId = chatId))
        }
    }

    fun toggleSilentMode() {
        isSilentMode.value = !isSilentMode.value
    }

    fun toggleRoomMuted() {
        val current = uiState.value.chat ?: return
        viewModelScope.launch {
            container.chatRepository.setMuted(chatId, !current.isMuted)
        }
    }

    fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!uiState.value.canCurrentUserPost) return
        if (slowModeRemainingSec.value > 0) return

        val editing = editingMessage.value
        if (editing != null) {
            viewModelScope.launch {
                container.chatRepository.editMessage(editing.id, trimmed)
                if (canSendOverSocket()) {
                    container.transportEngine.sendPacket(P2pPacket.EditMessage(editing.id, trimmed))
                }
                editingMessage.value = null
            }
            return
        }

        viewModelScope.launch {
            val chat = uiState.value.chat
            val settings = container.prefsRepository.settingsFlow.first()
            val reply = replyingTo.value
            val msgId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val active = canSendOverSocket()
            val signature = if (chat?.chatType == ChatType.CHANNEL && chat.signMessages) settings.displayName else null
            val silent = isSilentMode.value

            val msg = MessageEntity(
                id = msgId,
                chatId = chatId,
                senderId = "me",
                senderName = settings.displayName,
                type = MessageType.TEXT,
                content = trimmed,
                isSilent = silent,
                authorSignature = signature,
                replyToMessageId = reply?.id,
                replyToSenderName = reply?.senderName,
                replyToSnippet = reply?.let { snippetFor(it) },
                status = when {
                    chatId == PeykDatabase.SAVED_MESSAGES_ID -> MessageStatus.READ
                    uiState.value.isGroupOrChannel -> MessageStatus.SENT
                    active -> MessageStatus.SENT
                    else -> MessageStatus.FAILED
                },
                timestamp = now
            )
            container.chatRepository.saveMessage(msg, incrementUnread = false)
            replyingTo.value = null
            triggerSlowModeIfNeeded(chat)

            if (active) {
                if (uiState.value.isGroupOrChannel) {
                    container.transportEngine.sendPacket(
                        P2pPacket.GroupMessage(
                            chatId = chatId,
                            messageId = msgId,
                            senderId = container.transportEngine.localDeviceId,
                            senderName = settings.displayName,
                            typeName = MessageType.TEXT.name,
                            content = trimmed,
                            isSilent = silent,
                            authorSignature = signature,
                            replyToMessageId = msg.replyToMessageId,
                            replyToSenderName = msg.replyToSenderName,
                            replyToSnippet = msg.replyToSnippet,
                            timestamp = now
                        )
                    )
                } else {
                    container.transportEngine.sendPacket(
                        P2pPacket.TextMessage(
                            messageId = msgId,
                            senderName = settings.displayName,
                            content = trimmed,
                            replyToMessageId = msg.replyToMessageId,
                            replyToSenderName = msg.replyToSenderName,
                            replyToSnippet = msg.replyToSnippet,
                            timestamp = now
                        )
                    )
                }
                container.transportEngine.sendPacket(P2pPacket.TypingState(isTyping = false, chatId = chatId))
            }
        }
    }

    fun sendPoll(question: String, optionTexts: List<String>, allowMultiple: Boolean) {
        if (!uiState.value.canCurrentUserPost) return
        if (slowModeRemainingSec.value > 0) return
        val cleanQuestion = question.trim()
        val cleanOptions = optionTexts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanQuestion.isEmpty() || cleanOptions.size < 2) return

        viewModelScope.launch {
            val chat = uiState.value.chat
            val settings = container.prefsRepository.settingsFlow.first()
            val poll = PollData(
                question = cleanQuestion,
                options = cleanOptions.map { PollOption(it, 0) },
                allowMultiple = allowMultiple
            )
            val pollJson = container.chatRepository.encodePoll(poll)
            val msgId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val signature = if (chat?.chatType == ChatType.CHANNEL && chat.signMessages) settings.displayName else null

            val msg = MessageEntity(
                id = msgId,
                chatId = chatId,
                senderId = "me",
                senderName = settings.displayName,
                type = MessageType.POLL,
                content = cleanQuestion,
                pollJson = pollJson,
                isSilent = isSilentMode.value,
                authorSignature = signature,
                status = MessageStatus.SENT,
                timestamp = now
            )
            container.chatRepository.saveMessage(msg, incrementUnread = false)
            triggerSlowModeIfNeeded(chat)

            if (canSendOverSocket()) {
                container.transportEngine.sendPacket(
                    P2pPacket.GroupMessage(
                        chatId = chatId,
                        messageId = msgId,
                        senderId = container.transportEngine.localDeviceId,
                        senderName = settings.displayName,
                        typeName = MessageType.POLL.name,
                        content = cleanQuestion,
                        pollJson = pollJson,
                        isSilent = isSilentMode.value,
                        authorSignature = signature,
                        timestamp = now
                    )
                )
            }
        }
    }

    fun votePoll(message: MessageEntity, optionIndex: Int) {
        viewModelScope.launch {
            val oldPoll = container.chatRepository.decodePoll(message.pollJson) ?: return@launch
            val wasSelected = oldPoll.mySelectedIndices.contains(optionIndex)
            val newPoll = container.chatRepository.votePoll(message.id, optionIndex) ?: return@launch
            if (canSendOverSocket()) {
                if (!oldPoll.allowMultiple && !wasSelected) {
                    oldPoll.mySelectedIndices.forEach { prevIdx ->
                        container.transportEngine.sendPacket(P2pPacket.PollVote(chatId, message.id, prevIdx, -1))
                    }
                }
                val delta = if (newPoll.mySelectedIndices.contains(optionIndex)) 1 else -1
                container.transportEngine.sendPacket(P2pPacket.PollVote(chatId, message.id, optionIndex, delta))
            }
        }
    }

    fun forwardMessageToChat(message: MessageEntity, targetChat: PeerChatEntity) {
        viewModelScope.launch {
            if (!container.chatRepository.canLocalUserPostInChat(targetChat.peerId)) return@launch
            val settings = container.prefsRepository.settingsFlow.first()
            val fromLabel = uiState.value.chat?.displayName ?: message.senderName
            val newId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val isTargetRoom = targetChat.chatType == ChatType.GROUP || targetChat.chatType == ChatType.CHANNEL

            val formattedContent = if (!isTargetRoom && message.type == MessageType.POLL) {
                val poll = decodePoll(message.pollJson)
                if (poll != null) {
                    "📊 ${poll.question}\n" + poll.options.joinToString("\n") { "• ${it.text} (${it.votes})" }
                } else message.content
            } else message.content

            val forwarded = message.copy(
                id = newId,
                chatId = targetChat.peerId,
                senderId = "me",
                senderName = settings.displayName,
                type = if (!isTargetRoom && message.type == MessageType.POLL) MessageType.TEXT else message.type,
                content = formattedContent,
                forwardedFromName = fromLabel,
                replyToMessageId = null,
                replyToSenderName = null,
                replyToSnippet = null,
                reactionsCsv = "",
                myReaction = null,
                isPinned = false,
                isEdited = false,
                status = MessageStatus.SENT,
                timestamp = now
            )
            container.chatRepository.saveMessage(forwarded, incrementUnread = false)

            if (container.transportEngine.connection.value.isSocketConnected) {
                if (forwarded.filePath != null) {
                    container.transportEngine.sendFileToActivePeer(
                        message = forwarded,
                        targetRoomChatId = if (isTargetRoom) targetChat.peerId else ""
                    )
                } else if (isTargetRoom) {
                    container.transportEngine.sendPacket(
                        P2pPacket.GroupMessage(
                            chatId = targetChat.peerId,
                            messageId = newId,
                            senderId = container.transportEngine.localDeviceId,
                            senderName = settings.displayName,
                            typeName = forwarded.type.name,
                            content = forwarded.content,
                            pollJson = forwarded.pollJson,
                            forwardedFromName = fromLabel,
                            timestamp = now
                        )
                    )
                } else if (targetChat.peerId == container.transportEngine.connection.value.peerId) {
                    container.transportEngine.sendPacketToPeer(
                        targetChat.peerId,
                        P2pPacket.TextMessage(
                            messageId = newId,
                            senderName = settings.displayName,
                            content = forwarded.content,
                            forwardedFromName = fromLabel,
                            timestamp = now
                        )
                    )
                }
            }
        }
    }

    fun sendMediaOrFile(uri: Uri, forcedType: MessageType? = null) {
        viewModelScope.launch {
            val copied = container.chatRepository.copyUriToMediaStorage(uri) ?: return@launch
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

    fun sendCapturedPhoto(file: File) {
        if (!file.exists() || file.length() == 0L) return
        viewModelScope.launch {
            dispatchFileMessage(
                filePath = file.absolutePath,
                fileName = file.name,
                fileSizeBytes = file.length(),
                mimeType = "image/jpeg",
                type = MessageType.IMAGE,
                durationSec = 0,
                waveformCsv = ""
            )
        }
    }

    fun sendCapturedVideo(file: File) {
        if (!file.exists() || file.length() == 0L) return
        viewModelScope.launch {
            val duration = container.chatRepository.extractMediaDurationSec(file.absolutePath)
            dispatchFileMessage(
                filePath = file.absolutePath,
                fileName = file.name,
                fileSizeBytes = file.length(),
                mimeType = "video/mp4",
                type = MessageType.VIDEO,
                durationSec = duration,
                waveformCsv = ""
            )
        }
    }

    fun getVideoThumbnail(videoPath: String): File? =
        container.chatRepository.getOrCreateVideoThumbnail(videoPath)

    fun startVoiceRecording(): Boolean {
        val started = container.voiceRecorderPlayer.startRecording(container.chatRepository.getMediaDir())
        if (started && canSendOverSocket()) {
            container.transportEngine.sendPacket(
                P2pPacket.TypingState(isTyping = false, isRecordingVoice = true, chatId = chatId)
            )
        }
        return started
    }

    fun stopAndSendVoiceRecording(): Boolean {
        val recorded = container.voiceRecorderPlayer.stopAndSaveRecording()
        if (canSendOverSocket()) {
            container.transportEngine.sendPacket(
                P2pPacket.TypingState(isTyping = false, isRecordingVoice = false, chatId = chatId)
            )
        }
        if (recorded == null) return false
        viewModelScope.launch {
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
        if (canSendOverSocket()) {
            container.transportEngine.sendPacket(
                P2pPacket.TypingState(isTyping = false, isRecordingVoice = false, chatId = chatId)
            )
        }
    }

    fun toggleVoicePlayback(message: MessageEntity) {
        val path = message.filePath ?: return
        container.voiceRecorderPlayer.togglePlayVoice(message.id, path)
    }

    fun seekVoicePlayback(message: MessageEntity, fraction: Float) {
        val path = message.filePath ?: return
        container.voiceRecorderPlayer.seekTo(message.id, path, fraction)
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
        if (!uiState.value.canCurrentUserPost || slowModeRemainingSec.value > 0) return
        val chat = uiState.value.chat
        val settings = container.prefsRepository.settingsFlow.first()
        val reply = replyingTo.value
        val active = canSendOverSocket()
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
            replyToSnippet = reply?.let { snippetFor(it) },
            status = when {
                chatId == PeykDatabase.SAVED_MESSAGES_ID -> MessageStatus.READ
                active -> MessageStatus.SENDING
                uiState.value.isGroupOrChannel -> MessageStatus.SENT
                else -> MessageStatus.FAILED
            },
            timestamp = System.currentTimeMillis()
        )
        container.chatRepository.saveMessage(msg, incrementUnread = false)
        replyingTo.value = null
        triggerSlowModeIfNeeded(chat)

        if (active) {
            container.transportEngine.sendFileToActivePeer(
                message = msg,
                targetRoomChatId = if (uiState.value.isGroupOrChannel) chatId else ""
            )
        }
    }

    private fun triggerSlowModeIfNeeded(chat: PeerChatEntity?) {
        if (chat == null || chat.chatType != ChatType.GROUP || chat.slowModeSec <= 0) return
        if (chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN) return
        slowModeJob?.cancel()
        slowModeRemainingSec.value = chat.slowModeSec
        slowModeJob = viewModelScope.launch {
            while (isActive && slowModeRemainingSec.value > 0) {
                delay(1000L)
                slowModeRemainingSec.value = (slowModeRemainingSec.value - 1).coerceAtLeast(0)
            }
        }
    }

    fun toggleReaction(message: MessageEntity, emoji: String) {
        viewModelScope.launch {
            val prevMy = message.myReaction
            container.chatRepository.toggleReaction(message.id, emoji)
            if (canSendOverSocket()) {
                if (prevMy == emoji) {
                    container.transportEngine.sendPacket(P2pPacket.ReactionUpdate(message.id, emoji, added = false))
                } else {
                    if (prevMy != null) {
                        container.transportEngine.sendPacket(P2pPacket.ReactionUpdate(message.id, prevMy, added = false))
                    }
                    container.transportEngine.sendPacket(P2pPacket.ReactionUpdate(message.id, emoji, added = true))
                }
            }
        }
    }

    fun togglePin(message: MessageEntity) {
        viewModelScope.launch {
            val willPin = !message.isPinned
            container.chatRepository.togglePinMessage(chatId, message)
            if (canSendOverSocket()) {
                container.transportEngine.sendPacket(P2pPacket.PinMessage(message.id, willPin))
            }
        }
    }

    fun deleteMessage(message: MessageEntity) {
        viewModelScope.launch {
            container.chatRepository.deleteMessage(message.id)
            if (canSendOverSocket()) {
                container.transportEngine.sendPacket(P2pPacket.DeleteMessage(message.id))
            }
        }
    }

    fun setReplyingTo(message: MessageEntity?) {
        editingMessage.value = null
        replyingTo.value = message
    }

    fun setEditingMessage(message: MessageEntity?) {
        replyingTo.value = null
        editingMessage.value = message
    }

    fun toggleSearch(active: Boolean) {
        isSearchActive.value = active
        if (!active) searchQuery.value = ""
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun clearHistory() {
        viewModelScope.launch { container.chatRepository.clearChatHistory(chatId) }
    }

    fun openFile(message: MessageEntity): Boolean {
        val path = message.filePath ?: return false
        return container.chatRepository.openFileWithSystem(path, message.mimeType)
    }

    fun installGamePackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) {
        val path = message.filePath
        if (path.isNullOrBlank()) {
            onResult(Result.failure(IllegalArgumentException("فایل بسته بازی پیدا نشد")))
            return
        }
        viewModelScope.launch {
            val res = container.gamePackageManager.installFromArchiveFile(File(path))
            onResult(res.map { it.title })
        }
    }

    fun shareFile(message: MessageEntity) {
        val path = message.filePath ?: return
        container.chatRepository.shareFileWithSystem(path, message.mimeType)
    }

    fun toggleVisualStyle(current: ChatVisualStyle) {
        val next = if (current == ChatVisualStyle.TELEGRAM) ChatVisualStyle.WHATSAPP else ChatVisualStyle.TELEGRAM
        viewModelScope.launch { container.prefsRepository.setVisualStyle(next) }
    }

    fun initiateCall(isVideo: Boolean): String {
        val callId = UUID.randomUUID().toString()
        viewModelScope.launch {
            val settings = container.prefsRepository.settingsFlow.first()
            if (canSendOverSocket()) {
                container.transportEngine.sendPacket(
                    P2pPacket.CallInvite(
                        callId = callId,
                        callerName = settings.displayName,
                        isVideo = isVideo
                    )
                )
            }
        }
        return callId
    }

    fun createCameraTempFile(extension: String = "jpg"): File {
        val dir = container.chatRepository.getCameraCacheDir()
        return File(dir, "cam_${System.currentTimeMillis()}.$extension")
    }

    private fun canSendOverSocket(): Boolean {
        val conn = container.transportEngine.connection.value
        return conn.isSocketConnected && (conn.peerId == chatId || uiState.value.isGroupOrChannel)
    }

    private fun snippetFor(msg: MessageEntity): String = when (msg.type) {
        MessageType.TEXT -> msg.content.take(70)
        MessageType.IMAGE -> "📷 تصویر"
        MessageType.VIDEO -> "🎥 ویدیو"
        MessageType.VOICE -> "🎤 پیام صوتی"
        MessageType.FILE -> "📎 ${msg.fileName ?: "فایل"}"
        MessageType.POLL -> "📊 ${msg.content.take(50)}"
        MessageType.CALL_EVENT -> msg.content
    }

    override fun onCleared() {
        super.onCleared()
        slowModeJob?.cancel()
        if (container.transportEngine.activeOpenChatId == chatId) {
            container.transportEngine.activeOpenChatId = null
        }
        container.voiceRecorderPlayer.stopPlayback()
        container.voiceRecorderPlayer.cancelRecording()
    }

    class Factory(
        private val chatId: String,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ChatViewModel(chatId, container) as T
    }
}
