package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

val DisplayFont = FontFamily(Font(R.font.chakra_petch, FontWeight.Bold))
val BodyFont = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Medium))
val MonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Bold))

object NeonColors {
    val VoidBlack = Color(0xFF050814)
    val DeepSlate = Color(0xFF0A1224)
    val PanelDark = Color(0xD9091022)
    val CardDark = Color(0xFF0E172E)
    val BorderDim = Color(0xFF1E2D4A)
    val Cyan = Color(0xFF22D3EE)
    val Sky = Color(0xFF38BDF8)
    val Crimson = Color(0xFFF43F5E)
    val Amber = Color(0xFFFBBF24)
    val BlazeOrange = Color(0xFFFB923C)
    val Emerald = Color(0xFF22C55E)
    val Violet = Color(0xFFC084FC)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val NeonColorScheme = darkColorScheme(
    primary = NeonColors.Cyan,
    onPrimary = NeonColors.VoidBlack,
    secondary = NeonColors.Crimson,
    onSecondary = Color.White,
    tertiary = NeonColors.Amber,
    onTertiary = NeonColors.VoidBlack,
    background = NeonColors.VoidBlack,
    onBackground = NeonColors.TextPrimary,
    surface = NeonColors.DeepSlate,
    onSurface = NeonColors.TextPrimary,
    surfaceVariant = NeonColors.CardDark,
    onSurfaceVariant = NeonColors.TextSecondary,
    outline = NeonColors.BorderDim,
    error = NeonColors.Crimson
)

private val NeonTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        letterSpacing = 2.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = 1.4.sp
    ),
    titleMedium = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        letterSpacing = 1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = BodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp
    ),
    labelSmall = TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        letterSpacing = 0.6.sp
    )
)

private val NeonShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun NeonStrikeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeonColorScheme,
        typography = NeonTypography,
        shapes = NeonShapes,
        content = content
    )
}
