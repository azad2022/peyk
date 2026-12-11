package com.example

import com.example.games.GamePlayerInfo
import com.example.games.NeonCity3DEngine
import com.example.games.NeonCityActionPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeonCity3DEngineTest {

    private fun makePlayers(count: Int): List<GamePlayerInfo> = (0 until count).map { seat ->
        GamePlayerInfo(
            peerId = "pilot_$seat",
            name = "خلبان ${seat + 1}",
            seat = seat,
            isHost = seat == 0,
            isBot = seat > 0
        )
    }

    @Test
    fun `flight corridor remains obstacle-free and gate rings sit inside corridor`() {
        val seed = 777
        for (idx in 1..20) {
            val gate = NeonCity3DEngine.gateAt(idx, seed)
            assertTrue(gate.z > 0f)
            assertTrue(gate.y in 20f..90f)
            val (collided, _) = NeonCity3DEngine.checkBuildingProximity(gate.x, gate.y, gate.z, seed)
            assertFalse("Ring gate $idx should never intersect a skyscraper", collided)
        }
    }

    @Test
    fun `checkBuildingProximity detects skyscraper collision and corridor safety`() {
        val seed = 42
        var foundBuildingX = 0f
        var foundBuildingZ = 0f
        var foundBuildingH = 0f
        loop@ for (gz in 2..15) {
            for (gx in -6..6) {
                val b = NeonCity3DEngine.buildingAt(gx, gz, seed)
                if (b != null) {
                    foundBuildingX = b.x
                    foundBuildingZ = b.z
                    foundBuildingH = b.height
                    break@loop
                }
            }
        }
        assertTrue(foundBuildingH > 10f)

        val (hitInside, _) = NeonCity3DEngine.checkBuildingProximity(foundBuildingX, 20f, foundBuildingZ, seed)
        assertTrue(hitInside)

        val (hitAbove, _) = NeonCity3DEngine.checkBuildingProximity(foundBuildingX, foundBuildingH + 10f, foundBuildingZ, seed)
        assertFalse(hitAbove)
    }

    @Test
    fun `bots advance along track, accumulate score, and match finishes at 60s`() {
        var state = NeonCity3DEngine.createInitialState(makePlayers(4), seed = 101)
        assertEquals(4, state.pilots.size)

        repeat(60) {
            state = NeonCity3DEngine.tickMatchClockAndBots(state, 1.0f)
        }
        assertTrue(state.ended)
        assertTrue(state.pilots.filter { it.isBot }.all { it.zPos > 1000f && it.score > 0 })
        assertNotNull(state.winnerPeerId)
    }

    @Test
    fun `endless solo free flight only ends when player crashes out`() {
        var state = NeonCity3DEngine.createInitialState(makePlayers(2), seed = 55, endlessSolo = true)
        assertEquals(1, state.pilots.size)
        assertEquals(0, state.durationSec)

        repeat(90) {
            state = NeonCity3DEngine.tickMatchClockAndBots(state, 1.0f)
        }
        assertFalse(state.ended)
        assertNull(state.winnerPeerId)

        val crashed = NeonCity3DEngine.updatePilotProgress(
            state,
            "pilot_0",
            NeonCityActionPayload(type = "SYNC_PILOT", score = 1450, rings = 8, hp = 0, crashedOut = true)
        )
        assertTrue(crashed.ended)
        assertEquals("pilot_0", crashed.winnerPeerId)
    }

    @Test
    fun `state and action JSON serialization roundtrip cleanly`() {
        val state = NeonCity3DEngine.createInitialState(makePlayers(3), seed = 202)
        val decodedState = NeonCity3DEngine.decodeState(NeonCity3DEngine.encodeState(state))
        assertEquals(state, decodedState)

        val action = NeonCityActionPayload(
            type = "SYNC_PILOT",
            score = 840,
            rings = 5,
            combo = 3,
            maxCombo = 4,
            hp = 2,
            distanceM = 620,
            xPos = 18.5f,
            yPos = 45f,
            zPos = 2480f,
            crashedOut = false
        )
        val decodedAction = NeonCity3DEngine.decodeAction(NeonCity3DEngine.encodeAction(action))
        assertEquals(action, decodedAction)
    }

    @Test
    fun `bot race ends when human pilot crashes out and buildings use all 4 accent roles`() {
        val state = NeonCity3DEngine.createInitialState(makePlayers(4), seed = 88)
        val afterCrash = NeonCity3DEngine.updatePilotProgress(
            state,
            "pilot_0",
            NeonCityActionPayload(type = "SYNC_PILOT", score = 300, rings = 2, hp = 0, crashedOut = true)
        )
        assertTrue(afterCrash.ended)

        val roles = HashSet<Int>()
        for (gz in 1..40) {
            for (gx in -6..6) {
                NeonCity3DEngine.buildingAt(gx, gz, 88)?.let { roles += it.accentRole }
            }
        }
        assertEquals(setOf(0, 1, 2, 3), roles)
    }

    @Test
    fun `isLowTrafficSkim triggers only low over the central boulevard and buildings have varied archStyles`() {
        val seed = 321
        val z = 180f
        val roadX = NeonCity3DEngine.corridorCenterX(z, seed)

        assertTrue(NeonCity3DEngine.isLowTrafficSkim(roadX, 18f, z, seed))
        assertFalse(NeonCity3DEngine.isLowTrafficSkim(roadX, 40f, z, seed))
        assertFalse(NeonCity3DEngine.isLowTrafficSkim(roadX + 45f, 18f, z, seed))

        val styles = HashSet<Int>()
        for (gz in 1..40) {
            for (gx in -6..6) {
                NeonCity3DEngine.buildingAt(gx, gz, seed)?.let { styles += it.archStyle }
            }
        }
        assertEquals(setOf(0, 1, 2, 3), styles)
    }
}
