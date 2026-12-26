package com.example

import com.example.games.LaserTagAction
import com.example.games.LaserTagArEngine
import com.example.games.LaserTagCodec
import com.example.games.LaserTagLockLevel
import com.example.games.LaserTagWeapon
import com.example.games.ar.PeykARTargetBox
import com.example.games.ar.PeykARTrackingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaserTagArEngineTest {

    private fun sampleTorso(
        confidence: Float = 0.85f,
        source: String = PeykARTrackingMode.MARKER.wireName,
        markerPeerId: String? = "p2"
    ) = PeykARTargetBox(
        id = markerPeerId ?: "cand_1",
        left = 0.30f,
        top = 0.20f,
        right = 0.70f,
        bottom = 0.82f,
        centerX = 0.50f,
        centerY = 0.51f,
        torsoX = 0.50f,
        torsoY = 0.50f,
        confidence = confidence,
        source = source,
        markerPeerId = markerPeerId
    )

    private fun readyDuelState(): com.example.games.LaserTagState {
        var s = LaserTagArEngine.createInitialState(listOf("p1" to "آرش", "p2" to "سارا"))
        s = LaserTagArEngine.applyAction(s, "p1", LaserTagAction(type = "CALIBRATE"))
        assertEquals("calibration", s.phase)
        s = LaserTagArEngine.applyAction(s, "p2", LaserTagAction(type = "CALIBRATE"))
        assertEquals("countdown", s.phase)
        repeat(35) {
            s = LaserTagArEngine.tick(s, 100L)
        }
        assertEquals("playing", s.phase)
        return s
    }

    @Test
    fun lockLevel_progressesThroughFiveStages() {
        assertEquals(LaserTagLockLevel.NONE, LaserTagArEngine.evaluateLockLevel(null))
        val target = sampleTorso()
        assertEquals(
            LaserTagLockLevel.DETECTED,
            LaserTagArEngine.evaluateLockLevel(target, aimX = 0.05f, aimY = 0.10f)
        )
        assertEquals(
            LaserTagLockLevel.NEAR,
            LaserTagArEngine.evaluateLockLevel(target, aimX = 0.50f, aimY = 0.262f, weapon = LaserTagWeapon.RAIL)
        )
        assertEquals(
            LaserTagLockLevel.LOCKED,
            LaserTagArEngine.evaluateLockLevel(target, aimX = 0.62f, aimY = 0.60f)
        )
        assertEquals(
            LaserTagLockLevel.READY,
            LaserTagArEngine.evaluateLockLevel(target, aimX = 0.50f, aimY = 0.50f)
        )
    }

    @Test
    fun validShot_producesSyncedHitEventAndReducesHp() {
        val state = readyDuelState()
        val now = 10_000L
        val after = LaserTagArEngine.applyAction(
            state = state,
            senderPeerId = "p1",
            action = LaserTagAction(
                type = "FIRE",
                shotId = "shot_1",
                weapon = LaserTagWeapon.PULSE,
                aimX = 0.50f,
                aimY = 0.50f,
                targetBox = sampleTorso(),
                confidence = 0.92f,
                trackingAgeMs = 80L,
                trackingMode = PeykARTrackingMode.MARKER.wireName,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = now
        )
        val shot = after.lastShotEvent
        assertNotNull(shot)
        assertTrue(shot!!.hit)
        assertTrue(shot.isCrit)
        assertEquals("p1", shot.shooterPeerId)
        assertEquals("p2", shot.targetPeerId)
        val p2 = after.players.first { it.peerId == "p2" }
        assertTrue(p2.hp < p2.maxHp)
    }

    @Test
    fun hostRejectsStaleLowConfMultiPersonAndDuplicateShots() {
        val state = readyDuelState()
        val now = 20_000L

        // Stale tracking
        val stale = LaserTagArEngine.applyAction(
            state,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "stale_1",
                targetBox = sampleTorso(),
                confidence = 0.9f,
                trackingAgeMs = 950L,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = now
        )
        assertFalse(stale.lastShotEvent!!.hit)
        assertEquals(100, stale.players.first { it.peerId == "p2" }.hp)

        // Multi-person unverified ambiguity
        val ambiguous = LaserTagArEngine.applyAction(
            state,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "ambig_1",
                targetBox = sampleTorso(source = PeykARTrackingMode.BODY_HEURISTIC.wireName, markerPeerId = null),
                confidence = 0.72f,
                trackingAgeMs = 60L,
                multipleTargetsDetected = true,
                markerVerified = false
            ),
            nowMs = now + 500L
        )
        assertFalse(ambiguous.lastShotEvent!!.hit)

        // Duplicate shotId ignored completely
        val first = LaserTagArEngine.applyAction(
            state,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "dup_id",
                targetBox = sampleTorso(),
                confidence = 0.95f,
                trackingAgeMs = 40L,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = now + 1000L
        )
        val dup = LaserTagArEngine.applyAction(
            first,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "dup_id",
                targetBox = sampleTorso(),
                confidence = 0.95f,
                trackingAgeMs = 40L,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = now + 2000L
        )
        assertEquals(first.players.first { it.peerId == "p2" }.hp, dup.players.first { it.peerId == "p2" }.hp)
    }

    @Test
    fun shieldAbsorbsDamageAndEliminationEndsDuel() {
        var state = readyDuelState()
        // p2 activates EMP shield
        state = LaserTagArEngine.applyAction(state, "p2", LaserTagAction(type = "EMP_SHIELD"))
        val shieldedShot = LaserTagArEngine.applyAction(
            state,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "shield_shot",
                weapon = LaserTagWeapon.RAIL,
                aimX = 0.50f,
                aimY = 0.50f,
                targetBox = sampleTorso(),
                confidence = 0.95f,
                trackingAgeMs = 40L,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = 30_000L
        )
        val event = requireNotNull(shieldedShot.lastShotEvent)
        assertTrue(event.blockedByShield)
        assertTrue(event.damage < LaserTagWeapon.RAIL.damage)

        // Round-trip JSON codec check
        val decoded = LaserTagCodec.decodeState(LaserTagCodec.encodeState(shieldedShot))
        assertNotNull(decoded)
        assertEquals(event.shotId, decoded?.lastShotEvent?.shotId)
    }

    @Test
    fun threePlayerMatch_continuesAfterFirstEliminationUntilOneSurvivor() {
        var s = LaserTagArEngine.createInitialState(listOf("p1" to "آرش", "p2" to "سارا", "p3" to "نیما"))
        s = LaserTagArEngine.applyAction(s, "p1", LaserTagAction(type = "CALIBRATE"))
        s = LaserTagArEngine.applyAction(s, "p2", LaserTagAction(type = "CALIBRATE"))
        s = LaserTagArEngine.applyAction(s, "p3", LaserTagAction(type = "CALIBRATE"))
        repeat(35) { s = LaserTagArEngine.tick(s, 100L) }
        assertEquals("playing", s.phase)

        var now = 50_000L
        // Eliminate p2 using two rail crits (63 dmg each -> 100 -> 37 -> 0)
        repeat(2) { idx ->
            s = LaserTagArEngine.tick(s, 120L)
            repeat(20) { s = LaserTagArEngine.tick(s, 100L) }
            s = LaserTagArEngine.applyAction(
                s,
                "p1",
                LaserTagAction(
                    type = "FIRE",
                    shotId = "elim_p2_$idx",
                    weapon = LaserTagWeapon.RAIL,
                    aimX = 0.50f,
                    aimY = 0.50f,
                    targetBox = sampleTorso(markerPeerId = "p2"),
                    confidence = 0.95f,
                    trackingAgeMs = 30L,
                    markerVerified = true,
                    markerPeerId = "p2"
                ),
                nowMs = now
            )
            now += 1_500L
        }
        assertFalse(s.players.first { it.peerId == "p2" }.isAlive)
        assertEquals("playing", s.phase)
        assertEquals("", s.winnerPeerId)

        // Eliminated spectator disconnecting must NOT freeze the live duel
        val afterSpectatorLeave = LaserTagArEngine.onPeerDisconnected(s, "p2")
        assertEquals("playing", afterSpectatorLeave.phase)

        // Now eliminate p3 -> p1 is the sole survivor, match MUST end
        repeat(2) { idx ->
            repeat(25) { s = LaserTagArEngine.tick(s, 100L) }
            s = LaserTagArEngine.applyAction(
                s,
                "p1",
                LaserTagAction(
                    type = "FIRE",
                    shotId = "elim_p3_$idx",
                    weapon = LaserTagWeapon.RAIL,
                    aimX = 0.50f,
                    aimY = 0.50f,
                    targetBox = sampleTorso(markerPeerId = "p3"),
                    confidence = 0.95f,
                    trackingAgeMs = 30L,
                    markerVerified = true,
                    markerPeerId = "p3"
                ),
                nowMs = now
            )
            now += 1_500L
        }
        assertEquals("ended", s.phase)
        assertEquals("p1", s.winnerPeerId)
    }

    @Test
    fun rematch_clearsReconnectStateAndSeenShots() {
        var s = readyDuelState()
        s = LaserTagArEngine.applyAction(
            s,
            "p1",
            LaserTagAction(
                type = "FIRE",
                shotId = "r1_shot",
                targetBox = sampleTorso(),
                confidence = 0.9f,
                trackingAgeMs = 40L,
                markerVerified = true,
                markerPeerId = "p2"
            ),
            nowMs = 40_000L
        )
        assertTrue(s.seenShotIds.contains("r1_shot"))
        s = LaserTagArEngine.onPeerDisconnected(s, "p2")
        assertEquals("reconnecting", s.phase)
        assertTrue(s.reconnectGraceMs > 0L)
        assertEquals("سارا", s.disconnectedPeerName)

        val rematch = LaserTagArEngine.applyAction(s, "p1", LaserTagAction(type = "REMATCH"))
        assertEquals("countdown", rematch.phase)
        assertEquals(2, rematch.roundNumber)
        assertEquals(0L, rematch.reconnectGraceMs)
        assertEquals("", rematch.disconnectedPeerName)
        assertTrue(rematch.seenShotIds.isEmpty())
        assertTrue(rematch.recentShots.isEmpty())
        assertEquals(100, rematch.players.first { it.peerId == "p2" }.hp)
    }
}
