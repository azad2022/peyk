package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bots.BOT_SENDER_PREFIX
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
import com.example.media.FileOpenResult
import com.example.media.InstalledAppItem
import com.example.media.VoicePlaybackState
import com.example.media.VoiceRecorderState
import com.example.p2p.ActivePeerConnection
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import com.example.p2p.mesh.PeerLinkKind
import com.example.p2p.mesh.PeerReachability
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
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    private val isLoadingInstalledApps = MutableStateFlow(false)

    private var lastTypingSentMs = 0L
    private var slowModeJob: Job? = null
    private val viewedMessageIds = mutableSetOf<String>()

    private val mediaCoordinator = ChatMediaCoordinator(
        chatId = chatId,
        container = container,
        scope = viewModelScope,
        uiStateProvider = { uiState.value },
        replyingTo = replyingTo,
        isSilentMode = isSilentMode,
        slowModeRemainingSec = slowModeRemainingSec,
        feedbackMessage = feedbackMessage,
        installedApps = installedApps,
        isLoadingInstalledApps = isLoadingInstalledApps,
        canSendDirectSocket = ::canSendDirectSocket,
        triggerSlowModeIfNeeded = ::triggerSlowModeIfNeeded,
        snippetFor = ::snippetFor
    )

    private data class ChatMetaBundle(
        val chat: PeerChatEntity?,
        val messages: List<MessageEntity>,
        val members: List<GroupMemberEntity>,
        val allChats: List<PeerChatEntity>,
        val pinned: MessageEntity?
    )

    private data class UiExtrasBundle(
        val activeSearch: Boolean,
        val silent: Boolean,
        val slowSec: Int,
        val feedback: String?,
        val reachabilityMap: Map<String, PeerReachability>,
        val apps: List<InstalledAppItem>,
        val appsLoading: Boolean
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

    private val appsBundleFlow = combine(installedApps, isLoadingInstalledApps) { apps, loading ->
        apps to loading
    }

    private val uiExtrasFlow = combine(
        isSearchActive,
        isSilentMode,
        slowModeRemainingSec,
        feedbackMessage,
        container.transportEngine.peerReachability,
        appsBundleFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val reachMap = values[4] as Map<String, PeerReachability>
        @Suppress("UNCHECKED_CAST")
        val appsPair = values[5] as Pair<List<InstalledAppItem>, Boolean>
        UiExtrasBundle(
            activeSearch = values[0] as Boolean,
            silent = values[1] as Boolean,
            slowSec = values[2] as Int,
            feedback = values[3] as String?,
            reachabilityMap = reachMap,
            apps = appsPair.first,
            appsLoading = appsPair.second
        )
    }

    private val mediaAndUiFlow = combine(
        container.transportEngine.connection,
        container.transportEngine.fileProgress,
        container.voiceRecorderPlayer.recorderState,
        container.voiceRecorderPlayer.playbackState,
        replyingTo,
        editingMessage,
        searchQuery,
        uiExtrasFlow
    ) { values -> values }

    private val activeBotCommandsFlow = combine(
        container.botPackageManager.observeGroupBots(chatId),
        container.botPackageManager.observeAllBots()
    ) { links, allBots ->
        val botMap = allBots.associateBy { it.botId }
        links.filter { it.isEnabled }.flatMap { link ->
            val bot = botMap[link.botId] ?: return@flatMap emptyList()
            container.botPackageManager.parseCommands(bot).map { cmd ->
                BotCommandSuggestion(bot.botId, bot.name, cmd.name, cmd.description)
            }
        }
    }

    val uiState: StateFlow<ChatUiState> = combine(metaFlow, mediaAndUiFlow, activeBotCommandsFlow) { meta, ui, botCmds ->
        val query = ui[6] as String
        val extras = ui[7] as UiExtrasBundle
        val activeSearch = extras.activeSearch
        val filtered = if (activeSearch && query.isNotBlank()) {
            meta.messages.filter {
                it.content.contains(query, ignoreCase = true) ||
                    (it.fileName?.contains(query, ignoreCase = true) == true)
            }
        } else {
            meta.messages
        }
        val targetPeerKey = meta.chat?.peerId ?: chatId
        @Suppress("UNCHECKED_CAST")
        ChatUiState(
            chat = meta.chat,
            messages = filtered,
            members = meta.members,
            allChats = meta.allChats,
            pinnedMessage = meta.pinned,
            connection = ui[0] as ActivePeerConnection,
            reachability = extras.reachabilityMap[targetPeerKey],
            fileProgress = ui[1] as Map<String, Float>,
            voiceRecorderState = ui[2] as VoiceRecorderState,
            voicePlaybackState = ui[3] as VoicePlaybackState,
            replyingTo = ui[4] as MessageEntity?,
            editingMessage = ui[5] as MessageEntity?,
            searchQuery = query,
            isSearchActive = activeSearch,
            isSilentMode = extras.silent,
            slowModeRemainingSec = extras.slowSec,
            feedbackMessage = extras.feedback,
            installedApps = extras.apps,
            isLoadingInstalledApps = extras.appsLoading,
            activeBotCommands = if (meta.chat?.chatType == ChatType.GROUP) botCmds else emptyList()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatUiState())

    init {
        container.transportEngine.activeOpenChatId = chatId
        viewModelScope.launch {
            container.chatRepository.markChatRead(chatId)
            val settings = container.prefsRepository.settingsFlow.first()
            if (settings.sendReadReceipts && chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                val chatEntity = container.chatRepository.getChat(chatId)
                val isRoom = chatEntity?.chatType == ChatType.GROUP || chatEntity?.chatType == ChatType.CHANNEL
                if (!isRoom) container.transportEngine.sendChatReadReceipt(chatId)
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
        if (text.isNotEmpty() && now - lastTypingSentMs > 1500L && canSendDirectSocket()) {
            lastTypingSentMs = now
            sendTypingState(isTyping = true)
        } else if (text.isEmpty() && canSendDirectSocket()) {
            sendTypingState(isTyping = false)
        }
    }

    private fun sendTypingState(isTyping: Boolean) {
        viewModelScope.launch {
            if (container.prefsRepository.settingsFlow.first().shareTypingIndicator) {
                val pkt = P2pPacket.TypingState(isTyping = isTyping, chatId = chatId)
                if (uiState.value.isGroupOrChannel) container.transportEngine.sendPacket(pkt)
                else container.transportEngine.sendPacketToPeer(chatId, pkt)
            }
        }
    }

    fun toggleSilentMode() { isSilentMode.value = !isSilentMode.value }

    fun toggleRoomMuted() {
        val current = uiState.value.chat ?: return
        viewModelScope.launch { container.chatRepository.setMuted(chatId, !current.isMuted) }
    }

    fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || !uiState.value.canCurrentUserPost || slowModeRemainingSec.value > 0) return

        val editing = editingMessage.value
        if (editing != null) {
            viewModelScope.launch {
                container.chatRepository.editMessage(editing.id, trimmed)
                if (chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                    container.transportEngine.sendMeshChatMutation(
                        chatId = chatId,
                        isRoom = uiState.value.isGroupOrChannel,
                        packet = P2pPacket.EditMessage(editing.id, trimmed)
                    )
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
            val isSaved = chatId == PeykDatabase.SAVED_MESSAGES_ID
            val isRoom = uiState.value.isGroupOrChannel
            val initialStatus = when {
                isSaved -> MessageStatus.READ
                isRoom || uiState.value.isPeerOnline -> MessageStatus.SENT
                else -> MessageStatus.SENDING
            }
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
                replyToSnippet = reply?.let(::snippetFor),
                status = initialStatus,
                timestamp = now
            )
            container.chatRepository.saveMessage(msg, incrementUnread = false)
            replyingTo.value = null
            triggerSlowModeIfNeeded(chat)

            if (!isSaved) {
                if (isRoom) {
                    container.transportEngine.sendRoomMessagePacket(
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
                    if (chat?.chatType == ChatType.GROUP && !msg.senderId.startsWith(BOT_SENDER_PREFIX)) {
                        container.botRuntimeEngine.onLocalMessageSentAsync(chatId, msg)
                    }
                } else {
                    val sentLive = container.transportEngine.sendDirectTextMessage(chatId, msg, settings.displayName)
                    if (sentLive && initialStatus == MessageStatus.SENDING) {
                        container.chatRepository.updateMessageStatus(msgId, MessageStatus.SENT)
                    }
                }
                if (canSendDirectSocket()) {
                    val typingPkt = P2pPacket.TypingState(isTyping = false, chatId = chatId)
                    if (isRoom) container.transportEngine.sendPacket(typingPkt)
                    else container.transportEngine.sendPacketToPeer(chatId, typingPkt)
                }
            }
        }
    }

    fun sendPoll(question: String, optionTexts: List<String>, allowMultiple: Boolean) {
        if (!uiState.value.canCurrentUserPost || slowModeRemainingSec.value > 0) return
        val cleanQuestion = question.trim()
        val cleanOptions = optionTexts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanQuestion.isEmpty() || cleanOptions.size < 2) return

        viewModelScope.launch {
            val chat = uiState.value.chat
            val settings = container.prefsRepository.settingsFlow.first()
            val pollJson = container.chatRepository.encodePoll(
                PollData(cleanQuestion, cleanOptions.map { PollOption(it, 0) }, allowMultiple)
            )
            val msgId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val signature = if (chat?.chatType == ChatType.CHANNEL && chat.signMessages) settings.displayName else null
            val msg = MessageEntity(
                id = msgId, chatId = chatId, senderId = "me", senderName = settings.displayName,
                type = MessageType.POLL, content = cleanQuestion, pollJson = pollJson,
                isSilent = isSilentMode.value, authorSignature = signature, status = MessageStatus.SENT, timestamp = now
            )
            container.chatRepository.saveMessage(msg, incrementUnread = false)
            triggerSlowModeIfNeeded(chat)
            if (chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                container.transportEngine.sendRoomMessagePacket(
                    P2pPacket.GroupMessage(
                        chatId = chatId, messageId = msgId, senderId = container.transportEngine.localDeviceId,
                        senderName = settings.displayName, typeName = MessageType.POLL.name, content = cleanQuestion,
                        pollJson = pollJson, isSilent = isSilentMode.value, authorSignature = signature, timestamp = now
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
            if (newPoll.mySelectedIndices.contains(optionIndex) && container.chatRepository.getChat(chatId)?.chatType == ChatType.GROUP) {
                val settings = container.prefsRepository.settingsFlow.first()
                container.botRuntimeEngine.onPollVoteAsync(chatId, message.id, "me", settings.displayName, optionIndex, false)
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
            val isTargetSaved = targetChat.peerId == PeykDatabase.SAVED_MESSAGES_ID
            val isTargetRoom = targetChat.chatType == ChatType.GROUP || targetChat.chatType == ChatType.CHANNEL
            val directFileReady = if (isTargetRoom) container.transportEngine.connection.value.isSocketConnected
            else container.transportEngine.isPeerDirectlyConnected(targetChat.peerId)
            val reachKind = container.transportEngine.peerReachability.value[targetChat.peerId]?.kind
            val formattedContent = if (!isTargetRoom && message.type == MessageType.POLL) {
                decodePoll(message.pollJson)?.let { poll ->
                    "📊 ${poll.question}\n" + poll.options.joinToString("\n") { "• ${it.text} (${it.votes})" }
                } ?: message.content
            } else message.content
            val initialStatus = when {
                isTargetSaved -> MessageStatus.READ
                message.filePath != null -> if (directFileReady) MessageStatus.SENDING else MessageStatus.FAILED
                isTargetRoom || reachKind == PeerLinkKind.DIRECT || reachKind == PeerLinkKind.RELAY -> MessageStatus.SENT
                else -> MessageStatus.SENDING
            }
            val forwarded = message.copy(
                id = newId, chatId = targetChat.peerId, senderId = "me", senderName = settings.displayName,
                type = if (!isTargetRoom && message.type == MessageType.POLL) MessageType.TEXT else message.type,
                content = formattedContent, forwardedFromName = fromLabel,
                replyToMessageId = null, replyToSenderName = null, replyToSnippet = null,
                reactionsCsv = "", myReaction = null, isPinned = false, isEdited = false,
                status = initialStatus, timestamp = now
            )
            container.chatRepository.saveMessage(forwarded, incrementUnread = false)
            if (!isTargetSaved) {
                if (forwarded.filePath != null) {
                    if (directFileReady) {
                        container.transportEngine.sendFileToActivePeer(
                            message = forwarded,
                            targetRoomChatId = if (isTargetRoom) targetChat.peerId else "",
                            targetDirectPeerId = if (isTargetRoom) "" else targetChat.peerId
                        )
                    } else {
                        feedbackMessage.value = "ارسال فایل و رسانه نیاز به اتصال مستقیم دارد؛ پیام‌های متنی در شبکه مش به‌صورت خودکار صف می‌شوند."
                    }
                } else if (isTargetRoom) {
                    container.transportEngine.sendRoomMessagePacket(
                        P2pPacket.GroupMessage(
                            chatId = targetChat.peerId, messageId = newId, senderId = container.transportEngine.localDeviceId,
                            senderName = settings.displayName, typeName = forwarded.type.name, content = forwarded.content,
                            pollJson = forwarded.pollJson, forwardedFromName = fromLabel, timestamp = now
                        )
                    )
                } else {
                    val sentLive = container.transportEngine.sendDirectTextMessage(targetChat.peerId, forwarded, settings.displayName)
                    if (sentLive && initialStatus == MessageStatus.SENDING) {
                        container.chatRepository.updateMessageStatus(newId, MessageStatus.SENT)
                    }
                }
            }
        }
    }

    fun showFeedback(message: String) { feedbackMessage.value = message }
    fun clearFeedback() { feedbackMessage.value = null }

    fun sendMediaOrFile(uri: Uri, forcedType: MessageType? = null) = mediaCoordinator.sendMediaOrFile(uri, forcedType)
    fun loadInstalledApps(forceRefresh: Boolean = false) = mediaCoordinator.loadInstalledApps(forceRefresh)
    fun sendInstalledApp(app: InstalledAppItem) = mediaCoordinator.sendInstalledApp(app)
    fun sendCapturedPhoto(file: File) = mediaCoordinator.sendCapturedPhoto(file)
    fun sendCapturedVideo(file: File) = mediaCoordinator.sendCapturedVideo(file)
    fun getVideoThumbnail(videoPath: String): File? = container.chatRepository.getOrCreateVideoThumbnail(videoPath)
    fun startVoiceRecording(): Boolean = mediaCoordinator.startVoiceRecording()
    fun stopAndSendVoiceRecording(): Boolean = mediaCoordinator.stopAndSendVoiceRecording()
    fun cancelVoiceRecording() = mediaCoordinator.cancelVoiceRecording()
    fun toggleVoicePlayback(message: MessageEntity) { message.filePath?.let { container.voiceRecorderPlayer.togglePlayVoice(message.id, it) } }
    fun seekVoicePlayback(message: MessageEntity, fraction: Float) { message.filePath?.let { container.voiceRecorderPlayer.seekTo(message.id, it, fraction) } }
    fun cycleVoicePlaybackSpeed() = container.voiceRecorderPlayer.cyclePlaybackSpeed()
    fun openFileResult(message: MessageEntity, launchContext: Context? = null): FileOpenResult = mediaCoordinator.openFileResult(message, launchContext)
    fun openFile(message: MessageEntity): Boolean = openFileResult(message) is FileOpenResult.Opened
    fun approveAndDownloadFile(message: MessageEntity) = mediaCoordinator.approveAndDownloadFile(message)
    fun declinePendingFile(message: MessageEntity) = mediaCoordinator.declinePendingFile(message)
    fun installGamePackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) = mediaCoordinator.installGamePackageFromMessage(message, onResult)
    fun installBotPackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) = mediaCoordinator.installBotPackageFromMessage(message, onResult)
    fun shareFile(message: MessageEntity) { message.filePath?.let { container.chatRepository.shareFileWithSystem(it, message.mimeType) } }
    fun createCameraTempFile(extension: String = "jpg"): File = mediaCoordinator.createCameraTempFile(extension)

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
            if (chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                val isRoom = uiState.value.isGroupOrChannel
                if (prevMy == emoji) {
                    container.transportEngine.sendMeshChatMutation(chatId, isRoom, P2pPacket.ReactionUpdate(message.id, emoji, added = false))
                } else {
                    if (prevMy != null) container.transportEngine.sendMeshChatMutation(chatId, isRoom, P2pPacket.ReactionUpdate(message.id, prevMy, added = false))
                    container.transportEngine.sendMeshChatMutation(chatId, isRoom, P2pPacket.ReactionUpdate(message.id, emoji, added = true))
                }
            }
        }
    }

    fun togglePin(message: MessageEntity) {
        viewModelScope.launch {
            val willPin = !message.isPinned
            container.chatRepository.togglePinMessage(chatId, message)
            if (chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                container.transportEngine.sendMeshChatMutation(chatId, uiState.value.isGroupOrChannel, P2pPacket.PinMessage(message.id, willPin))
            }
        }
    }

    fun deleteMessage(message: MessageEntity) {
        viewModelScope.launch {
            container.chatRepository.deleteMessage(message.id)
            if (chatId != PeykDatabase.SAVED_MESSAGES_ID) {
                container.transportEngine.sendMeshChatMutation(chatId, uiState.value.isGroupOrChannel, P2pPacket.DeleteMessage(message.id))
            }
        }
    }

    fun setReplyingTo(message: MessageEntity?) { editingMessage.value = null; replyingTo.value = message }
    fun setEditingMessage(message: MessageEntity?) { replyingTo.value = null; editingMessage.value = message }
    fun toggleSearch(active: Boolean) { isSearchActive.value = active; if (!active) searchQuery.value = "" }
    fun onSearchQueryChange(query: String) { searchQuery.value = query }
    fun clearHistory() { viewModelScope.launch { container.chatRepository.clearChatHistory(chatId) } }

    fun openInviteLink(rawLink: String, senderPeerId: String?, onOpenRoom: (String) -> Unit) {
        val resolvedHintPeer = senderPeerId?.takeIf {
            it.isNotBlank() && it != "me" && !it.startsWith("grp_") && !it.startsWith("ch_") && it != PeykDatabase.SAVED_MESSAGES_ID
        } ?: chatId.takeIf { !uiState.value.isGroupOrChannel && !uiState.value.isSavedMessages }
        viewModelScope.launch {
            when (val result = container.transportEngine.requestJoinRoomByInviteLink(rawLink, resolvedHintPeer)) {
                is P2pTransportEngine.InviteLinkJoinResult.OpenedRoom -> onOpenRoom(result.chatId)
                is P2pTransportEngine.InviteLinkJoinResult.SyncRequested ->
                    feedbackMessage.value = "درخواست عضویت ارسال شد؛ به محض همگام‌سازی، گروه یا کانال باز می‌شود."
                is P2pTransportEngine.InviteLinkJoinResult.QueuedOffline ->
                    feedbackMessage.value = "برای ورود به این گروه یا کانال باید به فرستنده متصل شوید. درخواست عضویت ذخیره شد و پس از اتصال ارسال می‌شود."
            }
        }
    }

    fun toggleVisualStyle(current: ChatVisualStyle) {
        val next = if (current == ChatVisualStyle.TELEGRAM) ChatVisualStyle.WHATSAPP else ChatVisualStyle.TELEGRAM
        viewModelScope.launch { container.prefsRepository.setVisualStyle(next) }
    }

    fun initiateCall(isVideo: Boolean): String {
        val existing = container.callSessionManager.activeCall.value
        if (existing != null && existing.stage != CallStage.ENDED && existing.peerId == chatId) return existing.callId
        val callId = UUID.randomUUID().toString()
        viewModelScope.launch {
            val settings = container.prefsRepository.settingsFlow.first()
            if (canSendDirectSocket()) {
                container.transportEngine.sendPacketToPeer(chatId, P2pPacket.CallInvite(callId, settings.displayName, isVideo))
            }
        }
        return callId
    }

    private fun canSendOverSocket(): Boolean = canSendDirectSocket() || uiState.value.isMeshRelayOnline

    private fun canSendDirectSocket(): Boolean {
        if (chatId == PeykDatabase.SAVED_MESSAGES_ID) return false
        return if (uiState.value.isGroupOrChannel) container.transportEngine.connection.value.isSocketConnected
        else container.transportEngine.isPeerDirectlyConnected(chatId)
    }

    private fun snippetFor(msg: MessageEntity): String = when (msg.type) {
        MessageType.TEXT -> msg.content.take(70)
        MessageType.IMAGE -> "📷 تصویر"
        MessageType.VIDEO -> "🎥 ویدیو"
        MessageType.VOICE -> "🎤 پیام صوتی"
        MessageType.FILE -> "📎 ${msg.fileName ?: "فایل"}"
        MessageType.POLL -> "📊 ${msg.content.take(50)}"
        MessageType.CALL_EVENT -> msg.content
        MessageType.PLUGIN_CARD -> "🧩 ${msg.content.ifBlank { "کارت افزونه" }.take(50)}"
    }

    override fun onCleared() {
        super.onCleared()
        slowModeJob?.cancel()
        if (container.transportEngine.activeOpenChatId == chatId) container.transportEngine.activeOpenChatId = null
        container.voiceRecorderPlayer.stopPlayback()
        container.voiceRecorderPlayer.cancelRecording()
    }

    class Factory(private val chatId: String, private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ChatViewModel(chatId, container) as T
    }
}
