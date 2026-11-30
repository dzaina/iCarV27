package dev.icarv27.dash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ServiceScreen(state: DashState) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Сервис", "Карточки на месте · сигналы ТО ещё не читаем")
        Row(Modifier.weight(0.42f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ICarCard(Modifier.weight(1.3f)) {
                Text("Сервисные уведомления", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Статус ТО появится, когда найдём сигнал пробега до обслуживания.",
                    color = ICarColors.TextMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Следующее ТО", color = ICarColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            state.serviceNextKm?.let { String.format(Ru, "%,d км", it) } ?: EmptyMark,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.serviceNextKm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                        )
                    }
                    Column {
                        Text("Последнее ТО", color = ICarColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            state.serviceLastKm?.let { String.format(Ru, "%,d км", it) } ?: EmptyMark,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.serviceLastKm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                        )
                        Text(
                            state.serviceLastDate ?: EmptyMark,
                            color = ICarColors.TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
            ICarCard(Modifier.weight(0.8f)) {
                Text("Быстрый сервис", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.padding(top = 6.dp))
                listOf("Запись на ТО", "История обслуживания", "Руководство").forEach {
                    Text(it, color = ICarColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ICarCard(Modifier.weight(0.85f)) {
                Text("Контроль параметров", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.padding(top = 6.dp))
                BarRow("Высоковольтная батарея", state.batterySoc?.let { "${fmt0(it)}%" }, state.batterySoc?.div(100f))
                BarRow("АКБ 12 В", state.ebsSocPercent?.let { "${fmt0(it)}%" }, state.ebsSocPercent?.div(100f))
                BarRow("Охлаждающая жидкость (EV)", state.coolantBatteryC?.let { "${fmt0(it)}°" }, state.coolantBatteryC?.div(100f))
                BarRow("Температура ДВС", state.iceTempC?.let { "${fmt0(it)}°" }, state.iceTempC?.div(120f))
                BarRow("Уровень топлива", state.fuelPercent?.let { "${fmt0(it)}%" }, state.fuelPercent?.div(100f))
                BarRow("Омыватель", state.washerPercent?.let { "${fmt0(it)}%" }, state.washerPercent?.div(100f))
                BarRow("Износ колодок", state.padWearPercent?.let { "${fmt0(it)}%" }, state.padWearPercent?.div(100f))
                Text(
                    "Давление масла ДВС  ${state.oilPressureBar?.let { "${fmt1(it)} бар" } ?: EmptyMark}",
                    color = ICarColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            ICarCard(Modifier.weight(0.8f)) {
                Text("Диагностика систем", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Модули ещё не опрашивали", color = ICarColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.padding(top = 8.dp))
                listOf(
                    "Высоковольтная система",
                    "Двигатель (ДВС)",
                    "Электропривод",
                    "Рулевое управление",
                    "Тормозная система",
                    "Подушки безопасности",
                    "Помощь водителю",
                ).forEach { name ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, fontSize = 13.sp)
                        Text(EmptyMark, color = ICarColors.TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            TpmsCard(state.tpms, Modifier.weight(1.45f))
        }
    }
}

@Composable
private fun BarRow(label: String, value: String?, fraction: Float?) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = ICarColors.TextSecondary, fontSize = 12.sp)
            Text(
                value ?: EmptyMark,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (value == null) ICarColors.TextMuted else ICarColors.TextPrimary,
            )
        }
        Meter(fraction ?: 0f, if (fraction == null) ICarColors.CardBorder else ICarColors.BatteryGreen)
    }
}
