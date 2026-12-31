package com.example.ui.viewmodel

import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.media.InstalledAppItem
import com.example.media.VoicePlaybackState
import com.example.media.VoiceRecorderState
import com.example.p2p.ActivePeerConnection
import com.example.p2p.mesh.PeerLinkKind
import com.example.p2p.mesh.PeerReachability

data class BotCommandSuggestion(
    val botId: String,
    val botName: String,
    val command: String,
    val description: String
)

data class ChatUiState(
    val chat: PeerChatEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val members: List<GroupMemberEntity> = emptyList(),
    val allChats: List<PeerChatEntity> = emptyList(),
    val pinnedMessage: MessageEntity? = null,
    val connection: ActivePeerConnection = ActivePeerConnection(),
    val reachability: PeerReachability? = null,
    val fileProgress: Map<String, Float> = emptyMap(),
    val voiceRecorderState: VoiceRecorderState = VoiceRecorderState(),
    val voicePlaybackState: VoicePlaybackState = VoicePlaybackState(),
    val replyingTo: MessageEntity? = null,
    val editingMessage: MessageEntity? = null,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val isSilentMode: Boolean = false,
    val slowModeRemainingSec: Int = 0,
    val feedbackMessage: String? = null,
    val installedApps: List<InstalledAppItem> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val activeBotCommands: List<BotCommandSuggestion> = emptyList()
) {
    val isSavedMessages: Boolean
        get() = chat?.peerId == PeykDatabase.SAVED_MESSAGES_ID

    val isGroupOrChannel: Boolean
        get() = chat?.chatType == ChatType.GROUP || chat?.chatType == ChatType.CHANNEL

    val isChannel: Boolean
        get() = chat?.chatType == ChatType.CHANNEL

    val isGroup: Boolean
        get() = chat?.chatType == ChatType.GROUP

    val isDirectOnline: Boolean
        get() = !isSavedMessages && !isGroupOrChannel && (
            reachability?.kind == PeerLinkKind.DIRECT ||
                (connection.isSocketConnected && connection.peerId == chat?.peerId)
            )

    val isMeshRelayOnline: Boolean
        get() = !isSavedMessages && !isGroupOrChannel && !isDirectOnline &&
            reachability?.kind == PeerLinkKind.RELAY

    val isPeerOnline: Boolean
        get() = if (isGroupOrChannel) {
            connection.isSocketConnected
        } else {
            isDirectOnline || isMeshRelayOnline
        }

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
