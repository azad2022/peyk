package com.example.ui.spotlight

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalChatPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Registers the root overlay coordinate frame and tracks configuration/size changes automatically.
 */
fun Modifier.spotlightOverlayRoot(state: SpotlightTourState): Modifier =
    this.onGloballyPositioned { coords ->
        val origin = coords.positionInWindow()
        if (state.overlayOriginInWindow != origin) {
            state.overlayOriginInWindow = origin
        }
        val size = coords.size
        if (state.viewportSize != size) {
            state.viewportSize = size
        }
        if (size.width > 0 && size.height > 0 && !state.isRootLaidOut) {
            state.isRootLaidOut = true
        }
    }

/**
 * Registers any Composable as a spotlight tour target in window/overlay coordinates.
 * Automatically updates on layout, scroll, rotation, or font-scale changes and cleans up on disposal.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.spotlightTarget(
    state: SpotlightTourState,
    id: String
): Modifier = composed {
    val requester = remember(id) { BringIntoViewRequester() }

    DisposableEffect(state, id) {
        onDispose {
            state.unregisterTarget(id)
        }
    }

    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val windowBounds = coords.boundsInWindow()
            val origin = state.overlayOriginInWindow
            val localBounds = Rect(
                left = windowBounds.left - origin.x,
                top = windowBounds.top - origin.y,
                right = windowBounds.right - origin.x,
                bottom = windowBounds.bottom - origin.y
            )
            val vp = state.viewportSize
            val visibleInVp = vp.width <= 0 || vp.height <= 0 || (
                localBounds.bottom > 0f &&
                    localBounds.top < vp.height.toFloat() &&
                    localBounds.right > 0f &&
                    localBounds.left < vp.width.toFloat()
                )
            state.registerTargetIfChanged(
                id = id,
                left = windowBounds.left - origin.x,
                top = windowBounds.top - origin.y,
                right = windowBounds.right - origin.x,
                bottom = windowBounds.bottom - origin.y,
                bringIntoViewRequester = requester,
                isVisibleInViewport = visibleInVp
            )
        }
}

@Composable
fun SpotlightTourOverlay(
    state: SpotlightTourState,
    modifier: Modifier = Modifier
) {
    val step = state.currentStep
    val targetInfo = state.currentTargetInfo
    if (!state.isActive || step == null) return

    // If a step's target vanished dynamically while active (conditional render), skip cleanly
    LaunchedEffect(state.isActive, state.isTransitioning, step.id, targetInfo == null) {
        if (state.isActive && !state.isTransitioning && (targetInfo == null || targetInfo.boundsInOverlay.isEmpty)) {
            delay(220L)
            if (!state.isTransitioning &&
                (state.currentTargetInfo == null || state.currentTargetInfo?.boundsInOverlay?.isEmpty == true)
            ) {
                state.next()
            }
        }
    }

    if (targetInfo == null || targetInfo.boundsInOverlay.isEmpty) return

    BackHandler(enabled = true) {
        state.skip()
    }

    val palette = LocalChatPalette.current
    val density = LocalDensity.current
    val parentLayoutDir = LocalLayoutDirection.current
    val safeInsets = WindowInsets.safeDrawing
    val safeLeft = safeInsets.getLeft(density, parentLayoutDir)
    val safeTop = safeInsets.getTop(density)
    val safeRight = safeInsets.getRight(density, parentLayoutDir)
    val safeBottom = safeInsets.getBottom(density)

    val padPx = with(density) { step.cutoutPadding.toPx() }
    val targetCornerPx = with(density) { step.cutoutCornerRadius.toPx() }
    val gapPx = with(density) { 14.dp.toPx() }
    val edgeMarginPx = with(density) { 16.dp.toPx() }
    val arrowInsetPx = with(density) { 26.dp.toPx() }
    val arrowHeightDp = 10.dp
    val arrowHalfWidthDp = 9.dp
    val arrowHeightPx = with(density) { arrowHeightDp.toPx() }
    val arrowHalfWidthPx = with(density) { arrowHalfWidthDp.toPx() }

    val rawCutoutRect = Rect(
        left = (targetInfo.boundsInOverlay.left - padPx).coerceAtLeast(0f),
        top = (targetInfo.boundsInOverlay.top - padPx).coerceAtLeast(0f),
        right = (targetInfo.boundsInOverlay.right + padPx)
            .coerceAtMost(state.viewportSize.width.toFloat().coerceAtLeast(1f)),
        bottom = (targetInfo.boundsInOverlay.bottom + padPx)
            .coerceAtMost(state.viewportSize.height.toFloat().coerceAtLeast(1f))
    )

    val animatedCutoutRect by animateRectAsState(
        targetValue = rawCutoutRect,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "spotlight_cutout_rect"
    )
    val animatedCornerPx by animateFloatAsState(
        targetValue = targetCornerPx,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "spotlight_cutout_corner"
    )

    val pulseTransition = rememberInfiniteTransition(label = "spotlight_halo_pulse")
    val haloAlphaState = pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "spotlight_halo_alpha"
    )

    var tooltipSize by remember { mutableStateOf(IntSize.Zero) }
    val cardFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // 3D Paper Rocket Strike Timeline State (0f -> 0.54f 3D swoop flight, 0.54f -> 1f impact & shatter, >=0.56f card reveal)
    val sequenceProgress = remember { Animatable(0f) }
    val rocketBuffer = remember { RocketStageScratchBuffer() }
    var lastTargetCenter by remember { mutableStateOf<Offset?>(null) }
    var activeLaunchOrigin by remember {
        mutableStateOf(
            Offset(
                state.viewportSize.width * 0.5f,
                state.viewportSize.height * 0.52f
            )
        )
    }

    val liveTargetCenter by rememberUpdatedState(rawCutoutRect.center)

    LaunchedEffect(step.id) {
        val destination = rawCutoutRect.center
        activeLaunchOrigin = lastTargetCenter ?: Offset(
            state.viewportSize.width * 0.5f,
            state.viewportSize.height * 0.52f
        )
        lastTargetCenter = destination
        sequenceProgress.snapTo(0f)
        sequenceProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 640, easing = LinearEasing)
        )
    }

    val hasImpacted by remember {
        derivedStateOf { sequenceProgress.value >= ROCKET_IMPACT_FRACTION }
    }
    val isCardRevealed by remember {
        derivedStateOf { sequenceProgress.value >= CARD_REVEAL_FRACTION }
    }

    LaunchedEffect(step.id, hasImpacted) {
        if (hasImpacted) {
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
    }

    LaunchedEffect(step.id, isCardRevealed) {
        if (isCardRevealed) {
            delay(40L)
            runCatching { cardFocusRequester.requestFocus() }
        }
    }

    val cutoutImpactScaleState = animateFloatAsState(
        targetValue = if (hasImpacted) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
        label = "spotlight_cutout_impact_scale"
    )
    val cardRevealAlphaState = animateFloatAsState(
        targetValue = if (isCardRevealed) 1f else 0f,
        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        label = "spotlight_card_reveal_alpha"
    )
    val cardRevealScaleState = animateFloatAsState(
        targetValue = if (isCardRevealed) 1f else 0.90f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 440f),
        label = "spotlight_card_reveal_scale"
    )

    val effectiveTooltipSize = if (tooltipSize.width > 0 && tooltipSize.height > 0) {
        tooltipSize
    } else {
        with(density) { IntSize(296.dp.roundToPx(), 188.dp.roundToPx()) }
    }

    // Solve placement against settled rawCutoutRect (not animatedCutoutRect) to prevent double-spring wobble
    val placement = remember(
        rawCutoutRect,
        effectiveTooltipSize,
        state.viewportSize,
        safeLeft,
        safeTop,
        safeRight,
        safeBottom
    ) {
        computeTooltipPlacement(
            cutoutRect = rawCutoutRect,
            tooltipSize = effectiveTooltipSize,
            viewportSize = state.viewportSize,
            safeLeft = safeLeft,
            safeTop = safeTop,
            safeRight = safeRight,
            safeBottom = safeBottom,
            gapPx = gapPx,
            edgeMarginPx = edgeMarginPx,
            arrowInsetPx = arrowInsetPx
        )
    }

    val animatedCardOffset by animateIntOffsetAsState(
        targetValue = placement.cardOffset,
        animationSpec = spring(
            dampingRatio = 0.88f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "spotlight_card_offset"
    )

    val overlayCd = stringResource(R.string.spotlight_overlay_cd)
    val stepCounterText = stringResource(
        R.string.spotlight_step_counter,
        state.currentDisplayStepNumber,
        state.totalDisplaySteps
    )
    val scrimColor = Color(0xFF040914).copy(alpha = 0.78f)
    val haloColor = palette.accent
    val cardColor = MaterialTheme.colorScheme.surface
    val cardBorderColor = palette.accent.copy(alpha = 0.45f)

    // Pre-allocated Path and Strokes reused across draws to guarantee zero per-frame allocations
    val arrowPath = remember { Path() }
    val haloGlowStroke = remember { Stroke(width = 7f) }
    val haloCoreStroke = remember { Stroke(width = 2.6f) }
    val arrowBorderStroke = remember { Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("spotlight_tour_overlay")
            .semantics {
                contentDescription = overlayCd
                isTraversalGroup = true
                traversalIndex = -1f
            }
    ) {
        // 1. Hardware-composited Scrim + Touch Blocker + Zero-Allocation BlendMode.Clear Cutout.
        //    Pulsing halo is separated below so the infinite pulse does NOT redraw this offscreen buffer!
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            drawRect(color = scrimColor)

            val cutoutScale = cutoutImpactScaleState.value
            if (cutoutScale > 0.01f) {
                val scaledHalfW = (animatedCutoutRect.width * 0.5f) * cutoutScale
                val scaledHalfH = (animatedCutoutRect.height * 0.5f) * cutoutScale
                val cutLeft = animatedCutoutRect.center.x - scaledHalfW
                val cutTop = animatedCutoutRect.center.y - scaledHalfH
                val cutW = scaledHalfW * 2f
                val cutH = scaledHalfH * 2f

                // Punched transparent spotlight cutout (blooms crisply at rocket impact)
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(cutLeft, cutTop),
                    size = Size(cutW, cutH),
                    cornerRadius = CornerRadius(animatedCornerPx, animatedCornerPx),
                    blendMode = BlendMode.Clear
                )
            }

            val revealAlpha = cardRevealAlphaState.value
            val isMeasured = tooltipSize.width > 0 && tooltipSize.height > 0
            if (revealAlpha > 0.02f && isMeasured) {
                val cx = animatedCardOffset.x.toFloat()
                val cy = animatedCardOffset.y.toFloat()
                val cw = tooltipSize.width.toFloat()
                val ch = tooltipSize.height.toFloat()
                val anchor = placement.arrowCenterOffsetPx

                arrowPath.reset()
                when (placement.arrowSide) {
                    SpotlightArrowSide.TOP -> {
                        val ax = cx + anchor
                        arrowPath.moveTo(ax, cy - arrowHeightPx)
                        arrowPath.lineTo(ax - arrowHalfWidthPx, cy + 1f)
                        arrowPath.lineTo(ax + arrowHalfWidthPx, cy + 1f)
                        arrowPath.close()
                    }
                    SpotlightArrowSide.BOTTOM -> {
                        val ax = cx + anchor
                        val edgeY = cy + ch
                        arrowPath.moveTo(ax, edgeY + arrowHeightPx)
                        arrowPath.lineTo(ax - arrowHalfWidthPx, edgeY - 1f)
                        arrowPath.lineTo(ax + arrowHalfWidthPx, edgeY - 1f)
                        arrowPath.close()
                    }
                    SpotlightArrowSide.LEFT -> {
                        val ay = cy + anchor
                        arrowPath.moveTo(cx - arrowHeightPx, ay)
                        arrowPath.lineTo(cx + 1f, ay - arrowHalfWidthPx)
                        arrowPath.lineTo(cx + 1f, ay + arrowHalfWidthPx)
                        arrowPath.close()
                    }
                    SpotlightArrowSide.RIGHT -> {
                        val ay = cy + anchor
                        val edgeX = cx + cw
                        arrowPath.moveTo(edgeX + arrowHeightPx, ay)
                        arrowPath.lineTo(edgeX - 1f, ay - arrowHalfWidthPx)
                        arrowPath.lineTo(edgeX - 1f, ay + arrowHalfWidthPx)
                        arrowPath.close()
                    }
                }
                drawPath(path = arrowPath, color = cardColor.copy(alpha = revealAlpha))
                drawPath(
                    path = arrowPath,
                    color = cardBorderColor.copy(alpha = revealAlpha),
                    style = arrowBorderStroke
                )
            }
        }

        // 1b. Lightweight non-offscreen pulsing halo ring so the offscreen cutout stays cached in VRAM
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cutoutScale = cutoutImpactScaleState.value
            if (hasImpacted && cutoutScale > 0.01f) {
                val scaledHalfW = (animatedCutoutRect.width * 0.5f) * cutoutScale
                val scaledHalfH = (animatedCutoutRect.height * 0.5f) * cutoutScale
                val cutLeft = animatedCutoutRect.center.x - scaledHalfW
                val cutTop = animatedCutoutRect.center.y - scaledHalfH
                val cutW = scaledHalfW * 2f
                val cutH = scaledHalfH * 2f
                val pulseAlpha = haloAlphaState.value
                drawRoundRect(
                    color = haloColor.copy(alpha = pulseAlpha * 0.44f),
                    topLeft = Offset(cutLeft - 4f, cutTop - 4f),
                    size = Size(cutW + 8f, cutH + 8f),
                    cornerRadius = CornerRadius(animatedCornerPx + 4f, animatedCornerPx + 4f),
                    style = haloGlowStroke
                )
                drawRoundRect(
                    color = haloColor.copy(alpha = 0.88f),
                    topLeft = Offset(cutLeft, cutTop),
                    size = Size(cutW, cutH),
                    cornerRadius = CornerRadius(animatedCornerPx, animatedCornerPx),
                    style = haloCoreStroke
                )
            }
        }

        // 2. 3D Origami Paper Rocket Flight & Impact Shatter Layer (draw-phase only, auto-idle at 1f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = sequenceProgress.value
            if (progress < 0.999f) {
                drawSpotlightPaperRocketSequence(
                    progress = progress,
                    launchOrigin = activeLaunchOrigin,
                    targetCenter = liveTargetCenter,
                    accent = haloColor,
                    buffer = rocketBuffer
                )
            }
        }

        // 3. Physical Ltr Coordinate Box for absoluteOffset + RTL Layout inside Tooltip Card
        // Always composed for exact layout measurement; reveals strictly after rocket impact & shatter!
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalLayoutDirection provides parentLayoutDir) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cardColor,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, cardBorderColor),
                        shadowElevation = if (isCardRevealed) 14.dp else 0.dp,
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .absoluteOffset { animatedCardOffset }
                            .widthIn(min = 240.dp, max = 336.dp)
                            .graphicsLayer {
                                alpha = cardRevealAlphaState.value
                                val s = cardRevealScaleState.value
                                scaleX = s
                                scaleY = s
                            }
                            .onSizeChanged { tooltipSize = it }
                            .focusGroup()
                            .focusRequester(cardFocusRequester)
                            .testTag("spotlight_tooltip_card")
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                isTraversalGroup = true
                            }
                    ) {
                        AnimatedContent(
                            targetState = Pair(step, stepCounterText),
                            transitionSpec = {
                                fadeIn(tween(170)) togetherWith fadeOut(tween(120))
                            },
                            label = "spotlight_step_content"
                        ) { (activeStep, activeCounterText) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                // Top bar: Step Progress Pill ("x از y") + Skip Action
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = palette.accent.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = activeCounterText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                                .testTag("spotlight_step_counter")
                                        )
                                    }

                                    TextButton(
                                        onClick = { state.skip() },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("spotlight_skip_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.spotlight_skip),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = activeStep.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = activeStep.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 20.sp
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Action Bar: Previous (hidden on first step) + Next or Finish (only on last step)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (state.canGoPrevious) {
                                        OutlinedButton(
                                            onClick = { scope.launch { state.previous() } },
                                            enabled = isCardRevealed && !state.isTransitioning,
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("spotlight_prev_button")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.spotlight_previous),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                    }

                                    if (state.isLastStep) {
                                        Button(
                                            onClick = { state.finish() },
                                            enabled = isCardRevealed && !state.isTransitioning,
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.accent,
                                                contentColor = palette.onAccent
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("spotlight_finish_button")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.spotlight_finish),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Button(
                                            onClick = { scope.launch { state.next() } },
                                            enabled = isCardRevealed && !state.isTransitioning,
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.accent,
                                                contentColor = palette.onAccent
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("spotlight_next_button")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.spotlight_next),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
