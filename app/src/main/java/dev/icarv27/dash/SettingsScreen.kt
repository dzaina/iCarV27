package dev.icarv27.dash

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(model: DashViewModel) {
    val sections = buildList {
        add("Автомобиль")
        add("Подключения")
        if (model.smartHome) add("Home Assistant")
        add("Система")
    }
    LaunchedEffect(model.smartHome, model.settingsSection) {
        if (model.settingsSection !in sections) model.settingsSection = "Подключения"
    }
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ICarCard(Modifier.width(196.dp)) {
            Text("Настройки", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            sections.forEach { section ->
                val selected = section == model.settingsSection
                Text(
                    section,
                    color = if (selected) ICarColors.BgPrimary else ICarColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) ICarColors.BatteryGreen else Color.Transparent)
                        .clickable { model.settingsSection = section }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
        when (model.settingsSection) {
            "Автомобиль" -> CarColumn(model, Modifier.weight(1f))
            "Подключения" -> ConnectionsColumn(model, Modifier.weight(1f))
            "Home Assistant" -> HaServerColumn(model, Modifier.weight(1f))
            "Система" -> SystemColumn(model, Modifier.weight(1f))
            else -> ICarCard(Modifier.weight(1f)) {
                Text(model.settingsSection, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Раздел появится позже.",
                    color = ICarColors.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        }
    }
        model.cardPrompt?.let { prompt ->
            CardDownloadDialog(
                prompt = prompt,
                onConfirm = { model.confirmCardDownload() },
                onDismiss = { model.dismissCardDownload() },
            )
        }
    }
}

@Composable
private fun CardDownloadDialog(prompt: CardPrompt, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ICarColors.CardSurface)
                .padding(20.dp),
        ) {
            Text("Скачать карточки", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "«${prompt.title}» — ${prompt.sizeLabel}. Wi‑Fi нет, это уйдёт в мобильный трафик.",
                color = ICarColors.TextSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                Text(
                    "Не сейчас",
                    color = ICarColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Text(
                    "Скачать",
                    color = ICarColors.BgPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(ICarColors.BatteryGreen)
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PhoneLinkCard(model: DashViewModel) {
    val url = model.phoneLinkUrl
    val qr = remember(url) { phoneQr(url) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(12.dp),
    ) {
        Text("Телефон", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            model.phoneLinkNote,
            color = ICarColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        if (url.isBlank() || qr == null) {
            Text(
                "QR появится, когда голова в Wi‑Fi",
                color = ICarColors.TextMuted,
                fontSize = 13.sp,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    qr,
                    contentDescription = "QR для телефона",
                    modifier = Modifier
                        .size(148.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White),
                )
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        "Сканируйте камерой телефона — откроется страница головы в браузере по Wi‑Fi: авто, поездки, планы и отправка маршрута.",
                        color = ICarColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    Text(
                        url,
                        color = ICarColors.TextMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private fun phoneQr(text: String): ImageBitmap? {
    if (text.isBlank()) return null
    return try {
        val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
            text,
            com.google.zxing.BarcodeFormat.QR_CODE,
            480,
            480,
            mapOf(com.google.zxing.EncodeHintType.MARGIN to 1),
        )
        val bmp = android.graphics.Bitmap.createBitmap(480, 480, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until 480) {
            for (x in 0 until 480) {
                bmp.setPixel(
                    x,
                    y,
                    if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
                )
            }
        }
        bmp.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun SettingToggle(
    title: String,
    checked: Boolean,
    detail: String,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = ICarColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ICarColors.BgPrimary,
                checkedTrackColor = ICarColors.BatteryGreen,
                uncheckedThumbColor = ICarColors.TextMuted,
                uncheckedTrackColor = ICarColors.CardBorder,
            ),
        )
    }
}

@Composable
private fun ConnectionsColumn(model: DashViewModel, modifier: Modifier) {
    var password by remember { mutableStateOf("") }
    var connectSsid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { model.refreshWifi() }
    ICarCard(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Подключения", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Wi‑Fi головы, тип сети и обмен с телефоном. Доверенная сеть открывает Home Assistant.",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            SettingToggle(
                title = "Модуль Wi‑Fi",
                checked = model.wifiEnabled,
                detail = if (model.wifiEnabled) {
                    "Включён · ${model.currentSsid.ifBlank { "SSID неизвестен" }}" +
                        if (model.atHome) " · доверенная" else ""
                } else {
                    "Выключен"
                },
                onChecked = { model.setWifiModule(it) },
            )
            if (model.wifiNote.isNotBlank()) {
                Text(model.wifiNote, color = ICarColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip("Найти сети", true, ICarColors.ConsumptionBlue) { model.scanWifi() }
                ActionChip("Обновить", true, ICarColors.TextSecondary) { model.refreshWifi() }
                ActionChip("Системный Wi‑Fi", true, ICarColors.FuelOrange) { model.openSystemWifi() }
            }
            Spacer(Modifier.height(14.dp))
            PhoneLinkCard(model)
            Spacer(Modifier.height(12.dp))
            SettingToggle(
                title = "Подключаться к умному дому",
                checked = model.smartHome,
                detail = if (model.smartHome) {
                    "Вкладка «Дом» и настройки Home Assistant доступны"
                } else {
                    "Вкладка «Дом» скрыта"
                },
                onChecked = { model.persistSmartHome(it) },
            )
            if (model.smartHome) {
                Spacer(Modifier.height(8.dp))
                ChoiceRow(
                    options = listOf("Отдавать в HA", "Пауза"),
                    selected = if (model.haPublish) "Отдавать в HA" else "Пауза",
                    accent = ICarColors.BatteryGreen,
                    onSelect = { model.persistHaPublish(it.startsWith("Отдавать")) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Text("Сети", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("Доверенная SSID вручную", color = ICarColors.TextSecondary, fontSize = 12.sp)
            UrlField(model.homeSsid) { model.persistHomeSsid(it) }
            Spacer(Modifier.height(8.dp))
            if (model.wifiNetworks.isEmpty()) {
                Text(
                    "Список пуст. Включите Wi‑Fi и нажмите «Найти сети», либо откройте системные настройки.",
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                )
            } else {
                model.wifiNetworks.forEach { net ->
                    val trusted = net.ssid == model.homeSsid
                    val allowed = net.ssid in model.allowedWifiSsids
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    trusted -> ICarColors.BatteryGreen.copy(alpha = 0.14f)
                                    allowed -> ICarColors.CardSurfaceElevated
                                    else -> ICarColors.BgPrimary.copy(alpha = 0.35f)
                                },
                            )
                            .padding(12.dp),
                    ) {
                        Text(
                            net.ssid + if (net.current) " · сейчас" else "",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            buildString {
                                append(if (trusted) "доверенная" else "публичная")
                                if (net.security.isNotBlank()) append(" · ${net.security}")
                                if (net.signal > 0) append(" · сигнал ${net.signal}%")
                            },
                            color = ICarColors.TextMuted,
                            fontSize = 11.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionChip(
                                if (trusted) "Доверенная" else "Сделать доверенной",
                                true,
                                if (trusted) ICarColors.BatteryGreen else ICarColors.TextSecondary,
                            ) { model.persistHomeSsid(net.ssid) }
                            ActionChip(
                                if (allowed) "Трафик: да" else "Трафик: нет",
                                true,
                                if (allowed) ICarColors.ConsumptionBlue else ICarColors.TextMuted,
                            ) { model.setWifiAllowed(net.ssid, !allowed) }
                            ActionChip("Подключить", !net.current, ICarColors.FuelOrange) {
                                connectSsid = net.ssid
                                if (net.security == "открытая") {
                                    model.connectWifi(net.ssid, null)
                                    connectSsid = null
                                }
                            }
                            if (net.saved) {
                                ActionChip("Забыть", true, ICarColors.StatusDanger) {
                                    if (connectSsid == net.ssid) {
                                        connectSsid = null
                                        password = ""
                                    }
                                    model.forgetWifi(net.ssid)
                                }
                            }
                        }
                        if (connectSsid == net.ssid && net.security != "открытая") {
                            Spacer(Modifier.height(8.dp))
                            Text("Пароль", color = ICarColors.TextSecondary, fontSize = 12.sp)
                            UrlField(password) { password = it }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionChip("Войти", password.isNotBlank(), ICarColors.BatteryGreen) {
                                    model.connectWifi(net.ssid, password)
                                    connectSsid = null
                                    password = ""
                                }
                                ActionChip("Отмена", true, ICarColors.TextMuted) {
                                    connectSsid = null
                                    password = ""
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (model.canUseServerTraffic) "Трафик на сервер обновлений: разрешён"
                else "Трафик на сервер обновлений: запрещён в этой сети",
                color = if (model.canUseServerTraffic) ICarColors.BatteryGreen else ICarColors.StatusWarning,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun HaServerColumn(model: DashViewModel, modifier: Modifier) {
    var filter by remember { mutableStateOf("") }
    var domainFilter by remember { mutableStateOf("все") }
    val domainOptions = listOf("все", "light", "switch", "script", "scene", "другое")
    val selected = model.homeCardIds.toSet()
    val filtered = model.haCatalog.filter { e ->
        val domainOk = when (domainFilter) {
            "все" -> true
            "другое" -> e.domain !in setOf("light", "switch", "script", "scene")
            else -> e.domain == domainFilter
        }
        val q = filter.trim().lowercase()
        val textOk = q.isEmpty() ||
            e.name.lowercase().contains(q) ||
            e.entityId.lowercase().contains(q)
        domainOk && textOk
    }

    ICarCard(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Home Assistant", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "URL/токен и до ${DashViewModel.MAX_HOME_CARDS} карточек на вкладке Дом. Настройки пишутся в файл" +
                    (VehicleIdentity.vin()?.let { " · VIN $it" } ?: " · VIN ещё не прочитан"),
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            Text("URL", color = ICarColors.TextSecondary, fontSize = 12.sp)
            UrlField(model.haUrl) { model.persistHaUrl(it) }
            Spacer(Modifier.height(10.dp))
            Text("Long-lived token", color = ICarColors.TextSecondary, fontSize = 12.sp)
            UrlField(model.haToken) { model.persistHaToken(it) }
            Spacer(Modifier.height(12.dp))
            Text("Опрос", color = ICarColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                options = listOf("5 сек", "15 сек", "30 сек"),
                selected = "${model.pollSeconds} сек",
                accent = ICarColors.ConsumptionBlue,
                onSelect = { model.persistPollSeconds(it.substringBefore(" ").toInt()) },
            )
            Spacer(Modifier.height(12.dp))
            Text(model.haNote, color = ICarColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip("Проверить", true, ICarColors.ConsumptionBlue) { model.probeHa() }
                ActionChip(
                    if (model.haCatalogBusy) "Загрузка…" else "Список сущностей",
                    !model.haCatalogBusy,
                    ICarColors.BatteryGreen,
                ) { model.refreshHaCatalog() }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Канал: ${if (model.haOpen) "открыт" else "закрыт"} · доверенная «${model.homeSsid.ifBlank { "—" }}»",
                color = ICarColors.TextSecondary,
                fontSize = 13.sp,
            )

            Spacer(Modifier.height(18.dp))
            Text(
                "Карточки на вкладке Дом · ${selected.size}/${DashViewModel.MAX_HOME_CARDS}",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Отметьте свет, чайник, скрипты — нажатие на карточке в Доме отправит команду в HA.",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(model.haCatalogNote, color = ICarColors.TextSecondary, fontSize = 12.sp)

            if (selected.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Выбрано", color = ICarColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                model.homeCards.forEach { e ->
                    SelectedEntityRow(e) { model.toggleHomeCardSelection(e.entityId) }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Фильтр", color = ICarColors.TextSecondary, fontSize = 12.sp)
            UrlField(filter) { filter = it }
            Spacer(Modifier.height(8.dp))
            ChoiceRow(
                options = domainOptions,
                selected = domainFilter,
                accent = ICarColors.FuelOrange,
                onSelect = { domainFilter = it },
            )
            Spacer(Modifier.height(10.dp))
            if (model.haCatalog.isEmpty()) {
                Text(
                    "Нажмите «Список сущностей», когда HA доступен в доверенной сети.",
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                )
            } else {
                Text(
                    "Показано ${filtered.size} из ${model.haCatalog.size}",
                    color = ICarColors.TextMuted,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(6.dp))
                filtered.take(120).forEach { e ->
                    CatalogEntityRow(
                        entity = e,
                        checked = e.entityId in selected,
                        enabled = e.entityId in selected || selected.size < DashViewModel.MAX_HOME_CARDS,
                        onToggle = { model.toggleHomeCardSelection(e.entityId) },
                    )
                }
                if (filtered.size > 120) {
                    Spacer(Modifier.height(6.dp))
                    Text("…ещё ${filtered.size - 120}, уточните фильтр", color = ICarColors.TextMuted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun SelectedEntityRow(entity: HaEntity, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ICarColors.BatteryGreen.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entity.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(entity.entityId, color = ICarColors.TextMuted, fontSize = 11.sp)
        }
        ActionChip("Убрать", true, ICarColors.TextMuted, onClick = onRemove)
    }
}

@Composable
private fun CatalogEntityRow(
    entity: HaEntity,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    checked -> ICarColors.ConsumptionBlue.copy(alpha = 0.16f)
                    else -> ICarColors.CardSurfaceElevated
                },
            )
            .clickable(enabled = enabled || checked, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (checked) "✓" else "○",
            color = if (checked) ICarColors.BatteryGreen else ICarColors.TextMuted,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(entity.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "${entity.domain} · ${entity.stateLabel} · ${entity.entityId}",
                color = ICarColors.TextMuted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun SystemColumn(model: DashViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val (code, name) = AppUpdater.currentVersion(context)

    ICarCard(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Система", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Версия приложения $name ($code)", color = ICarColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))
            Text("Сервер (обновления + телеметрия)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Один URL в локальной Wi‑Fi. Манифест: {url}/app-update.json · телеметрия: POST {url}/api/telemetry",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            UrlField(model.updateBaseUrl) { model.persistUpdateBaseUrl(it) }
            Spacer(Modifier.height(10.dp))
            Text(model.updateStatus, color = ICarColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Text("Трафик к серверу", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(model.trafficLabel, color = ICarColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            ActionChip("Сбросить счётчик", true, ICarColors.TextMuted) { model.resetTraffic() }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionChip(
                    label = "Проверить обновления",
                    enabled = false,
                    accent = ICarColors.BatteryGreen,
                ) { }
                ActionChip(
                    label = "Установить",
                    enabled = false,
                    accent = ICarColors.ConsumptionBlue,
                ) { }
            }
            Text(
                "Обновления пока недоступны — ждём подтверждение производителя.",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text("Авторские права", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Uvarov Ilia | dzaina@yandex.ru",
                color = ICarColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
internal fun ActionChip(
    label: String,
    enabled: Boolean,
    accent: Color,
    description: String? = null,
    onClick: () -> Unit,
) {
    Text(
        label,
        color = if (enabled) ICarColors.BgPrimary else ICarColors.TextMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) accent else ICarColors.CardSurfaceElevated)
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
fun ReplayPanel(model: DashViewModel) {
    Column(Modifier.semantics { contentDescription = "Воспроизведение телеметрии" }) {
        Text("Воспроизведение телеметрии", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Тот же экран, что на голове. Само не стартует, json не пишет и команд в машину не шлёт.",
            color = ICarColors.TextMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            model.replayFileName.ifBlank { "Файл не выбран" },
            color = ICarColors.TextSecondary,
            fontSize = 13.sp,
        )
        Text(model.replayStatus, color = ICarColors.TextMuted, fontSize = 12.sp)
        if (model.replayPosition.isNotBlank()) {
            Text(model.replayPosition, color = ICarColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        ReplayTransport(model)
        Spacer(Modifier.height(8.dp))
        ActionChip(
            label = "Открыть файл",
            enabled = !model.replayBusy,
            accent = ICarColors.ConsumptionBlue,
            description = "replay-open",
        ) { model.requestReplayFile() }
    }
}

@Composable
fun ReplayBar(model: DashViewModel) {
    if (model.replayFileName.isBlank() && !model.replayActive) return
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            model.replayPosition.ifBlank { model.replayStatus },
            color = ICarColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        ReplayTransport(model)
    }
}

@Composable
private fun ReplayTransport(model: DashViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ReplayChip("1×", model.replaySpeed < 5f, "replay-1x") { model.chooseReplaySpeed(1f) }
        ReplayChip("10×", model.replaySpeed >= 5f, "replay-10x") { model.chooseReplaySpeed(10f) }
        ReplayChip("Пуск", false, "replay-play") { model.startOrResumeReplay() }
        ReplayChip(if (model.replayPaused) "Дальше" else "Пауза", model.replayPaused, "replay-pause") {
            model.pauseOrResumeReplay()
        }
        ReplayChip("Стоп", false, "replay-stop", danger = true) { model.stopReplay() }
    }
}

@Composable
private fun ReplayChip(
    label: String,
    selected: Boolean,
    description: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        danger -> ICarColors.StatusDanger
        selected -> ICarColors.BatteryGreen
        else -> ICarColors.CardSurface
    }
    Text(
        label,
        color = if (selected || danger) ICarColors.BgPrimary else ICarColors.TextPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun UrlField(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = ICarColors.TextPrimary,
            fontSize = 15.sp,
            fontFamily = ICarFont,
        ),
        cursorBrush = SolidColor(ICarColors.BatteryGreen),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ICarColors.CardSurfaceElevated)
                    .border(1.dp, ICarColors.CardBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (value.isBlank()) {
                    Text("https://updates.example.com/icar", color = ICarColors.TextMuted, fontSize = 15.sp)
                }
                inner()
            }
        },
    )
}

@Composable
private fun CarColumn(model: DashViewModel, modifier: Modifier) {
    val body = model.bodyColor
    Row(modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1.45f).fillMaxHeight()) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (model.cardNote.isNotBlank()) {
                    Text(model.cardNote, color = ICarColors.StatusWarning, fontSize = 13.sp)
                }
                DriveMode.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { mode ->
                            ModePoster(body, mode, model.cardStamp, Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            val context = LocalContext.current
            val unused = remember(body, model.cardStamp) {
                CardPacks.unusedCount(context, body)
            }
            val hidden = remember(model.cardStamp) {
                BodyColor.entries.size - CardPacks.visibleColors(context).size
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Удалить ненужные",
                    color = if (unused > 0) ICarColors.BgPrimary else ICarColors.TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (unused > 0) ICarColors.StatusDanger else ICarColors.CardSurface)
                        .clickable(enabled = unused > 0) { model.deleteUnusedCardPacks() }
                        .semantics { contentDescription = "Удалить неиспользуемые наборы" }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                if (hidden > 0) {
                    Text(
                        "Вернуть все",
                        color = ICarColors.BgPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ICarColors.ConsumptionBlue)
                            .clickable { model.restoreHiddenCardPacks() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Column(
            Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Все цвета уже в сборке",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
            remember(model.cardStamp) { model.visibleBodyColors }.forEach { paint ->
                val index = BodyColor.entries.indexOf(paint)
                ColorChoice(paint, index == model.bodyIndex) { model.selectBodyColor(index) }
            }
        }
    }
}

@Composable
private fun ModePoster(color: BodyColor, mode: DriveMode, stamp: Int, modifier: Modifier) {
    val context = LocalContext.current
    val file = CardPacks.sceneFile(context, color, mode)
    val downloaded by produceState<ImageBitmap?>(null, color, mode, stamp, file?.absolutePath, file?.length()) {
        val path = file?.absolutePath
        value = if (path == null) {
            null
        } else {
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(10.dp))
                .background(ICarColors.CardSurfaceElevated),
        ) {
            val scene = downloaded
            when {
                scene != null -> Image(
                    bitmap = scene,
                    contentDescription = mode.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                color == BodyColor.Olive -> Image(
                    painter = painterResource(mode.cardRes),
                    contentDescription = mode.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Text(
            mode.title,
            color = ICarColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ColorChoice(paint: BodyColor, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) ICarColors.CardSurfaceElevated else ICarColors.CardSurface)
            .border(
                1.dp,
                if (selected) ICarColors.BatteryGreen else ICarColors.CardBorder,
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = paint.title }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(paint.bodyRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(132.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Text(
            paint.title,
            color = ICarColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
