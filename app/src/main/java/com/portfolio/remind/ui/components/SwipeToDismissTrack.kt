package com.portfolio.remind.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.remindColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object SwipeConfirmPhysics {
    const val COMMIT_PROGRESS_THRESHOLD = 0.80f
    const val FLING_VELOCITY_THRESHOLD_PX = 1_400f
    const val FLING_MIN_PROGRESS = 0.45f

    fun clampOffset(offsetPx: Float, maxDragPx: Float): Float {
        if (maxDragPx <= 0f) return 0f
        return offsetPx.coerceIn(0f, maxDragPx)
    }

    fun normalizedProgress(offsetPx: Float, maxDragPx: Float): Float {
        if (maxDragPx <= 0f) return 0f
        return (offsetPx / maxDragPx).coerceIn(0f, 1f)
    }

    fun shouldCommit(progress: Float, velocityPxPerSec: Float): Boolean {
        return progress >= COMMIT_PROGRESS_THRESHOLD ||
            (progress >= FLING_MIN_PROGRESS && velocityPxPerSec >= FLING_VELOCITY_THRESHOLD_PX)
    }
}

@Composable
fun SwipeToDismissTrack(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onProgressChanged: (Float) -> Unit = {},
) {
    val colors = remindColors()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val trackHeight = 68.dp
    val thumbSize = 56.dp
    val inset = 6.dp
    val insetPx = with(density) { inset.toPx() }
    val thumbSizePx = with(density) { thumbSize.toPx() }

    var maxDragPx by remember { mutableFloatStateOf(1f) }
    val currentMaxDragPx by rememberUpdatedState(maxDragPx)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    val offsetAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var hasCommitted by remember { mutableStateOf(false) }
    var passedThreshold by remember { mutableStateOf(false) }
    val dismissDispatched = remember { AtomicBoolean(false) }
    fun dispatchDismissOnce() {
        if (dismissDispatched.compareAndSet(false, true)) {
            currentOnDismiss()
        }
    }

    val progress = SwipeConfirmPhysics.normalizedProgress(offsetAnim.value, maxDragPx)
    val currentOnProgressChanged by rememberUpdatedState(onProgressChanged)
    LaunchedEffect(progress) {
        currentOnProgressChanged(progress)
    }
    val thumbScale by animateFloatAsState(
        targetValue = when {
            hasCommitted -> 1.04f
            isDragging -> 1.05f
            else -> 1.0f
        },
        animationSpec = RemindMotion.tactilePressSpring(),
        label = "swipeThumbScale",
    )

    val borderColor by animateColorAsState(
        targetValue = if (passedThreshold || hasCommitted) {
            colors.success.copy(alpha = 0.85f)
        } else {
            colors.specularHighlight
        },
        animationSpec = tween(180),
        label = "swipeBorderColor",
    )
    val thumbFill by animateColorAsState(
        targetValue = if (passedThreshold || hasCommitted) colors.success else colors.ctaPillBackground,
        animationSpec = tween(180),
        label = "swipeThumbFill",
    )
    val thumbIconTint by animateColorAsState(
        targetValue = if (passedThreshold || hasCommitted) Color(0xFF04210F) else colors.ctaPillContent,
        animationSpec = tween(180),
        label = "swipeThumbTint",
    )

    val chevronTransition = rememberInfiniteTransition(label = "swipeChevrons")
    val shimmerPhase by chevronTransition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerPhase",
    )

    val trackShape = RoundedCornerShape(999.dp)
    val trailStartColor = colors.primary
    val trailSuccessColor = colors.success
    val grabSlopPx = with(density) { 56.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
            .onSizeChanged { size ->
                val computed = (size.width.toFloat() - thumbSizePx - insetPx * 2f).coerceAtLeast(1f)
                maxDragPx = computed
            }
            .clip(trackShape)
            .background(colors.surfaceCard.copy(alpha = 0.90f))
            .drawBehind {
                val p = SwipeConfirmPhysics.normalizedProgress(offsetAnim.value, maxDragPx)
                if (p > 0.01f) {
                    val trailWidth = (insetPx + offsetAnim.value + thumbSizePx).coerceAtMost(size.width)
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    val leadColor = if (p >= SwipeConfirmPhysics.COMMIT_PROGRESS_THRESHOLD) {
                        trailSuccessColor.copy(alpha = 0.44f)
                    } else {
                        trailStartColor.copy(alpha = 0.16f + p * 0.22f)
                    }
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                leadColor.copy(alpha = leadColor.alpha * 0.45f),
                                leadColor,
                            ),
                            startX = 0f,
                            endX = trailWidth,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(trailWidth, size.height),
                        cornerRadius = corner,
                    )
                }
            }
            .border(
                width = if (passedThreshold || hasCommitted) 1.5.dp else 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        borderColor,
                        if (passedThreshold || hasCommitted) {
                            colors.success.copy(alpha = 0.45f)
                        } else {
                            colors.outlineVariant.copy(alpha = 0.45f)
                        },
                    ),
                ),
                shape = trackShape,
            )
            .pointerInput(Unit) {
                val velocityTracker = VelocityTracker()
                var dragActive = false
                var dragOffsetPx = 0f
                var animJob: Job? = null
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        if (hasCommitted) return@detectHorizontalDragGestures
                        if (startOffset.x > offsetAnim.value + thumbSizePx + insetPx * 2f + grabSlopPx) {
                            dragActive = false
                            return@detectHorizontalDragGestures
                        }
                        animJob?.cancel()
                        dragActive = true
                        isDragging = true
                        dragOffsetPx = offsetAnim.value
                        velocityTracker.resetTracking()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!dragActive || hasCommitted) return@detectHorizontalDragGestures
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val max = currentMaxDragPx
                        dragOffsetPx = SwipeConfirmPhysics.clampOffset(dragOffsetPx + dragAmount, max)
                        val nextProgress = SwipeConfirmPhysics.normalizedProgress(dragOffsetPx, max)
                        val nowPast = nextProgress >= SwipeConfirmPhysics.COMMIT_PROGRESS_THRESHOLD
                        if (nowPast && !passedThreshold) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        passedThreshold = nowPast
                        val target = dragOffsetPx
                        animJob?.cancel()
                        animJob = scope.launch {
                            offsetAnim.snapTo(target)
                        }
                    },
                    onDragEnd = {
                        if (!dragActive || hasCommitted) return@detectHorizontalDragGestures
                        dragActive = false
                        isDragging = false
                        val max = currentMaxDragPx
                        val curProgress = SwipeConfirmPhysics.normalizedProgress(dragOffsetPx, max)
                        val velocityX = velocityTracker.calculateVelocity().x
                        if (SwipeConfirmPhysics.shouldCommit(curProgress, velocityX)) {
                            hasCommitted = true
                            passedThreshold = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            animJob?.cancel()
                            animJob = scope.launch {
                                try {
                                    offsetAnim.animateTo(
                                        targetValue = max,
                                        animationSpec = tween(
                                            durationMillis = 110,
                                            easing = RemindMotion.aquamorphicEasing,
                                        ),
                                    )
                                } finally {
                                    dispatchDismissOnce()
                                }
                            }
                        } else {
                            passedThreshold = false
                            animJob?.cancel()
                            animJob = scope.launch {
                                offsetAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = RemindMotion.swipeSnapBackSpring(),
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        if (!dragActive || hasCommitted) return@detectHorizontalDragGestures
                        dragActive = false
                        isDragging = false
                        passedThreshold = false
                        animJob?.cancel()
                        animJob = scope.launch {
                            offsetAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = RemindMotion.swipeSnapBackSpring(),
                            )
                        }
                    },
                )
            }
            .semantics(mergeDescendants = true) {
                contentDescription = "Swipe right to dismiss alarm"
                onClick(label = "Dismiss alarm") {
                    if (!hasCommitted) {
                        hasCommitted = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        dispatchDismissOnce()
                    }
                    true
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Center prompt
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 72.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = passedThreshold || hasCommitted,
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.94f))
                        .togetherWith(fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.94f))
                },
                label = "swipePrompt",
            ) { readyToRelease ->
                Text(
                    text = if (readyToRelease) "Release to Dismiss" else "Swipe to Dismiss",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    color = if (readyToRelease) colors.success else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (readyToRelease) 1f else (1f - progress * 1.15f).coerceIn(0.18f, 1f)
                    },
                )
            }
        }

        // Animated shimmer chevrons on right side (fade out while dragging)
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 22.dp)
                .graphicsLayer {
                    alpha = (1f - progress * 2.2f).coerceIn(0f, 1f)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((-6).dp),
        ) {
            repeat(3) { index ->
                val dist = kotlin.math.abs(shimmerPhase - index)
                val waveAlpha = (1f - dist).coerceIn(0.18f, 0.85f)
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { alpha = waveAlpha },
                )
            }
        }

        // Draggable tactile thumb (zero-reflow GPU translationX)
        Box(
            modifier = Modifier
                .padding(start = inset)
                .size(thumbSize)
                .graphicsLayer {
                    translationX = offsetAnim.value
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .clip(CircleShape)
                .background(thumbFill)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.28f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = passedThreshold || hasCommitted,
                transitionSpec = {
                    (fadeIn(tween(140)) + scaleIn(RemindMotion.tactilePressSpring(), initialScale = 0.65f))
                        .togetherWith(fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.65f))
                },
                label = "swipeThumbIcon",
            ) { confirmed ->
                Icon(
                    imageVector = if (confirmed) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = thumbIconTint,
                    modifier = Modifier.size(if (confirmed) 26.dp else 28.dp),
                )
            }
        }
    }
}
