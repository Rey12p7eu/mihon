package eu.kanade.presentation.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object MirzaYomiTokens {
    val Black = Color(0xFF000000)
    val Navy = Color(0xFF10182B)
    val NavyRaised = Color(0xFF18233C)
    val NavyMuted = Color(0xFF24304D)
    val Paper = Color(0xFFFAFAFC)
    val PaperRaised = Color(0xFFF1F2F6)
    val Ink = Color(0xFF111827)
    val Accent = Color(0xFFFF4545)

    // Darker red for small text and controls that need stronger contrast.
    val AccentStrong = Color(0xFFD92D20)
    val AccentContainerLight = Color(0xFFFFE3E0)
    val AccentContainerDark = Color(0xFF5C1A17)

    val ScreenMargin = 16.dp
    val ItemSpacing = 12.dp
    val CoverRadius = 10.dp
    val CardRadius = 16.dp
    val SheetRadius = 28.dp
}

internal val MirzaYomiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(MirzaYomiTokens.CoverRadius),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(MirzaYomiTokens.CardRadius),
    extraLarge = RoundedCornerShape(MirzaYomiTokens.SheetRadius),
)

internal val MirzaYomiTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
)
