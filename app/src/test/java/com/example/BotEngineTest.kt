package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.bots.BOT_SENDER_PREFIX
import com.example.bots.BotAction
import com.example.bots.BotAiPromptBuilder
import com.example.bots.BotCommandSpec
import com.example.bots.BotExecutionResult
import com.example.bots.BotJsEvaluator
import com.example.bots.BotPermission
import com.example.bots.BotResultParser
import com.example.bots.PeykBotPackageManager
import com.example.bots.PeykBotRuntimeEngine
import com.example.bots.PeykBotStandardSpec
import com.example.bots.SAMPLE_GROUP_BOT_ID
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.InstalledBotEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.PeykStorageManager
import com.example.ui.screens.BotsHubScreen
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.BotsHubUiState
import com.example.ui.viewmodel.InstalledBotUiItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BotEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var chatRepo: ChatRepository
    private lateinit var botManager: PeykBotPackageManager
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        chatRepo = ChatRepository(
            context,
            db.chatDao(),
            db.groupMemberDao(),
            db.messageDao(),
            db.callLogDao(),
            db.groupBotDao()
        )
        botManager = PeykBotPackageManager(
            context = context,
            installedBotDao = db.installedBotDao(),
            groupBotDao = db.groupBotDao()
        )
        tempDir = File(context.cacheDir, "bot_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `installStarterSampleBot installs valid package and exports re-importable peykbot archive`() = runBlocking {
        val sampleResult = botManager.installStarterSampleBot()
        assertTrue(sampleResult.isSuccess)
        val installed = sampleResult.getOrThrow()
        assertEquals(SAMPLE_GROUP_BOT_ID, installed.botId)
        assertEquals("2.0.0", installed.version)
        assertTrue(botManager.readBotEntryScript(installed)?.contains("PeykBot.onEvent") == true)
        val cmdNames = botManager.parseCommands(installed).map { it.name }.toSet()
        assertEquals(18, cmdNames.size)
        listOf(
            "help", "rules", "setrules", "welcome", "goodbye", "admins", "tagall",
            "stats", "top", "id", "note", "notes", "dice", "coin", "pick", "shuffle", "calc", "poll"
        ).forEach { expected ->
            assertTrue("Expected command /$expected in sample bot", expected in cmdNames)
        }
        val triggers = botManager.parseTriggers(installed)
        assertTrue(triggers.onMemberJoin && triggers.onMemberLeave && triggers.onPollVote)

        val exported = botManager.exportStarterSamplePackage()
        assertTrue(exported.isSuccess)
        val archive = exported.getOrThrow()
        assertTrue(archive.exists() && archive.extension == "peykbot")

        val reimported = botManager.installFromArchiveFile(archive)
        assertTrue(reimported.isSuccess)
        assertEquals(SAMPLE_GROUP_BOT_ID, reimported.getOrThrow().botId)
    }

    @Test
    fun `archive security accepts single wrapper folder and rejects unsafe packages`() = runBlocking {
        val manifest = """
            {
              "schemaVersion": 1,
              "botId": "com.custom.quizbot",
              "name": "ربات مسابقه",
              "description": "مسابقه اطلاعات عمومی",
              "version": "1.0.0",
              "category": "game",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE", "BOT_STORAGE"],
              "commands": [{ "name": "quiz", "description": "شروع سوال جدید" }],
              "triggers": { "onMessage": false, "onCommand": true }
            }
        """.trimIndent()
        val script = "PeykBot.onEvent(function(e, api) { if (e.command === 'quiz') api.reply('سوال!'); });"

        val wrappedZip = writeZip(
            File(tempDir, "wrapped.peykbot"),
            mapOf(
                "quiz_folder/manifest.json" to manifest.toByteArray(),
                "quiz_folder/bot.js" to script.toByteArray()
            )
        )
        val wrappedRes = botManager.installFromArchiveFile(wrappedZip)
        assertTrue(wrappedRes.isSuccess)
        assertEquals("com.custom.quizbot", wrappedRes.getOrThrow().botId)

        val zipSlip = writeZip(
            File(tempDir, "slip.peykbot"),
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "../evil.js" to "bad".toByteArray()
            )
        )
        assertTrue(botManager.installFromArchiveFile(zipSlip).isFailure)

        val dexArchive = writeZip(
            File(tempDir, "dex.peykbot"),
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bot.js" to script.toByteArray(),
                "payload.dex" to byteArrayOf(1, 2, 3)
            )
        )
        assertTrue(botManager.installFromArchiveFile(dexArchive).isFailure)

        val badEntryManifest = manifest.replace("\"bot.js\"", "\"bot.html\"")
        val nonJsArchive = writeZip(
            File(tempDir, "nonjs.peykbot"),
            mapOf(
                "manifest.json" to badEntryManifest.toByteArray(),
                "bot.html" to "<script></script>".toByteArray()
            )
        )
        assertTrue(botManager.installFromArchiveFile(nonJsArchive).isFailure)

        val mismatchRes = botManager.installFromArchiveFile(
            wrappedZip,
            expectedChecksum = "0000000000000000000000000000000000000000000000000000000000000000"
        )
        assertTrue(mismatchRes.isFailure)
    }

    @Test
    fun `BotResultParser enforces max actions, message length, and storage cap`() {
        val actionsJson = (1..12).joinToString(",") {
            """{"type":"SEND_MESSAGE","text":"${"a".repeat(2500)}_$it"}"""
        }
        val oversizedStorage = """{"blob":"${"x".repeat(70_000)}"}"""
        val raw = """{"actions":[$actionsJson],"storage":${org.json.JSONObject.quote(oversizedStorage)},"error":null}"""

        val parsed = BotResultParser.parse(raw, fallbackStorageJson = """{"kept":true}""")
        assertEquals(8, parsed.actions.size)
        val first = parsed.actions.first() as BotAction.SendMessage
        assertEquals(2000, first.text.length)
        assertEquals("""{"kept":true}""", parsed.updatedStorageJson)
    }

    @Test
    fun `runtime engine enforces anti-loop, host authority, permissions, owner mute protection, and rate limit`() = runBlocking {
        val bot = botManager.installStarterSampleBot().getOrThrow()
        val groupId = "grp_bot_test"
        val ownerGroup = PeerChatEntity(
            peerId = groupId,
            displayName = "گروه تست",
            chatType = ChatType.GROUP,
            ownerId = "me",
            myRole = MemberRole.OWNER,
            memberCount = 2
        )
        db.chatDao().upsertChat(ownerGroup)
        db.groupMemberDao().upsertMember(
            GroupMemberEntity(chatId = groupId, memberId = "me", displayName = "مدیر", role = MemberRole.OWNER)
        )
        db.groupMemberDao().upsertMember(
            GroupMemberEntity(chatId = groupId, memberId = "peer_1", displayName = "عضو", role = MemberRole.MEMBER)
        )

        // Grant only SEND_MESSAGE and BOT_STORAGE (NO DELETE_MESSAGE / MUTE_MEMBER)
        botManager.attachBotToGroup(
            chatId = groupId,
            botId = bot.botId,
            grantedPermissions = setOf(BotPermission.SEND_MESSAGE, BotPermission.BOT_STORAGE)
        )

        var evalCalls = 0
        val fakeEvaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult {
                evalCalls++
                return BotExecutionResult(
                    actions = listOf(
                        BotAction.SendMessage(text = "پاسخ ربات $evalCalls"),
                        BotAction.DeleteMessage("msg_victim"),
                        BotAction.MuteMember("me", muted = true)
                    ),
                    updatedStorageJson = """{"runs":$evalCalls}"""
                )
            }
        }

        val engine = PeykBotRuntimeEngine(
            chatRepository = chatRepo,
            packageManager = botManager,
            groupBotDao = db.groupBotDao(),
            evaluator = fakeEvaluator
        )

        val victimMsg = MessageEntity(
            id = "msg_victim",
            chatId = groupId,
            senderId = "peer_1",
            senderName = "عضو",
            type = MessageType.TEXT,
            content = "/help",
            timestamp = 1000L,
            status = MessageStatus.SENT
        )
        db.messageDao().insertMessage(victimMsg)

        // 1. Bot-authored message MUST be ignored (anti-loop)
        engine.onMessageEvent(
            groupId,
            victimMsg.copy(id = "msg_bot_src", senderId = "$BOT_SENDER_PREFIX${bot.botId}"),
            isRemoteEvent = false
        )
        assertEquals(0, evalCalls)

        // 2. Incoming remote message executes on OWNER group
        engine.onMessageEvent(groupId, victimMsg, isRemoteEvent = true)
        assertEquals(1, evalCalls)

        val afterMessages = db.messageDao().observeMessages(groupId).first()
        assertTrue(afterMessages.any { it.senderId == "$BOT_SENDER_PREFIX${bot.botId}" && it.content == "پاسخ ربات 1" })
        // DELETE_MESSAGE was NOT granted -> victim message still exists
        assertNotNull(db.messageDao().getMessageById("msg_victim"))
        // Owner mute MUST be blocked
        assertFalse(db.groupMemberDao().getMember(groupId, "me")?.isMuted == true)
        // Storage persisted & runCount incremented
        val link = db.groupBotDao().getGroupBot(groupId, bot.botId)
        assertEquals("""{"runs":1}""", link?.storageJson)
        assertEquals(1, link?.runCount)
        assertNull(link?.lastError)

        // 3. Incoming remote message MUST be ignored when local user is NOT host/owner
        db.chatDao().upsertChat(ownerGroup.copy(ownerId = "other_owner", myRole = MemberRole.MEMBER))
        engine.onMessageEvent(groupId, victimMsg.copy(id = "msg_2"), isRemoteEvent = true)
        assertEquals(1, evalCalls)
    }

    @Test
    fun `runtime engine enforces sliding-window rate limit`() = runBlocking {
        val bot = botManager.installStarterSampleBot().getOrThrow()
        val groupId = "grp_rate"
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupId,
                displayName = "گروه محدودیت",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 1
            )
        )
        botManager.attachBotToGroup(groupId, bot.botId, setOf(BotPermission.SEND_MESSAGE))

        val burstEvaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult = BotExecutionResult(
                actions = (1..6).map { BotAction.SendMessage("پیام $it") },
                updatedStorageJson = storageJson
            )
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), burstEvaluator)

        repeat(4) { idx ->
            engine.onMessageEvent(
                groupId,
                MessageEntity(
                    id = "u_$idx",
                    chatId = groupId,
                    senderId = "me",
                    senderName = "من",
                    type = MessageType.TEXT,
                    content = "/help",
                    timestamp = 2000L + idx,
                    status = MessageStatus.SENT
                ),
                isRemoteEvent = false
            )
        }

        val botMessages = db.messageDao().observeMessages(groupId).first()
            .filter { it.senderId.startsWith(BOT_SENDER_PREFIX) }
        assertEquals(PeykBotRuntimeEngine.RATE_LIMIT_MAX_ACTIONS, botMessages.size)
        val rateLink = db.groupBotDao().getGroupBot(groupId, bot.botId)
        assertNotNull(rateLink?.lastError)
    }

    @Test
    fun `audit fixes block cross-group replies and protect group admins from bot mute`() = runBlocking {
        val modManifest = """
            {
              "schemaVersion": 1,
              "botId": "com.audit.modbot",
              "name": "ربات مدیریت تست",
              "description": "تست محافظت از ادمین",
              "version": "1.0.0",
              "category": "moderation",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE", "MUTE_MEMBER"],
              "commands": [{ "name": "help", "description": "تست" }],
              "triggers": { "onMessage": false, "onCommand": true }
            }
        """.trimIndent()
        val modZip = writeZip(
            File(tempDir, "modbot.peykbot"),
            mapOf(
                "manifest.json" to modManifest.toByteArray(),
                "bot.js" to "PeykBot.onEvent(function() {});".toByteArray()
            )
        )
        val bot = botManager.installFromArchiveFile(modZip).getOrThrow()
        val groupA = "grp_a"
        val groupB = "grp_b"
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupA,
                displayName = "گروه الف",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 3
            )
        )
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupB,
                displayName = "گروه ب",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 2
            )
        )
        db.groupMemberDao().upsertMember(
            GroupMemberEntity(chatId = groupA, memberId = "admin_1", displayName = "ادمین", role = MemberRole.ADMIN)
        )
        db.groupMemberDao().upsertMember(
            GroupMemberEntity(chatId = groupA, memberId = "member_1", displayName = "عضو", role = MemberRole.MEMBER)
        )
        db.messageDao().insertMessage(
            MessageEntity(
                id = "secret_b_msg",
                chatId = groupB,
                senderId = "other",
                senderName = "شخص دیگر",
                type = MessageType.TEXT,
                content = "پیام محرمانه گروه ب",
                timestamp = 500L,
                status = MessageStatus.SENT
            )
        )

        botManager.attachBotToGroup(
            chatId = groupA,
            botId = bot.botId,
            grantedPermissions = setOf(BotPermission.SEND_MESSAGE, BotPermission.MUTE_MEMBER)
        )

        val seenBotIds = mutableListOf<String>()
        val fakeEvaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult {
                seenBotIds.add(botId)
                return BotExecutionResult(
                    actions = listOf(
                        BotAction.SendMessage(text = "پاسخ تست", replyToMessageId = "secret_b_msg"),
                        BotAction.MuteMember(memberId = "admin_1", muted = true),
                        BotAction.MuteMember(memberId = "member_1", muted = true)
                    ),
                    updatedStorageJson = storageJson
                )
            }
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), fakeEvaluator)
        engine.onMessageEvent(
            groupA,
            MessageEntity(
                id = "msg_a_1",
                chatId = groupA,
                senderId = "me",
                senderName = "مالک",
                type = MessageType.TEXT,
                content = "/help",
                timestamp = 1000L,
                status = MessageStatus.SENT
            ),
            isRemoteEvent = false
        )

        assertEquals(listOf(bot.botId), seenBotIds)
        val botReply = db.messageDao().observeMessages(groupA).first()
            .firstOrNull { it.senderId == "$BOT_SENDER_PREFIX${bot.botId}" }
        assertNotNull(botReply)
        assertNull(botReply?.replyToMessageId)
        assertNull(botReply?.replyToSenderName)
        assertNull(botReply?.replyToSnippet)
        assertFalse(db.groupMemberDao().getMember(groupA, "admin_1")?.isMuted == true)
        assertTrue(db.groupMemberDao().getMember(groupA, "member_1")?.isMuted == true)
    }

    @Test
    fun `audit fixes harden manifest size, blocked extensions, icon type, and atomic checksum rollback`() = runBlocking {
        val validManifest = """
            {
              "schemaVersion": 1,
              "botId": "com.audit.atomicbot",
              "name": "ربات اتمیک",
              "description": "نسخه اول",
              "version": "1.0.0",
              "category": "utility",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE"],
              "commands": [{ "name": "ping", "description": "تست" }],
              "triggers": { "onMessage": false, "onCommand": true }
            }
        """.trimIndent()
        val v1Script = "PeykBot.onEvent(function(e, api) { api.reply('v1'); });"
        val v1Zip = writeZip(
            File(tempDir, "atomic_v1.peykbot"),
            mapOf("manifest.json" to validManifest.toByteArray(), "bot.js" to v1Script.toByteArray())
        )
        val installedV1 = botManager.installFromArchiveFile(v1Zip).getOrThrow()
        assertEquals("1.0.0", installedV1.version)

        // Updating with same botId but wrong checksum MUST fail and leave v1 intact
        val v2Manifest = validManifest.replace("1.0.0", "2.0.0")
        val v2Script = "PeykBot.onEvent(function(e, api) { api.reply('v2'); });"
        val v2Zip = writeZip(
            File(tempDir, "atomic_v2.peykbot"),
            mapOf("manifest.json" to v2Manifest.toByteArray(), "bot.js" to v2Script.toByteArray())
        )
        val failedUpdate = botManager.installFromArchiveFile(
            v2Zip,
            expectedChecksum = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        )
        assertTrue(failedUpdate.isFailure)
        val afterFail = botManager.getBot("com.audit.atomicbot")
        assertNotNull(afterFail)
        assertEquals("1.0.0", afterFail?.version)
        assertTrue(botManager.readBotEntryScript(afterFail!!)?.contains("v1") == true)

        // Trailing-dot blocked extension (.dex.) must be rejected
        val trailingDotZip = writeZip(
            File(tempDir, "trailing.peykbot"),
            mapOf(
                "manifest.json" to validManifest.toByteArray(),
                "bot.js" to v1Script.toByteArray(),
                "evil.dex." to byteArrayOf(1, 2, 3)
            )
        )
        assertTrue(botManager.installFromArchiveFile(trailingDotZip).isFailure)

        // Oversized manifest.json (> 64 KB) must be rejected
        val hugeDesc = "الف".repeat(30_000)
        val hugeManifest = validManifest.replace("نسخه اول", hugeDesc)
        val hugeManifestZip = writeZip(
            File(tempDir, "huge_manifest.peykbot"),
            mapOf("manifest.json" to hugeManifest.toByteArray(), "bot.js" to v1Script.toByteArray())
        )
        assertTrue(botManager.installFromArchiveFile(hugeManifestZip).isFailure)

        // Non-image icon extension (svg / js) must be rejected
        val badIconManifest = validManifest.replace(
            "\"entryPoint\": \"bot.js\",",
            "\"entryPoint\": \"bot.js\",\n  \"icon\": \"icon.svg\","
        )
        val badIconZip = writeZip(
            File(tempDir, "bad_icon.peykbot"),
            mapOf(
                "manifest.json" to badIconManifest.toByteArray(),
                "bot.js" to v1Script.toByteArray(),
                "icon.svg" to "<svg></svg>".toByteArray()
            )
        )
        assertTrue(botManager.installFromArchiveFile(badIconZip).isFailure)
    }

    @Test
    fun `audit fixes gate remote member and poll events on host authority and block bot senders`() = runBlocking {
        val manifest = """
            {
              "schemaVersion": 1,
              "botId": "com.audit.eventbot",
              "name": "ربات رویداد",
              "description": "بررسی رویدادهای عضو و نظرسنجی",
              "version": "1.0.0",
              "category": "utility",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE"],
              "triggers": { "onMessage": false, "onCommand": false, "onMemberJoin": true, "onPollVote": true }
            }
        """.trimIndent()
        val zip = writeZip(
            File(tempDir, "eventbot.peykbot"),
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bot.js" to "PeykBot.onEvent(function() {});".toByteArray()
            )
        )
        val bot = botManager.installFromArchiveFile(zip).getOrThrow()
        val groupId = "grp_events"
        val group = PeerChatEntity(
            peerId = groupId,
            displayName = "گروه رویداد",
            chatType = ChatType.GROUP,
            ownerId = "other_owner",
            myRole = MemberRole.MEMBER,
            memberCount = 2
        )
        db.chatDao().upsertChat(group)
        botManager.attachBotToGroup(groupId, bot.botId, setOf(BotPermission.SEND_MESSAGE))

        var calls = 0
        val evaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult {
                calls++
                return BotExecutionResult(updatedStorageJson = storageJson)
            }
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), evaluator)

        // Non-host ignores remote member join and remote poll vote
        engine.onMemberEvent(groupId, "u1", "کاربر ۱", joined = true, isRemoteEvent = true)
        engine.onPollVote(groupId, "p1", "u1", "کاربر ۱", optionIndex = 0, isRemoteEvent = true)
        assertEquals(0, calls)

        // Promote local user to owner
        db.chatDao().upsertChat(group.copy(ownerId = "me", myRole = MemberRole.OWNER))

        // Bot-prefixed IDs MUST still be ignored
        engine.onMemberEvent(groupId, "$BOT_SENDER_PREFIX${bot.botId}", "ربات", joined = true, isRemoteEvent = true)
        engine.onPollVote(groupId, "p1", "$BOT_SENDER_PREFIX${bot.botId}", "ربات", optionIndex = 0, isRemoteEvent = true)
        assertEquals(0, calls)

        // Real remote member join and poll vote execute on host
        engine.onMemberEvent(groupId, "u1", "کاربر ۱", joined = true, isRemoteEvent = true)
        engine.onPollVote(groupId, "p1", "u1", "کاربر ۱", optionIndex = 1, isRemoteEvent = true)
        assertEquals(2, calls)
    }

    @Test
    fun `audit fixes delete group bot links on room delete and wipe bots on clearAllAppData`() = runBlocking {
        val bot = botManager.installStarterSampleBot().getOrThrow()
        val groupId = "grp_cleanup"
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupId,
                displayName = "گروه حذف",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 1
            )
        )
        botManager.attachBotToGroup(groupId, bot.botId, setOf(BotPermission.SEND_MESSAGE))
        assertNotNull(db.groupBotDao().getGroupBot(groupId, bot.botId))

        chatRepo.deleteRoom(groupId)
        assertNull(db.groupBotDao().getGroupBot(groupId, bot.botId))

        // Re-attach and verify clearAllAppData wipes DB rows and bot directories
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupId,
                displayName = "گروه حذف ۲",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 1
            )
        )
        botManager.attachBotToGroup(groupId, bot.botId, setOf(BotPermission.SEND_MESSAGE))

        val storageManager = PeykStorageManager(
            context = context,
            database = db,
            chatRepository = chatRepo,
            prefsRepository = UserPreferencesRepository(context)
        )
        assertTrue(storageManager.inspectStorage().botsBytes > 0L)

        storageManager.clearAllAppData(resetPreferences = false)
        assertEquals(0, db.installedBotDao().observeAllBots().first().size)
        assertNull(db.groupBotDao().getGroupBot(groupId, bot.botId))
        assertFalse(File(context.filesDir, "peyk_bots").exists())
        assertFalse(File(context.filesDir, "peyk_bot_archives").exists())
    }

    @Test
    fun `core fixes validate schemaVersion, strip BOM, sync entryPoint query, and record missing script error`() = runBlocking {
        val badSchemaManifest = """
            {
              "schemaVersion": 2,
              "botId": "com.audit.badschema",
              "name": "نسخه نامعتبر",
              "entryPoint": "bot.js"
            }
        """.trimIndent()
        val badSchemaZip = writeZip(
            File(tempDir, "badschema.peykbot"),
            mapOf("manifest.json" to badSchemaManifest.toByteArray(), "bot.js" to "PeykBot.onEvent(function(){});".toByteArray())
        )
        assertTrue(botManager.installFromArchiveFile(badSchemaZip).isFailure)

        val bomManifest = "\uFEFF" + """
            {
              "schemaVersion": 1,
              "botId": "com.audit.bombot",
              "name": "ربات BOM",
              "entryPoint": "bot.js?v=1",
              "permissions": ["SEND_MESSAGE"],
              "triggers": { "onMessage": true, "onCommand": true }
            }
        """.trimIndent()
        val bomScript = "\uFEFFPeykBot.onEvent(function(e, api) { api.reply('ok'); });"
        val bomZip = writeZip(
            File(tempDir, "bom.peykbot"),
            mapOf("manifest.json" to bomManifest.toByteArray(Charsets.UTF_8), "bot.js" to bomScript.toByteArray(Charsets.UTF_8))
        )
        val installed = botManager.installFromArchiveFile(bomZip).getOrThrow()
        assertEquals("bot.js", installed.entryPoint)
        val readScript = botManager.readBotEntryScript(installed)
        assertNotNull(readScript)
        assertFalse(readScript!!.startsWith("\uFEFF"))

        // Missing script records lastError in group_bots instead of silently skipping
        val groupId = "grp_missing_script"
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = groupId,
                displayName = "گروه خطا",
                chatType = ChatType.GROUP,
                ownerId = "me",
                myRole = MemberRole.OWNER,
                memberCount = 1
            )
        )
        botManager.attachBotToGroup(groupId, installed.botId, setOf(BotPermission.SEND_MESSAGE))
        File(installed.extractDir, installed.entryPoint).delete()

        val noopEvaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult = BotExecutionResult()
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), noopEvaluator)
        engine.onMessageEvent(
            groupId,
            MessageEntity(
                id = "m_err",
                chatId = groupId,
                senderId = "me",
                senderName = "من",
                type = MessageType.TEXT,
                content = "سلام",
                timestamp = 1234L,
                status = MessageStatus.SENT
            ),
            isRemoteEvent = false
        )
        assertNotNull(db.groupBotDao().getGroupBot(groupId, installed.botId)?.lastError)
    }

    @Test
    fun `core fixes parse multiline commands, honor bot targeting, enrich poll votes, and dedupe poll options`() = runBlocking {
        val botA = botManager.installStarterSampleBot().getOrThrow()
        val manifestB = """
            {
              "schemaVersion": 1,
              "botId": "com.audit.otherbot",
              "name": "ربات دوم",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE", "SEND_POLL"],
              "triggers": { "onMessage": true, "onCommand": true, "onPollVote": true }
            }
        """.trimIndent()
        val zipB = writeZip(
            File(tempDir, "botb.peykbot"),
            mapOf("manifest.json" to manifestB.toByteArray(), "bot.js" to "PeykBot.onEvent(function(){});".toByteArray())
        )
        val botB = botManager.installFromArchiveFile(zipB).getOrThrow()

        val groupId = "grp_cmd_parse"
        val otherGroupId = "grp_cmd_other"
        db.chatDao().upsertChat(
            PeerChatEntity(groupId, "گروه دستور", chatType = ChatType.GROUP, ownerId = "me", myRole = MemberRole.OWNER, memberCount = 2)
        )
        db.chatDao().upsertChat(
            PeerChatEntity(otherGroupId, "گروه دیگر", chatType = ChatType.GROUP, ownerId = "me", myRole = MemberRole.OWNER, memberCount = 2)
        )
        botManager.attachBotToGroup(groupId, botA.botId, setOf(BotPermission.SEND_MESSAGE, BotPermission.SEND_POLL))
        botManager.attachBotToGroup(groupId, botB.botId, setOf(BotPermission.SEND_MESSAGE, BotPermission.SEND_POLL))

        val events = mutableListOf<Pair<String, org.json.JSONObject>>()
        val captureEvaluator = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult {
                events.add(botId to org.json.JSONObject(eventJson))
                return BotExecutionResult(updatedStorageJson = storageJson)
            }
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), captureEvaluator)

        // 1. Multiline command parses cleanly
        events.clear()
        engine.onMessageEvent(
            groupId,
            MessageEntity("c1", groupId, "me", "من", MessageType.TEXT, "/rules\nخط دوم", status = MessageStatus.SENT, timestamp = 111L),
            isRemoteEvent = false
        )
        assertTrue(events.all { it.second.getString("type") == "COMMAND" && it.second.getString("command") == "rules" && it.second.getString("argsText") == "خط دوم" })
        assertTrue(events.all { it.second.getLong("timestamp") == 111L })

        // 2. Non-command slash path is treated as MESSAGE, not COMMAND
        events.clear()
        engine.onMessageEvent(
            groupId,
            MessageEntity("c2", groupId, "me", "من", MessageType.TEXT, "/sdcard/file.txt", status = MessageStatus.SENT, timestamp = 222L),
            isRemoteEvent = false
        )
        assertTrue(events.all { it.second.getString("type") == "MESSAGE" })

        // 3. @botId targeting routes command only to matching bot
        events.clear()
        engine.onMessageEvent(
            groupId,
            MessageEntity("c3", groupId, "me", "من", MessageType.TEXT, "/help@com.audit.otherbot", status = MessageStatus.SENT, timestamp = 333L),
            isRemoteEvent = false
        )
        assertEquals(listOf(botB.botId), events.map { it.first })

        // 4. Poll vote enriches metadata and blocks cross-group poll reference
        val pollJson = chatRepo.encodePoll(
            com.example.data.local.PollData(
                question = "غذا چی بخوریم؟",
                options = listOf(
                    com.example.data.local.PollOption("پیتزا", 0),
                    com.example.data.local.PollOption("کباب", 0)
                )
            )
        )
        db.messageDao().insertMessage(
            MessageEntity("poll_here", groupId, "$BOT_SENDER_PREFIX${botA.botId}", botA.name, MessageType.POLL, "غذا چی بخوریم؟", pollJson = pollJson, status = MessageStatus.SENT, timestamp = 400L)
        )
        db.messageDao().insertMessage(
            MessageEntity("poll_other", otherGroupId, "other", "کاربر", MessageType.POLL, "سوال محرمانه", pollJson = pollJson, status = MessageStatus.SENT, timestamp = 401L)
        )

        events.clear()
        engine.onPollVote(groupId, "poll_other", "u1", "کاربر", optionIndex = 0, isRemoteEvent = false)
        assertTrue(events.isEmpty())

        engine.onPollVote(groupId, "poll_here", "u1", "کاربر", optionIndex = 1, isRemoteEvent = false)
        assertEquals(2, events.size)
        val evA = events.first { it.first == botA.botId }.second
        assertEquals("غذا چی بخوریم؟", evA.getString("pollQuestion"))
        assertEquals("کباب", evA.getString("pollOptionText"))
        assertTrue(evA.getBoolean("pollIsFromThisBot"))
        val evB = events.first { it.first == botB.botId }.second
        assertFalse(evB.getBoolean("pollIsFromThisBot"))

        // 5. BotResultParser deduplicates poll options and rejects non-object storage
        val dupPollRaw = """{"actions":[{"type":"SEND_POLL","question":"تست؟","options":["الف","الف","ب","ب","ج"]}],"storage":"[1,2,3]","error":null}"""
        val parsed = BotResultParser.parse(dupPollRaw, """{"safe":true}""")
        val pollAction = parsed.actions.single() as BotAction.SendPoll
        assertEquals(listOf("الف", "ب", "ج"), pollAction.options)
        assertEquals("""{"safe":true}""", parsed.updatedStorageJson)
        assertNotNull(parsed.error)
    }

    @Test
    fun `BotsHubScreen renders installed bot card, AI creator sheet, and group picker dialog`() {
        val sampleBot = InstalledBotEntity(
            botId = SAMPLE_GROUP_BOT_ID,
            name = "دستیار هوشمند گروه",
            description = "خوش‌آمدگویی و دستورات کاربردی",
            author = "پیک",
            version = "1.0.0",
            category = "utility",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "abc",
            requestedPermissionsCsv = "SEND_MESSAGE,BOT_STORAGE"
        )
        val group = PeerChatEntity(
            peerId = "g1",
            displayName = "دوستان پیک",
            chatType = ChatType.GROUP,
            ownerId = "me",
            myRole = MemberRole.OWNER,
            memberCount = 3
        )
        var attachedToChatId: String? = null
        var sampleClicked = false

        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykTheme(darkMode = AppDarkMode.LIGHT) {
                    BotsHubScreen(
                        uiState = BotsHubUiState(
                            installedBots = listOf(
                                InstalledBotUiItem(
                                    entity = sampleBot,
                                    requestedPermissions = listOf(BotPermission.SEND_MESSAGE, BotPermission.BOT_STORAGE),
                                    commands = listOf(BotCommandSpec("help", "راهنما"))
                                )
                            ),
                            groups = listOf(group)
                        ),
                        onBack = {},
                        onImportPackageUri = {},
                        onInstallSampleBot = { sampleClicked = true },
                        onShareSampleTemplate = {},
                        onShareInstalledBot = {},
                        onAttachBotToGroup = { chatId, _, _ -> attachedToChatId = chatId },
                        onUninstallBot = {},
                        onClearFeedback = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("install_sample_bot_button").performClick()
        assertTrue(sampleClicked)

        composeRule.onNodeWithTag("bots_hub_list")
            .performScrollToNode(hasTestTag("installed_bot_card_$SAMPLE_GROUP_BOT_ID"))
        composeRule.onNodeWithTag("installed_bot_card_$SAMPLE_GROUP_BOT_ID").assertIsDisplayed()
        composeRule.onNodeWithTag("add_bot_to_group_$SAMPLE_GROUP_BOT_ID").performClick()
        composeRule.onNodeWithTag("pick_group_for_bot_g1").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("confirm_bot_permissions_button").assertIsDisplayed().performClick()
        assertEquals("g1", attachedToChatId)

        composeRule.onNodeWithTag("bots_hub_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("open_ai_bot_studio_button").performClick()
        composeRule.onNodeWithText("استودیو ساخت ربات با هوش مصنوعی").assertIsDisplayed()
        composeRule.onNodeWithTag("bots_ai_idea_input").assertIsDisplayed()
        composeRule.onNodeWithTag("bots_copy_ai_prompt_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bots_copy_manifest_template_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `audit round 2 verifies transactional rollback, poll vote admin and bounds, archive hardening, and AI prompt builder`() = runBlocking {
        // 1. BotResultParser MUST roll back storage if script returned an error
        val errRaw = """{"actions":[],"storage":"{\"corrupted\":true}","error":"ReferenceError: x is not defined"}"""
        val errParsed = BotResultParser.parse(errRaw, """{"clean":1}""")
        assertEquals("""{"clean":1}""", errParsed.updatedStorageJson)
        assertNotNull(errParsed.error)

        // 2. Archive security rejects leading-dot botId, .wasm/.py files, and oversized description
        val validScript = "PeykBot.onEvent(function(){});".toByteArray()
        val leadingDotManifest = """{"schemaVersion":1,"botId":".hidden.bot","name":"مخفی","entryPoint":"bot.js"}"""
        val leadingDotZip = writeZip(
            File(tempDir, "leadingdot.peykbot"),
            mapOf("manifest.json" to leadingDotManifest.toByteArray(), "bot.js" to validScript)
        )
        assertTrue(botManager.installFromArchiveFile(leadingDotZip).isFailure)

        val okManifest = """{"schemaVersion":1,"botId":"com.audit.sec2","name":"امنیت","entryPoint":"bot.js"}"""
        val pyZip = writeZip(
            File(tempDir, "withpy.peykbot"),
            mapOf("manifest.json" to okManifest.toByteArray(), "bot.js" to validScript, "tool.py" to "print(1)".toByteArray())
        )
        assertTrue(botManager.installFromArchiveFile(pyZip).isFailure)

        val longDescManifest = """{"schemaVersion":1,"botId":"com.audit.longdesc","name":"طولانی","description":"${"ا".repeat(650)}","entryPoint":"bot.js"}"""
        val longDescZip = writeZip(
            File(tempDir, "longdesc.peykbot"),
            mapOf("manifest.json" to longDescManifest.toByteArray(), "bot.js" to validScript)
        )
        assertTrue(botManager.installFromArchiveFile(longDescZip).isFailure)

        // 3. POLL_VOTE passes senderIsAdmin + pollOptionCount and ignores out-of-bounds optionIndex
        val pollBotManifest = """
            {
              "schemaVersion": 1,
              "botId": "com.audit.pollv2",
              "name": "ربات نظرسنجی ۲",
              "entryPoint": "bot.js",
              "permissions": ["SEND_MESSAGE", "BOT_STORAGE"],
              "triggers": { "onMessage": false, "onCommand": false, "onPollVote": true }
            }
        """.trimIndent()
        val pollBotZip = writeZip(
            File(tempDir, "pollv2.peykbot"),
            mapOf("manifest.json" to pollBotManifest.toByteArray(), "bot.js" to validScript)
        )
        val pollBot = botManager.installFromArchiveFile(pollBotZip).getOrThrow()
        val groupId = "grp_poll_v2"
        db.chatDao().upsertChat(
            PeerChatEntity(groupId, "گروه رای", chatType = ChatType.GROUP, ownerId = "me", myRole = MemberRole.OWNER, memberCount = 2)
        )
        val pollJson = chatRepo.encodePoll(
            com.example.data.local.PollData(
                question = "زمان جلسه؟",
                options = listOf(com.example.data.local.PollOption("شنبه", 0), com.example.data.local.PollOption("یکشنبه", 0))
            )
        )
        db.messageDao().insertMessage(
            MessageEntity("p_v2", groupId, "me", "مالک", MessageType.POLL, "زمان جلسه؟", pollJson = pollJson, status = MessageStatus.SENT, timestamp = 100L)
        )
        botManager.attachBotToGroup(groupId, pollBot.botId, setOf(BotPermission.SEND_MESSAGE, BotPermission.BOT_STORAGE))

        val seenEvents = mutableListOf<org.json.JSONObject>()
        val captureEval = object : BotJsEvaluator {
            override suspend fun evaluate(
                botScript: String,
                eventJson: String,
                storageJson: String,
                grantedPermissions: Set<BotPermission>,
                botId: String
            ): BotExecutionResult {
                seenEvents.add(org.json.JSONObject(eventJson))
                return BotExecutionResult(updatedStorageJson = """{"shouldNotSave":true}""", error = "boom")
            }
        }
        val engine = PeykBotRuntimeEngine(chatRepo, botManager, db.groupBotDao(), captureEval)

        // Out-of-bounds option indices MUST be ignored
        engine.onPollVote(groupId, "p_v2", "me", "مالک", optionIndex = -1, isRemoteEvent = false)
        engine.onPollVote(groupId, "p_v2", "me", "مالک", optionIndex = 5, isRemoteEvent = false)
        assertEquals(0, seenEvents.size)

        // Valid owner vote passes senderIsAdmin=true and pollOptionCount=2, and storage is NOT overwritten on error
        engine.onPollVote(groupId, "p_v2", "me", "مالک", optionIndex = 1, isRemoteEvent = false)
        assertEquals(1, seenEvents.size)
        assertTrue(seenEvents[0].getBoolean("senderIsAdmin"))
        assertEquals(2, seenEvents[0].getInt("pollOptionCount"))
        assertEquals("{}", db.groupBotDao().getGroupBot(groupId, pollBot.botId)?.storageJson)

        // 4. BotAiPromptBuilder generates complete, leak-free prompt synced with live constants
        val prompt = BotAiPromptBuilder.buildSpecializedPrompt("مسابقه فوتبال گروهی")
        assertTrue(prompt.contains("مسابقه فوتبال گروهی"))
        assertTrue(prompt.contains("Host-Authoritative P2P"))
        assertTrue(prompt.contains("Transactional Rollback"))
        assertTrue(prompt.contains("pollOptionCount"))
        assertTrue(prompt.contains("senderIsAdmin"))
        assertTrue(prompt.contains("PeykBot.onEvent"))
        assertFalse(prompt.contains("${'$'}BOT_MAX_"))
        assertFalse(prompt.contains("${'$'}{"))
        assertTrue(PeykBotStandardSpec.AI_PROMPT_TEMPLATE.contains("manifest.json"))
        assertTrue(BotAiPromptBuilder.minimalManifestTemplate.contains("\"schemaVersion\": 1"))
    }

    private fun writeZip(target: File, entries: Map<String, ByteArray>): File {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(target))).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return target
    }
}
