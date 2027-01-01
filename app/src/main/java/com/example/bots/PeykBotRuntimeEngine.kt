package com.example.bots

import com.example.data.local.ChatType
import com.example.data.local.GroupBotDao
import com.example.data.local.InstalledBotEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.data.repository.ChatRepository
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates safe execution of group bots across local and host-authoritative P2P group events.
 */
class PeykBotRuntimeEngine(
    private val chatRepository: ChatRepository,
    private val packageManager: PeykBotPackageManager,
    private val groupBotDao: GroupBotDao,
    private val evaluator: BotJsEvaluator,
    private val transportEngineProvider: () -> P2pTransportEngine? = { null }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dispatchMutex = Mutex()
    private val actionTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()

    companion object {
        const val RATE_LIMIT_WINDOW_MS = 10_000L
        const val RATE_LIMIT_MAX_ACTIONS = 15
        private val VALID_COMMAND_NAME_REGEX = Regex("^[a-z0-9_]{1,24}$")
        private val FIRST_WHITESPACE_REGEX = Regex("\\s+")
    }

    fun onLocalMessageSentAsync(chatId: String, message: MessageEntity) {
        scope.launch { onMessageEvent(chatId, message, isRemoteEvent = false) }
    }

    fun onIncomingGroupMessageAsync(chatId: String, message: MessageEntity) {
        scope.launch { onMessageEvent(chatId, message, isRemoteEvent = true) }
    }

    fun onMemberEventAsync(
        chatId: String,
        targetMemberId: String,
        targetMemberName: String,
        joined: Boolean,
        isRemoteEvent: Boolean = false
    ) {
        scope.launch { onMemberEvent(chatId, targetMemberId, targetMemberName, joined, isRemoteEvent) }
    }

    fun onPollVoteAsync(
        chatId: String,
        messageId: String,
        voterId: String,
        voterName: String,
        optionIndex: Int,
        isRemoteEvent: Boolean = false
    ) {
        scope.launch { onPollVote(chatId, messageId, voterId, voterName, optionIndex, isRemoteEvent) }
    }

    suspend fun onMessageEvent(chatId: String, message: MessageEntity, isRemoteEvent: Boolean) {
        if (message.senderId.startsWith(BOT_SENDER_PREFIX)) return
        if (message.type != MessageType.TEXT) return
        val chat = chatRepository.getChat(chatId) ?: return
        if (chat.chatType != ChatType.GROUP) return
        if (isRemoteEvent && !isLocalHostOfRoom(chat)) return

        val trimmed = message.content.trim()
        val parsedCommand = if (trimmed.startsWith("/") && trimmed.length > 1) {
            val body = trimmed.substring(1)
            val wsMatch = FIRST_WHITESPACE_REGEX.find(body)
            val head = if (wsMatch != null) body.substring(0, wsMatch.range.first) else body
            val argsRaw = if (wsMatch != null) body.substring(wsMatch.range.last + 1).trim() else ""
            val name = head.substringBefore('@').lowercase()
            val targetBot = if (head.contains('@')) head.substringAfter('@').trim().lowercase() else null
            if (VALID_COMMAND_NAME_REGEX.matches(name)) {
                Triple(name, targetBot, argsRaw)
            } else null
        } else null
        val isCommand = parsedCommand != null
        val eventType = if (isCommand) "COMMAND" else "MESSAGE"
        val commandName = parsedCommand?.first.orEmpty()
        val targetBotToken = parsedCommand?.second?.takeIf { it.isNotBlank() }
        val argsText = parsedCommand?.third.orEmpty()
        val args = if (argsText.isNotBlank()) argsText.split(FIRST_WHITESPACE_REGEX) else emptyList()

        val senderIsAdmin = if (message.senderId == "me") {
            chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN
        } else {
            chatRepository.isRemoteMemberAdminOrOwner(chatId, message.senderId)
        }

        dispatchToGroupBots(chat, eventType) { bot, perms ->
            val triggers = packageManager.parseTriggers(bot)
            val shouldRun = if (isCommand) {
                if (targetBotToken != null && !bot.botId.equals(targetBotToken, ignoreCase = true)) {
                    false
                } else {
                    triggers.onCommand
                }
            } else {
                triggers.onMessage
            }
            if (!shouldRun) return@dispatchToGroupBots null

            JSONObject().apply {
                put("type", eventType)
                put("chatId", chat.peerId)
                put("chatTitle", chat.displayName)
                put("memberCount", chat.memberCount)
                put("timestamp", message.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis())
                put("botId", bot.botId)
                put("botName", bot.name)
                put("senderId", message.senderId)
                put("senderName", message.senderName)
                put("senderIsAdmin", senderIsAdmin)
                put("messageId", message.id)
                put("text", trimmed)
                put("command", commandName)
                put("argsText", argsText)
                put("args", JSONArray(args))
                if (perms.contains(BotPermission.READ_MEMBERS)) {
                    put("members", buildMembersJson(chat.peerId))
                }
            }.toString()
        }
    }

    suspend fun onMemberEvent(
        chatId: String,
        targetMemberId: String,
        targetMemberName: String,
        joined: Boolean,
        isRemoteEvent: Boolean = false
    ) {
        if (targetMemberId.startsWith(BOT_SENDER_PREFIX)) return
        val chat = chatRepository.getChat(chatId) ?: return
        if (chat.chatType != ChatType.GROUP) return
        if (isRemoteEvent && !isLocalHostOfRoom(chat)) return
        val eventType = if (joined) "MEMBER_JOIN" else "MEMBER_LEAVE"

        dispatchToGroupBots(chat, eventType) { bot, perms ->
            val triggers = packageManager.parseTriggers(bot)
            val shouldRun = if (joined) triggers.onMemberJoin else triggers.onMemberLeave
            if (!shouldRun) return@dispatchToGroupBots null

            JSONObject().apply {
                put("type", eventType)
                put("chatId", chat.peerId)
                put("chatTitle", chat.displayName)
                put("memberCount", chat.memberCount)
                put("timestamp", System.currentTimeMillis())
                put("botId", bot.botId)
                put("botName", bot.name)
                put("senderId", targetMemberId)
                put("senderName", targetMemberName)
                put("senderIsAdmin", false)
                put("targetMemberId", targetMemberId)
                put("targetMemberName", targetMemberName)
                if (perms.contains(BotPermission.READ_MEMBERS)) {
                    put("members", buildMembersJson(chat.peerId))
                }
            }.toString()
        }
    }

    suspend fun onPollVote(
        chatId: String,
        messageId: String,
        voterId: String,
        voterName: String,
        optionIndex: Int,
        isRemoteEvent: Boolean = false
    ) {
        if (voterId.startsWith(BOT_SENDER_PREFIX) || messageId.isBlank()) return
        val chat = chatRepository.getChat(chatId) ?: return
        if (chat.chatType != ChatType.GROUP) return
        if (isRemoteEvent && !isLocalHostOfRoom(chat)) return

        val pollMessage = chatRepository.getMessageById(messageId)
        if (pollMessage != null && pollMessage.chatId != chat.peerId) return
        val decodedPoll = pollMessage?.pollJson?.let { chatRepository.decodePoll(it) }
        if (optionIndex < 0) return
        if (decodedPoll != null && optionIndex >= decodedPoll.options.size) return
        val optionText = decodedPoll?.options?.getOrNull(optionIndex)?.text.orEmpty()
        val voterIsAdmin = if (voterId == "me") {
            chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN
        } else {
            chatRepository.isRemoteMemberAdminOrOwner(chat.peerId, voterId)
        }

        dispatchToGroupBots(chat, "POLL_VOTE") { bot, perms ->
            val triggers = packageManager.parseTriggers(bot)
            if (!triggers.onPollVote) return@dispatchToGroupBots null

            JSONObject().apply {
                put("type", "POLL_VOTE")
                put("chatId", chat.peerId)
                put("chatTitle", chat.displayName)
                put("memberCount", chat.memberCount)
                put("timestamp", System.currentTimeMillis())
                put("botId", bot.botId)
                put("botName", bot.name)
                put("senderId", voterId)
                put("senderName", voterName)
                put("senderIsAdmin", voterIsAdmin)
                put("messageId", messageId)
                put("pollOptionIndex", optionIndex)
                put("pollOptionCount", decodedPoll?.options?.size ?: 0)
                put("pollQuestion", decodedPoll?.question.orEmpty())
                put("pollOptionText", optionText)
                put("pollIsFromThisBot", pollMessage?.senderId == "$BOT_SENDER_PREFIX${bot.botId}")
                if (perms.contains(BotPermission.READ_MEMBERS)) {
                    put("members", buildMembersJson(chat.peerId))
                }
            }.toString()
        }
    }

    private fun isLocalHostOfRoom(chat: PeerChatEntity): Boolean =
        chat.ownerId == "me" || chat.myRole == MemberRole.OWNER

    private suspend fun buildMembersJson(chatId: String): JSONArray {
        val members = chatRepository.getMembers(chatId)
        return JSONArray().apply {
            members.forEach { m ->
                put(
                    JSONObject().apply {
                        put("memberId", m.memberId)
                        put("displayName", m.displayName)
                        put("role", m.role.name)
                        put("isMuted", m.isMuted)
                    }
                )
            }
        }
    }

    private suspend fun dispatchToGroupBots(
        chat: PeerChatEntity,
        eventType: String,
        eventBuilder: suspend (InstalledBotEntity, Set<BotPermission>) -> String?
    ) = dispatchMutex.withLock {
        val enabledLinks = packageManager.getEnabledGroupBots(chat.peerId)
        if (enabledLinks.isEmpty()) return@withLock

        val localUserIsAdmin = chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN
        val transport = transportEngineProvider()

        for (link in enabledLinks) {
            val bot = packageManager.getBot(link.botId) ?: continue
            val script = packageManager.readBotEntryScript(bot)
            if (script == null) {
                groupBotDao.recordExecution(
                    chatId = chat.peerId,
                    botId = bot.botId,
                    storageJson = link.storageJson,
                    lastError = "فایل اسکریپت ربات یافت نشد یا قابل خواندن نیست.",
                    lastRunAt = System.currentTimeMillis()
                )
                continue
            }
            val requestedPerms = packageManager.parseRequestedPermissions(bot).toSet()
            val grantedPerms = BotPermission.parseCsv(link.grantedPermissionsCsv).intersect(requestedPerms)
            val eventJson = eventBuilder(bot, grantedPerms) ?: continue

            val result = evaluator.evaluate(
                botScript = script,
                eventJson = eventJson,
                storageJson = link.storageJson,
                grantedPermissions = grantedPerms,
                botId = bot.botId
            )

            var rateLimited = false
            for (action in result.actions) {
                if (!consumeRateLimitToken(chat.peerId, bot.botId)) {
                    rateLimited = true
                    break
                }
                executeAction(
                    chat = chat,
                    bot = bot,
                    grantedPerms = grantedPerms,
                    localUserIsAdmin = localUserIsAdmin,
                    action = action,
                    transport = transport
                )
            }

            if (result.logs.isNotEmpty()) {
                result.logs.forEach { logLine ->
                    runCatching { android.util.Log.d("PeykBotRuntime", "[${bot.botId}] $logLine") }
                }
            }

            val finalError = result.error ?: if (rateLimited) {
                "محدودیت نرخ اجرا: حداکثر $RATE_LIMIT_MAX_ACTIONS عملیات در ۱۰ ثانیه."
            } else {
                null
            }
            groupBotDao.recordExecution(
                chatId = chat.peerId,
                botId = bot.botId,
                storageJson = if (grantedPerms.contains(BotPermission.BOT_STORAGE) && result.error == null) {
                    result.updatedStorageJson
                } else {
                    link.storageJson
                },
                lastError = finalError,
                lastRunAt = System.currentTimeMillis()
            )
        }
    }

    private suspend fun executeAction(
        chat: PeerChatEntity,
        bot: InstalledBotEntity,
        grantedPerms: Set<BotPermission>,
        localUserIsAdmin: Boolean,
        action: BotAction,
        transport: P2pTransportEngine?
    ) {
        val botSenderId = "$BOT_SENDER_PREFIX${bot.botId}"
        val now = System.currentTimeMillis()
        when (action) {
            is BotAction.SendMessage -> {
                if (!grantedPerms.contains(BotPermission.SEND_MESSAGE)) return
                val replyTarget = action.replyToMessageId
                    ?.let { chatRepository.getMessageById(it) }
                    ?.takeIf { it.chatId == chat.peerId }
                val msgId = UUID.randomUUID().toString()
                val msg = MessageEntity(
                    id = msgId,
                    chatId = chat.peerId,
                    senderId = botSenderId,
                    senderName = bot.name,
                    type = MessageType.TEXT,
                    content = action.text,
                    isSilent = action.isSilent,
                    replyToMessageId = replyTarget?.id,
                    replyToSenderName = replyTarget?.senderName,
                    replyToSnippet = replyTarget?.content?.take(80),
                    status = MessageStatus.SENT,
                    timestamp = now
                )
                chatRepository.saveMessage(msg, incrementUnread = false)
                transport?.sendRoomMessagePacket(
                    P2pPacket.GroupMessage(
                        chatId = chat.peerId,
                        messageId = msgId,
                        senderId = botSenderId,
                        senderName = bot.name,
                        typeName = MessageType.TEXT.name,
                        content = action.text,
                        isSilent = action.isSilent,
                        replyToMessageId = msg.replyToMessageId,
                        replyToSenderName = msg.replyToSenderName,
                        replyToSnippet = msg.replyToSnippet,
                        timestamp = now
                    )
                )
            }

            is BotAction.SendPoll -> {
                if (!grantedPerms.contains(BotPermission.SEND_POLL)) return
                val poll = PollData(
                    question = action.question,
                    options = action.options.map { PollOption(it, 0) },
                    allowMultiple = action.allowMultiple
                )
                val pollJson = chatRepository.encodePoll(poll)
                val msgId = UUID.randomUUID().toString()
                val msg = MessageEntity(
                    id = msgId,
                    chatId = chat.peerId,
                    senderId = botSenderId,
                    senderName = bot.name,
                    type = MessageType.POLL,
                    content = action.question,
                    pollJson = pollJson,
                    status = MessageStatus.SENT,
                    timestamp = now
                )
                chatRepository.saveMessage(msg, incrementUnread = false)
                transport?.sendRoomMessagePacket(
                    P2pPacket.GroupMessage(
                        chatId = chat.peerId,
                        messageId = msgId,
                        senderId = botSenderId,
                        senderName = bot.name,
                        typeName = MessageType.POLL.name,
                        content = action.question,
                        pollJson = pollJson,
                        timestamp = now
                    )
                )
            }

            is BotAction.DeleteMessage -> {
                if (!localUserIsAdmin || !grantedPerms.contains(BotPermission.DELETE_MESSAGE)) return
                val existing = chatRepository.getMessageById(action.messageId) ?: return
                if (existing.chatId != chat.peerId) return
                chatRepository.deleteMessage(existing.id)
                transport?.sendMeshChatMutation(
                    chatId = chat.peerId,
                    isRoom = true,
                    packet = P2pPacket.DeleteMessage(existing.id)
                )
            }

            is BotAction.PinMessage -> {
                if (!localUserIsAdmin || !grantedPerms.contains(BotPermission.PIN_MESSAGE)) return
                val existing = chatRepository.getMessageById(action.messageId) ?: return
                if (existing.chatId != chat.peerId) return
                chatRepository.setMessagePinned(chat.peerId, existing.id, action.pinned)
                transport?.sendMeshChatMutation(
                    chatId = chat.peerId,
                    isRoom = true,
                    packet = P2pPacket.PinMessage(existing.id, action.pinned)
                )
            }

            is BotAction.MuteMember -> {
                if (!localUserIsAdmin || !grantedPerms.contains(BotPermission.MUTE_MEMBER)) return
                if (action.memberId == "me" || action.memberId == chat.ownerId) return
                val members = chatRepository.getMembers(chat.peerId)
                val target = members.firstOrNull { it.memberId == action.memberId } ?: return
                if (target.role == MemberRole.OWNER || target.role == MemberRole.ADMIN) return
                chatRepository.setMemberMuted(chat.peerId, target.memberId, action.muted)
                transport?.sendMeshChatMutation(
                    chatId = chat.peerId,
                    isRoom = true,
                    packet = P2pPacket.GroupMemberAction(
                        chatId = chat.peerId,
                        targetId = target.memberId,
                        targetName = target.displayName,
                        action = if (action.muted) "MUTE" else "UNMUTE",
                        senderPeerId = transport.localDeviceId
                    )
                )
            }
        }
    }

    private fun consumeRateLimitToken(chatId: String, botId: String): Boolean {
        val key = "$chatId::$botId"
        val now = System.currentTimeMillis()
        val queue = actionTimestamps.getOrPut(key) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && now - queue.first() > RATE_LIMIT_WINDOW_MS) {
                queue.removeFirst()
            }
            if (queue.size >= RATE_LIMIT_MAX_ACTIONS) {
                return false
            }
            queue.addLast(now)
            return true
        }
    }

    fun clearRateLimitState(chatId: String? = null, botId: String? = null) {
        when {
            chatId != null && botId != null -> actionTimestamps.remove("$chatId::$botId")
            chatId != null -> actionTimestamps.keys.removeAll { it.startsWith("$chatId::") }
            botId != null -> actionTimestamps.keys.removeAll { it.endsWith("::$botId") }
            else -> actionTimestamps.clear()
        }
    }

    fun shutdown() {
        actionTimestamps.clear()
        evaluator.destroy()
    }
}
