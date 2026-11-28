package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.OrcaTokens

/**
 * High-performance Liquid Glass Surface component with specular highlight,
 * optional neon glow shadow, gradient border, and crystal-clear text/icon rendering.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color = OrcaTokens.GlassFill,
    borderBrush: Brush = OrcaTokens.GlassStrokeGradient,
    borderWidth: Dp = 1.dp,
    glowColor: Color = Color.Transparent,
    glowElevation: Dp = 0.dp,
    blurRadius: Dp = 0.dp,
    enableBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val glassBackground = if (tint.alpha >= 0.6f) {
        Brush.verticalGradient(
            colors = listOf(
                tint,
                OrcaTokens.DialogFill
            )
        )
    } else if (tint == OrcaTokens.GlassFill) {
        Brush.verticalGradient(
            colors = listOf(
                OrcaTokens.SurfaceCardTop,
                OrcaTokens.SurfaceCardBottom
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                tint.copy(alpha = (tint.alpha + 0.14f).coerceIn(0.22f, 0.72f)),
                OrcaTokens.SurfaceCardBottom
            )
        )
    }

    val glowModifier = if (glowElevation > 0.dp && glowColor != Color.Transparent) {
        Modifier.shadow(
            elevation = glowElevation,
            shape = shape,
            ambientColor = glowColor,
            spotColor = glowColor
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(glowModifier)
            .clip(shape)
            .background(glassBackground)
            .border(
                border = BorderStroke(borderWidth, borderBrush),
                shape = shape
            )
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = 2.5.dp.toPx()
                    )
                )
            },
        content = content
    )
}

/**
 * Dedicated high-contrast surface for Dialogs and Popups so that options, inputs,
 * and text are 100% legible, high-contrast, and never see-through.
 */
@Composable
fun DialogSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        shape = shape,
        tint = OrcaTokens.DialogFill,
        borderBrush = OrcaTokens.GlassStrokeActive,
        borderWidth = 1.dp,
        glowColor = OrcaTokens.VioletElectric.copy(alpha = 0.35f),
        glowElevation = 18.dp,
        content = content
    )
}
