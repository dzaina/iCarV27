package dev.icarv27.dash

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

internal val Ru: Locale = Locale.forLanguageTag("ru-RU")

internal const val EmptyMark = "—"

internal fun fmt0(value: Float): String = String.format(Ru, "%.0f", value)
internal fun fmt1(value: Float): String = String.format(Ru, "%.1f", value)
internal fun fmtRpm(value: Int): String = String.format(Ru, "%,d", value)

internal fun fmt0OrEmpty(value: Float?): String = value?.let { fmt0(it) } ?: EmptyMark
internal fun fmt1OrEmpty(value: Float?): String = value?.let { fmt1(it) } ?: EmptyMark
internal fun fmtIntOrEmpty(value: Int?): String = value?.let { String.format(Ru, "%,d", it) } ?: EmptyMark
internal fun fmtRpmOrEmpty(value: Int?): String = value?.let { fmtRpm(it) } ?: EmptyMark

internal fun fmtSigned(value: Float): String {
    val body = fmt1(abs(value))
    return when {
        value >= 0.05f -> "+$body"
        value <= -0.05f -> "−$body"
        else -> "0"
    }
}

internal fun fmtSignedOrEmpty(value: Float?): String = value?.let { fmtSigned(it) } ?: EmptyMark

@Composable
fun EmptyHint(text: String = "Нет данных") {
    Text(text, color = ICarColors.TextMuted, fontSize = 12.sp)
}

@Composable
fun ICarCard(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(ICarColors.CardSurface)
            .border(1.dp, ICarColors.CardBorder, RoundedCornerShape(14.dp))
            .padding(padding),
        content = content,
    )
}

@Composable
fun ScreenTitle(title: String, subtitle: String) {
    Column {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ICarColors.BatteryGreen),
            )
            Text(
                "  $subtitle",
                color = ICarColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun CardTitle(text: String, icon: Int, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            "  $text",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun Meter(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(ICarColors.CardBorder),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(color),
        )
    }
}

@Composable
fun ChoiceRow(
    options: List<String>,
    selected: String,
    accent: Color,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(3.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            Text(
                option,
                color = if (on) ICarColors.BgPrimary else ICarColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (on) accent else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}
