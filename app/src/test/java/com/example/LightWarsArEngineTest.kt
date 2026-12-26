package com.example

import com.example.games.ArGameMode
import com.example.games.ArPlayerState
import com.example.games.ArTarget
import com.example.games.ArTargetKind
import com.example.games.ArWeaponType
import com.example.games.BUILT_IN_LIGHT_WARS_AR_ID
import com.example.games.LightWarsAction
import com.example.games.LightWarsArCodec
import com.example.games.LightWarsArEngine
import com.example.games.LightWarsArMath
import com.example.games.PeykGameArchiveSecurity
import com.example.games.PeykGameManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class LightWarsArEngineTest {

    @Test
    fun signedAngleDiff_wrapsCleanlyAcrossNorth() {
        assertEquals(10f, LightWarsArMath.signedAngleDiff(355f, 5f), 0.001f)
        assertEquals(-10f, LightWarsArMath.signedAngleDiff(5f, 355f), 0.001f)
        assertEquals(0f, LightWarsArMath.signedAngleDiff(180f, 180f), 0.001f)
        assertEquals(350f, LightWarsArMath.normalizeAzimuth(-10f), 0.001f)
    }

    @Test
    fun projection_centersDirectTargetAndMarksBackTargetOffscreen() {
        val center = LightWarsArMath.project(
            aimAzimuthDeg = 358f,
            aimElevationDeg = 2f,
            targetAzimuthDeg = 358f,
            targetElevationDeg = 2f
        )
        assertTrue(center.isOnScreen)
        assertEquals(0.5f, center.screenX, 0.01f)
        assertEquals(0.5f, center.screenY, 0.01f)

        val behind = LightWarsArMath.project(
            aimAzimuthDeg = 0f,
            aimElevationDeg = 0f,
            targetAzimuthDeg = 180f,
            targetElevationDeg = 0f
        )
        assertFalse(behind.isOnScreen)
    }

    @Test
    fun evaluateShot_detectsCritBodyAndMissWithWrapAround() {
        val target = ArTarget(
            id = "t1",
            kind = ArTargetKind.SCOUT_DRONE,
            azimuthDeg = 2f,
            elevationDeg = 0f,
            distanceM = 7f,
            hp = 40,
            maxHp = 40
        )

        val critHit = LightWarsArMath.evaluateShot(359.5f, 0.5f, ArWeaponType.PULSE_LASER, listOf(target))
        assertEquals("t1", critHit.hitTargetId)
        assertTrue(critHit.isCrit)

        val bodyHit = LightWarsArMath.evaluateShot(7.5f, 0f, ArWeaponType.PULSE_LASER, listOf(target))
        assertEquals("t1", bodyHit.hitTargetId)
        assertFalse(bodyHit.isCrit)

        val miss = LightWarsArMath.evaluateShot(35f, 15f, ArWeaponType.PULSE_LASER, listOf(target))
        assertNull(miss.hitTargetId)
        assertFalse(miss.isCrit)
    }

    @Test
    fun soloFire_consumesEnergyScoresComboAndAdvancesWaveOnClear() {
        val initial = LightWarsArEngine.createInitialState(
            mode = ArGameMode.SOLO_WAVES,
            playerSpecs = listOf("p1" to "علی"),
            random = Random(42)
        ).copy(
            targets = listOf(
                ArTarget(
                    id = "only_one",
                    kind = ArTargetKind.SCOUT_DRONE,
                    azimuthDeg = 0f,
                    elevationDeg = 0f,
                    distanceM = 6f,
                    hp = 20,
                    maxHp = 20
                )
            )
        )

        val out = LightWarsArEngine.applyAction(
            state = initial,
            senderPeerId = "p1",
            action = LightWarsAction(
                type = "FIRE",
                weapon = ArWeaponType.PULSE_LASER,
                aimAzimuthDeg = 0f,
                aimElevationDeg = 0f
            ),
            random = Random(42)
        )

        val p1 = out.state.players.first()
        assertTrue(p1.score >= 100)
        assertEquals(1, p1.kills)
        assertEquals(1, p1.combo)
        assertTrue(p1.energy < 100f)
        assertEquals(2, out.state.wave)
        assertTrue("kill" in out.events)
        assertTrue("wave" in out.events)
        assertTrue(out.state.targets.isNotEmpty())
    }

    @Test
    fun railBeam_piercesTargetShieldAndDealsFullDamage() {
        val shielded = ArTarget(
            id = "s1",
            kind = ArTargetKind.ARMOR_DRONE,
            azimuthDeg = 10f,
            elevationDeg = 0f,
            distanceM = 8f,
            hp = 150,
            maxHp = 150,
            hasShield = true
        )
        val state = LightWarsArEngine.createInitialState(
            mode = ArGameMode.SOLO_WAVES,
            playerSpecs = listOf("p1" to "تست")
        ).copy(targets = listOf(shielded))

        val out = LightWarsArEngine.applyAction(
            state = state,
            senderPeerId = "p1",
            action = LightWarsAction(
                type = "FIRE",
                weapon = ArWeaponType.RAIL_BEAM,
                aimAzimuthDeg = 10f,
                aimElevationDeg = 0f
            )
        )
        val remainingS1 = out.state.targets.firstOrNull { it.id == "s1" }
        if (remainingS1 != null) {
            assertFalse(remainingS1.hasShield)
            assertTrue(remainingS1.hp < 50)
        } else {
            assertTrue(out.events.contains("kill"))
        }
    }

    @Test
    fun empShield_reducesIncomingDamageAndStartsCooldown() {
        val state = LightWarsArEngine.createInitialState(
            mode = ArGameMode.SOLO_WAVES,
            playerSpecs = listOf("p1" to "تست")
        ).copy(
            targets = listOf(
                ArTarget(
                    id = "atk",
                    kind = ArTargetKind.ARMOR_DRONE,
                    azimuthDeg = 0f,
                    elevationDeg = 0f,
                    distanceM = 6f,
                    hp = 120,
                    maxHp = 120,
                    attackProgress = 0.99f
                )
            )
        )

        val shieldedOut = LightWarsArEngine.applyAction(
            state = state,
            senderPeerId = "p1",
            action = LightWarsAction(type = "EMP_SHIELD")
        )
        assertTrue(shieldedOut.state.players.first().isShieldActive)
        assertTrue(shieldedOut.state.players.first().shieldCooldownMs > 0L)
        assertEquals(0f, shieldedOut.state.targets.first().attackProgress, 0.001f)
    }

    @Test
    fun multiplayerDuel_awardsKillScoreAndDeclaresWinnerAtTargetScore() {
        val p1 = ArPlayerState(peerId = "host", name = "میزبان", seat = 0, score = 1300)
        val p2 = ArPlayerState(peerId = "guest", name = "مهمان", seat = 1, hp = 30, beaconAzimuthDeg = 90f, beaconElevationDeg = 0f)
        val state = LightWarsArEngine.createInitialState(
            mode = ArGameMode.MULTIPLAYER_ARENA,
            playerSpecs = listOf("host" to "میزبان", "guest" to "مهمان")
        ).copy(
            phase = "playing",
            targets = emptyList(),
            players = listOf(p1, p2)
        )

        val out = LightWarsArEngine.applyAction(
            state = state,
            senderPeerId = "host",
            action = LightWarsAction(
                type = "FIRE",
                weapon = ArWeaponType.PLASMA_BURST,
                aimAzimuthDeg = 90f,
                aimElevationDeg = 0f
            )
        )
        assertEquals("ended", out.state.phase)
        assertEquals("host", out.state.winnerPeerId)
        assertTrue(out.state.players.first { it.peerId == "host" }.score >= 1500)
        assertEquals(1, out.state.players.first { it.peerId == "guest" }.deaths)
    }

    @Test
    fun codecRoundTrip_preservesStateAndAction() {
        val original = LightWarsArEngine.createInitialState(
            mode = ArGameMode.MULTIPLAYER_ARENA,
            playerSpecs = listOf("a" to "آوا", "b" to "باربد"),
            random = Random(7)
        )
        val encoded = LightWarsArCodec.encodeState(original)
        val decoded = LightWarsArCodec.decodeState(encoded)
        assertNotNull(decoded)
        assertEquals(original.mode, decoded!!.mode)
        assertEquals(original.players.size, decoded.players.size)
        assertEquals(original.targets.size, decoded.targets.size)

        val action = LightWarsAction(
            type = "FIRE",
            weapon = ArWeaponType.RAIL_BEAM,
            aimAzimuthDeg = 123.5f,
            aimElevationDeg = -8.25f,
            claimedTargetId = "t_1"
        )
        val decodedAction = LightWarsArCodec.decodeAction(LightWarsArCodec.encodeAction(action))
        assertEquals(action, decodedAction)
    }

    @Test
    fun archiveSecurity_reservesLightWarsArBuiltInId() {
        val tmpDir = Files.createTempDirectory("lightwars_test").toFile()
        try {
            File(tmpDir, "index.html").writeText("<html></html>")
            val manifest = PeykGameManifest(
                schemaVersion = 2,
                gameId = BUILT_IN_LIGHT_WARS_AR_ID,
                title = "Fake AR"
            )
            val err = PeykGameArchiveSecurity.validateManifest(manifest, tmpDir, null)
            assertNotNull(err)
            assertTrue(err!!.contains("رزرو"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
