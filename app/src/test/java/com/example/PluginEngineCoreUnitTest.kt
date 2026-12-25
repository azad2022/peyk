package com.example

import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.mesh.MeshCrypto
import com.example.plugins.PeykPluginManifest
import com.example.plugins.PluginArchiveSecurity
import com.example.plugins.PluginEventBus
import com.example.plugins.PluginEventEnvelope
import com.example.plugins.PluginIntentBus
import com.example.plugins.PluginIntentEnvelope
import com.example.plugins.PluginPublisherInfo
import com.example.plugins.PluginSecurityException
import com.example.plugins.PluginSessionManager
import com.example.plugins.PluginSignatureInfo
import com.example.plugins.PluginStandardEventTypes
import com.example.plugins.PluginStandardIntentKinds
import com.example.plugins.PluginTrustTier
import com.example.plugins.PluginTrustVerifier
import com.example.plugins.PluginWebViewRuntime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginEngineCoreUnitTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = kotlin.io.path.createTempDirectory("peyk_plugin_core_").toFile()
    }

    @After
    fun tearDown() {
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
    fun trustVerifier_officialSignedTamperedAndUnsigned() {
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

        assertEquals(PluginTrustTier.OFFICIAL, PluginTrustVerifier.evaluate(signedManifest, checksum, true).tier)
        assertEquals(PluginTrustTier.SIGNED, PluginTrustVerifier.evaluate(signedManifest, checksum, false).tier)
        assertEquals(PluginTrustTier.UNVERIFIED, PluginTrustVerifier.evaluate(signedManifest, "f".repeat(64), false).tier)
        assertEquals(
            PluginTrustTier.UNVERIFIED,
            PluginTrustVerifier.evaluate(signedManifest.copy(publisher = null, signature = null), checksum, false).tier
        )
    }

    @Test
    fun manifestV2_validationRejectsInvalidEventsSessionAndIntent() {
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

        val okZip = createZip("v2_ok.peykplugin", mapOf("manifest.json" to validV2.toByteArray(), "index.html" to "<html></html>".toByteArray()))
        val validated = PluginArchiveSecurity.extractAndValidateArchive(okZip, File(tempDir, "out_ok"))
        assertEquals(2, validated.manifest.schemaVersion)
        assertTrue(validated.manifest.session?.supported == true)

        listOf(
            "bad_event" to validV2.replace("chat.message.received", "os.root.access"),
            "bad_session" to validV2.replace("\"minParticipants\": 2, \"maxParticipants\": 12", "\"minParticipants\": 10, \"maxParticipants\": 2"),
            "bad_intent" to validV2.replace("\"event\"", "\"shell_exec\"")
        ).forEach { (name, manifestJson) ->
            val badZip = createZip("$name.peykplugin", mapOf("manifest.json" to manifestJson.toByteArray(), "index.html" to "<html></html>".toByteArray()))
            try {
                PluginArchiveSecurity.extractAndValidateArchive(badZip, File(tempDir, "out_$name"))
                fail("Expected PluginSecurityException for $name")
            } catch (_: PluginSecurityException) {
                // expected
            }
        }
    }

    @Test
    fun sessionManager_hostAuthoritativeDedupStaleRejectAndResync() = runTest {
        val sent = mutableListOf<P2pPacket>()
        val host = PluginSessionManager(
            localPeerIdProvider = { "host_1" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = { sent.add(it) }
        )

        val created = host.createSession("ir.test.poll", "نظرسنجی", "grp_100", "رای‌گیری", """{"votes":0}""")
        assertEquals(1, created.stateVersion)

        host.handleIncomingPacket("peer_2", P2pPacket.PluginSessionJoin(created.sessionId, "ir.test.poll", "peer_2", "مهمان"))
        assertEquals(2, host.decodeParticipants(host.getSession(created.sessionId)!!.participantsJson).size)

        val action = P2pPacket.PluginSessionAction(created.sessionId, "ir.test.poll", "peer_2", "مهمان", seq = 1, actionType = "vote", payloadJson = """{"choice":"A"}""")
        host.handleIncomingPacket("peer_2", action)
        val seqAfterFirst = host.getSession(created.sessionId)!!.lastSeqByPeerJson
        host.handleIncomingPacket("peer_2", action)
        assertEquals(seqAfterFirst, host.getSession(created.sessionId)!!.lastSeqByPeerJson)

        val committed = host.commitHostState(created.sessionId, "ir.test.poll", """{"votes":1}""")
        assertEquals(2, committed!!.stateVersion)

        sent.clear()
        host.handleIncomingPacket("peer_2", P2pPacket.PluginSessionSyncRequest(created.sessionId, "ir.test.poll", "peer_2", knownVersion = 1))
        assertTrue(sent.any { it is P2pPacket.PluginSessionState && it.version == 2 })

        val guest = PluginSessionManager(localPeerIdProvider = { "peer_2" }, localDisplayNameProvider = { "مهمان" }, sendPacket = {})
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionInvite("ps_g", "ir.test.poll", "نظرسنجی", "grp_100", "رای‌گیری", "host_1", "میزبان", initialStateJson = """{"votes":0}"""))
        assertEquals("INVITED", guest.getSession("ps_g")!!.status)
        assertNotNull(guest.acceptInvite("ps_g", "ir.test.poll", expectedChatId = "grp_100"))
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionState("ps_g", "ir.test.poll", 4, "host_1", """{"votes":4}""", "[]"))
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionState("ps_g", "ir.test.poll", 2, "host_1", """{"votes":2}""", "[]"))
        assertEquals(4, guest.getSession("ps_g")!!.stateVersion)

        val ended = host.endSession(created.sessionId, "ir.test.poll", "نتیجه نهایی")
        assertEquals("ENDED", ended!!.status)
    }

    @Test
    fun eventBusIntentBusIsolatedOriginAndPackets() {
        val bus = PluginEventBus(maxBufferedEventsPerPlugin = 2)
        val subs = setOf(PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED)
        assertFalse(bus.publishToPlugin("p1", subs, "chat_a", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_b")))
        assertFalse(bus.publishToPlugin("p1", subs, "chat_a", PluginEventEnvelope(eventType = PluginStandardEventTypes.SESSION_ENDED, chatId = "chat_a")))
        // Explicit backpressure: first 2 succeed, 3rd is explicitly rejected instead of silently evicting
        assertTrue(bus.publishToPlugin("p1", subs, "chat_a", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":0}""")))
        assertTrue(bus.publishToPlugin("p1", subs, "chat_a", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":1}""")))
        assertFalse(bus.publishToPlugin("p1", subs, "chat_a", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "chat_a", payloadJson = """{"i":2}""")))
        val drained = bus.drainEvents("p1", "chat_a", 10)
        assertEquals(listOf("""{"i":0}""", """{"i":1}"""), drained.map { it.payloadJson })
        assertEquals(1, bus.getDroppedEventCount("p1"))

        val intentBus = PluginIntentBus()
        assertTrue(intentBus.requestUserConfirmation(PluginIntentEnvelope(kind = "bad", sourcePluginId = "p1", payloadJson = "{}")).isFailure)
        val intentId = intentBus.requestUserConfirmation(PluginIntentEnvelope(kind = PluginStandardIntentKinds.TASK, sourcePluginId = "p1", payloadJson = """{"t":"x"}""")).getOrThrow()
        assertTrue(intentBus.consumeInboxForPlugin("p2").isEmpty())
        assertNotNull(intentBus.approvePendingIntent(intentId, "p2"))
        assertEquals(1, intentBus.consumeInboxForPlugin("p2").size)

        val labelA = PluginWebViewRuntime.buildIsolatedOriginLabel("ir.peyk.building")
        val labelB = PluginWebViewRuntime.buildIsolatedOriginLabel("ir.peyk.other")
        assertNotEquals(labelA, labelB)
        assertTrue(labelA.matches(Regex("^[a-z0-9-]+$")))

        val leave = P2pPacket.GroupMemberAction(
            chatId = "grp_1",
            targetId = "peer_me",
            targetName = "من",
            action = "LEAVE",
            senderPeerId = "peer_me"
        )
        val decoded = P2pJson.decodePacket(P2pJson.encodePacket(leave)) as P2pPacket.GroupMemberAction
        assertEquals("LEAVE", decoded.action)
    }

    @Test
    fun auditSafeguards_impersonationSeqRecoveryDrainActionsMaxParticipantsAndDismissedInvite() = runTest {
        val hostSent = mutableListOf<P2pPacket>()
        val host = PluginSessionManager(
            localPeerIdProvider = { "host_auth" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = { hostSent.add(it) }
        )

        val session = host.createSession(
            pluginId = "ir.test.board",
            pluginName = "تخته",
            chatId = "grp_sec",
            title = "جلسه",
            initialStateJson = """{"v":1}""",
            maxParticipants = 2
        )

        // Spoofed join packet tries to claim peer_victim while authenticated transport sender is peer_a
        host.handleIncomingPacket(
            senderPeerId = "peer_a",
            packet = P2pPacket.PluginSessionJoin(session.sessionId, "ir.test.board", peerId = "peer_victim", peerName = "A")
        )
        val participantsAfterA = host.decodeParticipants(host.getSession(session.sessionId)!!.participantsJson)
        assertEquals(2, participantsAfterA.size)
        assertTrue(participantsAfterA.any { it.peerId == "peer_a" })
        assertFalse(participantsAfterA.any { it.peerId == "peer_victim" })

        // maxParticipants = 2 must reject 3rd participant
        host.handleIncomingPacket(
            senderPeerId = "peer_b",
            packet = P2pPacket.PluginSessionJoin(session.sessionId, "ir.test.board", peerId = "peer_b", peerName = "B")
        )
        assertEquals(2, host.decodeParticipants(host.getSession(session.sessionId)!!.participantsJson).size)

        // Spoofed action packet tries to impersonate peer_victim; must be attributed to authenticated peer_a
        host.handleIncomingPacket(
            senderPeerId = "peer_a",
            packet = P2pPacket.PluginSessionAction(
                sessionId = session.sessionId,
                pluginId = "ir.test.board",
                senderPeerId = "peer_victim",
                senderName = "A",
                seq = 1,
                actionType = "draw",
                payloadJson = """{"x":10}"""
            )
        )
        val drained = host.drainPendingActions(session.sessionId, "ir.test.board", 10)
        assertEquals(1, drained.size)
        assertEquals("peer_a", drained.first().senderPeerId)
        assertTrue(host.drainPendingActions(session.sessionId, "ir.test.board", 10).isEmpty())

        // Spoofed leave packet from peer_b claiming host_auth must NOT remove host
        host.handleIncomingPacket(
            senderPeerId = "peer_b",
            packet = P2pPacket.PluginSessionLeave(session.sessionId, "ir.test.board", peerId = "host_auth")
        )
        assertTrue(host.decodeParticipants(host.getSession(session.sessionId)!!.participantsJson).any { it.peerId == "host_auth" })

        // Guest: impersonated state/end packets claiming hostPeerId="host_auth" from "attacker" must be rejected
        val guestSent = mutableListOf<P2pPacket>()
        val guest = PluginSessionManager(
            localPeerIdProvider = { "peer_a" },
            localDisplayNameProvider = { "A" },
            sendPacket = { guestSent.add(it) },
            isRoomDismissed = { chatId -> chatId == "grp_dismissed" }
        )
        guest.handleIncomingPacket(
            senderPeerId = "host_auth",
            packet = P2pPacket.PluginSessionInvite(
                sessionId = "ps_dismissed",
                pluginId = "ir.test.board",
                pluginName = "تخته",
                chatId = "grp_dismissed",
                title = "لغو‌شده",
                hostPeerId = "host_auth",
                hostName = "میزبان"
            )
        )
        assertEquals(null, guest.getSession("ps_dismissed"))

        guest.handleIncomingPacket(
            senderPeerId = "host_auth",
            packet = P2pPacket.PluginSessionInvite(
                sessionId = "ps_live",
                pluginId = "ir.test.board",
                pluginName = "تخته",
                chatId = "grp_sec",
                title = "جلسه",
                hostPeerId = "host_auth",
                hostName = "میزبان",
                initialStateJson = """{"v":1}"""
            )
        )
        assertEquals("INVITED", guest.getSession("ps_live")!!.status)
        assertNotNull(guest.acceptInvite("ps_live", "ir.test.board", expectedChatId = "grp_sec"))
        guest.handleIncomingPacket(
            senderPeerId = "attacker",
            packet = P2pPacket.PluginSessionState("ps_live", "ir.test.board", 99, "host_auth", """{"v":99}""", "[]")
        )
        assertEquals(1, guest.getSession("ps_live")!!.stateVersion)

        guest.handleIncomingPacket(
            senderPeerId = "attacker",
            packet = P2pPacket.PluginSessionEnd("ps_live", "ir.test.board", "host_auth", "fake", version = 100)
        )
        assertEquals("ACTIVE", guest.getSession("ps_live")!!.status)

        // Guest seq monotonicity across simulated restart
        guest.submitAction("ps_live", "ir.test.board", "tap", "{}")
        guest.submitAction("ps_live", "ir.test.board", "tap", "{}")
        val firstBatchSeqs = guestSent.filterIsInstance<P2pPacket.PluginSessionAction>().map { it.seq }
        assertEquals(listOf(1, 2), firstBatchSeqs)

        val persistedSnapshot = guest.getSession("ps_live")!!
        assertTrue(persistedSnapshot.lastSeqByPeerJson.contains("\"peer_a\":2"))
        val dbRow = java.util.concurrent.atomic.AtomicReference(persistedSnapshot)
        val fakeDao = object : com.example.data.local.PluginSessionDao {
            override fun observeAllSessions() = kotlinx.coroutines.flow.flowOf(listOfNotNull(dbRow.get()))
            override fun observeActiveSessions() = kotlinx.coroutines.flow.flowOf(listOfNotNull(dbRow.get()).filter { it.status == "ACTIVE" })
            override suspend fun getActiveSessions() = listOfNotNull(dbRow.get()).filter { it.status == "ACTIVE" }
            override fun observeSessionsForChat(chatId: String) = kotlinx.coroutines.flow.flowOf(listOfNotNull(dbRow.get()).filter { it.chatId == chatId })
            override suspend fun getSessionsForPlugin(pluginId: String) = listOfNotNull(dbRow.get()).filter { it.pluginId == pluginId }
            override suspend fun getSession(sessionId: String) = dbRow.get()?.takeIf { it.sessionId == sessionId }
            override fun observeSession(sessionId: String) = kotlinx.coroutines.flow.flowOf(dbRow.get()?.takeIf { it.sessionId == sessionId })
            override suspend fun upsertSession(session: com.example.data.local.PluginSessionEntity) { dbRow.set(session) }
            override suspend fun deleteSession(sessionId: String) { if (dbRow.get()?.sessionId == sessionId) dbRow.set(null) }
            override suspend fun clearForPlugin(pluginId: String) { if (dbRow.get()?.pluginId == pluginId) dbRow.set(null) }
            override suspend fun clearForChat(chatId: String) { if (dbRow.get()?.chatId == chatId) dbRow.set(null) }
            override suspend fun clearAll() { dbRow.set(null) }
        }
        val restartedSent = mutableListOf<P2pPacket>()
        val guestRestarted = PluginSessionManager(
            sessionDao = fakeDao,
            localPeerIdProvider = { "peer_a" },
            localDisplayNameProvider = { "A" },
            sendPacket = { restartedSent.add(it) }
        )
        guestRestarted.submitAction("ps_live", "ir.test.board", "tap", "{}")
        val seqAfterRestart = restartedSent.filterIsInstance<P2pPacket.PluginSessionAction>().single().seq
        assertEquals(3, seqAfterRestart)
        // Confirm real host state update and end succeed
        guest.handleIncomingPacket(
            senderPeerId = "host_auth",
            packet = P2pPacket.PluginSessionState("ps_live", "ir.test.board", 2, "host_auth", """{"v":2}""", "[]")
        )
        assertEquals(2, guest.getSession("ps_live")!!.stateVersion)
        guest.handleIncomingPacket(
            senderPeerId = "host_auth",
            packet = P2pPacket.PluginSessionEnd("ps_live", "ir.test.board", "host_auth", "تمام")
        )
        assertEquals("ENDED", guest.getSession("ps_live")!!.status)
        // Ended session bumps version monotonically and ignores further state updates
        guest.handleIncomingPacket(
            senderPeerId = "host_auth",
            packet = P2pPacket.PluginSessionState("ps_live", "ir.test.board", 3, "host_auth", """{"v":3}""", "[]")
        )
        assertEquals(3, guest.getSession("ps_live")!!.stateVersion)
        assertEquals("""{"v":2}""", guest.getSession("ps_live")!!.stateJson)
    }

    @Test
    fun auditSafeguards_personalEventIsolationSelfIntentBlockAndCardPacket() {
        // Personal scope must reject chat-scoped events completely
        val bus = PluginEventBus()
        val subs = setOf(PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, PluginStandardEventTypes.PEER_CONNECTED)
        assertFalse(bus.publishToPlugin("p1", subs, null, PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "grp_private", payloadJson = """{"secret":true}""")))
        assertTrue(bus.publishToPlugin("p1", subs, null, PluginEventEnvelope(eventType = PluginStandardEventTypes.PEER_CONNECTED, chatId = null, payloadJson = """{"ok":true}""")))
        val personalEvents = bus.drainEvents("p1", scopeChatId = null, limit = 10)
        assertEquals(1, personalEvents.size)
        assertEquals(PluginStandardEventTypes.PEER_CONNECTED, personalEvents.first().eventType)

        // Self-targeted intents must be rejected both on request and on approval
        val intentBus = PluginIntentBus()
        assertTrue(
            intentBus.requestUserConfirmation(
                PluginIntentEnvelope(
                    kind = PluginStandardIntentKinds.TASK,
                    sourcePluginId = "p1",
                    targetPluginId = "p1",
                    payloadJson = "{}"
                )
            ).isFailure
        )
        val intentId = intentBus.requestUserConfirmation(
            PluginIntentEnvelope(
                kind = PluginStandardIntentKinds.TASK,
                sourcePluginId = "p1",
                payloadJson = "{}"
            )
        ).getOrThrow()
        assertEquals(null, intentBus.approvePendingIntent(intentId, "p1"))
        assertNotNull(intentBus.approvePendingIntent(intentId, "p2"))
        intentBus.clearForPlugin("p2")
        assertTrue(intentBus.consumeInboxForPlugin("p2").isEmpty())

        // 1-to-1 plugin card packet round-trips cleanly
        val cardPacket = P2pPacket.TextMessage(
            messageId = "m_card_1",
            senderName = "A",
            content = "کارت نظرسنجی",
            pluginCardJson = """{"pluginId":"ir.test.poll","pluginName":"نظرسنجی","title":"سوال"}""",
            timestamp = 1_700_000_000_000L
        )
        val decodedCard = P2pJson.decodePacket(P2pJson.encodePacket(cardPacket)) as P2pPacket.TextMessage
        assertEquals(cardPacket.pluginCardJson, decodedCard.pluginCardJson)
    }
}
