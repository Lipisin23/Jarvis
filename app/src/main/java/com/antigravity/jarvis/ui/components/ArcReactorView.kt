package com.antigravity.jarvis.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.antigravity.jarvis.service.JarvisState
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisGold
import com.antigravity.jarvis.ui.theme.JarvisGreen
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcReactorView(
    state: JarvisState,
    modifier: Modifier = Modifier,
    rmsLevel: Float = 0f,
    size: Dp = 220.dp,
    onClick: () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ArcReactorTransitions")

    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    JarvisState.THINKING -> 2000
                    JarvisState.LISTENING_USER_COMMAND, JarvisState.FOLLOW_UP_WAITING -> 4000
                    JarvisState.SPEAKING -> 3000
                    else -> 8000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "Rotation"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    JarvisState.LISTENING_USER_COMMAND -> 600
                    JarvisState.SPEAKING -> 800
                    else -> 1800
                }
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Pulse"
    )

    val primaryColor = when (state) {
        JarvisState.THINKING -> JarvisGold
        JarvisState.SPEAKING -> JarvisGreen
        else -> JarvisCyan
    }

    Box(
        modifier = modifier
            .size(size)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2, this.size.height / 2)
            val radius = (this.size.minDimension / 2) * 0.88f

            // 1. Outermost Ambient Glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.25f),
                        primaryColor.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.15f
                ),
                radius = radius * 1.15f,
                center = center
            )

            // 2. Outer Ring
            drawCircle(
                color = primaryColor.copy(alpha = 0.35f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // 3. Rotating Segmented Arcs (Outer)
            rotate(rotationAngle, pivot = center) {
                val numArcs = 8
                val arcSweep = 360f / numArcs
                for (i in 0 until numArcs) {
                    drawArc(
                        color = primaryColor.copy(alpha = 0.7f),
                        startAngle = i * arcSweep + 6f,
                        sweepAngle = arcSweep - 12f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius * 0.88f, center.y - radius * 0.88f),
                        size = androidx.compose.ui.geometry.Size(radius * 1.76f, radius * 1.76f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // 4. Counter-rotating Intermediate Tech Ticks
            rotate(-rotationAngle * 1.4f, pivot = center) {
                val tickCount = 24
                for (i in 0 until tickCount) {
                    val angle = Math.toRadians((i * (360.0 / tickCount)))
                    val innerR = radius * 0.68f
                    val outerR = radius * 0.76f
                    val start = Offset(
                        (center.x + innerR * cos(angle)).toFloat(),
                        (center.y + innerR * sin(angle)).toFloat()
                    )
                    val end = Offset(
                        (center.x + outerR * cos(angle)).toFloat(),
                        (center.y + outerR * sin(angle)).toFloat()
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = if (i % 3 == 0) 0.8f else 0.3f),
                        start = start,
                        end = end,
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // 5. Dynamic Audio Reactive Ring
            val reactiveBonus = (rmsLevel.coerceIn(0f, 15f) / 15f) * 0.15f
            val coreR = radius * 0.45f * (pulseScale + reactiveBonus)

            drawCircle(
                color = primaryColor.copy(alpha = 0.5f),
                radius = coreR,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // 6. Central Arc Reactor Core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White,
                        primaryColor,
                        primaryColor.copy(alpha = 0.4f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = coreR * 0.8f
                ),
                radius = coreR * 0.8f,
                center = center
            )
        }
    }
}
