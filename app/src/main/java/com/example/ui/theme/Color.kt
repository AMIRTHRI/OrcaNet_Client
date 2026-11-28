package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Orca Client "Obsidian Aurora / Liquid Glass" Design Tokens
 * Rich obsidian night depths paired with luminous cyan, emerald, and orchid-violet accents.
 */
object OrcaTokens {
    val BgVoid = Color(0xFF04030A)          // Deep obsidian canvas
    val BgDeep = Color(0xFF0A0818)          // Cosmic midnight base
    val BgIndigo = Color(0xFF141032)        // Nebula glow midtone
    val VioletNeon = Color(0xFFA855F7)      // Luminous orchid-violet primary
    val VioletElectric = Color(0xFFC084FC)  // Bright highlight violet
    val PurpleDeep = Color(0xFF4C1D95)      // Rich deep royal container
    val MagentaNeon = Color(0xFFFF3DA6)     // Coral-magenta accent
    val CyanNeon = Color(0xFF00E5FF)        // Electric azure-cyan
    val AzureNeon = Color(0xFF38BDF8)       // Soft sapphire sky accent
    val MintNeon = Color(0xFF2EF2A0)        // Bioluminescent emerald-mint (connected / optimal)
    val AmberNeon = Color(0xFFFFB84D)       // Warm amber warning / moderate ping
    val RoseNeon = Color(0xFFFF4D6D)        // Vivid crimson-rose error
    val GoldNeon = Color(0xFFFDE047)        // Subtle gold highlight

    val GlassFill = Color(0x221E1844)       // Translucent obsidian-tinted glass
    val SurfaceCardTop = Color(0x30271E54)  // Subtle luminous top sheen
    val SurfaceCardBottom = Color(0xB80B081C) // Crisp dark card floor for contrast
    val GlassFillElevated = Color(0xEC130E2C) // Elevated frosted indigo-slate
    val DialogFill = Color(0xFA110C28)      // High-contrast 98% solid midnight modal

    val TextPrimary = Color(0xFFF6F4FF)     // High-contrast crisp ivory-white
    val TextSecondary = Color(0xFFC2B7E3)   // Clear lavender-slate body text
    val TextTertiary = Color(0xFF887DB0)    // Subtle metadata & captions

    // Glass Border Gradients
    val GlassStrokeGradient = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.34f),
            VioletNeon.copy(alpha = 0.22f),
            CyanNeon.copy(alpha = 0.08f)
        )
    )

    val GlassStrokeNeon = Brush.linearGradient(
        colors = listOf(
            VioletElectric.copy(alpha = 0.72f),
            MagentaNeon.copy(alpha = 0.45f),
            CyanNeon.copy(alpha = 0.55f)
        )
    )

    val GlassStrokeActive = Brush.linearGradient(
        colors = listOf(
            CyanNeon.copy(alpha = 0.78f),
            VioletElectric.copy(alpha = 0.55f)
        )
    )

    val ConnectedStrokeGradient = Brush.verticalGradient(
        colors = listOf(
            MintNeon.copy(alpha = 0.88f),
            CyanNeon.copy(alpha = 0.40f),
            MintNeon.copy(alpha = 0.10f)
        )
    )

    val ErrorStrokeGradient = Brush.verticalGradient(
        colors = listOf(
            RoseNeon.copy(alpha = 0.85f),
            MagentaNeon.copy(alpha = 0.35f),
            Color.Transparent
        )
    )

    val BackgroundMesh = Brush.radialGradient(
        colors = listOf(
            BgIndigo,
            BgDeep,
            BgVoid
        )
    )
}

@Immutable
data class OrcaColors(
    val bgVoid: Color = OrcaTokens.BgVoid,
    val bgDeep: Color = OrcaTokens.BgDeep,
    val bgIndigo: Color = OrcaTokens.BgIndigo,
    val violetNeon: Color = OrcaTokens.VioletNeon,
    val violetElectric: Color = OrcaTokens.VioletElectric,
    val purpleDeep: Color = OrcaTokens.PurpleDeep,
    val magentaNeon: Color = OrcaTokens.MagentaNeon,
    val cyanNeon: Color = OrcaTokens.CyanNeon,
    val azureNeon: Color = OrcaTokens.AzureNeon,
    val mintNeon: Color = OrcaTokens.MintNeon,
    val amberNeon: Color = OrcaTokens.AmberNeon,
    val roseNeon: Color = OrcaTokens.RoseNeon,
    val glassFill: Color = OrcaTokens.GlassFill,
    val glassFillElevated: Color = OrcaTokens.GlassFillElevated,
    val textPrimary: Color = OrcaTokens.TextPrimary,
    val textSecondary: Color = OrcaTokens.TextSecondary,
    val textTertiary: Color = OrcaTokens.TextTertiary,
)

val LocalOrcaColors = staticCompositionLocalOf { OrcaColors() }
