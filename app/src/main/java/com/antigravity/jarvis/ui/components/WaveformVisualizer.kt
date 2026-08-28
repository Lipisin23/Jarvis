package com.antigravity.jarvis.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.antigravity.jarvis.ui.theme.JarvisCyan
import kotlin.random.Random

@Composable
fun WaveformVisualizer(
    rmsLevel: Float,
    isListening: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 16,
    maxHeight: Dp = 48.dp
) {
    val normalizedRms = if (isListening) (rmsLevel.coerceIn(0f, 15f) / 15f) else 0.05f

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val factor = when (i % 4) {
                0 -> 1.0f
                1 -> 0.7f
                2 -> 0.9f
                else -> 0.5f
            }
            val targetHeightFraction = (normalizedRms * factor + 0.1f).coerceIn(0.1f, 1.0f)
            val animatedFraction by animateFloatAsState(
                targetValue = targetHeightFraction,
                animationSpec = tween(durationMillis = 80),
                label = "bar_$i"
            )

            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(maxHeight * animatedFraction)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        JarvisCyan.copy(
                            alpha = (0.3f + animatedFraction * 0.7f).coerceIn(0.3f, 1.0f)
                        )
                    )
            )
        }
    }
}
