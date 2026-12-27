package com.portfolio.remind.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.tabularNums

@Composable
fun KineticRollingText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val tabularStyle = style.tabularNums()
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = text
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        text.forEachIndexed { index, ch ->
            key(index) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = tween(durationMillis = 220, easing = RemindMotion.aquamorphicEasing),
                            initialOffsetY = { full -> (full * 0.36f).toInt() },
                        ) + fadeIn(tween(180))) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(durationMillis = 180, easing = RemindMotion.aquamorphicEasing),
                                targetOffsetY = { full -> -(full * 0.36f).toInt() },
                            ) + fadeOut(tween(120))
                        )
                    },
                    label = "rollChar_$index",
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        style = tabularStyle,
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
