package dev.icarv27.dash

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ICarApp(model: DashViewModel) {
    ICarTheme {
        Row(
            Modifier
                .fillMaxSize()
                .background(ICarColors.BgPrimary),
        ) {
            NavRail(model.screen, showHome = model.smartHome) { model.screen = it }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                StatusBar(model)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    when (model.screen) {
                        AppScreen.Status -> StateScreen(model)
                        AppScreen.Climate -> ClimateScreen(model)
                        AppScreen.Charge -> ChargeScreen(model)
                        AppScreen.Trips -> TripsScreen(model)
                        AppScreen.Service -> ServiceScreen(model.state)
                        AppScreen.Home -> HomeScreen(model)
                        AppScreen.Settings -> SettingsScreen(model)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavRail(current: AppScreen, showHome: Boolean, onSelect: (AppScreen) -> Unit) {
    val activity = LocalContext.current as? Activity
    Column(
        Modifier
            .width(80.dp)
            .fillMaxHeight()
            .background(ICarColors.BgSidebar)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("iCAR", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ICarColors.BatteryGreen)
            Text("V27", fontSize = 10.sp, color = ICarColors.TextMuted)
            Spacer(Modifier.height(16.dp))
            AppScreen.entries
                .filter { it != AppScreen.Service }
                .filter { showHome || it != AppScreen.Home }
                .forEach { screen ->
                    val selected = screen == current
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) ICarColors.CardSurfaceElevated else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { onSelect(screen) }
                            .padding(vertical = 8.dp)
                            .semantics { contentDescription = screen.label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val tint = when (screen) {
                            AppScreen.Charge -> ICarColors.BatteryGreen
                            AppScreen.Climate, AppScreen.Home -> ICarColors.ConsumptionBlue
                            else -> if (selected) ICarColors.BatteryGreen else ICarColors.TextPrimary
                        }
                        Icon(
                            painterResource(screen.icon),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            screen.label,
                            color = tint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ICarColors.CardSurfaceElevated)
                .clickable { activity?.moveTaskToBack(true) }
                .padding(vertical = 10.dp)
                .semantics { contentDescription = "Свернуть" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Свернуть",
                color = ICarColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp,
            )
        }
    }
}

@Composable
private fun StatusBar(model: DashViewModel) {
    val link = when (model.netLink) {
        NetLink.Wifi -> "Wi‑Fi" + model.currentSsid.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        NetLink.Cellular -> "LTE"
        NetLink.None -> "офлайн"
    }
    val linkColor = when (model.netLink) {
        NetLink.Wifi -> ICarColors.BatteryGreen
        NetLink.Cellular -> ICarColors.ConsumptionBlue
        NetLink.None -> ICarColors.TextMuted
    }
    val outdoor = model.state.outdoorTempC
    val writeNote = model.vehicleWriteNote
    val writeOk = model.vehicleWriteOk
    Box(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(model.clockLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("   $link", color = linkColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                outdoor?.let { fmt0(it) } ?: EmptyMark,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (outdoor == null) ICarColors.TextMuted else ICarColors.TextPrimary,
            )
            Text("   °C", color = ICarColors.TextMuted, fontSize = 12.sp)
        }
        if (writeNote.isNotBlank()) {
            Text(
                writeNote,
                modifier = Modifier.align(Alignment.Center),
                color = when (writeOk) {
                    true -> ICarColors.BatteryGreen
                    false -> ICarColors.StatusWarning
                    null -> ICarColors.TextSecondary
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
