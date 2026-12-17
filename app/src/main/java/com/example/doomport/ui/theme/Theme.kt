package com.example.doomport.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.doomport.R

val ChakraPetchFamily = FontFamily(Font(R.font.chakra_petch, FontWeight.Bold))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val InterFamily = FontFamily(Font(R.font.inter, FontWeight.Normal))

object DoomColors {
    val Obsidian = Color(0xFF0C0C0F)
    val SteelSurface = Color(0xFF17181E)
    val PanelSurface = Color(0xFF21232B)
    val MoltenRed = Color(0xFFD92B2B)
    val CrimsonGlow = Color(0xFFFF4D4D)
    val AmberGold = Color(0xFFF59E0B)
    val ToxicGreen = Color(0xFF22C55E)
    val CobaltBlue = Color(0xFF3B82F6)
    val AshText = Color(0xFFB4B8C4)
    val CrispWhite = Color(0xFFF4F4F6)
}

private val DoomDarkScheme = darkColorScheme(
    primary = DoomColors.MoltenRed,
    onPrimary = DoomColors.CrispWhite,
    primaryContainer = Color(0xFF541010),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = DoomColors.AmberGold,
    onSecondary = Color(0xFF1E1300),
    secondaryContainer = Color(0xFF422C00),
    onSecondaryContainer = Color(0xFFFFDEA0),
    tertiary = DoomColors.ToxicGreen,
    background = DoomColors.Obsidian,
    onBackground = DoomColors.CrispWhite,
    surface = DoomColors.SteelSurface,
    onSurface = DoomColors.CrispWhite,
    surfaceVariant = DoomColors.PanelSurface,
    onSurfaceVariant = DoomColors.AshText,
    outline = Color(0xFF3B3E4A)
)

val DoomTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = ChakraPetchFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = 1.2.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = ChakraPetchFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.8.sp
    ),
    titleMedium = TextStyle(
        fontFamily = ChakraPetchFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun DoomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DoomDarkScheme,
        typography = DoomTypography,
        content = content
    )
}
