package com.example

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.example.ui.spotlight.SpotlightArrowSide
import com.example.ui.spotlight.SpotlightStep
import com.example.ui.spotlight.SpotlightTargetInfo
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.computeTooltipPlacement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class SpotlightTourTest {

    @Test
    fun `computeTooltipPlacement places tooltip below top target and points arrow up`() {
        val result = computeTooltipPlacement(
            cutoutRect = Rect(40f, 80f, 160f, 160f),
            tooltipSize = IntSize(500, 220),
            viewportSize = IntSize(1080, 2200),
            safeLeft = 0,
            safeTop = 48,
            safeRight = 0,
            safeBottom = 48,
            gapPx = 20f,
            edgeMarginPx = 24f,
            arrowInsetPx = 32f
        )

        assertEquals(SpotlightArrowSide.TOP, result.arrowSide)
        assertTrue(result.cardOffset.y >= 180)
        assertTrue(result.cardOffset.x >= 24)
    }

    @Test
    fun `computeTooltipPlacement places tooltip above bottom target and points arrow down`() {
        val result = computeTooltipPlacement(
            cutoutRect = Rect(420f, 1940f, 660f, 2080f),
            tooltipSize = IntSize(500, 240),
            viewportSize = IntSize(1080, 2200),
            safeLeft = 0,
            safeTop = 48,
            safeRight = 0,
            safeBottom = 48,
            gapPx = 20f,
            edgeMarginPx = 24f,
            arrowInsetPx = 32f
        )

        assertEquals(SpotlightArrowSide.BOTTOM, result.arrowSide)
        assertTrue(result.cardOffset.y + 240 <= 1940)
    }

    @Test
    fun `computeTooltipPlacement picks horizontal side when vertical space is constrained`() {
        val result = computeTooltipPlacement(
            cutoutRect = Rect(40f, 120f, 240f, 380f),
            tooltipSize = IntSize(420, 240),
            viewportSize = IntSize(1080, 460),
            safeLeft = 0,
            safeTop = 10,
            safeRight = 0,
            safeBottom = 10,
            gapPx = 20f,
            edgeMarginPx = 20f,
            arrowInsetPx = 32f
        )

        assertEquals(SpotlightArrowSide.LEFT, result.arrowSide)
        assertTrue(result.cardOffset.x >= 260)
    }

    @Test
    fun `SpotlightTourState auto-skips unmounted targets and tracks step state cleanly`() = runTest {
        var persistedCount = 0
        val steps = listOf(
            SpotlightStep(id = "s1", targetId = "t1", title = "Step 1", description = "Desc 1"),
            SpotlightStep(id = "s2", targetId = "t2_missing", title = "Step 2", description = "Desc 2"),
            SpotlightStep(id = "s3", targetId = "t3", title = "Step 3", description = "Desc 3")
        )
        val state = SpotlightTourState(steps = steps) { persistedCount++ }
        state.viewportSize = IntSize(1080, 2200)
        state.isRootLaidOut = true
        state.registerTarget(SpotlightTargetInfo("t1", Rect(10f, 10f, 100f, 100f)))
        state.registerTarget(SpotlightTargetInfo("t3", Rect(10f, 500f, 100f, 600f)))

        assertTrue(state.startIfReady())
        assertTrue(state.isActive)
        assertEquals("s1", state.currentStep?.id)
        assertEquals(1, state.currentDisplayStepNumber)
        assertEquals(2, state.totalDisplaySteps)
        assertFalse(state.canGoPrevious)
        assertFalse(state.isLastStep)

        // Advancing from s1 must skip unmounted s2 and land directly on s3
        state.next()
        assertEquals("s3", state.currentStep?.id)
        assertEquals(2, state.currentDisplayStepNumber)
        assertEquals(2, state.totalDisplaySteps)
        assertTrue(state.canGoPrevious)
        assertTrue(state.isLastStep)

        // Going back from s3 must skip s2 back to s1
        state.previous()
        assertEquals("s1", state.currentStep?.id)

        state.next()
        state.finish()
        assertFalse(state.isActive)
        assertEquals(1, persistedCount)
    }

    @Test
    fun `evaluateRocketArcPoint lifts in 3D Z-depth mid-flight and strikes exact target on impact`() {
        val start = androidx.compose.ui.geometry.Offset(880f, 180f)
        val target = androidx.compose.ui.geometry.Offset(140f, 180f)

        val midFlight = com.example.ui.spotlight.evaluateRocketArcPoint(
            start2D = start,
            target2D = target,
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            flightU = 0.5f
        )
        assertTrue(midFlight.z > 220f)

        val impact = com.example.ui.spotlight.evaluateRocketArcPoint(
            start2D = start,
            target2D = target,
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            flightU = 1.0f
        )
        assertEquals(target.x, impact.x, 0.01f)
        assertEquals(target.y, impact.y, 0.01f)
        assertEquals(0f, impact.z, 0.01f)
    }

    @Test
    fun `SpotlightTourState dismiss hides overlay without marking section completed`() = runTest {
        var persistedCount = 0
        val steps = listOf(
            SpotlightStep(id = "s1", targetId = "t1", title = "Step 1", description = "Desc 1")
        )
        val state = SpotlightTourState(steps = steps) { persistedCount++ }
        state.viewportSize = IntSize(1080, 2200)
        state.isRootLaidOut = true
        state.registerTarget(SpotlightTargetInfo("t1", Rect(10f, 10f, 100f, 100f)))

        assertTrue(state.startIfReady())
        assertTrue(state.isActive)

        state.dismiss()
        assertFalse(state.isActive)
        assertEquals(0, persistedCount)
    }

    @Test
    fun `PeykSpotlightSections defines unique section keys for all screens and tabs`() {
        val keys = listOf(
            com.example.ui.spotlight.PeykSpotlightSections.HOME_CHATS,
            com.example.ui.spotlight.PeykSpotlightSections.HOME_NEARBY,
            com.example.ui.spotlight.PeykSpotlightSections.HOME_CALLS,
            com.example.ui.spotlight.PeykSpotlightSections.CHAT_ROOM,
            com.example.ui.spotlight.PeykSpotlightSections.CHAT_INFO,
            com.example.ui.spotlight.PeykSpotlightSections.CREATE_ROOM,
            com.example.ui.spotlight.PeykSpotlightSections.GAMES_HUB,
            com.example.ui.spotlight.PeykSpotlightSections.USER_GUIDE
        )
        assertEquals(8, keys.toSet().size)
    }

    @Test
    fun `registerTarget deduplicates identical bounds and updateSteps clamps rawStepIndex`() = runTest {
        val state = SpotlightTourState(
            steps = listOf(
                SpotlightStep("s1", "t1", "1", "d1"),
                SpotlightStep("s2", "t2", "2", "d2")
            ),
            onPersistCompleted = {}
        )
        state.viewportSize = IntSize(1080, 2200)
        state.isRootLaidOut = true
        val info1 = SpotlightTargetInfo("t1", Rect(10f, 10f, 100f, 100f))
        val info2 = SpotlightTargetInfo("t2", Rect(10f, 200f, 100f, 300f))
        state.registerTarget(info1)
        state.registerTarget(info2)
        // Re-registering identical target must be a safe no-op
        state.registerTarget(SpotlightTargetInfo("t1", Rect(10f, 10f, 100f, 100f)))
        assertEquals(info1, state.targetRegistry["t1"])

        assertTrue(state.startIfReady())
        state.next()
        assertEquals(1, state.rawStepIndex)

        // Shrinking steps dynamically must clamp rawStepIndex safely
        state.updateSteps(listOf(SpotlightStep("s1", "t1", "1", "d1")))
        assertEquals(0, state.rawStepIndex)
        assertEquals("s1", state.currentStep?.id)
        assertFalse(state.isTransitioning)
    }

    @Test
    fun `SpotlightTourState resets isTransitioning after step changes and tracks safe top inset`() = runTest {
        val state = SpotlightTourState(
            steps = listOf(
                SpotlightStep("s1", "t1", "1", "d1", onEnsureVisible = {}),
                SpotlightStep("s2", "t2", "2", "d2", onEnsureVisible = {})
            ),
            onPersistCompleted = {}
        )
        state.viewportSize = IntSize(1080, 2200)
        state.safeContentTopPx = 180f
        state.isRootLaidOut = true
        state.registerTarget(SpotlightTargetInfo("t1", Rect(10f, 200f, 400f, 500f)))
        state.registerTarget(SpotlightTargetInfo("t2", Rect(10f, 220f, 400f, 620f)))

        assertTrue(state.startIfReady())
        assertFalse(state.isTransitioning)
        state.next()
        assertFalse(state.isTransitioning)
        assertEquals("s2", state.currentStep?.id)
        state.previous()
        assertFalse(state.isTransitioning)
        assertEquals("s1", state.currentStep?.id)
    }
}
