package com.jobpilot

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Hallmark, theme Rim (night, with a matching light set). Screens use these names only, never a colour of their own.
private val Night = palette(
    darkColorScheme(), paper = Color(0xFF030201), well = Color(0xFF0B0906), raised = Color(0xFF17130E), ink = Color(0xFFEFEBE4),
    muted = Color(0xFF9C9890), rule = Color(0xFF292621), edge = Color(0xFF6D6861), signal = Color(0xFFF97C3D),
    onSignal = Color(0xFF070201), live = Color(0xFF6DB0F4), bad = Color(0xFFF66D67),
)
private val Day = palette(
    lightColorScheme(), paper = Color(0xFFF9F6F2), well = Color(0xFFF0ECE7), raised = Color(0xFFE5E1DA), ink = Color(0xFF130E0A),
    muted = Color(0xFF5D5750), rule = Color(0xFFD5D0CA), edge = Color(0xFF7F7973), signal = Color(0xFFBC4602),
    onSignal = Color(0xFFFCFAF6), live = Color(0xFF1263A6), bad = Color(0xFFB32322),
)

/** [signal] marks the main action, the current choice and "needs you"; [live] marks work going on. Nothing else is coloured. */
private fun palette(
    base: ColorScheme, paper: Color, well: Color, raised: Color, ink: Color, muted: Color, rule: Color, edge: Color, signal: Color,
    onSignal: Color, live: Color, bad: Color,
) = base.copy(
    primary = signal, onPrimary = onSignal, primaryContainer = raised, onPrimaryContainer = ink,
    secondary = ink, onSecondary = paper, secondaryContainer = raised, onSecondaryContainer = ink,
    tertiary = live, onTertiary = paper, tertiaryContainer = raised, onTertiaryContainer = ink,
    background = paper, onBackground = ink, surface = paper, onSurface = ink, surfaceVariant = raised, onSurfaceVariant = muted,
    surfaceContainerLowest = paper, surfaceContainerLow = well, surfaceContainer = well, surfaceContainerHigh = raised,
    surfaceContainerHighest = raised, surfaceTint = Color.Transparent, outline = edge, outlineVariant = rule, error = bad, onError = paper,
)


@OptIn(ExperimentalTextApi::class)
private val Geist = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium).map { Font(R.font.geist, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight))) },
)

@OptIn(ExperimentalTextApi::class)
private val GeistMono = FontFamily(Font(R.font.geist_mono, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))))

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    TextStyle(fontFamily = Geist, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.em)

/** One scale, each step 1.2 times the last. */
private val Type = Typography(
    headlineLarge = text(33, 36, FontWeight.Medium, -0.03f),
    headlineMedium = text(28, 32, FontWeight.Medium, -0.03f),
    headlineSmall = text(23, 28, FontWeight.Medium, -0.02f),
    titleLarge = text(23, 28, FontWeight.Medium, -0.02f),
    titleMedium = text(19, 25, FontWeight.Medium, -0.01f),
    titleSmall = text(16, 22, FontWeight.Medium),
    bodyLarge = text(16, 24),
    bodyMedium = text(16, 23),
    bodySmall = text(14, 20),
    labelLarge = text(16, 20, FontWeight.Medium),
    labelMedium = text(13, 17, FontWeight.Medium),
    labelSmall = text(13, 17, FontWeight.Medium),
)

/** Counts, times and percentages. */
object Figures {
    val large = TextStyle(fontFamily = GeistMono, fontSize = 68.sp, lineHeight = 68.sp, letterSpacing = (-0.04).em)
    val medium = TextStyle(fontFamily = GeistMono, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.03).em)
    val small = TextStyle(fontFamily = GeistMono, fontSize = 16.sp, lineHeight = 22.sp)
    val tiny = TextStyle(fontFamily = GeistMono, fontSize = 13.sp, lineHeight = 18.sp)
}

private val square = RoundedCornerShape(0.dp)

@Composable
fun JobPilotTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Night else Day,
    shapes = Shapes(square, square, square, square, square),
    typography = Type,
    content = content,
)

/** What a job is to the user, as a colour: orange matches, red is not for them, grey is not known yet. Words always say it too. */
@Composable
fun markColor(match: Match): Color = when (match) {
    Match.YES -> MaterialTheme.colorScheme.primary
    Match.NOT_SHOWN -> MaterialTheme.colorScheme.outline
    Match.NO, Match.LEFT_OUT -> MaterialTheme.colorScheme.error
}
