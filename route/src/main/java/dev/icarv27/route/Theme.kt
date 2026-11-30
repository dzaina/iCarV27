package dev.icarv27.route

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

object RouteColors {
    val BgPrimary = Color(0xFF0B0F14)
    val CardSurface = Color(0xFF141C24)
    val CardSurfaceElevated = Color(0xFF1B2530)
    val CardBorder = Color(0xFF263342)
    val BatteryGreen = Color(0xFF2EE59D)
    val FuelOrange = Color(0xFFF59E0B)
    val RestBlue = Color(0xFF3B82F6)
    val StatusDanger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val OnGreen = Color(0xFF062117)
}

val RouteFont = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

@Composable
fun RouteTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTextStyle provides TextStyle(
            fontFamily = RouteFont,
            fontFeatureSettings = "tnum",
            color = RouteColors.TextPrimary,
        ),
        content = content,
    )
}

fun StopKind.accent(): Color = when (this) {
    StopKind.Fuel -> RouteColors.FuelOrange
    StopKind.Charge -> RouteColors.BatteryGreen
    StopKind.Rest -> RouteColors.RestBlue
    StopKind.Check -> RouteColors.TextSecondary
}
