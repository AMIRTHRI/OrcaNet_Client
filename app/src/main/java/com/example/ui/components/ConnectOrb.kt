package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.OrcaTokens
import kotlin.math.cos
import kotlin.math.sin

enum class ConnectionStatus {
    Disconnected,
    Connecting,
    Connected,
    Reconnecting,
    Error
}

/**
 * Large precision glass orb with animated multi-ring telemetry, smooth state morphing,
 * and live session timer badge.
 */
@Composable
fun ConnectOrb(
    status: ConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sessionDuration: String? = null
) {
    val isActiveAnimation = status == ConnectionStatus.Connecting ||
        status == ConnectionStatus.Reconnecting ||
        status == ConnectionStatus.Connected

    val transition = rememberInfiniteTransition(label = "orb_pulse")

    val breathScale by if (isActiveAnimation) {
        transition.animateFloat(
            initialValue = 1f,
            targetValue = when (status) {
                ConnectionStatus.Connected -> 1.035f
                ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> 1.02f
                else -> 1f
            },
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breath_scale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val rotationAngle by if (isActiveAnimation) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rotation_spinner"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val rippleProgress by if (isActiveAnimation) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ripple_wave"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val neonColor by animateColorAsState(
        targetValue = when (status) {
            ConnectionStatus.Connected -> OrcaTokens.MintNeon
            ConnectionStatus.Connecting -> OrcaTokens.CyanNeon
            ConnectionStatus.Reconnecting -> OrcaTokens.AmberNeon
            ConnectionStatus.Error -> OrcaTokens.RoseNeon
            ConnectionStatus.Disconnected -> OrcaTokens.VioletElectric
        },
        animationSpec = tween(durationMillis = 450),
        label = "orb_neon_color"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (status) {
            ConnectionStatus.Connected -> OrcaTokens.CyanNeon
            ConnectionStatus.Connecting -> OrcaTokens.VioletNeon
            ConnectionStatus.Reconnecting -> OrcaTokens.GoldNeon
            ConnectionStatus.Error -> OrcaTokens.MagentaNeon
            ConnectionStatus.Disconnected -> OrcaTokens.CyanNeon
        },
        animationSpec = tween(durationMillis = 450),
        label = "orb_secondary_color"
    )

    val glowColor = neonColor.copy(
        alpha = when (status) {
            ConnectionStatus.Connected -> 0.45f
            ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> 0.38f
            ConnectionStatus.Error -> 0.42f
            ConnectionStatus.Disconnected -> 0.24f
        }
    )

    val orbInteractionSource = remember { MutableInteractionSource() }
    val isOrbPressed by orbInteractionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isOrbPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
        label = "orb_press_scale"
    )

    Box(
        modifier = modifier
            .size(236.dp)
            .scale(breathScale * pressScale)
            .testTag("connect_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(236.dp)) {
            val centerOffset = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 16.dp.toPx()

            // Subtle precision gauge tick marks around the dial
            val tickRadiusInner = radius + 6.dp.toPx()
            val tickRadiusOuter = radius + 10.dp.toPx()
            for (deg in 0 until 360 step 15) {
                val rad = Math.toRadians(deg.toDouble())
                val isMajor = deg % 45 == 0
                val p1 = Offset(
                    centerOffset.x + (tickRadiusInner * cos(rad)).toFloat(),
                    centerOffset.y + (tickRadiusInner * sin(rad)).toFloat()
                )
                val p2 = Offset(
                    centerOffset.x + ((if (isMajor) tickRadiusOuter + 2.dp.toPx() else tickRadiusOuter) * cos(rad)).toFloat(),
                    centerOffset.y + ((if (isMajor) tickRadiusOuter + 2.dp.toPx() else tickRadiusOuter) * sin(rad)).toFloat()
                )
                drawLine(
                    color = neonColor.copy(alpha = if (isMajor) 0.45f else 0.18f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Expanding pulse ring during Connecting or Connected
            if (status == ConnectionStatus.Connecting || status == ConnectionStatus.Reconnecting || status == ConnectionStatus.Connected) {
                val waveRadius = radius + (rippleProgress * 20.dp.toPx())
                val maxAlpha = if (status == ConnectionStatus.Connected) 0.28f else 0.48f
                val waveAlpha = (1f - rippleProgress).coerceIn(0f, 1f) * maxAlpha
                drawCircle(
                    color = neonColor.copy(alpha = waveAlpha),
                    radius = waveRadius,
                    center = centerOffset,
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }

            // Radial Aura Glow Behind Orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor,
                        secondaryAccent.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = centerOffset,
                    radius = radius * 1.38f
                ),
                radius = radius * 1.38f,
                center = centerOffset
            )

            // Outer Neon Ring
            if (status == ConnectionStatus.Connecting || status == ConnectionStatus.Reconnecting) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            secondaryAccent,
                            neonColor
                        )
                    ),
                    startAngle = rotationAngle,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(centerOffset.x - radius, centerOffset.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            } else {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            neonColor.copy(alpha = 0.95f),
                            secondaryAccent.copy(alpha = 0.45f),
                            neonColor.copy(alpha = 0.95f)
                        )
                    ),
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = 3.dp.toPx())
                )
            }

            // Orbiting energy particles when connected
            if (status == ConnectionStatus.Connected) {
                for (i in 0 until 4) {
                    val angleRad = (rotationAngle + (i * 90f)) * (Math.PI / 180f).toFloat()
                    val particleX = centerOffset.x + (radius + 2.dp.toPx()) * cos(angleRad)
                    val particleY = centerOffset.y + (radius + 2.dp.toPx()) * sin(angleRad)
                    drawCircle(
                        color = if (i % 2 == 0) OrcaTokens.MintNeon else OrcaTokens.CyanNeon,
                        radius = 2.6.dp.toPx(),
                        center = Offset(particleX, particleY)
                    )
                }
            }
        }

        // Inner Frosted Glass Orb Surface
        GlassSurface(
            modifier = Modifier
                .size(176.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = orbInteractionSource,
                    indication = null,
                    onClick = onClick
                ),
            shape = CircleShape,
            tint = when (status) {
                ConnectionStatus.Connected -> Color(0x440D2E2A)
                ConnectionStatus.Error -> Color(0x442E0D1A)
                else -> Color(0x441B1240)
            },
            borderBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    neonColor.copy(alpha = 0.55f),
                    secondaryAccent.copy(alpha = 0.15f)
                )
            ),
            borderWidth = 1.8.dp
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(neonColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (status) {
                            ConnectionStatus.Connected -> Icons.Filled.Shield
                            else -> Icons.Filled.PowerSettingsNew
                        },
                        contentDescription = stringResource(
                            when (status) {
                                ConnectionStatus.Connected -> R.string.action_disconnect
                                else -> R.string.action_connect
                            }
                        ),
                        tint = neonColor,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = when (status) {
                        ConnectionStatus.Disconnected -> stringResource(R.string.status_disconnected)
                        ConnectionStatus.Connecting -> stringResource(R.string.status_connecting)
                        ConnectionStatus.Connected -> stringResource(R.string.status_connected)
                        ConnectionStatus.Reconnecting -> stringResource(R.string.status_reconnecting)
                        ConnectionStatus.Error -> stringResource(R.string.status_error)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                if (status == ConnectionStatus.Connected && !sessionDuration.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(OrcaTokens.MintNeon.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = sessionDuration,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = OrcaTokens.MintNeon,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Text(
                        text = when (status) {
                            ConnectionStatus.Connected -> stringResource(R.string.action_disconnect)
                            else -> stringResource(R.string.action_connect)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextSecondary
                    )
                }
            }
        }
    }
}
