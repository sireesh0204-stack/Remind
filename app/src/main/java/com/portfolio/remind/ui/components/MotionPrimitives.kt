package com.portfolio.remind.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.remindColors

@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    breathing: Boolean = false,
    tilt: Tilt3D? = null,
    energyBoost: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    val activeTilt = if (tilt != null) {
        tilt
    } else {
        val sensorTilt by rememberGyroTilt()
        sensorTilt
    }

    Box(modifier = modifier) {
        Theme3DBackdrop(
            modifier = Modifier.matchParentSize(),
            tilt = activeTilt,
            breathing = breathing,
            energyBoost = energyBoost,
        )
        content()
    }
}

@Composable
fun SpecularSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = remindColors().surfaceCard,
    borderAccent: Color? = null,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = remindColors()
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            borderAccent ?: colors.specularHighlight,
            colors.outlineVariant.copy(alpha = if (colors.isDark) 0.42f else 0.72f),
        ),
    )

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.975f else 1f,
            animationSpec = RemindMotion.tactilePressSpring(),
            label = "specularPress",
        )
        Surface(
            modifier = modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material.ripple.rememberRipple(),
                    onClickLabel = onClickLabel,
                    role = Role.Button,
                    onClick = onClick,
                ),
            shape = shape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderBrush),
        ) {
            Box(content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderBrush),
        ) {
            Box(content = content)
        }
    }
}

@Composable
fun TactilePillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    useCtaColors: Boolean = true,
    minHeight: Dp = 56.dp,
    cornerRadius: Dp = 999.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = remindColors()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.955f else 1f,
        animationSpec = RemindMotion.tactilePressSpring(),
        label = "pillBtnScale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (useCtaColors) {
        Brush.horizontalGradient(
            colors = listOf(colors.ctaPillBackground, colors.ctaPillGradientEnd),
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(colors.primary, colors.primary),
        )
    }
    val contentColor = if (useCtaColors) colors.ctaPillContent else colors.onPrimary

    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .background(brush = bgBrush, shape = shape)
            .border(
                width = 1.dp,
                color = if (colors.isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.35f),
                shape = shape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material.ripple.rememberRipple(color = contentColor),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content,
            )
        }
    }
}

@Composable
fun <T> SlidingPillTabBar(
    items: List<T>,
    selectedIndex: Int,
    labelFor: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    badgeCountFor: (T) -> Int = { 0 },
    alertBadgeFor: (T) -> Boolean = { false },
) {
    if (items.isEmpty()) return
    val colors = remindColors()
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val selectedItem = items[safeIndex]
    val isAlertSelected = alertBadgeFor(selectedItem)
    val capsuleFill by animateColorAsState(
        targetValue = if (isAlertSelected) colors.errorContainer else colors.primaryContainer,
        animationSpec = tween(220),
        label = "tabCapsuleFill",
    )
    val capsuleBorder by animateColorAsState(
        targetValue = if (isAlertSelected) colors.error.copy(alpha = 0.65f) else colors.primary.copy(alpha = 0.50f),
        animationSpec = tween(220),
        label = "tabCapsuleBorder",
    )

    val containerShape = RoundedCornerShape(18.dp)
    val pillShape = RoundedCornerShape(14.dp)
    val density = LocalDensity.current
    var rowHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(if (colors.isDark) colors.surfaceElevated.copy(alpha = 0.72f) else colors.surfaceLow)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(colors.specularHighlight, colors.outlineVariant.copy(alpha = 0.4f)),
                ),
                shape = containerShape,
            )
            .padding(4.dp)
            .heightIn(min = 48.dp),
    ) {
        val slotWidthDp = maxWidth / items.size
        val slotWidthPx = with(density) { slotWidthDp.toPx() }
        val indicatorOffsetPx by animateFloatAsState(
            targetValue = safeIndex * slotWidthPx,
            animationSpec = RemindMotion.pillIndicatorSpring(),
            label = "slidingPillOffset",
        )
        val indicatorHeightDp = if (rowHeightPx > 0) {
            with(density) { rowHeightPx.toDp() }.coerceAtLeast(48.dp)
        } else {
            48.dp
        }

        Box(
            modifier = Modifier
                .width(slotWidthDp)
                .height(indicatorHeightDp)
                .graphicsLayer { translationX = indicatorOffsetPx }
                .clip(pillShape)
                .background(capsuleFill)
                .border(1.dp, capsuleBorder, pillShape),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == safeIndex
                val isAlert = alertBadgeFor(item)
                val badgeCount = badgeCountFor(item)
                val textColor by animateColorAsState(
                    targetValue = when {
                        selected && isAlert -> colors.error
                        selected -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                    animationSpec = tween(180),
                    label = "tabLabelColor_$index",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .clickable(
                            role = Role.Tab,
                            onClick = { onSelect(index, item) },
                        )
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = labelFor(item),
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isAlert) colors.error else colors.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}
