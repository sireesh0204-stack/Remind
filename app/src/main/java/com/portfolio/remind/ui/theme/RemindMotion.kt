package com.portfolio.remind.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset

object RemindMotion {
    fun tactilePressSpring() = spring<Float>(dampingRatio = 0.46f, stiffness = 380f)
    fun pressScaleSpring() = tactilePressSpring()
    fun spatialGlideSpring() = spring<IntOffset>(dampingRatio = 1.0f, stiffness = 700f)
    fun sheetOffsetSpring() = spatialGlideSpring()
    fun spatialFloatSpring() = spring<Float>(dampingRatio = 1.0f, stiffness = 600f)
    fun fadeSpring() = spatialFloatSpring()
    fun pillIndicatorSpring() = spring<Float>(dampingRatio = 0.68f, stiffness = 360f)
    fun swipeSnapBackSpring() = spring<Float>(dampingRatio = 0.58f, stiffness = 420f)
    fun itemPlacementSpring() = spring<IntOffset>(dampingRatio = 0.85f, stiffness = 420f)

    val aquamorphicEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
}
