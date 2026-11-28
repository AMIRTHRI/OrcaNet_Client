package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = OrcaTokens.VioletNeon,
    onPrimary = Color.White,
    primaryContainer = OrcaTokens.PurpleDeep,
    onPrimaryContainer = OrcaTokens.TextPrimary,
    secondary = OrcaTokens.CyanNeon,
    onSecondary = OrcaTokens.BgVoid,
    secondaryContainer = OrcaTokens.BgIndigo,
    onSecondaryContainer = OrcaTokens.TextPrimary,
    tertiary = OrcaTokens.MagentaNeon,
    onTertiary = Color.White,
    background = OrcaTokens.BgVoid,
    onBackground = OrcaTokens.TextPrimary,
    surface = OrcaTokens.BgDeep,
    onSurface = OrcaTokens.TextPrimary,
    surfaceVariant = OrcaTokens.BgIndigo,
    onSurfaceVariant = OrcaTokens.TextSecondary,
    surfaceContainerLowest = OrcaTokens.BgVoid,
    surfaceContainerLow = OrcaTokens.BgDeep,
    surfaceContainer = OrcaTokens.GlassFillElevated,
    surfaceContainerHigh = OrcaTokens.DialogFill,
    outline = OrcaTokens.VioletNeon.copy(alpha = 0.45f),
    outlineVariant = Color.White.copy(alpha = 0.14f),
    error = OrcaTokens.RoseNeon,
    onError = Color.White
)

@Composable
fun OrcaTheme(
    isPersian: Boolean = false,
    content: @Composable () -> Unit
) {
    val orcaColors = OrcaColors()
    val typography = createOrcaTypography(isPersian = isPersian)

    CompositionLocalProvider(
        LocalOrcaColors provides orcaColors
    ) {
        MaterialTheme(
            colorScheme = DarkColorScheme,
            typography = typography,
            content = content
        )
    }
}
