package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bots.BotPermission
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.PeerChatEntity
import com.example.p2p.P2pPacket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CreateRoomViewModel(
    private val isChannel: Boolean,
    private val container: AppContainer
) : ViewModel() {

    private val _directPeers = MutableStateFlow<List<PeerChatEntity>>(emptyList())
    val directPeers: StateFlow<List<PeerChatEntity>> = _directPeers.asStateFlow()

    init {
        viewModelScope.launch {
            _directPeers.value = container.chatRepository.getDirectPeers()
        }
    }

    fun createRoom(
        title: String,
        description: String,
        isPublic: Boolean,
        signMessages: Boolean,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        avatarUri: Uri?,
        selectedPeers: List<PeerChatEntity>,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val settings = container.prefsRepository.settingsFlow.first()
            val chatType = if (isChannel) ChatType.CHANNEL else ChatType.GROUP
            val created = container.chatRepository.createGroupOrChannel(
                chatType = chatType,
                title = title,
                description = description,
                isPublic = isPublic,
                signMessages = signMessages,
                slowModeSec = slowModeSec,
                onlyAdminsCanPost = onlyAdminsCanPost,
                ownerDisplayName = settings.displayName,
                ownerAvatarPath = settings.avatarPath,
                avatarUri = avatarUri,
                initialMembers = selectedPeers
            )
            val members = container.chatRepository.getMembers(created.peerId)
            container.transportEngine.broadcastRoomSync(created, members)
            onCreated(created.peerId)
        }
    }

    class Factory(
        private val isChannel: Boolean,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CreateRoomViewModel(isChannel, container) as T
    }
}

data class ChatInfoUiState(
    val chat: PeerChatEntity? = null,
    val members: List<GroupMemberEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val availableDirectPeers: List<PeerChatEntity> = emptyList(),
    val attachedBots: List<AttachedGroupBotUiItem> = emptyList(),
    val feedbackMessage: String? = null
)

class ChatInfoViewModel(
    private val chatId: String,
    private val container: AppContainer
) : ViewModel() {

    private val availablePeers = MutableStateFlow<List<PeerChatEntity>>(emptyList())
    private val feedbackMessage = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            availablePeers.value = container.chatRepository.getDirectPeers()
        }
    }

    private val attachedBotsFlow = combine(
        container.botPackageManager.observeGroupBots(chatId),
        container.botPackageManager.observeAllBots()
    ) { links, allBots ->
        val map = allBots.associateBy { it.botId }
        links.mapNotNull { link ->
            val bot = map[link.botId] ?: return@mapNotNull null
            AttachedGroupBotUiItem(
                link = link,
                bot = bot,
                requestedPermissions = container.botPackageManager.parseRequestedPermissions(bot),
                grantedPermissions = BotPermission.parseCsv(link.grantedPermissionsCsv),
                commands = container.botPackageManager.parseCommands(bot)
            )
        }
    }

    private val coreFlow = combine(
        container.chatRepository.observeChat(chatId),
        container.chatRepository.observeMembers(chatId),
        container.chatRepository.observeMessages(chatId),
        availablePeers
    ) { chat, members, messages, peers ->
        ChatInfoUiState(
            chat = chat,
            members = members,
            messages = messages,
            availableDirectPeers = peers
        )
    }

    val uiState: StateFlow<ChatInfoUiState> = combine(
        coreFlow,
        attachedBotsFlow,
        feedbackMessage
    ) { base, bots, feedback ->
        base.copy(
            attachedBots = bots,
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatInfoUiState()
    )

    fun showFeedback(message: String) {
        feedbackMessage.value = message
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    fun toggleMuted() {
        val current = uiState.value.chat ?: return
        viewModelScope.launch {
            container.chatRepository.setMuted(chatId, !current.isMuted)
        }
    }

    fun togglePinnedChat() {
        val current = uiState.value.chat ?: return
        viewModelScope.launch {
            container.chatRepository.setChatPinned(chatId, !current.isPinned)
        }
    }

    fun updateRoomSettings(
        title: String,
        description: String,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        signMessages: Boolean,
        isPublic: Boolean,
        newAvatarUri: Uri?
    ) {
        viewModelScope.launch {
            val updated = container.chatRepository.updateRoomSettings(
                chatId = chatId,
                title = title,
                description = description,
                slowModeSec = slowModeSec,
                onlyAdminsCanPost = onlyAdminsCanPost,
                signMessages = signMessages,
                isPublic = isPublic,
                newAvatarUri = newAvatarUri
            ) ?: return@launch
            val members = container.chatRepository.getMembers(chatId)
            container.transportEngine.broadcastRoomSync(updated, members)
        }
    }

    fun addMember(peer: PeerChatEntity) {
        viewModelScope.launch {
            val member = GroupMemberEntity(
                chatId = chatId,
                memberId = peer.peerId,
                displayName = peer.displayName,
                avatarPath = peer.avatarPath,
                role = MemberRole.MEMBER
            )
            container.chatRepository.addMemberToRoom(chatId, member)
            container.transportEngine.sendPacket(
                P2pPacket.GroupMemberAction(
                    chatId = chatId,
                    targetId = peer.peerId,
                    targetName = peer.displayName,
                    action = "ADD",
                    senderPeerId = container.transportEngine.localDeviceId
                )
            )
            val chat = container.chatRepository.getChat(chatId) ?: return@launch
            val members = container.chatRepository.getMembers(chatId)
            container.transportEngine.broadcastRoomSync(chat, members)
            if (chat.chatType == ChatType.GROUP) {
                container.botRuntimeEngine.onMemberEventAsync(chatId, peer.peerId, peer.displayName, joined = true)
            }
        }
    }

    fun toggleMemberAdmin(member: GroupMemberEntity) {
        val nextRole = if (member.role == MemberRole.ADMIN) MemberRole.MEMBER else MemberRole.ADMIN
        val action = if (nextRole == MemberRole.ADMIN) "ROLE_ADMIN" else "ROLE_MEMBER"
        viewModelScope.launch {
            container.chatRepository.updateMemberRole(chatId, member.memberId, nextRole)
            container.transportEngine.sendPacket(
                P2pPacket.GroupMemberAction(chatId, member.memberId, member.displayName, action)
            )
        }
    }

    fun toggleMemberMute(member: GroupMemberEntity) {
        val nextMuted = !member.isMuted
        val action = if (nextMuted) "MUTE" else "UNMUTE"
        viewModelScope.launch {
            container.chatRepository.setMemberMuted(chatId, member.memberId, nextMuted)
            container.transportEngine.sendPacket(
                P2pPacket.GroupMemberAction(chatId, member.memberId, member.displayName, action)
            )
        }
    }

    fun removeMember(member: GroupMemberEntity) {
        viewModelScope.launch {
            container.chatRepository.removeMemberFromRoom(chatId, member.memberId)
            container.transportEngine.sendPacket(
                P2pPacket.GroupMemberAction(chatId, member.memberId, member.displayName, "REMOVE")
            )
            container.botRuntimeEngine.onMemberEventAsync(chatId, member.memberId, member.displayName, joined = false)
        }
    }

    fun setGroupBotEnabled(botId: String, enabled: Boolean) {
        viewModelScope.launch {
            container.botPackageManager.setGroupBotEnabled(chatId, botId, enabled)
            feedbackMessage.value = if (enabled) "ربات در گروه فعال شد." else "ربات موقتاً متوقف شد."
        }
    }

    fun updateGroupBotPermissions(botId: String, grantedPermissions: Set<BotPermission>) {
        viewModelScope.launch {
            container.botPackageManager.updateGroupBotPermissions(chatId, botId, grantedPermissions)
            feedbackMessage.value = "دسترسی‌های ربات به‌روزرسانی شد."
        }
    }

    fun clearGroupBotStorage(botId: String) {
        viewModelScope.launch {
            container.botPackageManager.clearGroupBotStorage(chatId, botId)
            feedbackMessage.value = "حافظه ربات در این گروه پاک شد."
        }
    }

    fun removeGroupBot(botId: String) {
        viewModelScope.launch {
            container.botRuntimeEngine.clearRateLimitState(chatId = chatId, botId = botId)
            container.botPackageManager.removeBotFromGroup(chatId, botId)
            feedbackMessage.value = "ربات از گروه حذف شد."
        }
    }

    fun installBotPackageFromMessage(message: MessageEntity, onResult: (Result<String>) -> Unit) {
        val path = message.filePath
        if (path.isNullOrBlank()) {
            onResult(Result.failure(IllegalArgumentException("فایل بسته ربات پیدا نشد")))
            return
        }
        viewModelScope.launch {
            val res = container.botPackageManager.installFromArchiveFile(java.io.File(path))
            onResult(res.map { it.name })
        }
    }

    fun syncRoomToConnectedPeers() {
        viewModelScope.launch {
            val chat = container.chatRepository.getChat(chatId) ?: return@launch
            val members = container.chatRepository.getMembers(chatId)
            container.transportEngine.broadcastRoomSync(chat, members)
        }
    }

    fun leaveOrDeleteRoom(onDone: () -> Unit) {
        viewModelScope.launch {
            val myId = container.transportEngine.localDeviceId
            val displayName = container.prefsRepository.settingsFlow.first().displayName
            container.transportEngine.sendPacket(
                P2pPacket.GroupMemberAction(
                    chatId = chatId,
                    targetId = myId,
                    targetName = displayName,
                    action = "LEAVE",
                    senderPeerId = myId
                )
            )
            container.chatRepository.deleteRoom(chatId, markDismissed = true)
            onDone()
        }
    }

    fun openFileResult(
        message: MessageEntity,
        launchContext: android.content.Context? = null
    ): com.example.media.FileOpenResult {
        val path = message.filePath ?: return com.example.media.FileOpenResult.FileMissingOrInvalid
        return if (launchContext != null) {
            container.chatRepository.openFileWithResult(path, message.mimeType, message.fileName, launchContext)
        } else {
            container.chatRepository.openFileWithResult(path, message.mimeType, message.fileName)
        }
    }

    fun shareFile(message: MessageEntity): Boolean {
        val path = message.filePath ?: return false
        return container.chatRepository.shareFileWithSystem(path, message.mimeType)
    }

    fun openFile(message: MessageEntity): Boolean {
        val result = openFileResult(message)
        if (result !is com.example.media.FileOpenResult.Opened) {
            feedbackMessage.value = when (result) {
                com.example.media.FileOpenResult.NeedsInstallPermission ->
                    "برای نصب برنامه، مجوز «نصب برنامه‌های ناشناس» را برای پیک فعال کنید"
                com.example.media.FileOpenResult.CorruptOrUnreadableApk ->
                    "فایل APK ناقص یا آسیب‌دیده است؛ لطفاً دوباره دریافت کنید"
                com.example.media.FileOpenResult.FileMissingOrInvalid ->
                    "فایل در حافظه برنامه پیدا نشد"
                is com.example.media.FileOpenResult.InstallerUnavailable -> if (result.isApk) {
                    "نصب‌کننده برنامه روی گوشی یافت نشد یا محدود شده است؛ می‌توانید فایل را اشتراک‌گذاری کنید"
                } else {
                    "برنامه‌ای برای باز کردن این فرمت روی گوشی یافت نشد"
                }
                com.example.media.FileOpenResult.Opened -> null
            }
        }
        return result is com.example.media.FileOpenResult.Opened
    }

    class Factory(
        private val chatId: String,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ChatInfoViewModel(chatId, container) as T
    }
}
