package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.local.CallLogDao
import com.example.data.local.CallLogEntity
import com.example.data.local.ChatDao
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberDao
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.local.PollData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs

class ChatRepository(
    private val context: Context,
    private val chatDao: ChatDao,
    private val groupMemberDao: GroupMemberDao,
    private val messageDao: MessageDao,
    private val callLogDao: CallLogDao
) {
    private val pollJsonCodec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val allChats: Flow<List<PeerChatEntity>> = chatDao.observeAllChats()
    val allCallLogs: Flow<List<CallLogEntity>> = callLogDao.observeAllCallLogs()

    fun observeChat(chatId: String): Flow<PeerChatEntity?> = chatDao.observeChat(chatId)
    fun observeMessages(chatId: String): Flow<List<MessageEntity>> = messageDao.observeMessages(chatId)
    fun observePinnedMessage(chatId: String): Flow<MessageEntity?> = messageDao.observePinnedMessage(chatId)
    fun observeMembers(chatId: String): Flow<List<GroupMemberEntity>> = groupMemberDao.observeMembers(chatId)

    suspend fun getDirectPeers(): List<PeerChatEntity> = chatDao.getDirectPeers()
    suspend fun getRooms(): List<PeerChatEntity> = chatDao.getRooms()
    suspend fun getChat(chatId: String): PeerChatEntity? = chatDao.getChat(chatId)
    suspend fun getMembers(chatId: String): List<GroupMemberEntity> = groupMemberDao.getMembers(chatId)
    suspend fun getMessageChatId(messageId: String): String? = messageDao.getMessageById(messageId)?.chatId

    private val viewedChannelPrefs by lazy {
        context.getSharedPreferences("peyk_viewed_channel_msgs", Context.MODE_PRIVATE)
    }

    suspend fun markChannelMessageViewedIfNeeded(messageId: String): Boolean {
        val seen = viewedChannelPrefs.getBoolean(messageId, false)
        if (seen) return false
        viewedChannelPrefs.edit().putBoolean(messageId, true).apply()
        messageDao.incrementViewCount(messageId)
        return true
    }

    suspend fun canRemoteSenderPostInRoom(chatId: String, senderPeerId: String): Boolean {
        val chat = chatDao.getChat(chatId) ?: return true
        val member = groupMemberDao.getMember(chatId, senderPeerId)
        if (member?.isMuted == true) return false
        val isAdminOrOwner = chat.ownerId == senderPeerId ||
            member?.role == MemberRole.OWNER ||
            member?.role == MemberRole.ADMIN
        return when (chat.chatType) {
            ChatType.CHANNEL -> isAdminOrOwner
            ChatType.GROUP -> if (chat.onlyAdminsCanPost) isAdminOrOwner else true
            else -> true
        }
    }

    suspend fun isRemoteMemberAdminOrOwner(chatId: String, senderPeerId: String): Boolean {
        val chat = chatDao.getChat(chatId) ?: return false
        if (chat.ownerId == senderPeerId) return true
        val member = groupMemberDao.getMember(chatId, senderPeerId) ?: return false
        return member.role == MemberRole.OWNER || member.role == MemberRole.ADMIN
    }

    suspend fun canLocalUserPostInChat(chatId: String): Boolean {
        val chat = chatDao.getChat(chatId) ?: return true
        val meMember = groupMemberDao.getMember(chatId, "me")
        if (meMember?.isMuted == true) return false
        val isAdminOrOwner = chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN
        return when (chat.chatType) {
            ChatType.CHANNEL -> isAdminOrOwner
            ChatType.GROUP -> if (chat.onlyAdminsCanPost) isAdminOrOwner else true
            else -> true
        }
    }

    suspend fun ensureSavedMessagesExists() {
        val existing = chatDao.getChat(PeykDatabase.SAVED_MESSAGES_ID)
        if (existing == null) {
            val now = System.currentTimeMillis()
            chatDao.upsertChat(
                PeerChatEntity(
                    peerId = PeykDatabase.SAVED_MESSAGES_ID,
                    displayName = "پیام‌های ذخیره شده",
                    deviceAddress = "local",
                    chatType = ChatType.SAVED_MESSAGES,
                    lastMessagePreview = "یادداشت‌ها، فایل‌ها و تست ابزارهای چت",
                    lastMessageTimestamp = now,
                    lastMessageStatus = MessageStatus.READ,
                    lastMessageIsOutgoing = true,
                    unreadCount = 0,
                    isPinned = true,
                    avatarColorIndex = 3
                )
            )
            messageDao.insertMessage(
                MessageEntity(
                    id = UUID.randomUUID().toString(),
                    chatId = PeykDatabase.SAVED_MESSAGES_ID,
                    senderId = "me",
                    senderName = "من",
                    type = MessageType.TEXT,
                    content = "به پیام‌رسان آفلاین پیک خوش آمدید! علاوه بر گفتگوی دو نفره با Wi-Fi Direct، می‌توانید از منو یا دکمه + گروه و کانال تلگرامی بسازید و عکس، ویدیو، فایل ZIP/APK، نظرسنجی و پیام صوتی ارسال کنید.",
                    status = MessageStatus.READ,
                    isPinned = true,
                    timestamp = now
                )
            )
        }
    }

    suspend fun createGroupOrChannel(
        chatType: ChatType,
        title: String,
        description: String,
        isPublic: Boolean,
        signMessages: Boolean,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        ownerDisplayName: String,
        ownerAvatarPath: String?,
        avatarUri: Uri?,
        initialMembers: List<PeerChatEntity>
    ): PeerChatEntity {
        val chatId = "${if (chatType == ChatType.CHANNEL) "ch" else "grp"}_${UUID.randomUUID().toString().take(10)}"
        val avatarPath = avatarUri?.let { saveRoomAvatarFromUri(chatId, it) }
        val slug = title.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { chatId }
        val inviteLink = "peyk.offline/$slug"
        val now = System.currentTimeMillis()
        val totalMembers = 1 + initialMembers.size

        val chat = PeerChatEntity(
            peerId = chatId,
            displayName = title.trim(),
            deviceAddress = "p2p_room",
            avatarPath = avatarPath,
            chatType = chatType,
            description = description.trim(),
            inviteLink = inviteLink,
            ownerId = "me",
            isPublic = isPublic,
            memberCount = totalMembers,
            slowModeSec = if (chatType == ChatType.GROUP) slowModeSec else 0,
            onlyAdminsCanPost = if (chatType == ChatType.CHANNEL) true else onlyAdminsCanPost,
            signMessages = signMessages,
            myRole = MemberRole.OWNER,
            lastMessagePreview = if (chatType == ChatType.CHANNEL) "کانال ایجاد شد" else "گروه ایجاد شد",
            lastMessageTimestamp = now,
            lastMessageStatus = MessageStatus.READ,
            lastMessageIsOutgoing = true,
            avatarColorIndex = abs(chatId.hashCode()) % 7
        )
        chatDao.upsertChat(chat)

        val members = buildList {
            add(
                GroupMemberEntity(
                    chatId = chatId,
                    memberId = "me",
                    displayName = ownerDisplayName,
                    avatarPath = ownerAvatarPath,
                    role = MemberRole.OWNER,
                    joinedAt = now
                )
            )
            initialMembers.forEach { peer ->
                add(
                    GroupMemberEntity(
                        chatId = chatId,
                        memberId = peer.peerId,
                        displayName = peer.displayName,
                        avatarPath = peer.avatarPath,
                        role = MemberRole.MEMBER,
                        joinedAt = now
                    )
                )
            }
        }
        groupMemberDao.upsertMembers(members)

        val systemMsg = MessageEntity(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            senderId = "me",
            senderName = ownerDisplayName,
            type = MessageType.CALL_EVENT,
            content = if (chatType == ChatType.CHANNEL) {
                "📢 کانال «${chat.displayName}» ایجاد شد"
            } else {
                "👥 گروه «${chat.displayName}» با $totalMembers عضو ساخته شد"
            },
            status = MessageStatus.READ,
            timestamp = now
        )
        messageDao.insertMessage(systemMsg)
        return chat
    }

    suspend fun upsertRemoteGroupOrChannel(
        chatId: String,
        chatType: ChatType,
        title: String,
        description: String,
        inviteLink: String,
        ownerId: String,
        isPublic: Boolean,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        signMessages: Boolean,
        myRole: MemberRole,
        avatarBase64: String?,
        members: List<GroupMemberEntity>
    ): PeerChatEntity {
        val savedAvatar = savePeerAvatarFromBase64(chatId, avatarBase64)
        val existing = chatDao.getChat(chatId)
        val now = System.currentTimeMillis()
        val entity = (existing ?: PeerChatEntity(
            peerId = chatId,
            displayName = title,
            chatType = chatType,
            avatarColorIndex = abs(chatId.hashCode()) % 7,
            lastMessagePreview = if (chatType == ChatType.CHANNEL) "کانال همگام‌سازی شد" else "به گروه اضافه شدید",
            lastMessageTimestamp = now
        )).copy(
            displayName = title,
            description = description,
            inviteLink = inviteLink,
            ownerId = ownerId,
            isPublic = isPublic,
            memberCount = members.size.coerceAtLeast(1),
            slowModeSec = slowModeSec,
            onlyAdminsCanPost = onlyAdminsCanPost,
            signMessages = signMessages,
            myRole = myRole,
            avatarPath = savedAvatar ?: existing?.avatarPath
        )
        chatDao.upsertChat(entity)
        if (members.isNotEmpty()) {
            groupMemberDao.clearMembers(chatId)
            groupMemberDao.upsertMembers(members)
        }
        return entity
    }

    suspend fun updateRoomSettings(
        chatId: String,
        title: String,
        description: String,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        signMessages: Boolean,
        isPublic: Boolean,
        newAvatarUri: Uri? = null
    ): PeerChatEntity? {
        val existing = chatDao.getChat(chatId) ?: return null
        val newAvatarPath = newAvatarUri?.let { saveRoomAvatarFromUri(chatId, it) } ?: existing.avatarPath
        val updated = existing.copy(
            displayName = title.trim().ifBlank { existing.displayName },
            description = description.trim(),
            slowModeSec = slowModeSec,
            onlyAdminsCanPost = onlyAdminsCanPost,
            signMessages = signMessages,
            isPublic = isPublic,
            avatarPath = newAvatarPath
        )
        chatDao.upsertChat(updated)
        return updated
    }

    suspend fun addMemberToRoom(chatId: String, member: GroupMemberEntity) {
        groupMemberDao.upsertMember(member)
        syncMemberCount(chatId)
    }

    suspend fun updateMemberRole(chatId: String, memberId: String, role: MemberRole) {
        groupMemberDao.updateMemberRole(chatId, memberId, role)
        if (memberId == "me") {
            chatDao.getChat(chatId)?.let { chatDao.upsertChat(it.copy(myRole = role)) }
        }
    }

    suspend fun setMemberMuted(chatId: String, memberId: String, muted: Boolean) {
        groupMemberDao.setMemberMuted(chatId, memberId, muted)
    }

    suspend fun removeMemberFromRoom(chatId: String, memberId: String) {
        groupMemberDao.removeMember(chatId, memberId)
        syncMemberCount(chatId)
    }

    private suspend fun syncMemberCount(chatId: String) {
        val count = groupMemberDao.getMembers(chatId).size.coerceAtLeast(1)
        chatDao.getChat(chatId)?.let {
            chatDao.upsertChat(it.copy(memberCount = count))
        }
    }

    suspend fun deleteRoom(chatId: String) {
        groupMemberDao.clearMembers(chatId)
        messageDao.clearChatMessages(chatId)
        chatDao.deleteChat(chatId)
    }

    suspend fun setChatPinned(chatId: String, pinned: Boolean) {
        chatDao.setPinnedChat(chatId, pinned)
    }

    suspend fun saveRoomAvatarFromUri(chatId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = decodeSampledBitmapFromUri(context, uri, 512) ?: return@runCatching null
            val maxDim = 512
            val scale = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height, 1f)
            val scaled = Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled != raw) raw.recycle()
            val outFile = File(getMediaDir(), "room_avatar_${chatId}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            scaled.recycle()
            outFile.absolutePath
        }.getOrNull()
    }

    suspend fun ensurePeerChat(
        peerId: String,
        displayName: String,
        deviceAddress: String = peerId,
        avatarBase64: String? = null
    ): PeerChatEntity {
        val savedAvatarPath = savePeerAvatarFromBase64(peerId, avatarBase64)
        val existing = chatDao.getChat(peerId)
        if (existing != null) {
            val updated = existing.copy(
                displayName = displayName.ifBlank { existing.displayName },
                deviceAddress = deviceAddress.ifBlank { existing.deviceAddress },
                avatarPath = savedAvatarPath ?: existing.avatarPath,
                lastSeenTimestamp = System.currentTimeMillis()
            )
            chatDao.upsertChat(updated)
            return updated
        }
        val created = PeerChatEntity(
            peerId = peerId,
            displayName = displayName.ifBlank { "دستگاه وای‌فای دایرکت" },
            deviceAddress = deviceAddress,
            avatarPath = savedAvatarPath,
            chatType = ChatType.DIRECT,
            lastMessagePreview = "متصل شده از طریق Wi-Fi Direct",
            lastMessageTimestamp = System.currentTimeMillis(),
            lastMessageIsOutgoing = false,
            unreadCount = 0,
            avatarColorIndex = abs(peerId.hashCode()) % 7
        )
        chatDao.upsertChat(created)
        return created
    }

    private suspend fun savePeerAvatarFromBase64(peerId: String, avatarBase64: String?): String? =
        withContext(Dispatchers.IO) {
            if (avatarBase64.isNullOrBlank()) return@withContext null
            runCatching {
                val bytes = Base64.decode(avatarBase64, Base64.DEFAULT)
                if (bytes.isEmpty() || bytes.size > 512 * 1024) return@runCatching null
                val mediaDir = getMediaDir()
                val safePeer = peerId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "peer" }
                mediaDir.listFiles()?.filter { it.name.startsWith("peer_avatar_${safePeer}") }?.forEach { it.delete() }
                val outFile = File(mediaDir, "peer_avatar_${safePeer}_${System.currentTimeMillis()}.jpg")
                if (!outFile.canonicalPath.startsWith(mediaDir.canonicalPath + File.separator)) return@runCatching null
                FileOutputStream(outFile).use { it.write(bytes) }
                outFile.absolutePath
            }.getOrNull()
        }

    fun encodeAvatarThumbnailBase64(avatarPath: String?): String? {
        if (avatarPath.isNullOrBlank()) return null
        val file = File(avatarPath)
        if (!file.exists()) return null
        return runCatching {
            val raw = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, 160, 160, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
            if (scaled != raw) raw.recycle()
            scaled.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    suspend fun saveMessage(message: MessageEntity, incrementUnread: Boolean = false) {
        messageDao.insertMessage(message)
        val preview = when (message.type) {
            MessageType.TEXT -> message.content
            MessageType.IMAGE -> "📷 تصویر" + if (message.content.isNotBlank()) " • ${message.content}" else ""
            MessageType.VIDEO -> "🎥 ویدیو" + if (message.durationSec > 0) " (${formatDuration(message.durationSec)})" else ""
            MessageType.VOICE -> "🎤 پیام صوتی (${formatDuration(message.durationSec)})"
            MessageType.FILE -> "📎 ${message.fileName ?: "فایل"}"
            MessageType.POLL -> "📊 نظرسنجی: ${decodePoll(message.pollJson)?.question ?: ""}"
            MessageType.CALL_EVENT -> message.content
        }
        val existing = chatDao.getChat(message.chatId)
        val newUnread = if (incrementUnread) (existing?.unreadCount ?: 0) + 1 else (existing?.unreadCount ?: 0)
        val updatedChat = (existing ?: PeerChatEntity(
            peerId = message.chatId,
            displayName = message.senderName,
            avatarColorIndex = abs(message.chatId.hashCode()) % 7
        )).copy(
            lastMessagePreview = preview,
            lastMessageTimestamp = message.timestamp,
            lastMessageStatus = message.status,
            lastMessageIsOutgoing = message.senderId == "me",
            unreadCount = newUnread,
            lastSeenTimestamp = System.currentTimeMillis()
        )
        chatDao.upsertChat(updatedChat)
    }

    suspend fun votePoll(messageId: String, optionIndex: Int): PollData? {
        val msg = messageDao.getMessageById(messageId) ?: return null
        val poll = decodePoll(msg.pollJson) ?: return null
        if (optionIndex !in poll.options.indices) return null

        val currentSelected = poll.mySelectedIndices.toMutableList()
        val updatedOptions = poll.options.toMutableList()

        if (poll.allowMultiple) {
            if (currentSelected.contains(optionIndex)) {
                currentSelected.remove(optionIndex)
                updatedOptions[optionIndex] = updatedOptions[optionIndex].copy(
                    votes = (updatedOptions[optionIndex].votes - 1).coerceAtLeast(0)
                )
            } else {
                currentSelected.add(optionIndex)
                updatedOptions[optionIndex] = updatedOptions[optionIndex].copy(
                    votes = updatedOptions[optionIndex].votes + 1
                )
            }
        } else {
            if (currentSelected.contains(optionIndex)) {
                currentSelected.clear()
                updatedOptions[optionIndex] = updatedOptions[optionIndex].copy(
                    votes = (updatedOptions[optionIndex].votes - 1).coerceAtLeast(0)
                )
            } else {
                currentSelected.forEach { prevIdx ->
                    if (prevIdx in updatedOptions.indices) {
                        updatedOptions[prevIdx] = updatedOptions[prevIdx].copy(
                            votes = (updatedOptions[prevIdx].votes - 1).coerceAtLeast(0)
                        )
                    }
                }
                currentSelected.clear()
                currentSelected.add(optionIndex)
                updatedOptions[optionIndex] = updatedOptions[optionIndex].copy(
                    votes = updatedOptions[optionIndex].votes + 1
                )
            }
        }

        val updatedPoll = poll.copy(options = updatedOptions, mySelectedIndices = currentSelected)
        messageDao.updatePollJson(messageId, encodePoll(updatedPoll))
        return updatedPoll
    }

    suspend fun applyRemotePollVote(messageId: String, optionIndex: Int, delta: Int) {
        val msg = messageDao.getMessageById(messageId) ?: return
        val poll = decodePoll(msg.pollJson) ?: return
        if (optionIndex !in poll.options.indices) return
        val updatedOptions = poll.options.toMutableList()
        updatedOptions[optionIndex] = updatedOptions[optionIndex].copy(
            votes = (updatedOptions[optionIndex].votes + delta).coerceAtLeast(0)
        )
        messageDao.updatePollJson(messageId, encodePoll(poll.copy(options = updatedOptions)))
    }

    suspend fun incrementChannelView(messageId: String) {
        messageDao.incrementViewCount(messageId)
    }

    fun encodePoll(poll: PollData): String = pollJsonCodec.encodeToString(poll)
    fun decodePoll(raw: String?): PollData? =
        if (raw.isNullOrBlank()) null else runCatching { pollJsonCodec.decodeFromString<PollData>(raw) }.getOrNull()

    suspend fun updateMessageStatus(messageId: String, status: MessageStatus) {
        messageDao.updateStatus(messageId, status)
    }

    suspend fun markChatRead(chatId: String) {
        chatDao.clearUnread(chatId)
    }

    suspend fun markOutgoingMessagesRead(chatId: String) {
        messageDao.markOutgoingRead(chatId, MessageStatus.READ)
        val chat = chatDao.getChat(chatId)
        if (chat != null && chat.lastMessageIsOutgoing) {
            chatDao.upsertChat(chat.copy(lastMessageStatus = MessageStatus.READ))
        }
    }

    suspend fun editMessage(messageId: String, newContent: String) {
        messageDao.editMessage(messageId, newContent)
    }

    suspend fun deleteMessage(messageId: String) {
        messageDao.deleteMessage(messageId)
    }

    suspend fun clearChatHistory(chatId: String) {
        messageDao.clearChatMessages(chatId)
        val chat = chatDao.getChat(chatId)
        if (chat != null) {
            chatDao.upsertChat(chat.copy(lastMessagePreview = "تاریخچه چت پاک شد"))
        }
    }

    suspend fun togglePinMessage(chatId: String, message: MessageEntity) {
        setMessagePinned(chatId, message.id, !message.isPinned)
    }

    suspend fun setMessagePinned(chatId: String, messageId: String, pinned: Boolean) {
        messageDao.clearPinnedInChat(chatId)
        if (pinned) {
            messageDao.setPinned(messageId, true)
        }
    }

    suspend fun toggleReaction(messageId: String, emoji: String): Pair<String, String?>? {
        val msg = messageDao.getMessageById(messageId) ?: return null
        val counts = parseReactions(msg.reactionsCsv).toMutableMap()
        val prev = msg.myReaction
        val newMyReaction: String?
        if (prev == emoji) {
            val c = (counts[emoji] ?: 1) - 1
            if (c <= 0) counts.remove(emoji) else counts[emoji] = c
            newMyReaction = null
        } else {
            if (prev != null) {
                val oldC = (counts[prev] ?: 1) - 1
                if (oldC <= 0) counts.remove(prev) else counts[prev] = oldC
            }
            counts[emoji] = (counts[emoji] ?: 0) + 1
            newMyReaction = emoji
        }
        val csv = serializeReactions(counts)
        messageDao.updateReactions(messageId, csv, newMyReaction)
        return csv to newMyReaction
    }

    suspend fun applyRemoteReaction(messageId: String, emoji: String, add: Boolean) {
        val msg = messageDao.getMessageById(messageId) ?: return
        val counts = parseReactions(msg.reactionsCsv).toMutableMap()
        if (add) {
            counts[emoji] = (counts[emoji] ?: 0) + 1
        } else {
            val c = (counts[emoji] ?: 1) - 1
            if (c <= 0) counts.remove(emoji) else counts[emoji] = c
        }
        messageDao.updateReactions(messageId, serializeReactions(counts), msg.myReaction)
    }

    suspend fun insertCallLog(log: CallLogEntity) {
        callLogDao.insertCallLog(log)
    }

    suspend fun clearCallLogs() {
        callLogDao.clearAll()
    }

    suspend fun setMuted(chatId: String, muted: Boolean) {
        chatDao.setMuted(chatId, muted)
    }

    fun getMediaDir(): File {
        val dir = File(context.filesDir, "media")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getCameraCacheDir(): File {
        val dir = File(context.cacheDir, "camera")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun copyUriToMediaStorage(uri: Uri): CopiedFileInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "file_${System.currentTimeMillis()}"
            var size = 0L
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
            val rawMime = resolver.getType(uri)
            val extFromName = displayName.substringAfterLast('.', "").lowercase()
            val resolvedMime = resolveMimeType(extFromName, rawMime)

            val finalDisplayName = if (displayName.contains('.')) {
                displayName
            } else {
                val guessedExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)
                if (!guessedExt.isNullOrBlank()) "$displayName.$guessedExt" else displayName
            }

            val sanitized = finalDisplayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val safeName = "${System.currentTimeMillis()}_$sanitized"
            val outFile = File(getMediaDir(), safeName)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@runCatching null

            val durationSec = if (resolvedMime.startsWith("video/") || resolvedMime.startsWith("audio/")) {
                extractMediaDurationSec(outFile.absolutePath)
            } else {
                0
            }

            CopiedFileInfo(
                filePath = outFile.absolutePath,
                fileName = finalDisplayName,
                fileSizeBytes = if (size > 0) size else outFile.length(),
                mimeType = resolvedMime,
                durationSec = durationSec
            )
        }.getOrNull()
    }

    fun extractMediaDurationSec(filePath: String): Int {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(filePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            (ms / 1000L).toInt()
        }.getOrDefault(0).also {
            runCatching { retriever.release() }
        }
    }

    fun getOrCreateVideoThumbnail(videoPath: String): File? {
        val thumbFile = File(getMediaDir(), "thumb_${File(videoPath).name}.jpg")
        if (thumbFile.exists() && thumbFile.length() > 0L) return thumbFile
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(videoPath)
            val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return@runCatching null
            FileOutputStream(thumbFile).use { fos ->
                frame.compress(Bitmap.CompressFormat.JPEG, 75, fos)
            }
            frame.recycle()
            thumbFile
        }.getOrNull().also {
            runCatching { retriever.release() }
        }
    }

    fun openFileWithSystem(filePath: String, mimeType: String?): Boolean {
        val file = File(filePath)
        if (!file.exists()) return false
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val finalMime = resolveMimeType(ext, mimeType)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, finalMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "باز کردن فایل").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    fun shareFileWithSystem(filePath: String, mimeType: String?) {
        val file = File(filePath)
        if (!file.exists()) return
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val finalMime = resolveMimeType(ext, mimeType)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = finalMime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    companion object {
        fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
            val boundsOpts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, boundsOpts)
            } ?: return null
            var inSampleSize = 1
            while ((boundsOpts.outWidth / inSampleSize) > maxDim * 2 ||
                (boundsOpts.outHeight / inSampleSize) > maxDim * 2
            ) {
                inSampleSize *= 2
            }
            val decodeOpts = android.graphics.BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            return context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        }

        fun resolveMimeType(ext: String, providedMime: String?): String {
            if (!providedMime.isNullOrBlank() && providedMime != "application/octet-stream") {
                return providedMime
            }
            return when (ext.lowercase()) {
                "apk" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                "rar" -> "application/x-rar-compressed"
                "7z" -> "application/x-7z-compressed"
                "pdf" -> "application/pdf"
                "mp4" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "wav" -> "audio/wav"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "txt" -> "text/plain"
                com.example.games.GAME_PACKAGE_EXTENSION -> com.example.games.GAME_PACKAGE_MIME
                else -> runCatching {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
                }.getOrNull()
                    ?: providedMime
                    ?: "application/octet-stream"
            }
        }

        fun parseReactions(csv: String): Map<String, Int> {
            if (csv.isBlank()) return emptyMap()
            return csv.split(",").mapNotNull { part ->
                val idx = part.lastIndexOf(':')
                if (idx <= 0) null else part.substring(0, idx) to (part.substring(idx + 1).toIntOrNull() ?: 1)
            }.toMap()
        }

        fun serializeReactions(map: Map<String, Int>): String =
            map.entries.joinToString(",") { "${it.key}:${it.value}" }

        fun formatDuration(seconds: Int): String {
            val mins = seconds / 60
            val secs = seconds % 60
            return "%02d:%02d".format(mins, secs)
        }

        fun formatFileSize(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 -> "${bytes / 1024} KB"
                else -> String.format("%.1f MB", bytes / (1024f * 1024f))
            }
        }
    }
}

data class CopiedFileInfo(
    val filePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val durationSec: Int = 0
)
