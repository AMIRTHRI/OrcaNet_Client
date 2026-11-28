package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.OrcaTokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated Obsidian-Aurora Mesh Background whose luminous nebulas subtly react to VPN status.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    enableAnimation: Boolean = true,
    connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    content: @Composable () -> Unit
) {
    val shouldAnimate = enableAnimation && connectionStatus != ConnectionStatus.Disconnected

    val phase by if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "aurora")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "aurora_phase"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val primaryGlow by animateColorAsState(
        targetValue = when (connectionStatus) {
            ConnectionStatus.Connected -> OrcaTokens.MintNeon
            ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> OrcaTokens.CyanNeon
            ConnectionStatus.Error -> OrcaTokens.RoseNeon
            ConnectionStatus.Disconnected -> OrcaTokens.VioletNeon
        },
        animationSpec = tween(durationMillis = 700),
        label = "aurora_primary"
    )

    val secondaryGlow by animateColorAsState(
        targetValue = when (connectionStatus) {
            ConnectionStatus.Connected -> OrcaTokens.CyanNeon
            ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> OrcaTokens.VioletNeon
            ConnectionStatus.Error -> OrcaTokens.MagentaNeon
            ConnectionStatus.Disconnected -> OrcaTokens.MagentaNeon
        },
        animationSpec = tween(durationMillis = 700),
        label = "aurora_secondary"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OrcaTokens.BgVoid)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            // Obsidian midnight canvas base
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        OrcaTokens.BgIndigo.copy(alpha = 0.92f),
                        OrcaTokens.BgDeep,
                        OrcaTokens.BgVoid
                    )
                )
            )

            // Aurora Blob 1: Reactive primary top nebula
            val blob1X = width * 0.28f + cos(phase) * (width * 0.14f)
            val blob1Y = height * 0.20f + sin(phase) * (height * 0.07f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.24f),
                        primaryGlow.copy(alpha = 0.07f),
                        Color.Transparent
                    ),
                    center = Offset(blob1X, blob1Y),
                    radius = width * 0.78f
                ),
                radius = width * 0.78f,
                center = Offset(blob1X, blob1Y)
            )

            // Aurora Blob 2: Reactive secondary lower nebula
            val blob2X = width * 0.76f - sin(phase * 0.8f) * (width * 0.16f)
            val blob2Y = height * 0.56f + cos(phase * 0.8f) * (height * 0.10f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryGlow.copy(alpha = 0.16f),
                        OrcaTokens.PurpleDeep.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(blob2X, blob2Y),
                    radius = width * 0.72f
                ),
                radius = width * 0.72f,
                center = Offset(blob2X, blob2Y)
            )

            // Aurora Blob 3: Center focal halo behind ConnectOrb
            val blob3X = width * 0.5f + sin(phase * 1.2f) * (width * 0.09f)
            val blob3Y = height * 0.36f - cos(phase * 1.2f) * (height * 0.05f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        OrcaTokens.AzureNeon.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = Offset(blob3X, blob3Y),
                    radius = width * 0.52f
                ),
                radius = width * 0.52f,
                center = Offset(blob3X, blob3Y)
            )
        }

        content()
    }
}
