package com.nzm.wallet.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nzm.wallet.R

object Dim {
    val Bg = Color(0xFF1A1C22)
    val Nav = Color(0xFF2D313C)
    val Card = Color(0xFF22252D)
    val Chip = Color(0xFF262932)
    val Menu = Color(0xFF2F3440)
    val Raised = Color(0xFF2A2E38)
    val RaisedSelected = Color(0xFF434A5E)
    val Avatar = Color(0xFF333743)
    val Line = Color(0xFF2F333D)
    val Outline = Color(0xFF4A5063)
    val MenuLine = Color(0xFF4A5063)
    val Ink = Color(0xFFECEDF1)
    val Mid = Color(0xFFA9AEBB)
    val Label = Color(0xFFBDC2CE)
    val Ticket = Color(0xFF272B35)
    val SheetButton = Color(0xFF3B404E)
    val Handle = Color(0xFF5B6175)
    val Accent = Color(0xFF9DB2FF)
    val OnAccent = Color(0xFF14161B)
    val Danger = Color(0xFFFFA79D)
    val Scrim = Color(0x9E08090C)
}

/** Small accent pairs: tinted background + matching foreground. */
enum class Tint(val bg: Color, val fg: Color) {
    Blue(Color(0xFF2C3658), Color(0xFF9DB2FF)),
    Green(Color(0xFF20392F), Color(0xFF7FE0B4)),
    Violet(Color(0xFF352E52), Color(0xFFC4B2FF)),
    Pink(Color(0xFF44293B), Color(0xFFF5AFD4)),
    Amber(Color(0xFF43331F), Color(0xFFFFC48A)),
    Sky(Color(0xFF1F3A4A), Color(0xFF85CFF5)),
    Red(Color(0xFF472A2A), Color(0xFFFFA79D))
}

private fun grotesk(weight: FontWeight) = Font(
    resId = R.font.schibsted_grotesk,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

private val Grotesk = FontFamily(
    grotesk(FontWeight.Normal),
    grotesk(FontWeight.Medium),
    grotesk(FontWeight.SemiBold),
    grotesk(FontWeight.Bold)
)

private val Scheme = darkColorScheme(
    primary = Dim.Accent,
    onPrimary = Dim.OnAccent,
    background = Dim.Bg,
    onBackground = Dim.Ink,
    surface = Dim.Bg,
    onSurface = Dim.Ink,
    surfaceVariant = Dim.Raised,
    onSurfaceVariant = Dim.Mid,
    surfaceContainer = Dim.Raised,
    surfaceContainerHigh = Dim.Raised,
    surfaceContainerHighest = Dim.RaisedSelected,
    outline = Dim.Outline,
    outlineVariant = Dim.Line,
    error = Dim.Danger,
    onError = Dim.OnAccent
)

private fun Typography.withFont(f: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = f),
    displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f),
    headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f),
    titleMedium = titleMedium.copy(fontFamily = f, letterSpacing = 0.sp),
    titleSmall = titleSmall.copy(fontFamily = f, letterSpacing = 0.sp),
    bodyLarge = bodyLarge.copy(fontFamily = f, letterSpacing = 0.sp),
    bodyMedium = bodyMedium.copy(fontFamily = f, letterSpacing = 0.sp),
    bodySmall = bodySmall.copy(fontFamily = f, letterSpacing = 0.sp),
    labelLarge = labelLarge.copy(fontFamily = f, letterSpacing = 0.sp),
    labelMedium = labelMedium.copy(fontFamily = f, letterSpacing = 0.sp),
    labelSmall = labelSmall.copy(fontFamily = f, letterSpacing = 0.sp)
)

@Composable
fun WalletTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography().withFont(Grotesk)) {
        Surface(Modifier.fillMaxSize(), color = Dim.Bg, contentColor = Dim.Ink, content = content)
    }
}