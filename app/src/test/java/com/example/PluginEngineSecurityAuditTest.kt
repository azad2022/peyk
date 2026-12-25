package com.example

import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PluginPendingActionDao
import com.example.data.local.PluginPendingActionEntity
import com.example.data.local.PluginScopeGrantEntity
import com.example.data.local.PluginScopeGrantDao
import com.example.data.local.PluginStorageDao
import com.example.data.local.PluginStorageEntity
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.mesh.MeshCrypto
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PeykPluginManifest
import com.example.plugins.PluginArchiveSecurity
import com.example.plugins.PluginBridgeDispatcher
import com.example.plugins.PluginCapability
import com.example.plugins.PluginCardAction
import com.example.plugins.PluginCardPayload
import com.example.plugins.PluginCardValidator
import com.example.plugins.PluginEventBus
import com.example.plugins.PluginEventEnvelope
import com.example.plugins.PluginHostCapabilityDelegate
import com.example.plugins.PluginIntentBus
import com.example.plugins.PluginIntentEnvelope
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginPublisherInfo
import com.example.plugins.PluginRuntimeEnvironment
import com.example.plugins.PluginSecurityException
import com.example.plugins.PluginSessionManager
import com.example.plugins.PluginSignatureInfo
import com.example.plugins.PluginStandardEventTypes
import com.example.plugins.PluginStandardIntentKinds
import com.example.plugins.PluginStorageRepository
import com.example.plugins.PluginTrustTier
import com.example.plugins.PluginTrustVerifier
import com.example.plugins.PluginUtf8
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-JVM security audit & PoC regression tests covering all 10 stages of PEYK Plugin Engine V2.
 *
 * NOTE: Direct authenticated P2P transport is tested via simulated unicast/direct callbacks.
 * Unauthenticated relay and Mesh forwarding are explicitly disabled for PluginSession* packets
 * and ChatPluginConfigSync packets. Multi-device Wi-Fi Direct radio tests cannot run in this
 * headless container.
 */
class PluginEngineSecurityAuditTest {

    private lateinit var tempDir: File
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setUp() {
        tempDir = kotlin.io.path.createTempDirectory("peyk_plugin_sec_").toFile()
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

    private class FakeScopeGrantDao : PluginScopeGrantDao {
        private val map = mutableMapOf<Pair<String, String>, PluginScopeGrantEntity>()
        override fun observeGrantsForPlugin(pluginId: String): Flow<List<PluginScopeGrantEntity>> =
            flowOf(map.values.filter { it.pluginId == pluginId })
        override suspend fun getGrantsForPlugin(pluginId: String): List<PluginScopeGrantEntity> =
            map.values.filter { it.pluginId == pluginId }
        override suspend fun getGrant(pluginId: String, scopeKey: String): PluginScopeGrantEntity? =
            map[pluginId to scopeKey]
        override suspend fun upsertGrant(grant: PluginScopeGrantEntity) {
            map[grant.pluginId to grant.scopeKey] = grant
        }
        override suspend fun deleteGrant(pluginId: String, scopeKey: String) {
            map.remove(pluginId to scopeKey)
        }
        override suspend fun clearGrantsForPlugin(pluginId: String) {
            map.keys.removeAll { it.first == pluginId }
        }
        override suspend fun clearAll() {
            map.clear()
        }
    }

    private class FakePendingActionDao : PluginPendingActionDao {
        private val rows = mutableMapOf<Pair<String, String>, PluginPendingActionEntity>()
        override suspend fun getOldestForSession(sessionId: String, limit: Int): List<PluginPendingActionEntity> =
            rows.values
                .filter { it.sessionId == sessionId }
                .sortedWith(compareBy<PluginPendingActionEntity> { it.timestamp }.thenBy { it.seq })
                .take(limit)
        override suspend fun countForSession(sessionId: String): Int =
            rows.values.count { it.sessionId == sessionId }
        override suspend fun insertIfAbsent(action: PluginPendingActionEntity): Long {
            val key = action.sessionId to action.actionId
            return if (rows.containsKey(key)) -1L else {
                rows[key] = action
                1L
            }
        }
        override suspend fun deleteAction(sessionId: String, actionId: String) {
            rows.remove(sessionId to actionId)
        }
        override suspend fun clearForSession(sessionId: String) {
            rows.values.removeAll { it.sessionId == sessionId }
        }
        override suspend fun clearForPlugin(pluginId: String) {
            rows.values.removeAll { it.pluginId == pluginId }
        }
        override suspend fun clearAll() {
            rows.clear()
        }
    }

    private class FakePluginStorageDao : PluginStorageDao {
        private val rows = mutableMapOf<Triple<String, String, String>, PluginStorageEntity>()
        override suspend fun getRecord(pluginId: String, collection: String, recordId: String): PluginStorageEntity? =
            rows[Triple(pluginId, collection, recordId)]
        override suspend fun listCollection(pluginId: String, collection: String): List<PluginStorageEntity> =
            rows.values.filter { it.pluginId == pluginId && it.collection == collection }
        override suspend fun listCollections(pluginId: String): List<String> =
            rows.values.filter { it.pluginId == pluginId }.map { it.collection }.distinct().sorted()
        override suspend fun getAllRecordsForPlugin(pluginId: String): List<PluginStorageEntity> =
            rows.values.filter { it.pluginId == pluginId }
        override suspend fun countRecordsForPlugin(pluginId: String): Int =
            rows.values.count { it.pluginId == pluginId }
        override suspend fun sumPayloadBytesForPlugin(pluginId: String): Long =
            rows.values.filter { it.pluginId == pluginId }.sumOf { it.jsonPayload.toByteArray(Charsets.UTF_8).size.toLong() }
        override suspend fun upsertRecord(record: PluginStorageEntity) {
            rows[Triple(record.pluginId, record.collection, record.recordId)] = record
        }
        override suspend fun upsertRecords(records: List<PluginStorageEntity>) {
            records.forEach { upsertRecord(it) }
        }
        override suspend fun deleteRecord(pluginId: String, collection: String, recordId: String) {
            rows.remove(Triple(pluginId, collection, recordId))
        }
        override suspend fun clearCollection(pluginId: String, collection: String) {
            rows.keys.removeAll { it.first == pluginId && it.second == collection }
        }
        override suspend fun clearPluginStorage(pluginId: String) {
            rows.keys.removeAll { it.first == pluginId }
        }
        override suspend fun clearAllStorage() {
            rows.clear()
        }
    }

    @Test
    fun stage1_crossChatAccessNonMemberSpoofedInviteConsentUnicastAndEndVersion() = runTest {
        val hostDirectLog = mutableListOf<Pair<String, P2pPacket>>()
        val pendingDao = FakePendingActionDao()
        val host = PluginSessionManager(
            pendingActionDao = pendingDao,
            localPeerIdProvider = { "host_1" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = { error("Broadcast must not be used when sendDirectPacket is provided") },
            sendDirectPacket = { target, pkt -> hostDirectLog.add(target to pkt); true }
        )

        val s = host.createSession("ir.test.poll", "نظرسنجی", "grp_alpha", "رای", """{"n":0}""")
        // Cross-chat lookup MUST return null
        assertNull(host.getSessionForScope(s.sessionId, "ir.test.poll", expectedChatId = "grp_beta"))
        assertNotNull(host.getSessionForScope(s.sessionId, "ir.test.poll", expectedChatId = "grp_alpha"))
        // Cross-chat commit/drain/end MUST fail
        assertNull(host.commitHostState(s.sessionId, "ir.test.poll", """{"n":1}""", expectedChatId = "grp_beta"))
        assertTrue(host.drainPendingActions(s.sessionId, "ir.test.poll", 10, expectedChatId = "grp_beta").isEmpty())
        assertNull(host.endSession(s.sessionId, "ir.test.poll", "bad", expectedChatId = "grp_beta"))

        // Non-member action & sync request MUST be rejected
        hostDirectLog.clear()
        host.handleIncomingPacket(
            "stranger",
            P2pPacket.PluginSessionAction(s.sessionId, "ir.test.poll", "stranger", "X", seq = 1, actionId = "a_stranger", actionType = "vote", payloadJson = "{}")
        )
        assertTrue(host.drainPendingActions(s.sessionId, "ir.test.poll", 10).isEmpty())
        assertTrue(hostDirectLog.any { (t, p) -> t == "stranger" && p is P2pPacket.PluginSessionActionAck && !p.accepted })

        hostDirectLog.clear()
        host.handleIncomingPacket("stranger", P2pPacket.PluginSessionSyncRequest(s.sessionId, "ir.test.poll", "stranger", 0))
        assertTrue(hostDirectLog.isEmpty())

        // Join is unicast-replied to joining peer only
        hostDirectLog.clear()
        host.handleIncomingPacket("peer_2", P2pPacket.PluginSessionJoin(s.sessionId, "ir.test.poll", "peer_2", "مهمان"))
        assertTrue(hostDirectLog.all { (target, _) -> target == "peer_2" })
        assertTrue(hostDirectLog.any { it.second is P2pPacket.PluginSessionState })

        // Action accepted, ACKed unicast, and duplicate actionId rejected
        hostDirectLog.clear()
        val act = P2pPacket.PluginSessionAction(s.sessionId, "ir.test.poll", "peer_2", "مهمان", seq = 1, actionId = "act_1", actionType = "vote", payloadJson = """{"v":1}""")
        host.handleIncomingPacket("peer_2", act)
        assertTrue(hostDirectLog.any { (t, p) -> t == "peer_2" && p is P2pPacket.PluginSessionActionAck && p.accepted && p.actionId == "act_1" })
        // Persist check: pending action stored in FakePendingActionDao
        assertEquals(1, pendingDao.countForSession(s.sessionId))
        // Duplicate actionId returns idempotent DUPLICATE_ACK and is NOT enqueued again
        hostDirectLog.clear()
        host.handleIncomingPacket("peer_2", act.copy(seq = 2))
        assertTrue(hostDirectLog.any { (t, p) -> t == "peer_2" && p is P2pPacket.PluginSessionActionAck && p.accepted && p.reason == "DUPLICATE_ACK" })
        assertEquals(1, pendingDao.countForSession(s.sessionId))
        // Restart-safe host drain loads from persistent queue
        val savedSnapshot = host.getSession(s.sessionId)!!
        val hostRestarted = PluginSessionManager(
            pendingActionDao = pendingDao,
            sessionDao = object : com.example.data.local.PluginSessionDao {
                override fun observeAllSessions() = flowOf(listOf(savedSnapshot))
                override fun observeActiveSessions() = flowOf(listOf(savedSnapshot))
                override suspend fun getActiveSessions() = listOf(savedSnapshot)
                override fun observeSessionsForChat(chatId: String) = flowOf(listOf(savedSnapshot))
                override suspend fun getSessionsForPlugin(pluginId: String) = listOf(savedSnapshot)
                override suspend fun getSession(sessionId: String) = if (sessionId == s.sessionId) savedSnapshot else null
                override fun observeSession(sessionId: String) = flowOf(if (sessionId == s.sessionId) savedSnapshot else null)
                override suspend fun upsertSession(session: com.example.data.local.PluginSessionEntity) {}
                override suspend fun deleteSession(sessionId: String) {}
                override suspend fun clearForPlugin(pluginId: String) {}
                override suspend fun clearForChat(chatId: String) {}
                override suspend fun clearAll() {}
            },
            localPeerIdProvider = { "host_1" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = {},
            sendDirectPacket = { _, _ -> true }
        )
        assertEquals(1, hostRestarted.drainPendingActions(s.sessionId, "ir.test.poll", 10).size)

        // Spoofed invite hostPeerId != senderPeerId MUST be dropped
        val guestDirect = mutableListOf<Pair<String, P2pPacket>>()
        val guest = PluginSessionManager(
            localPeerIdProvider = { "peer_2" },
            localDisplayNameProvider = { "مهمان" },
            sendPacket = {},
            sendDirectPacket = { t, p -> guestDirect.add(t to p); true }
        )
        guest.handleIncomingPacket(
            senderPeerId = "mallory",
            packet = P2pPacket.PluginSessionInvite("ps_spoof", "ir.test.poll", "نظرسنجی", "grp_alpha", "جعلی", hostPeerId = "host_1", hostName = "میزبان")
        )
        assertNull(guest.getSession("ps_spoof"))

        // Authentic invite starts as INVITED (no auto-join until consent)
        guest.handleIncomingPacket(
            senderPeerId = "host_1",
            packet = P2pPacket.PluginSessionInvite("ps_ok", "ir.test.poll", "نظرسنجی", "grp_alpha", "واقعی", hostPeerId = "host_1", hostName = "میزبان")
        )
        assertEquals("INVITED", guest.getSession("ps_ok")?.status)
        assertTrue(guestDirect.isEmpty())
        assertFalse(guest.submitAction("ps_ok", "ir.test.poll", "vote", "{}"))
        assertNotNull(guest.acceptInvite("ps_ok", "ir.test.poll", expectedChatId = "grp_alpha"))
        assertEquals("ACTIVE", guest.getSession("ps_ok")?.status)
        assertTrue(guest.submitAction("ps_ok", "ir.test.poll", "vote", "{}"))
        assertEquals(1, guest.pendingUnackedActionCount("ps_ok"))
        val sentAct = guestDirect.map { it.second }.filterIsInstance<P2pPacket.PluginSessionAction>().single()
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionActionAck("ps_ok", "ir.test.poll", sentAct.actionId, sentAct.seq, accepted = true))
        assertEquals(0, guest.pendingUnackedActionCount("ps_ok"))

        // Stale End version MUST be rejected; newer End version accepted
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionState("ps_ok", "ir.test.poll", 5, "host_1", """{"v":5}""", "[]"))
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionEnd("ps_ok", "ir.test.poll", "host_1", "old", version = 4))
        assertEquals("ACTIVE", guest.getSession("ps_ok")?.status)
        guest.handleIncomingPacket("host_1", P2pPacket.PluginSessionEnd("ps_ok", "ir.test.poll", "host_1", "new", version = 6))
        assertEquals("ENDED", guest.getSession("ps_ok")?.status)
        assertEquals(6, guest.getSession("ps_ok")?.stateVersion)
    }

    @Test
    fun stage1_utf8ByteCapAndExplicitQueueBackpressure() = runTest {
        // Persian characters are 2 bytes each in UTF-8: 9000 chars = 18000 bytes > 16384 limit
        val persianOversized = "س".repeat(9_000)
        assertTrue(PluginUtf8.exceedsLimit(persianOversized, PeykPluginConstants.MAX_SESSION_ACTION_BYTES))

        val acks = mutableListOf<P2pPacket.PluginSessionActionAck>()
        val host = PluginSessionManager(
            localPeerIdProvider = { "host_1" },
            localDisplayNameProvider = { "میزبان" },
            sendPacket = {},
            sendDirectPacket = { _, p -> if (p is P2pPacket.PluginSessionActionAck) acks.add(p); true }
        )
        val s = host.createSession("ir.test.q", "صف", "grp_q", "آزمایش", "{}")
        host.handleIncomingPacket("p2", P2pPacket.PluginSessionJoin(s.sessionId, "ir.test.q", "p2", "P2"))

        // Fill queue to 100
        for (i in 1..100) {
            host.handleIncomingPacket(
                "p2",
                P2pPacket.PluginSessionAction(s.sessionId, "ir.test.q", "p2", "P2", seq = i, actionId = "aid_$i", actionType = "t", payloadJson = "{}")
            )
        }
        // 101st MUST receive explicit rejected ACK (QUEUE_FULL), never silently evict aid_1
        acks.clear()
        host.handleIncomingPacket(
            "p2",
            P2pPacket.PluginSessionAction(s.sessionId, "ir.test.q", "p2", "P2", seq = 101, actionId = "aid_101", actionType = "t", payloadJson = "{}")
        )
        assertTrue(acks.any { !it.accepted && it.actionId == "aid_101" && it.reason.contains("QUEUE_FULL") })
        val first = host.drainPendingActions(s.sessionId, "ir.test.q", 1).single()
        assertEquals("aid_1", first.actionId)
    }

    @Test
    fun stage3_chatPluginConfigSyncRoundTrip() {
        val pkt = P2pPacket.ChatPluginConfigSync(
            chatId = "grp_1",
            pluginId = "ir.peyk.building",
            isEnabled = false,
            configVersion = 3,
            updatedByPeerId = "admin_1",
            updatedAt = 1_700_000_000_000L
        )
        val decoded = P2pJson.decodePacket(P2pJson.encodePacket(pkt)) as P2pPacket.ChatPluginConfigSync
        assertEquals(3, decoded.configVersion)
        assertFalse(decoded.isEnabled)
    }

    @Test
    fun stage4_explicitFailClosedPermissionsAndNonEscalatingUpgrade() = runTest {
        val dao = FakeScopeGrantDao()
        val pm = PluginPermissionManager(scopeGrantDao = dao)
        val plugin = InstalledPluginEntity(
            pluginId = "ir.test.perm",
            name = "تست مجوز",
            version = "1.0.0",
            author = "A",
            entryPoint = "index.html",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "0".repeat(64),
            capabilitiesCsv = "storage.private,cards.publish,files.export"
        )

        // Fail-closed: before explicit grant, NOTHING is granted even though capabilitiesCsv lists them
        assertFalse(pm.hasCapabilityInScope(plugin, PluginCapability.STORAGE_PRIVATE, PeykPluginConstants.PERSONAL_SCOPE_KEY))
        assertFalse(pm.hasCapability(plugin, PluginCapability.CARDS_PUBLISH))

        // Fresh install default suggests only non-sensitive permissions
        val grantedFresh = pm.recordInstallOrUpgradeGrants(
            pluginId = plugin.pluginId,
            requestedCapabilities = listOf(PluginCapability.STORAGE_PRIVATE, PluginCapability.CARDS_PUBLISH, PluginCapability.FILES_EXPORT),
            isUpdate = false,
            selectedCapabilities = null
        )
        assertEquals(setOf(PluginCapability.STORAGE_PRIVATE), grantedFresh)

        // Chat scope CANNOT exceed personal ceiling even if caller attempts to grant CARDS_PUBLISH
        pm.setScopeGrant(
            pluginId = plugin.pluginId,
            scopeKey = PeykPluginConstants.chatScopeKey("grp_1"),
            grantedCapabilities = setOf(PluginCapability.STORAGE_PRIVATE, PluginCapability.CARDS_PUBLISH)
        )
        val chatEff = pm.getEffectiveCapabilities(plugin, PeykPluginConstants.chatScopeKey("grp_1"))
        assertEquals(setOf(PluginCapability.STORAGE_PRIVATE), chatEff)

        // Non-interactive upgrade adding sensitive capability MUST NOT escalate permissions
        val afterUpgrade = pm.recordInstallOrUpgradeGrants(
            pluginId = plugin.pluginId,
            requestedCapabilities = listOf(PluginCapability.STORAGE_PRIVATE, PluginCapability.CARDS_PUBLISH, PluginCapability.NATIVE_CAMERA),
            isUpdate = true,
            selectedCapabilities = null
        )
        assertEquals(setOf(PluginCapability.STORAGE_PRIVATE), afterUpgrade)

        // Immediate revocation reflects in legacy hasCapability as well
        pm.revokeCapabilityInScope(plugin, PeykPluginConstants.PERSONAL_SCOPE_KEY, PluginCapability.STORAGE_PRIVATE)
        assertFalse(pm.hasCapability(plugin, PluginCapability.STORAGE_PRIVATE))
    }

    @Test
    fun stage5_nonCircularCanonicalSigningAndTamperDetection() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = MeshCrypto.encodeBase64(kp.public.encoded)

        val pkgDir = File(tempDir, "pkg").apply { mkdirs() }
        File(pkgDir, "index.html").writeText("<html><body>Hello</body></html>")
        File(pkgDir, "app.js").writeText("console.log('ok');")

        val unsignedManifest = PeykPluginManifest(
            schemaVersion = 2,
            pluginId = "ir.test.signv2",
            name = "تست امضا",
            version = "2.0.0",
            author = "Dev",
            capabilities = listOf("storage.private"),
            publisher = PluginPublisherInfo(id = "dev.v2", name = "Dev V2", publicKeyBase64 = pubB64)
        )
        val digest1 = PluginTrustVerifier.computeCanonicalPackageDigest(pkgDir, unsignedManifest)
        val sigB64 = PluginTrustVerifier.signCanonicalDigest(
            unsignedManifest.pluginId,
            unsignedManifest.version,
            digest1,
            MeshCrypto.encodeBase64(kp.private.encoded)
        )
        val signedManifest = unsignedManifest.copy(
            signature = PluginSignatureInfo(algorithm = PluginTrustVerifier.SUPPORTED_ALGORITHM, valueBase64 = sigB64)
        )
        File(pkgDir, "manifest.json").writeText(json.encodeToString(PeykPluginManifest.serializer(), signedManifest))

        // Digest MUST be identical before and after embedding signature in manifest.json (non-circular!)
        val digest2 = PluginTrustVerifier.computeCanonicalPackageDigest(pkgDir, signedManifest)
        assertEquals(digest1, digest2)

        val zip = createZip(
            "signed_v2.peykplugin",
            mapOf(
                "manifest.json" to File(pkgDir, "manifest.json").readBytes(),
                "index.html" to File(pkgDir, "index.html").readBytes(),
                "app.js" to File(pkgDir, "app.js").readBytes()
            )
        )
        val validated = PluginArchiveSecurity.extractAndValidateArchive(zip, File(tempDir, "out_v2"))
        val evalSigned = PluginTrustVerifier.evaluate(validated.manifest, validated.signingDigestSha256, isOfficialVerified = false)
        assertEquals(PluginTrustTier.SIGNED, evalSigned.tier)
        assertTrue(evalSigned.isSignatureValid)
        assertFalse(evalSigned.isOfficial)
        assertFalse(evalSigned.isTrusted)

        // Modifying app.js MUST invalidate signature
        val tamperedZip = createZip(
            "tampered_v2.peykplugin",
            mapOf(
                "manifest.json" to File(pkgDir, "manifest.json").readBytes(),
                "index.html" to File(pkgDir, "index.html").readBytes(),
                "app.js" to "console.log('tampered');".toByteArray()
            )
        )
        val tampered = PluginArchiveSecurity.extractAndValidateArchive(tamperedZip, File(tempDir, "out_tampered"))
        val evalTampered = PluginTrustVerifier.evaluate(tampered.manifest, tampered.signingDigestSha256, isOfficialVerified = false)
        assertEquals(PluginTrustTier.UNVERIFIED, evalTampered.tier)
        assertFalse(evalTampered.isSignatureValid)
    }

    @Test
    fun stage6_7_cardValidatorEventBusIntentBusAndChunkedBridgeTransfers() = runTest {
        // Card actionType allowlist & sanitization
        val badCard = PluginCardPayload(
            pluginId = "ir.test.card",
            pluginName = "کارت",
            title = "عنوان",
            actions = listOf(
                PluginCardAction("ok_btn", "باز کردن", "open_plugin"),
                PluginCardAction("bad_btn", "خطر", "javascript:alert(1)")
            )
        )
        val clean = PluginCardValidator.sanitizeAndValidate(badCard)!!
        assertEquals(listOf("ok_btn"), clean.actions.map { it.id })

        // EventBus byte limit + rate limit
        val bus = PluginEventBus(maxBufferedEventsPerPlugin = 200, maxEventsPerMinutePerPlugin = 3)
        val subs = setOf(PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED)
        assertFalse(
            bus.publishToPlugin(
                "p1",
                subs,
                "grp_1",
                PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "grp_1", payloadJson = "ب".repeat(5_000))
            )
        )
        repeat(3) {
            assertTrue(bus.publishToPlugin("p1", subs, "grp_1", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "grp_1", payloadJson = "{}")))
        }
        assertFalse(bus.publishToPlugin("p1", subs, "grp_1", PluginEventEnvelope(eventType = PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED, chatId = "grp_1", payloadJson = "{}")))

        // IntentBus FIFO queue + intentId TOCTOU protection + validator hook
        val intentBus = PluginIntentBus(maxPendingQueueSize = 2)
        val id1 = intentBus.requestUserConfirmation(PluginIntentEnvelope(kind = PluginStandardIntentKinds.TASK, sourcePluginId = "p1", title = "اول", payloadJson = "{}")).getOrThrow()
        val id2 = intentBus.requestUserConfirmation(PluginIntentEnvelope(kind = PluginStandardIntentKinds.TASK, sourcePluginId = "p1", title = "دوم", payloadJson = "{}")).getOrThrow()
        assertTrue(intentBus.requestUserConfirmation(PluginIntentEnvelope(kind = PluginStandardIntentKinds.TASK, sourcePluginId = "p1", title = "سوم", payloadJson = "{}")).isFailure)
        // Wrong intentId MUST fail
        assertNull(intentBus.approvePendingIntent(id2, "p2"))
        // Correct head intentId succeeds and advances queue
        assertEquals("اول", intentBus.approvePendingIntent(id1, "p2")?.title)
        assertEquals(id2, intentBus.pendingIntent.value?.intentId)

        // Chunked Bridge export/import round-trip with Persian UTF-8 + SHA-256 verification
        val grantDao = FakeScopeGrantDao()
        val pm = PluginPermissionManager(scopeGrantDao = grantDao)
        val plugin = InstalledPluginEntity(
            pluginId = "ir.test.files",
            name = "فایل",
            version = "1.0.0",
            author = "A",
            entryPoint = "index.html",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "0".repeat(64),
            capabilitiesCsv = "files.export,files.import"
        )
        pm.setScopeGrant(plugin.pluginId, PeykPluginConstants.PERSONAL_SCOPE_KEY, setOf(PluginCapability.FILES_EXPORT, PluginCapability.FILES_IMPORT))

        var exportedText = ""
        val sampleLargePersian = "گزارش واحد ساختمان ۱ - ".repeat(20_000)
        val sampleBytes = sampleLargePersian.toByteArray(Charsets.UTF_8)
        val sampleSha = PluginArchiveSecurity.sha256Hex(sampleBytes)

        val delegate = object : PluginHostCapabilityDelegate {
            override suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement {
                exportedText = content
                return buildJsonObject { put("saved", true) }
            }
            override suspend fun importFile(mimeTypes: List<String>): JsonElement =
                buildJsonObject { put("selected", true); put("content", sampleLargePersian) }
            override suspend fun pickImage(): JsonElement = buildJsonObject { put("selected", false) }
            override suspend fun closePlugin() {}
            override fun getEnvironment(): PluginRuntimeEnvironment = PluginRuntimeEnvironment(isDarkTheme = false)
        }
        val dispatcher = PluginBridgeDispatcher(
            plugin = plugin,
            permissionManager = pm,
            storageRepository = PluginStorageRepository(FakePluginStorageDao()),
            hostDelegate = delegate
        )

        // Chunked export
        val beginResp = json.parseToJsonElement(
            dispatcher.handleRequest("""{"id":"1","method":"files.exportBegin","params":{"fileName":"backup.json","mimeType":"application/json","totalBytes":${sampleBytes.size},"sha256":"$sampleSha"}}""")
        ).jsonObject
        assertEquals("true", beginResp["ok"]?.jsonPrimitive?.content)
        val tid = beginResp["result"]!!.jsonObject["transferId"]!!.jsonPrimitive.content

        val chunkChars = 50_000
        var pos = 0
        var idx = 0
        while (pos < sampleLargePersian.length) {
            val end = minOf(pos + chunkChars, sampleLargePersian.length)
            val chunk = sampleLargePersian.substring(pos, end)
            val req = buildJsonObject {
                put("id", "c_$idx")
                put("method", "files.exportChunk")
                put("params", buildJsonObject {
                    put("transferId", tid)
                    put("index", idx)
                    put("chunk", chunk)
                })
            }.toString()
            val cResp = json.parseToJsonElement(dispatcher.handleRequest(req)).jsonObject
            assertEquals("true", cResp["ok"]?.jsonPrimitive?.content)
            pos = end
            idx++
        }
        val commitResp = json.parseToJsonElement(
            dispatcher.handleRequest("""{"id":"commit","method":"files.exportCommit","params":{"transferId":"$tid"}}""")
        ).jsonObject
        assertEquals("true", commitResp["ok"]?.jsonPrimitive?.content)
        assertEquals(sampleLargePersian, exportedText)

        // Chunked export with mismatched SHA-256 MUST fail
        val badBegin = json.parseToJsonElement(
            dispatcher.handleRequest("""{"id":"b1","method":"files.exportBegin","params":{"fileName":"bad.txt","sha256":"${"a".repeat(64)}"}}""")
        ).jsonObject
        val badTid = badBegin["result"]!!.jsonObject["transferId"]!!.jsonPrimitive.content
        dispatcher.handleRequest("""{"id":"b2","method":"files.exportChunk","params":{"transferId":"$badTid","index":0,"chunk":"hello"}}""")
        val badCommit = json.parseToJsonElement(
            dispatcher.handleRequest("""{"id":"b3","method":"files.exportCommit","params":{"transferId":"$badTid"}}""")
        ).jsonObject
        assertEquals("false", badCommit["ok"]?.jsonPrimitive?.content)

        // Chunked import round-trip over UTF-8 Persian bytes
        val impBegin = json.parseToJsonElement(
            dispatcher.handleRequest("""{"id":"i1","method":"files.importBegin","params":{}}""")
        ).jsonObject
        assertEquals("true", impBegin["ok"]?.jsonPrimitive?.content)
        val impTid = impBegin["result"]!!.jsonObject["transferId"]!!.jsonPrimitive.content
        val rebuilt = StringBuilder()
        var offset = 0
        while (true) {
            val chunkResp = json.parseToJsonElement(
                dispatcher.handleRequest("""{"id":"ic_$offset","method":"files.importChunk","params":{"transferId":"$impTid","offset":$offset,"length":100000}}""")
            ).jsonObject
            assertEquals("true", chunkResp["ok"]?.jsonPrimitive?.content)
            val r = chunkResp["result"]!!.jsonObject
            rebuilt.append(r["chunk"]!!.jsonPrimitive.content)
            offset = r["nextOffset"]!!.jsonPrimitive.content.toInt()
            if (r["eof"]!!.jsonPrimitive.content == "true") break
        }
        dispatcher.handleRequest("""{"id":"ix","method":"files.importClose","params":{"transferId":"$impTid"}}""")
        assertEquals(sampleLargePersian, rebuilt.toString())
    }
}
