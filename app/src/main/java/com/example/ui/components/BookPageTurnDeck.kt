package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.PaperElevationLevel
import com.example.ui.theme.softPaperShadow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Direction of a physical paper book page turn.
 */
enum class PageTurnDirection {
    NEXT,
    PREVIOUS
}

/**
 * Imperative token representing an active page-turn transition between two items.
 */
data class PageTurnTransition<T>(
    val id: Long,
    val direction: PageTurnDirection,
    val fromItem: T,
    val fromWasFlipped: Boolean,
    val toItem: T
)

private val PaperPageTurnEasing = CubicBezierEasing(0.28f, 0.08f, 0.22f, 1.0f)

/**
 * Tactile 3D paper-book folio deck that simulates turning a physical parchment page
 * around a left book spine, complete with:
 * - Stacked deckle-edge paper leaves peeking beneath the active card
 * - Spine-anchored 3D perspective rotation with dynamic page-curl sheen & fold shadow
 * - Sweeping cast shadow projected onto the newly uncovered underlying page
 * - Interactive horizontal drag gesture for live finger-driven page turning
 */
@Composable
fun <T> BookPageTurnDeck(
    currentItem: T,
    nextPreviewItem: T?,
    previousPreviewItem: T?,
    activeTransition: PageTurnTransition<T>?,
    canTurnNext: Boolean,
    canTurnPrevious: Boolean,
    onInteractiveTurnComplete: (PageTurnDirection) -> Unit,
    onProgrammaticTurnFinished: () -> Unit,
    modifier: Modifier = Modifier,
    minCardHeight: Dp = 280.dp,
    cornerRadius: Dp = 16.dp,
    pageContent: @Composable (item: T, isTurningLeaf: Boolean, forceFlipped: Boolean?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val extColors = MoWuTheme.colors

    var deckWidthPx by remember { mutableFloatStateOf(1f) }
    val programmaticProgress = remember { Animatable(0f) }

    // Interactive finger drag state (0f = resting, positive = dragging left/NEXT, negative = dragging right/PREVIOUS)
    var dragDirection by remember { mutableStateOf<PageTurnDirection?>(null) }
    val interactiveProgress = remember { Animatable(0f) }
    var isCompletingDrag by remember { mutableStateOf(false) }

    // Drive programmatic page turn (triggered by SM-2 rating or prev/next buttons)
    LaunchedEffect(activeTransition?.id) {
        if (activeTransition != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            programmaticProgress.snapTo(0f)
            programmaticProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 480,
                    easing = PaperPageTurnEasing
                )
            )
            onProgrammaticTurnFinished()
            programmaticProgress.snapTo(0f)
        }
    }

    val isProgrammaticActive = activeTransition != null
    val isInteractiveActive = dragDirection != null && (interactiveProgress.value > 0.002f || isCompletingDrag)

    val effectiveDirection: PageTurnDirection? = when {
        isProgrammaticActive -> activeTransition?.direction
        isInteractiveActive -> dragDirection
        else -> null
    }
    val turnProgress: Float = when {
        isProgrammaticActive -> programmaticProgress.value.coerceIn(0f, 1f)
        isInteractiveActive -> interactiveProgress.value.coerceIn(0f, 1f)
        else -> 0f
    }

    val cardShape = RoundedCornerShape(cornerRadius)
    val shadowTone = extColors.shadowSpot
    val highlightTone = extColors.cardTopHighlight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { deckWidthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(currentItem, canTurnNext, canTurnPrevious, isProgrammaticActive) {
                if (isProgrammaticActive) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        isCompletingDrag = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (isCompletingDrag) return@detectHorizontalDragGestures
                        val deltaFraction = -dragAmount / (deckWidthPx * 0.72f)
                        val currentDir = dragDirection
                        val targetDir = when {
                            currentDir != null -> currentDir
                            dragAmount < 0f && canTurnNext -> PageTurnDirection.NEXT
                            dragAmount > 0f && canTurnPrevious -> PageTurnDirection.PREVIOUS
                            else -> null
                        }

                        if (targetDir != null) {
                            if (dragDirection == null) {
                                dragDirection = targetDir
                            }
                            change.consume()
                            val signedDelta = if (targetDir == PageTurnDirection.NEXT) deltaFraction else -deltaFraction
                            val nextVal = (interactiveProgress.value + signedDelta).coerceIn(0f, 1f)
                            scope.launch {
                                interactiveProgress.snapTo(nextVal)
                            }
                        }
                    },
                    onDragEnd = {
                        val activeDir = dragDirection ?: return@detectHorizontalDragGestures
                        val currentVal = interactiveProgress.value
                        if (currentVal >= 0.22f) {
                            isCompletingDrag = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                interactiveProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = ((1f - currentVal) * 380f).toInt().coerceIn(140, 380),
                                        easing = PaperPageTurnEasing
                                    )
                                )
                                onInteractiveTurnComplete(activeDir)
                                interactiveProgress.snapTo(0f)
                                dragDirection = null
                                isCompletingDrag = false
                            }
                        } else {
                            scope.launch {
                                interactiveProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                                dragDirection = null
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            interactiveProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(stiffness = Spring.StiffnessMedium)
                            )
                            dragDirection = null
                            isCompletingDrag = false
                        }
                    }
                )
            }
            .padding(bottom = 12.dp, end = 6.dp)
    ) {
        // 1. Stacked Paper Folio Edges (bottom-most peeking parchment sheets)
        if (canTurnNext || canTurnPrevious) {
            StackedPaperUnderleaf(
                offsetX = 6.dp,
                offsetY = 10.dp,
                alpha = 0.72f,
                minCardHeight = minCardHeight,
                cornerRadius = cornerRadius
            )
            StackedPaperUnderleaf(
                offsetX = 3.dp,
                offsetY = 5.dp,
                alpha = 0.88f,
                minCardHeight = minCardHeight,
                cornerRadius = cornerRadius
            )
        }

        // 2. Render either static resting page or 2-layer 3D book page-turn transition
        if (effectiveDirection == null) {
            // Resting active card with subtle book-spine crease shading
            BookSpineWrapper(
                cornerRadius = cornerRadius,
                shadowTone = shadowTone
            ) {
                pageContent(currentItem, false, null)
            }
        } else if (effectiveDirection == PageTurnDirection.NEXT) {
            val underItem = if (isProgrammaticActive) {
                activeTransition!!.toItem
            } else {
                nextPreviewItem ?: currentItem
            }
            val turningItem = if (isProgrammaticActive) {
                activeTransition!!.fromItem
            } else {
                currentItem
            }
            val turningFlipped = if (isProgrammaticActive) activeTransition!!.fromWasFlipped else null

            // Layer A: Newly uncovered next page rising gently as cast shadow recedes across it
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val liftScale = 0.978f + (0.022f * turnProgress)
                        scaleX = liftScale
                        scaleY = liftScale
                        translationY = (1f - turnProgress) * 4.dp.toPx()
                    }
                    .clip(cardShape)
                    .drawWithContent {
                        drawContent()
                        drawRecedingPageCastShadow(
                            progress = turnProgress,
                            shadowColor = shadowTone
                        )
                    }
            ) {
                BookSpineWrapper(
                    cornerRadius = cornerRadius,
                    shadowTone = shadowTone
                ) {
                    pageContent(underItem, false, false)
                }
            }

            // Layer B: Outgoing top page peeling smoothly around the left book spine
            val turnAngle = -112f * turnProgress
            val fadeAlpha = if (turnProgress > 0.78f) {
                (1f - ((turnProgress - 0.78f) / 0.22f)).coerceIn(0f, 1f)
            } else {
                1f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.015f, 0.5f)
                        rotationY = turnAngle
                        cameraDistance = 18f * density
                        // Subtle organic paper lift mid-turn
                        val archLift = kotlin.math.sin(turnProgress * Math.PI).toFloat()
                        translationY = -archLift * 5.dp.toPx()
                        alpha = fadeAlpha
                    }
                    .clip(cardShape)
                    .drawWithContent {
                        drawContent()
                        drawTurningLeafLighting(
                            progress = turnProgress,
                            shadowColor = shadowTone,
                            highlightColor = highlightTone
                        )
                    }
            ) {
                BookSpineWrapper(
                    cornerRadius = cornerRadius,
                    shadowTone = shadowTone
                ) {
                    pageContent(turningItem, true, turningFlipped)
                }
            }
        } else {
            // PageTurnDirection.PREVIOUS: previous folio sweeps back in over the current page from the left spine
            val underItem = if (isProgrammaticActive) {
                activeTransition!!.fromItem
            } else {
                currentItem
            }
            val underFlipped = if (isProgrammaticActive) activeTransition!!.fromWasFlipped else null
            val incomingItem = if (isProgrammaticActive) {
                activeTransition!!.toItem
            } else {
                previousPreviewItem ?: currentItem
            }

            // Layer A: Current page resting beneath, gently darkened as the previous sheet settles back down
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val settleScale = 1f - (0.020f * turnProgress)
                        scaleX = settleScale
                        scaleY = settleScale
                    }
                    .clip(cardShape)
                    .drawWithContent {
                        drawContent()
                        drawRecedingPageCastShadow(
                            progress = 1f - turnProgress,
                            shadowColor = shadowTone
                        )
                    }
            ) {
                BookSpineWrapper(
                    cornerRadius = cornerRadius,
                    shadowTone = shadowTone
                ) {
                    pageContent(underItem, false, underFlipped)
                }
            }

            // Layer B: Incoming previous page unfolding from left spine (-108 deg -> 0 deg)
            val reverseProgress = 1f - turnProgress
            val turnAngle = -108f * reverseProgress
            val entryAlpha = (turnProgress / 0.22f).coerceIn(0f, 1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.015f, 0.5f)
                        rotationY = turnAngle
                        cameraDistance = 18f * density
                        val archLift = kotlin.math.sin(turnProgress * Math.PI).toFloat()
                        translationY = -archLift * 5.dp.toPx()
                        alpha = entryAlpha
                    }
                    .clip(cardShape)
                    .drawWithContent {
                        drawContent()
                        drawTurningLeafLighting(
                            progress = reverseProgress,
                            shadowColor = shadowTone,
                            highlightColor = highlightTone
                        )
                    }
            ) {
                BookSpineWrapper(
                    cornerRadius = cornerRadius,
                    shadowTone = shadowTone
                ) {
                    pageContent(incomingItem, true, false)
                }
            }
        }
    }
}

/**
 * Peeking paper leaf underneath the top card to convey a bound stack of study folios.
 */
@Composable
private fun BoxScope.StackedPaperUnderleaf(
    offsetX: Dp,
    offsetY: Dp,
    alpha: Float,
    minCardHeight: Dp,
    cornerRadius: Dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = Modifier
            .matchParentSize()
            .heightIn(min = minCardHeight)
            .graphicsLayer {
                translationX = offsetX.toPx()
                translationY = offsetY.toPx()
                this.alpha = alpha
            }
            .softPaperShadow(
                level = PaperElevationLevel.Subtle,
                cornerRadius = cornerRadius,
                shape = shape
            ),
        shape = shape,
        color = MoWuTheme.colors.cardElevated,
        border = BorderStroke(0.8.dp, MoWuTheme.colors.hairlineBorder.copy(alpha = 0.78f)),
        tonalElevation = 0.dp
    ) {}
}

/**
 * Adds a delicate warm left-edge book-spine crease highlight & shadow overlay to a card page.
 */
@Composable
private fun BookSpineWrapper(
    cornerRadius: Dp,
    shadowTone: Color,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .drawWithContent {
                drawContent()
                val spineWidth = 14.dp.toPx()
                // Subtle warm spine binding gutter shadow along the left margin
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            shadowTone.copy(alpha = 0.11f),
                            shadowTone.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        startX = 0f,
                        endX = spineWidth
                    ),
                    topLeft = Offset.Zero,
                    size = Size(spineWidth, size.height)
                )
            }
    ) {
        content()
    }
}

/**
 * Draws the warm sepia cast shadow sweeping smoothly across the underlying page
 * as the top leaf peels back from right to left.
 */
private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawRecedingPageCastShadow(
    progress: Float,
    shadowColor: Color
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.01f || p >= 0.99f) return

    // Shadow front sweeps from right edge toward the left spine
    val shadowEdgeX = size.width * (1f - p * 0.92f)
    val bandWidth = (size.width * 0.34f).coerceAtLeast(36.dp.toPx())
    val peakAlpha = (0.24f * (1f - abs(p - 0.38f) * 1.1f)).coerceIn(0.03f, 0.24f)

    // Soft diffused tint behind the turning crease
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                shadowColor.copy(alpha = peakAlpha * 0.65f),
                shadowColor.copy(alpha = peakAlpha),
                Color.Transparent
            ),
            startX = (shadowEdgeX - bandWidth).coerceAtLeast(0f),
            endX = (shadowEdgeX + bandWidth * 0.35f).coerceAtMost(size.width)
        ),
        topLeft = Offset.Zero,
        size = size
    )
}

/**
 * Draws warm paper-curl specular sheen and fold shading on the actively turning sheet.
 */
private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawTurningLeafLighting(
    progress: Float,
    shadowColor: Color,
    highlightColor: Color
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.01f) return

    val curveStrength = kotlin.math.sin(p * Math.PI).toFloat().coerceIn(0f, 1f)

    // Subtle luminous paper bend highlight across the middle crest
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                shadowColor.copy(alpha = 0.14f * p),
                highlightColor.copy(alpha = 0.26f * curveStrength),
                shadowColor.copy(alpha = 0.18f * curveStrength)
            ),
            startX = 0f,
            endX = size.width
        ),
        topLeft = Offset.Zero,
        size = size
    )
}
