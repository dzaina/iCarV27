package dev.icarv27.dash

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(model: DashViewModel) {
    val open = model.haOpen
    val atHome = model.atHome
    val cards = model.homeCards
    val slots = List(DashViewModel.MAX_HOME_CARDS) { index -> cards.getOrNull(index) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScreenTitle(
                    "Дом",
                    when {
                        open -> "Home Assistant · канал открыт · ${model.homeSsid}"
                        atHome -> "Доверенная сеть · публикация на паузе · управление доступно"
                        else -> "Канал закрыт · карточки HA в Настройки → Home Assistant"
                    },
                )
            }
            ParkingLightChip(
                entity = model.parkingLight,
                enabled = atHome,
                busy = model.homeActionBusyId == DashViewModel.PARKING_LIGHT_ID,
                onClick = { model.activateHomeCard(DashViewModel.PARKING_LIGHT_ID) },
            )
            Spacer(Modifier.width(8.dp))
            StatusChip(
                if (atHome) "доверенная" else "офлайн",
                if (atHome) ICarColors.BatteryGreen else ICarColors.StatusDanger,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Карточки HA",
                color = ICarColors.BgPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(ICarColors.ConsumptionBlue)
                    .clickable {
                        model.settingsSection = "Home Assistant"
                        model.screen = AppScreen.Settings
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (model.homeActionNote.isNotBlank()) {
            Text(
                model.homeActionNote,
                color = ICarColors.TextSecondary,
                fontSize = 12.sp,
            )
        }

        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeHaGrid(
                slots = slots,
                enabled = atHome,
                busyId = model.homeActionBusyId,
                onActivate = { model.activateHomeCard(it) },
                onConfigure = {
                    model.settingsSection = "Home Assistant"
                    model.screen = AppScreen.Settings
                },
                modifier = Modifier.weight(1.2f).fillMaxHeight(),
            )
            CarToHaCard(model, open, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun HomeHaGrid(
    slots: List<HaEntity?>,
    enabled: Boolean,
    busyId: String?,
    onActivate: (String) -> Unit,
    onConfigure: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        slots.chunked(3).forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { entity ->
                    if (entity == null) {
                        EmptyHaSlot(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = onConfigure,
                        )
                    } else {
                        HaActionTile(
                            entity = entity,
                            enabled = enabled,
                            busy = busyId == entity.entityId,
                            onClick = { onActivate(entity.entityId) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHaSlot(modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ICarColors.CardSurface)
            .border(1.dp, ICarColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("＋", color = ICarColors.TextMuted, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Выбрать в настройках", color = ICarColors.TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun HaActionTile(
    entity: HaEntity,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val accent = accentFor(entity)
    val lit = enabled && entity.on
    val borderAlpha = when {
        !enabled -> 0.14f
        lit -> 0.55f
        else -> 0.28f
    }
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (lit) accent.copy(alpha = 0.14f) else ICarColors.CardSurface,
            )
            .border(1.dp, accent.copy(alpha = borderAlpha), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(iconFor(entity)),
                    null,
                    tint = if (enabled) accent else ICarColors.TextMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                entity.domain,
                color = ICarColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Column {
            Text(
                entity.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) ICarColors.TextPrimary else ICarColors.TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    busy -> "отправка…"
                    !enabled -> "домашняя сеть"
                    else -> entity.stateLabel
                },
                color = when {
                    busy -> ICarColors.ConsumptionBlue
                    lit -> accent
                    else -> ICarColors.TextMuted
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(ICarColors.CardBorder),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(
                        when {
                            !enabled -> 0.08f
                            lit -> 1f
                            entity.domain in setOf("script", "scene", "button") -> 0.35f
                            else -> 0.18f
                        },
                    )
                    .background(if (enabled) accent else ICarColors.TextMuted),
            )
        }
    }
}

private fun accentFor(entity: HaEntity): Color = when (entity.domain) {
    "light" -> ICarColors.FuelOrange
    "switch" -> ICarColors.ConsumptionBlue
    "script", "scene", "button" -> ICarColors.BatteryGreen
    "cover" -> ICarColors.TextSecondary
    "lock" -> ICarColors.StatusWarning
    else -> ICarColors.ConsumptionBlue
}

private fun iconFor(entity: HaEntity): Int = when (entity.domain) {
    "cover" -> if (entity.name.contains("ворот", ignoreCase = true)) {
        R.drawable.ic_w_gate
    } else {
        R.drawable.ic_w_garage
    }
    else -> R.drawable.ic_w_home
}

@Composable
private fun CarToHaCard(model: DashViewModel, open: Boolean, modifier: Modifier) {
    val state = model.state
    val heat = model.cabinHeatRequested
    val rows = listOf(
        Triple("Заряд батареи", state.batterySoc?.let { "${fmt0(it)}%" } ?: EmptyMark, ICarColors.BatteryGreen),
        Triple("Запас EV", state.batteryRangeKm?.let { "$it км" } ?: EmptyMark, ICarColors.ConsumptionBlue),
        Triple("Бензин", state.fuelLiters?.let { "${fmt0(it)} л" } ?: EmptyMark, ICarColors.FuelOrange),
        Triple("Запас бензин", state.fuelRangeKm?.let { "$it км" } ?: EmptyMark, ICarColors.FuelOrange),
        Triple("Коробка", state.gear ?: EmptyMark, ICarColors.TextPrimary),
        Triple("Салон", state.cabinTempC?.let { "${fmt0(it)}°" } ?: EmptyMark, ICarColors.ConsumptionBlue),
        Triple(
            "Зарядка",
            state.chargeStatus
                ?: state.chargeKw?.let { "${fmt1(it)} кВт" }
                ?: EmptyMark,
            ICarColors.BatteryGreen,
        ),
        Triple("Прогрев", if (heat) "вкл" else "выкл", if (heat) ICarColors.StatusWarning else ICarColors.TextMuted),
    )
    ICarCard(modifier) {
        CardTitle("В Home Assistant", R.drawable.ic_w_home, ICarColors.ConsumptionBlue)
        Spacer(Modifier.height(4.dp))
        Text(
            if (open) "Снимок уходит каждые ${model.pollSeconds} сек · ${model.homeSsid}"
            else "Канал закрыт — публикация только в домашней Wi‑Fi",
            color = if (open) ICarColors.BatteryGreen else ICarColors.TextSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (name, value, color) ->
                    MiniStat(name, value, color, open || name == "Прогрев", Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Прогрев салона",
                color = ICarColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            ChoiceRow(
                options = listOf("Выкл", "Вкл"),
                selected = if (heat) "Вкл" else "Выкл",
                accent = ICarColors.StatusWarning,
                onSelect = { model.setCabinHeat(it == "Вкл") },
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Команда прогрева пока только в лог/запрос — запись в HVAC после безопасного API.",
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun MiniStat(name: String, value: String, accent: Color, lit: Boolean, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(name, color = ICarColors.TextMuted, fontSize = 11.sp)
        Text(
            value,
            color = if (lit && value != EmptyMark) accent else ICarColors.TextMuted,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ParkingLightChip(
    entity: HaEntity,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val lit = enabled && entity.on
    val accent = ICarColors.FuelOrange
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (lit) accent.copy(alpha = 0.16f) else ICarColors.CardSurface)
            .border(
                1.dp,
                when {
                    lit -> accent.copy(alpha = 0.7f)
                    enabled -> accent.copy(alpha = 0.35f)
                    else -> ICarColors.CardBorder
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (lit) 0.28f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_w_home),
                contentDescription = null,
                tint = if (enabled) accent else ICarColors.TextMuted,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                "Парковка",
                color = if (enabled) ICarColors.TextPrimary else ICarColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                when {
                    busy -> "отправка…"
                    !enabled -> "домашняя сеть"
                    else -> entity.stateLabel
                },
                color = when {
                    busy -> ICarColors.ConsumptionBlue
                    lit -> accent
                    else -> ICarColors.TextMuted
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun StatusChip(text: String, accent: Color) {
    Text(
        text,
        color = accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}
