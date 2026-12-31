package com.example.ui.spotlight

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Declarative definition of a single step in the Onboarding Spotlight Tour.
 * New steps can be added or reordered declaratively without altering overlay mechanics.
 */
data class SpotlightStep(
    val id: String,
    val targetId: String,
    val title: String,
    val description: String,
    val cutoutPadding: Dp = 8.dp,
    val cutoutCornerRadius: Dp = 16.dp,
    val onEnsureVisible: (suspend () -> Unit)? = null
)

data class SpotlightTargetInfo @OptIn(ExperimentalFoundationApi::class) constructor(
    val id: String,
    val boundsInOverlay: Rect,
    val bringIntoViewRequester: BringIntoViewRequester? = null,
    val isVisibleInViewport: Boolean = true
)

enum class SpotlightArrowSide {
    TOP,    // Card is below cutout; arrow sits on TOP edge pointing UP to target
    BOTTOM, // Card is above cutout; arrow sits on BOTTOM edge pointing DOWN to target
    LEFT,   // Card is right of cutout; arrow sits on LEFT edge pointing LEFT to target
    RIGHT   // Card is left of cutout; arrow sits on RIGHT edge pointing RIGHT to target
}

data class TooltipPlacementResult(
    val cardOffset: IntOffset,
    val arrowSide: SpotlightArrowSide,
    val arrowCenterOffsetPx: Float
)

/**
 * Pure placement solver choosing the optimal non-overlapping side (Top / Bottom / Left / Right)
 * inside safe-area insets with RTL-safe physical pixel coordinates.
 */
fun computeTooltipPlacement(
    cutoutRect: Rect,
    tooltipSize: IntSize,
    viewportSize: IntSize,
    safeLeft: Int,
    safeTop: Int,
    safeRight: Int,
    safeBottom: Int,
    gapPx: Float,
    edgeMarginPx: Float,
    arrowInsetPx: Float
): TooltipPlacementResult {
    val usableLeft = safeLeft + edgeMarginPx
    val usableTop = safeTop + edgeMarginPx
    val usableRight = (viewportSize.width - safeRight - edgeMarginPx).coerceAtLeast(usableLeft + 64f)
    val usableBottom = (viewportSize.height - safeBottom - edgeMarginPx).coerceAtLeast(usableTop + 64f)

    val tw = tooltipSize.width.toFloat().coerceAtLeast(1f)
    val th = tooltipSize.height.toFloat().coerceAtLeast(1f)

    val spaceBelow = usableBottom - (cutoutRect.bottom + gapPx)
    val spaceAbove = (cutoutRect.top - gapPx) - usableTop
    val spaceRight = usableRight - (cutoutRect.right + gapPx)
    val spaceLeft = (cutoutRect.left - gapPx) - usableLeft

    val arrowSide = when {
        spaceBelow >= th -> SpotlightArrowSide.TOP
        spaceAbove >= th -> SpotlightArrowSide.BOTTOM
        spaceRight >= tw -> SpotlightArrowSide.LEFT
        spaceLeft >= tw -> SpotlightArrowSide.RIGHT
        else -> {
            // Fallback: pick whichever side yields maximum clearance so card stays maximally visible
            listOf(
                SpotlightArrowSide.TOP to spaceBelow,
                SpotlightArrowSide.BOTTOM to spaceAbove,
                SpotlightArrowSide.LEFT to spaceRight,
                SpotlightArrowSide.RIGHT to spaceLeft
            ).maxByOrNull { it.second }?.first ?: SpotlightArrowSide.TOP
        }
    }

    val targetCenterX = cutoutRect.center.x
    val targetCenterY = cutoutRect.center.y

    val cardX: Float
    val cardY: Float
    when (arrowSide) {
        SpotlightArrowSide.TOP -> {
            cardX = (targetCenterX - tw / 2f).coerceIn(usableLeft, (usableRight - tw).coerceAtLeast(usableLeft))
            cardY = (cutoutRect.bottom + gapPx).coerceIn(usableTop, (usableBottom - th).coerceAtLeast(usableTop))
        }
        SpotlightArrowSide.BOTTOM -> {
            cardX = (targetCenterX - tw / 2f).coerceIn(usableLeft, (usableRight - tw).coerceAtLeast(usableLeft))
            cardY = (cutoutRect.top - gapPx - th).coerceIn(usableTop, (usableBottom - th).coerceAtLeast(usableTop))
        }
        SpotlightArrowSide.LEFT -> {
            cardX = (cutoutRect.right + gapPx).coerceIn(usableLeft, (usableRight - tw).coerceAtLeast(usableLeft))
            cardY = (targetCenterY - th / 2f).coerceIn(usableTop, (usableBottom - th).coerceAtLeast(usableTop))
        }
        SpotlightArrowSide.RIGHT -> {
            cardX = (cutoutRect.left - gapPx - tw).coerceIn(usableLeft, (usableRight - tw).coerceAtLeast(usableLeft))
            cardY = (targetCenterY - th / 2f).coerceIn(usableTop, (usableBottom - th).coerceAtLeast(usableTop))
        }
    }

    val arrowCenter = when (arrowSide) {
        SpotlightArrowSide.TOP, SpotlightArrowSide.BOTTOM -> {
            val minAnchor = arrowInsetPx.coerceAtMost(tw * 0.4f)
            val maxAnchor = (tw - arrowInsetPx).coerceAtLeast(minAnchor)
            (targetCenterX - cardX).coerceIn(minAnchor, maxAnchor)
        }
        SpotlightArrowSide.LEFT, SpotlightArrowSide.RIGHT -> {
            val minAnchor = arrowInsetPx.coerceAtMost(th * 0.4f)
            val maxAnchor = (th - arrowInsetPx).coerceAtLeast(minAnchor)
            (targetCenterY - cardY).coerceIn(minAnchor, maxAnchor)
        }
    }

    return TooltipPlacementResult(
        cardOffset = IntOffset(cardX.roundToInt(), cardY.roundToInt()),
        arrowSide = arrowSide,
        arrowCenterOffsetPx = arrowCenter
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Stable
class SpotlightTourState(
    steps: List<SpotlightStep>,
    private val onPersistCompleted: () -> Unit
) {
    var steps by mutableStateOf(steps)
        internal set

    val targetRegistry = mutableStateMapOf<String, SpotlightTargetInfo>()

    var overlayOriginInWindow by mutableStateOf(Offset.Zero)
        internal set

    var viewportSize by mutableStateOf(IntSize.Zero)
        internal set

    var isRootLaidOut by mutableStateOf(false)
        internal set

    var isActive by mutableStateOf(false)
        private set

    var isTransitioning by mutableStateOf(false)
        private set

    private var transitionToken = 0

    var safeContentTopPx by mutableStateOf(0f)
        internal set

    var rawStepIndex by mutableIntStateOf(0)
        private set

    val currentStep: SpotlightStep?
        get() = if (isActive) steps.getOrNull(rawStepIndex) else null

    val currentTargetInfo: SpotlightTargetInfo?
        get() = currentStep?.let { targetRegistry[it.targetId] }

    private fun isStepReachable(step: SpotlightStep): Boolean {
        val target = targetRegistry[step.targetId]
        return (target != null && !target.boundsInOverlay.isEmpty) || step.onEnsureVisible != null
    }

    val reachableIndices: List<Int>
        get() = steps.indices.filter { isStepReachable(steps[it]) }

    val currentDisplayStepNumber: Int
        get() {
            val pos = reachableIndices.indexOf(rawStepIndex)
            return if (pos >= 0) pos + 1 else 1
        }

    val totalDisplaySteps: Int
        get() = reachableIndices.size.coerceAtLeast(1)

    val canGoPrevious: Boolean
        get() = findPreviousValidIndex(rawStepIndex) != null

    val isLastStep: Boolean
        get() = findNextValidIndex(rawStepIndex) == null

    fun updateSteps(newSteps: List<SpotlightStep>) {
        if (steps == newSteps) return
        steps = newSteps
        if (rawStepIndex >= newSteps.size) {
            rawStepIndex = (newSteps.size - 1).coerceAtLeast(0)
        }
    }

    fun registerTarget(info: SpotlightTargetInfo) {
        val existing = targetRegistry[info.id]
        if (existing != info) {
            targetRegistry[info.id] = info
        }
    }

    /**
     * Avoids allocating a fresh [SpotlightTargetInfo] and writing to the snapshot map
     * when layout/scroll callbacks report unchanged geometry.
     */
    fun registerTargetIfChanged(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        bringIntoViewRequester: BringIntoViewRequester?,
        isVisibleInViewport: Boolean
    ) {
        val existing = targetRegistry[id]
        if (existing != null &&
            existing.isVisibleInViewport == isVisibleInViewport &&
            existing.bringIntoViewRequester === bringIntoViewRequester &&
            kotlin.math.abs(existing.boundsInOverlay.left - left) < 0.5f &&
            kotlin.math.abs(existing.boundsInOverlay.top - top) < 0.5f &&
            kotlin.math.abs(existing.boundsInOverlay.right - right) < 0.5f &&
            kotlin.math.abs(existing.boundsInOverlay.bottom - bottom) < 0.5f
        ) {
            return
        }
        targetRegistry[id] = SpotlightTargetInfo(
            id = id,
            boundsInOverlay = Rect(left, top, right, bottom),
            bringIntoViewRequester = bringIntoViewRequester,
            isVisibleInViewport = isVisibleInViewport
        )
    }

    fun unregisterTarget(id: String) {
        if (targetRegistry.containsKey(id)) {
            targetRegistry.remove(id)
        }
    }

    private fun findNextValidIndex(afterIndex: Int): Int? {
        for (i in (afterIndex + 1) until steps.size) {
            if (isStepReachable(steps[i])) return i
        }
        return null
    }

    private fun findPreviousValidIndex(beforeIndex: Int): Int? {
        for (i in (beforeIndex - 1) downTo 0) {
            if (isStepReachable(steps[i])) return i
        }
        return null
    }

    suspend fun startIfReady(force: Boolean = false): Boolean {
        if (!isRootLaidOut || viewportSize.width <= 0 || viewportSize.height <= 0) return false
        if (isTransitioning && !force) return false
        if (isActive && !force) return false
        val firstIndex = findNextValidIndex(-1) ?: return false
        return runTransition { token ->
            activateStepAt(firstIndex, searchDirection = 1, token = token)
        }
    }

    suspend fun next() {
        if (isTransitioning) return
        val nextIndex = findNextValidIndex(rawStepIndex)
        if (nextIndex == null) {
            finish()
            return
        }
        val expectedToken = transitionToken + 1
        val activated = runTransition { token ->
            activateStepAt(nextIndex, searchDirection = 1, token = token)
        }
        if (!activated && transitionToken == expectedToken) {
            finish()
        }
    }

    suspend fun previous() {
        if (isTransitioning) return
        val prevIndex = findPreviousValidIndex(rawStepIndex) ?: return
        runTransition { token ->
            activateStepAt(prevIndex, searchDirection = -1, token = token)
        }
    }

    fun skip() {
        transitionToken++
        isTransitioning = false
        isActive = false
        onPersistCompleted()
    }

    fun finish() {
        transitionToken++
        isTransitioning = false
        isActive = false
        onPersistCompleted()
    }

    fun dismiss() {
        transitionToken++
        isTransitioning = false
        isActive = false
    }

    private suspend fun runTransition(block: suspend (token: Int) -> Boolean): Boolean {
        val token = ++transitionToken
        isTransitioning = true
        return try {
            block(token)
        } finally {
            if (transitionToken == token) {
                isTransitioning = false
            }
        }
    }

    private suspend fun awaitLayoutSettled() {
        if (coroutineContext[MonotonicFrameClock] != null) {
            withFrameNanos { }
            withFrameNanos { }
        }
    }

    private suspend fun activateStepAt(startIndex: Int, searchDirection: Int, token: Int): Boolean {
        var idx: Int? = startIndex
        while (idx != null && transitionToken == token) {
            val step = steps.getOrNull(idx) ?: return false
            val scrolled = step.onEnsureVisible != null
            step.onEnsureVisible?.invoke()
            if (transitionToken != token) return false
            if (scrolled) {
                awaitLayoutSettled()
            }

            var target = targetRegistry[step.targetId]
            if (target == null || target.boundsInOverlay.isEmpty) {
                var attempts = 0
                while ((target == null || target.boundsInOverlay.isEmpty) && attempts < 6) {
                    delay(30L)
                    if (transitionToken != token) return false
                    awaitLayoutSettled()
                    target = targetRegistry[step.targetId]
                    attempts++
                }
            }

            if (transitionToken != token) return false

            if (target != null && !target.boundsInOverlay.isEmpty) {
                val safeTop = if (scrolled) safeContentTopPx else 0f
                val outside = isOutsideSafeViewport(target.boundsInOverlay, safeTop)
                if (outside && !scrolled && target.bringIntoViewRequester != null) {
                    target.bringIntoViewRequester.bringIntoView(
                        Rect(
                            left = -24f,
                            top = -24f,
                            right = target.boundsInOverlay.width + 24f,
                            bottom = target.boundsInOverlay.height + 24f
                        )
                    )
                    delay(160L)
                    if (transitionToken != token) return false
                    awaitLayoutSettled()
                    target = targetRegistry[step.targetId]
                }
                if (transitionToken != token) return false
                if (target != null && !target.boundsInOverlay.isEmpty) {
                    rawStepIndex = idx
                    isActive = true
                    return true
                }
            }

            // Target does not exist right now due to conditional rendering -> auto-skip
            idx = if (searchDirection >= 0) findNextValidIndex(idx) else findPreviousValidIndex(idx)
        }
        return false
    }

    private fun isOutsideSafeViewport(rect: Rect, safeTopPx: Float = 0f): Boolean {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return false
        return rect.top < safeTopPx ||
            rect.bottom > viewportSize.height.toFloat() ||
            rect.left < 0f ||
            rect.right > viewportSize.width.toFloat()
    }
}

@Composable
fun rememberSpotlightTourState(
    steps: List<SpotlightStep>,
    onPersistCompleted: () -> Unit
): SpotlightTourState {
    val latestPersist by rememberUpdatedState(onPersistCompleted)
    val state = remember {
        SpotlightTourState(steps = steps, onPersistCompleted = { latestPersist() })
    }
    state.updateSteps(steps)
    return state
}
