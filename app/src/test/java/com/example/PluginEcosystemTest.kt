package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PeykDatabase
import com.example.data.repository.ChatRepository
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.mesh.MeshCrypto
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PeykPluginManifest
import com.example.plugins.PluginArchiveSecurity
import com.example.plugins.PluginCapability
import com.example.plugins.PluginErrorLogRepository
import com.example.plugins.PluginEventBus
import com.example.plugins.PluginEventEnvelope
import com.example.plugins.PluginIntentBus
import com.example.plugins.PluginIntentEnvelope
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginPublisherInfo
import com.example.plugins.PluginSecurityException
import com.example.plugins.PluginSessionManager
import com.example.plugins.PluginSignatureInfo
import com.example.plugins.PluginStandardEventTypes
import com.example.plugins.PluginStandardIntentKinds
import com.example.plugins.PluginTaskScheduler
import com.example.plugins.PluginTrustTier
import com.example.plugins.PluginTrustVerifier
import com.example.plugins.PluginWebViewRuntime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PluginEcosystemTest {

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "plugin_eco_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    private fun createZip(fileName: String, entries: Map<String, ByteArray>): File {
        val out = File(tempDir, fileName)
        ZipOutputStream(FileOutputStream(out)).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out
    }

    @Test
    fun trustVerifier_distinguishesOfficialSignedAndUnverified() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val keyPair = kpg.generateKeyPair()
        val pubB64 = MeshCrypto.encodeBase64(keyPair.public.encoded)
        val checksum = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        val signer = Signature.getInstance(PluginTrustVerifier.SUPPORTED_ALGORITHM)
        signer.initSign(keyPair.private)
        signer.update(PluginTrustVerifier.buildCanonicalSigningPayload("ir.test.signed", "1.2.0", checksum))
        val sigB64 = MeshCrypto.encodeBase64(signer.sign())

        val signedManifest = PeykPluginManifest(
            schemaVersion = 2,
            pluginId = "ir.test.signed",
            name = "امضاشده",
            version = "1.2.0",
            author = "توسعه‌دهنده",
            publisher = PluginPublisherInfo(id = "dev.one", name = "Dev One", publicKeyBase64 = pubB64),
            signature = PluginSignatureInfo(algorithm = "SHA256withECDSA", valueBase64 = sigB64)
        )

        val officialEval = PluginTrustVerifier.evaluate(signedManifest, checksum, isOfficialVerified = true)
        assertEquals(PluginTrustTier.OFFICIAL, officialEval.tier)
        assertTrue(officialEval.isTrusted)

        val signedEval = PluginTrustVerifier.evaluate(signedManifest, checksum, isOfficialVerified = false)
        assertEquals(PluginTrustTier.SIGNED, signedEval.tier)
        assertFalse(signedEval.isTrusted)
        assertTrue(signedEval.isSignatureValid)

        val tamperedEval = PluginTrustVerifier.evaluate(signedManifest, "f".repeat(64), isOfficialVerified = false)
        assertEquals(PluginTrustTier.UNVERIFIED, tamperedEval.tier)
        assertFalse(tamperedEval.isTrusted)
        assertFalse(tamperedEval.isSignatureValid)

        val unsignedManifest = signedManifest.copy(publisher = null, signature = null)
        val unsignedEval = PluginTrustVerifier.evaluate(unsignedManifest, checksum, isOfficialVerified = false)
        assertEquals(PluginTrustTier.UNVERIFIED, unsignedEval.tier)
    }

    @Test
    fun manifestV2_validatesEventsSessionBoundsAndIntentKinds() {
        val validV2 = """
            {
              "schemaVersion": 2,
              "pluginId": "ir.test.v2",
              "name": "افزونه نسخه ۲",
              "version": "2.0.0",
              "author": "آزمایش",
              "minPeykApiVersion": 2,
              "runtime": "web",
              "entryPoint": "index.html",
              "capabilities": ["storage.private", "sessions.collaborate", "events.subscribe", "intents.send"],
              "events": ["chat.message.received", "plugin.session.updated"],
              "session": { "supported": true, "minParticipants": 2, "maxParticipants": 12 },
              "contributions": { "groupTools": ["ابزار تست"], "intentKinds": ["task", "event"] }
            }
        """.trimIndent()
        val okZip = createZip(
            "v2_ok.peykplugin",
            mapOf(
                "manifest.json" to validV2.toByteArray(),
                "index.html" to "<html><body>ok</body></html>".toByteArray()
            )
        )
        val validated = PluginArchiveSecurity.extractAndValidateArchive(okZip, File(tempDir, "out_v2_ok"))
        assertEquals(2, validated.manifest.schemaVersion)
        assertEquals(2, validated.manifest.events.size)
        assertTrue(validated.manifest.session?.supported == true)

        val badEvent = validV2.replace("chat.message.received", "os.root.access")
        val badEventZip = createZip(
            "v2_bad_event.peykplugin",
            mapOf("manifest.json" to badEvent.toByteArray(), "index.html" to "<html></html>".toByteArray())
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(badEventZip, File(tempDir, "out_bad_ev"))
            fail("Expected unsupported event type rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val badSession = validV2.replace("\"minParticipants\": 2, \"maxParticipants\": 12", "\"minParticipants\": 10, \"maxParticipants\": 2")
        val badSessionZip = createZip(
            "v2_bad_session.peykplugin",
            mapOf("manifest.json" to badSession.toByteArray(), "index.html" to "<html></html>".toByteArray())
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(badSessionZip, File(tempDir, "out_bad_ses"))
            fail("Expected invalid session bounds rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val badIntent = validV2.replace("\"event\"", "\"shell_exec\"")
        val badIntentZip = createZip(
            "v2_bad_intent.peykplugin",
            mapOf("manifest.json" to badIntent.toByteArray(), "index.html" to "<html></html>".toByteArray())
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(badIntentZip, File(tempDir, "out_bad_int"))
            fail("Expected invalid intent kind rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }
    }

    @Test
    fun scopedPermissions_fullRevocationStaysEmptyAndRestrictsChatScope() = runTest {
        val pm = PluginPermissionManager(scopeGrantDao = db.pluginScopeGrantDao())
        val plugin = InstalledPluginEntity(
            pluginId = "ir.test.perm",
            name = "مجوز",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "abc",
            capabilitiesCsv = PluginPermissionManager.toCsv(
                listOf(PluginCapability.STORAGE_PRIVATE, PluginCapability.FILES_EXPORT)
            ),
            isEnabled = true
        )

        pm.revokeCapabilityInScope(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY, PluginCapability.FILES_EXPORT)
        assertFalse(pm.hasCapabilityInScope(plugin, PluginCapability.FILES_EXPORT, "chat:grp_1"))
        assertTrue(pm.hasCapabilityInScope(plugin, PluginCapability.STORAGE_PRIVATE, "chat:grp_1"))

        pm.revokeCapabilityInScope(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY, PluginCapability.STORAGE_PRIVATE)
        val eff = pm.getEffectiveCapabilities(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY)
        assertTrue(eff.isEmpty())

        pm.grantCapabilityInScope(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY, PluginCapability.STORAGE_PRIVATE)
        assertEquals(
            setOf(PluginCapability.STORAGE_PRIVATE),
            pm.getEffectiveCapabilities(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY)
        )
    }

    @Test
    fun sessionManager_hostAuthoritativeDedupStaleRejectResyncAndEnd() = runTest {
        val sent = mutableListOf<P2pPacket>()
        val errorLogs = PluginErrorLogRepository(db.pluginErrorLogDao())
        val manager = PluginSessionManager(
            sessionDao = db.pluginSessionDao(),
            errorLogRepository = errorLogs,
            localPeerIdProvider = { "host_1" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = { sent.add(it) }
        )

        val created = manager.createSession(
            pluginId = "ir.test.poll",
            pluginName = "نظرسنجی",
            chatId = "grp_100",
            title = "رای‌گیری",
            initialStateJson = """{"votes":0}"""
        )
        assertEquals("host_1", created.hostPeerId)
        assertEquals(1, created.stateVersion)
        assertTrue(sent.any { it is P2pPacket.PluginSessionInvite })

        // Guest joins
        manager.handleIncomingPacket(
            "peer_2",
            P2pPacket.PluginSessionJoin(
                sessionId = created.sessionId,
                pluginId = "ir.test.poll",
                peerId = "peer_2",
                peerName = "مهمان"
            )
        )
        val afterJoin = manager.getSession(created.sessionId)!!
        assertEquals(2, manager.decodeParticipants(afterJoin.participantsJson).size)

        // Duplicate seq action is ignored on second delivery
        val actionPacket = P2pPacket.PluginSessionAction(
            sessionId = created.sessionId,
            pluginId = "ir.test.poll",
            senderPeerId = "peer_2",
            senderName = "مهمان",
            seq = 1,
            actionType = "vote",
            payloadJson = """{"choice":"A"}"""
        )
        manager.handleIncomingPacket("peer_2", actionPacket)
        val seqAfterFirst = manager.getSession(created.sessionId)!!.lastSeqByPeerJson
        assertTrue(seqAfterFirst.contains("\"peer_2\":1"))

        manager.handleIncomingPacket("peer_2", actionPacket)
        val seqAfterDup = manager.getSession(created.sessionId)!!.lastSeqByPeerJson
        assertEquals(seqAfterFirst, seqAfterDup)

        // Host commits state version 2
        val committed = manager.commitHostState(created.sessionId, "ir.test.poll", """{"votes":1}""")
        assertNotNull(committed)
        assertEquals(2, committed!!.stateVersion)

        // Reconnect sync request from guest triggers authoritative state resend
        sent.clear()
        manager.handleIncomingPacket(
            "peer_2",
            P2pPacket.PluginSessionSyncRequest(
                sessionId = created.sessionId,
                pluginId = "ir.test.poll",
                requesterPeerId = "peer_2",
                knownVersion = 1
            )
        )
        assertTrue(sent.any { it is P2pPacket.PluginSessionState && it.version == 2 })

        // Guest-side manager rejects stale state version
        val guestManager = PluginSessionManager(
            localPeerIdProvider = { "peer_2" },
            localDisplayNameProvider = { "مهمان" },
            sendPacket = {}
        )
        guestManager.handleIncomingPacket(
            "host_1",
            P2pPacket.PluginSessionState(
                sessionId = "ps_guest",
                pluginId = "ir.test.poll",
                version = 3,
                hostPeerId = "host_1",
                stateJson = """{"votes":3}""",
                participantsJson = "[]"
            )
        )
        // Invite first so guest knows the session
        guestManager.handleIncomingPacket(
            "host_1",
            P2pPacket.PluginSessionInvite(
                sessionId = "ps_guest",
                pluginId = "ir.test.poll",
                pluginName = "نظرسنجی",
                chatId = "grp_100",
                title = "رای‌گیری",
                hostPeerId = "host_1",
                hostName = "میزبان",
                initialStateJson = """{"votes":0}"""
            )
        )
        guestManager.handleIncomingPacket(
            "host_1",
            P2pPacket.PluginSessionState(
                sessionId = "ps_guest",
                pluginId = "ir.test.poll",
                version = 4,
                hostPeerId = "host_1",
                stateJson = """{"votes":4}""",
                participantsJson = "[]"
            )
        )
        guestManager.handleIncomingPacket(
            "host_1",
            P2pPacket.PluginSessionState(
                sessionId = "ps_guest",
                pluginId = "ir.test.poll",
                version = 2,
                hostPeerId = "host_1",
                stateJson = """{"votes":2}""",
                participantsJson = "[]"
            )
        )
        assertEquals(4, guestManager.getSession("ps_guest")!!.stateVersion)
        assertEquals("""{"votes":4}""", guestManager.getSession("ps_guest")!!.stateJson)

        // End session saves summary
        val ended = manager.endSession(created.sessionId, "ir.test.poll", "نتیجه: گزینه A برنده شد")
        assertNotNull(ended)
        assertEquals("ENDED", ended!!.status)
        assertEquals("نتیجه: گزینه A برنده شد", ended.resultSummary)
    }

    @Test
    fun eventBusIntentBusTaskSchedulerAndIsolatedOrigin() = runTest {
        // 1. EventBus strict scoping & opt-in filter & bounded buffer
        val eventBus = PluginEventBus(maxBufferedEventsPerPlugin = 2)
        val subs = setOf(PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED)
        assertFalse(
            eventBus.publishToPlugin(
                "p1", subs, "chat_a",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_b")
            )
        )
        assertFalse(
            eventBus.publishToPlugin(
                "p1", subs, "chat_a",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.SESSION_ENDED, chatId = "chat_a")
            )
        )
        assertTrue(
            eventBus.publishToPlugin(
                "p1", subs, "chat_a",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":0}""")
            )
        )
        assertTrue(
            eventBus.publishToPlugin(
                "p1", subs, "chat_a",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":1}""")
            )
        )
        assertFalse(
            eventBus.publishToPlugin(
                "p1", subs, "chat_a",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":2}""")
            )
        )
        val drained = eventBus.drainEvents("p1", "chat_a", limit = 10)
        assertEquals(2, drained.size)
        assertEquals("""{"i":0}""", drained[0].payloadJson)
        assertEquals("""{"i":1}""", drained[1].payloadJson)

        // 2. IntentBus schema validation & confirmation gate
        val intentBus = PluginIntentBus()
        assertTrue(
            intentBus.requestUserConfirmation(
                PluginIntentEnvelope(kind = "invalid_kind", sourcePluginId = "p1", payloadJson = "{}")
            ).isFailure
        )
        val validIntent = PluginIntentEnvelope(
            kind = PluginStandardIntentKinds.TASK,
            sourcePluginId = "p1",
            title = "لیست خرید",
            payloadJson = """{"items":["نان","شیر"]}"""
        )
        val intentId = intentBus.requestUserConfirmation(validIntent).getOrThrow()
        assertTrue(intentBus.consumeInboxForPlugin("p2").isEmpty())
        assertNotNull(intentBus.approvePendingIntent(intentId, "p2"))
        assertEquals(1, intentBus.consumeInboxForPlugin("p2").size)

        // 3. TaskScheduler dedup, max pending limit, backoff & FAILED status
        val scheduler = PluginTaskScheduler(db.pluginTaskDao(), PluginErrorLogRepository(db.pluginErrorLogDao()))
        val t1 = scheduler.scheduleTask("p1", "c1", "reminder", "k_dup", "{}", 1000L, maxAttempts = 2).getOrThrow()
        val t1Dup = scheduler.scheduleTask("p1", "c1", "reminder", "k_dup", "{}", 1000L, maxAttempts = 2).getOrThrow()
        assertEquals(t1.taskId, t1Dup.taskId)

        assertTrue(
            scheduler.scheduleTask("p1", "c1", "reminder", "k2", "{}", 1000L, maxPendingLimit = 1).isFailure
        )

        val now = System.currentTimeMillis() + 5_000L
        assertEquals(0, scheduler.processDueTasks(now) { Result.failure(IllegalStateException("boom")) })
        val afterFirstFail = scheduler.getTasksForPlugin("p1").first()
        assertEquals(1, afterFirstFail.attempts)
        assertEquals("PENDING", afterFirstFail.status)
        assertTrue(afterFirstFail.scheduledAt > now)

        scheduler.processDueTasks(afterFirstFail.scheduledAt + 1_000L) { Result.failure(IllegalStateException("boom2")) }
        val afterSecondFail = scheduler.getTasksForPlugin("p1").first()
        assertEquals("FAILED", afterSecondFail.status)

        // 4. Isolated origin labels are distinct & DNS-safe
        val labelA = PluginWebViewRuntime.buildIsolatedOriginLabel("ir.peyk.building")
        val labelB = PluginWebViewRuntime.buildIsolatedOriginLabel("ir.peyk.other")
        assertNotEquals(labelA, labelB)
        assertTrue(labelA.matches(Regex("^[a-z0-9-]+$")))
        assertTrue(labelB.matches(Regex("^[a-z0-9-]+$")))
    }

    @Test
    fun dismissedRoomTombstone_blocksReturnUntilExplicitRejoin_andLeavePacketRoundTrips() = runTest {
        val repo = ChatRepository(
            context = context,
            chatDao = db.chatDao(),
            groupMemberDao = db.groupMemberDao(),
            messageDao = db.messageDao(),
            callLogDao = db.callLogDao(),
            groupBotDao = db.groupBotDao(),
            dismissedRoomDao = db.dismissedRoomDao(),
            chatPluginConfigDao = db.chatPluginConfigDao(),
            pluginSessionDao = db.pluginSessionDao()
        )
        db.chatDao().upsertChat(
            PeerChatEntity(
                peerId = "ch_news_1",
                displayName = "کانال اخبار",
                chatType = ChatType.CHANNEL,
                inviteLink = "peyk.offline/ch_news_1"
            )
        )
        repo.deleteRoom("ch_news_1", markDismissed = true)
        assertTrue(repo.isRoomDismissed("ch_news_1"))
        assertNull(db.chatDao().getChat("ch_news_1"))

        repo.clearRoomDismissed("ch_news_1")
        assertFalse(repo.isRoomDismissed("ch_news_1"))

        // Leave packet serializes cleanly
        val leavePacket = P2pPacket.GroupMemberAction(
            chatId = "grp_team",
            action = "LEAVE",
            targetId = "peer_me",
            targetName = "من",
            senderPeerId = "peer_me"
        )
        val decoded = P2pJson.decodePacket(P2pJson.encodePacket(leavePacket)) as P2pPacket.GroupMemberAction
        assertEquals("LEAVE", decoded.action)
        assertEquals("peer_me", decoded.targetId)
    }

    @Test
    fun migration8To9_preservesDataAndCreatesV2Tables() {
        val dbName = "migration_8_9_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `messages` (`id` TEXT NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL(
                        """
                        CREATE TABLE `installed_plugins` (
                          `pluginId` TEXT NOT NULL,
                          `name` TEXT NOT NULL,
                          `isOfficial` INTEGER NOT NULL,
                          PRIMARY KEY(`pluginId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL("INSERT INTO `installed_plugins` (`pluginId`,`name`,`isOfficial`) VALUES ('ir.peyk.building','مدیریت ساختمان',1)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = factory.create(config)
        val rawDb = helper.writableDatabase
        PeykDatabase.MIGRATION_8_9.migrate(rawDb)

        rawDb.query("SELECT trustTier FROM installed_plugins WHERE pluginId='ir.peyk.building'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("OFFICIAL", c.getString(0))
        }
        rawDb.query(
            "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('dismissed_rooms','plugin_scope_grants','chat_plugin_configs','plugin_sessions','plugin_error_logs','plugin_tasks')"
        ).use { c ->
            assertEquals(6, c.count)
        }
        helper.close()
        context.deleteDatabase(dbName)
    }
}
