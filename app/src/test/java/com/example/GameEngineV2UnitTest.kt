package com.example

import com.example.games.GameAssetRegistry
import com.example.games.GameEngineConstants
import com.example.games.GameOriginSecurity
import com.example.games.GamePublisherInfo
import com.example.games.GameRateLimiter
import com.example.games.GameSignatureInfo
import com.example.games.GameStorageRepository
import com.example.games.GameTrustTier
import com.example.games.GameTrustVerifier
import com.example.games.PeykGameArchiveSecurity
import com.example.games.PeykGameManifest
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.mesh.MeshCrypto
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

class GameEngineV2UnitTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = kotlin.io.path.createTempDirectory("peyk_game_v2_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun manifestV2_validationAccepts3dAndLegacyV1AndRejectsInvalidFields() {
        File(tempDir, "index.html").writeText("<html></html>")

        val validV2 = PeykGameManifest(
            schemaVersion = 2,
            gameId = "com.peyk.drift3d",
            title = "مسابقه دریفت ۳D",
            renderer = "webgl2",
            orientation = "landscape",
            fullscreen = true,
            keepScreenOn = true,
            supportsPrivateState = true,
            targetFps = 60,
            minPlayers = 2,
            maxPlayers = 6
        )
        assertNull(PeykGameArchiveSecurity.validateManifest(validV2, tempDir, null))

        val validV1 = PeykGameManifest(
            schemaVersion = 1,
            gameId = "com.legacy.chess",
            title = "بازی قدیمی"
        )
        assertNull(PeykGameArchiveSecurity.validateManifest(validV1, tempDir, null))

        assertNotNull(PeykGameArchiveSecurity.validateManifest(validV2.copy(renderer = "directx99"), tempDir, null))
        assertNotNull(PeykGameArchiveSecurity.validateManifest(validV2.copy(orientation = "upside_down"), tempDir, null))
        assertNotNull(PeykGameArchiveSecurity.validateManifest(validV2.copy(minPlayers = 5, maxPlayers = 2), tempDir, null))
        assertNotNull(PeykGameArchiveSecurity.validateManifest(validV2.copy(schemaVersion = 99), tempDir, null))
    }

    @Test
    fun assetRegistry_supports3dWasmShadersAudioAndFonts() {
        assertEquals("model/gltf-binary", GameAssetRegistry.resolveMimeType("car.glb"))
        assertEquals("model/gltf+json", GameAssetRegistry.resolveMimeType("scene.gltf"))
        assertEquals("application/wasm", GameAssetRegistry.resolveMimeType("ammo.wasm"))
        assertEquals("image/ktx2", GameAssetRegistry.resolveMimeType("albedo.ktx2"))
        assertEquals("audio/ogg", GameAssetRegistry.resolveMimeType("explosion.ogg"))
        assertEquals("font/woff2", GameAssetRegistry.resolveMimeType("vazirmatn.woff2"))
        assertEquals("text/plain", GameAssetRegistry.resolveMimeType("water.glsl"))
        assertEquals("text/plain", GameAssetRegistry.resolveMimeType("lit.wgsl"))
        assertTrue(GameAssetRegistry.isStreamable("track.mp3"))
        assertTrue(GameAssetRegistry.isStreamable("world.glb"))
        assertTrue(GameAssetRegistry.isStreamable("physics.wasm"))
        assertFalse(GameAssetRegistry.isStreamable("index.html"))
    }

    @Test
    fun trustVerifier_nonCircularCanonicalSigningAndTamperDetection() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = MeshCrypto.encodeBase64(kp.public.encoded)
        val privB64 = MeshCrypto.encodeBase64(kp.private.encoded)

        File(tempDir, "index.html").writeText("<html><body>3D</body></html>")
        File(tempDir, "hero.glb").writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))

        val unsigned = PeykGameManifest(
            schemaVersion = 2,
            gameId = "com.studio.arena3d",
            title = "میدان سه‌بعدی",
            version = "2.1.0",
            renderer = "webgl2",
            publisher = GamePublisherInfo("studio.ir", "Studio IR", pubB64)
        )
        val digestBefore = GameTrustVerifier.computeCanonicalPackageDigest(tempDir, unsigned)
        val sig = GameTrustVerifier.signCanonicalDigest(unsigned.gameId, unsigned.version, digestBefore, privB64)
        val signed = unsigned.copy(signature = GameSignatureInfo(valueBase64 = sig))

        val digestAfter = GameTrustVerifier.computeCanonicalPackageDigest(tempDir, signed)
        assertEquals(digestBefore, digestAfter)

        val evalSigned = GameTrustVerifier.evaluate(signed, digestAfter, isOfficialVerified = false)
        assertEquals(GameTrustTier.SIGNED, evalSigned.tier)
        assertTrue(evalSigned.isSignatureValid)
        assertFalse(evalSigned.isOfficial)
        assertFalse(evalSigned.isTrusted)

        val evalOfficial = GameTrustVerifier.evaluate(signed, digestAfter, isOfficialVerified = true)
        assertEquals(GameTrustTier.OFFICIAL, evalOfficial.tier)
        assertTrue(evalOfficial.isTrusted)

        // Tampering with 3D model binary MUST invalidate signature
        File(tempDir, "hero.glb").writeBytes(byteArrayOf(1, 2, 3, 4, 5, 99))
        val tamperedDigest = GameTrustVerifier.computeCanonicalPackageDigest(tempDir, signed)
        val evalTampered = GameTrustVerifier.evaluate(signed, tamperedDigest, isOfficialVerified = true)
        assertEquals(GameTrustTier.UNVERIFIED, evalTampered.tier)
        assertFalse(evalTampered.isSignatureValid)
    }

    @Test
    fun originSecurity_generatesDistinctIsolatedOrigins() {
        val labelA = GameOriginSecurity.buildIsolatedOriginLabel("com.studio.race3d")
        val labelB = GameOriginSecurity.buildIsolatedOriginLabel("com.studio.hokm")
        assertNotEquals(labelA, labelB)
        assertTrue(labelA.matches(Regex("^[a-z0-9-]+$")))
        assertTrue(GameOriginSecurity.buildIsolatedOrigin("com.studio.race3d").startsWith("https://"))
        assertTrue(GameOriginSecurity.buildIsolatedHost("com.studio.race3d").endsWith(".${GameEngineConstants.VIRTUAL_HOST_SUFFIX}"))
    }

    @Test
    fun storageAndStatsRepository_enforcesQuotasAndTracksWins() = runTest {
        val repo = GameStorageRepository()
        assertTrue(repo.set("g1", "highScore", "420").isSuccess)
        assertEquals("420", repo.get("g1", "highScore"))
        assertNull(repo.get("g2", "highScore"))
        assertEquals(listOf("highScore"), repo.listKeys("g1"))

        // Persian UTF-8 oversized value (> 64KB) MUST be rejected
        val tooBig = "م".repeat(40_000)
        assertTrue(repo.set("g1", "huge", tooBig).isFailure)

        val s1 = repo.recordMatchResult("g1", isWin = true, isDraw = false, myScore = 120, winnerName = "علی")
        assertEquals(1, s1.playedCount)
        assertEquals(1, s1.winCount)
        assertEquals(120, s1.bestScore)

        val s2 = repo.recordMatchResult("g1", isWin = false, isDraw = true, myScore = 80, winnerName = "تساوی")
        assertEquals(2, s2.playedCount)
        assertEquals(1, s2.drawCount)
        assertEquals(120, s2.bestScore)

        repo.remove("g1", "highScore")
        assertNull(repo.get("g1", "highScore"))
    }

    @Test
    fun rateLimiter_blocksBurstsAndRecoversAfterWindow() {
        val rl = GameRateLimiter(maxEventsPerWindow = 3, windowMs = 1_000L)
        assertTrue(rl.allow("p1", nowMs = 100L))
        assertTrue(rl.allow("p1", nowMs = 200L))
        assertTrue(rl.allow("p1", nowMs = 300L))
        assertFalse(rl.allow("p1", nowMs = 400L))
        assertTrue(rl.allow("p2", nowMs = 400L))
        assertTrue(rl.allow("p1", nowMs = 1_200L))
    }

    @Test
    fun p2pGamePacketsV2_roundTripCleanly() {
        val packets: List<P2pPacket> = listOf(
            P2pPacket.GameAction("s1", "p1", "علی", 7, """{"dx":1}""", actionId = "ga_1", reliable = false, timestamp = 100L),
            P2pPacket.GameActionAck("s1", "ga_1", 7, true, "ACCEPTED"),
            P2pPacket.GameState("s1", 12, "p2", """{"hp":95}""", isPatch = true, timestamp = 200L),
            P2pPacket.GamePrivateState("s1", "p2", 3, """{"cards":["AS","KH"]}""", timestamp = 250L),
            P2pPacket.GameSyncRequest("s1", "p2", 10),
            P2pPacket.GamePing("s1", "ping_1", 500L),
            P2pPacket.GamePong("s1", "ping_1", 500L),
            P2pPacket.GameRematchRequest("s1", "p2", "مهمان"),
            P2pPacket.GameEnd("s1", "p1", "علی", "برد", """{"p1":3}""", version = 13)
        )
        packets.forEach { pkt ->
            val decoded = P2pJson.decodePacket(P2pJson.encodePacket(pkt))
            assertEquals(pkt, decoded)
        }
    }
}
