package dev.icarv27.dash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LocalTextStyle

object ICarColors {
    val BgPrimary = Color(0xFF0B0F14)
    val BgSidebar = Color(0xFF0E141B)
    val CardSurface = Color(0xFF141C24)
    val CardSurfaceElevated = Color(0xFF1B2530)
    val CardBorder = Color(0xFF263342)
    val BatteryGreen = Color(0xFF2EE59D)
    val FuelOrange = Color(0xFFF59E0B)
    val ConsumptionBlue = Color(0xFF3B82F6)
    val StatusWarning = Color(0xFFFBBF24)
    val StatusDanger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

val ICarFont = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

@Composable
fun ICarTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTextStyle provides TextStyle(
            fontFamily = ICarFont,
            fontFeatureSettings = "tnum",
            color = ICarColors.TextPrimary,
        ),
        content = content,
    )
}
