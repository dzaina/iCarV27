package dev.icarv27.route

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraCharacteristics
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HeadScreen(model: RouteModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var address by remember { mutableStateOf(model.pendingHead.orEmpty()) }
    var link by remember { mutableStateOf<HeadLink?>(null) }
    var note by remember { mutableStateOf("Сканируйте QR на голове: Настройки → Подключения") }
    var busy by remember { mutableStateOf(false) }
    var trips by remember { mutableStateOf<List<HeadTrip>>(emptyList()) }
    var opened by remember { mutableStateOf<HeadTripDetail?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scanning = granted
        if (!granted) note = "Камера не разрешена — адрес можно вписать"
    }

    fun connect(raw: String) {
        val text = raw.trim()
        if (text.isBlank()) return
        busy = true
        note = "Соединяюсь…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val client = HeadLink(text)
                    client.ping()
                    client to client.trips()
                }
            }
            busy = false
            result.onSuccess { (client, list) ->
                link = client
                address = text
                trips = list
                note = if (list.isEmpty()) "На связи, сохранённых поездок нет" else "На связи · ${list.size} поездок"
            }.onFailure { error ->
                link = null
                note = error.message ?: "Нет связи"
            }
        }
    }
    LaunchedEffect(model.pendingHead) {
        val url = model.pendingHead
        if (!url.isNullOrBlank()) connect(url)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(RouteColors.BgPrimary)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("Назад", color = RouteColors.TextSecondary) }
                Text("Голова", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Text(note, color = RouteColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            if (link == null) {
                BasicTextField(
                    value = address,
                    onValueChange = { address = it },
                    textStyle = androidx.compose.ui.text.TextStyle(color = RouteColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(RouteColors.BatteryGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(RouteColors.CardSurface)
                        .padding(12.dp),
                    decorationBox = { inner ->
                        if (address.isBlank()) {
                            Text("http://адрес-головы:8766/?k=…", color = RouteColors.TextMuted, fontSize = 14.sp)
                        }
                        inner()
                    },
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { connect(address) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RouteColors.BatteryGreen,
                            contentColor = RouteColors.OnGreen,
                        ),
                    ) { Text("Подключить") }
                    Button(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            if (granted) scanning = true else permission.launch(Manifest.permission.CAMERA)
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RouteColors.CardSurfaceElevated,
                            contentColor = RouteColors.TextPrimary,
                        ),
                    ) { Text("QR") }
                }
            } else {
                Button(
                    onClick = {
                        val sheet = model.sheet
                        if (sheet == null) {
                            note = "Сначала откройте маршрут"
                            return@Button
                        }
                        val client = link ?: return@Button
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { client.sendRoute(RouteFile.write(sheet)) }
                            }
                            busy = false
                            note = result.fold(
                                onSuccess = { "План «${sheet.name}» ушёл на голову" },
                                onFailure = { it.message ?: "Не отправилось" },
                            )
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RouteColors.BatteryGreen,
                        contentColor = RouteColors.OnGreen,
                    ),
                ) { Text(if (model.sheet == null) "Нет открытого маршрута" else "Отправить «${model.sheet?.name}»") }
                Spacer(Modifier.height(12.dp))
                Text("Поездки", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    trips.forEach { trip ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(RouteColors.CardSurface)
                                .clickable {
                                    val client = link ?: return@clickable
                                    busy = true
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { client.trip(trip.id) }
                                        }
                                        busy = false
                                        result.onSuccess { opened = it }.onFailure { note = it.message ?: "Поездка не открылась" }
                                    }
                                }
                                .padding(12.dp),
                        ) {
                            Text(trip.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                tripLine(trip),
                                color = RouteColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
        if (scanning) {
            QrScan(
                onResult = { text ->
                    scanning = false
                    address = text
                    connect(text)
                },
                onClose = { scanning = false },
            )
        }
        opened?.let { detail ->
            TripView(detail) { opened = null }
        }
    }
}

@Composable
private fun TripView(detail: HeadTripDetail, onClose: () -> Unit) {
    val snap = detail.snap
    Box(Modifier.fillMaxSize().background(RouteColors.BgPrimary.copy(alpha = 0.96f)).padding(16.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(detail.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Закрыть", color = RouteColors.TextSecondary) }
            }
            Text("${fmt(detail.km)} км", color = RouteColors.TextSecondary, fontSize = 14.sp)
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .padding(vertical = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(RouteColors.CardSurface),
            ) {
                if (detail.track.size < 2) return@Canvas
                val minLat = detail.track.minOf { it.first }
                val maxLat = detail.track.maxOf { it.first }
                val minLon = detail.track.minOf { it.second }
                val maxLon = detail.track.maxOf { it.second }
                val latSpan = (maxLat - minLat).takeIf { it > 1e-6 } ?: 1e-6
                val lonSpan = (maxLon - minLon).takeIf { it > 1e-6 } ?: 1e-6
                val path = Path()
                detail.track.forEachIndexed { index, point ->
                    val x = ((point.second - minLon) / lonSpan).toFloat() * size.width
                    val y = (1f - ((point.first - minLat) / latSpan).toFloat()) * size.height
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, RouteColors.RestBlue, style = Stroke(4f, cap = StrokeCap.Round))
                val first = detail.track.first()
                val last = detail.track.last()
                fun at(point: Pair<Double, Double>) = Offset(
                    ((point.second - minLon) / lonSpan).toFloat() * size.width,
                    (1f - ((point.first - minLat) / latSpan).toFloat()) * size.height,
                )
                drawCircle(RouteColors.BatteryGreen, 8f, at(first))
                drawCircle(RouteColors.FuelOrange, 8f, at(last))
            }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fact("Батарея", span(snap, "socStart", "socNow", "%"))
                fact("Бензин", span(snap, "fuelStartL", "fuelNowL", " л"))
                fact("Расход батареи", snap?.optDouble("batterySpentKwh")?.let { "${fmt(it)} кВт·ч" })
                fact("Тяга / климат / прочее", energy(snap))
            }
        }
    }
}

@Composable
private fun fact(label: String, value: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = RouteColors.TextSecondary, fontSize = 14.sp)
        Text(value ?: "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QrScan(onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(RouteColors.BgPrimary)) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { view ->
                    view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                            openQrCamera(ctx, texture, onResult)
                        }
                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            closeQrCamera()
                            return true
                        }
                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { closeQrCamera() },
        )
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
            Text("Закрыть", color = RouteColors.TextPrimary)
        }
    }
}

private var qrDevice: CameraDevice? = null
private var qrSession: CameraCaptureSession? = null
private var qrReader: ImageReader? = null
private var qrThread: HandlerThread? = null
private val qrDecode = MultiFormatReader()
private val qrFound = java.util.concurrent.atomic.AtomicBoolean(false)

private fun closeQrCamera() {
    qrSession?.close()
    qrDevice?.close()
    qrReader?.close()
    qrThread?.quitSafely()
    qrSession = null
    qrDevice = null
    qrReader = null
    qrThread = null
    qrFound.set(false)
}

private fun openQrCamera(context: Context, texture: SurfaceTexture, onResult: (String) -> Unit) {
    closeQrCamera()
    val manager = context.getSystemService(CameraManager::class.java) ?: return
    val id = manager.cameraIdList.firstOrNull { cameraId ->
        val facing = manager.getCameraCharacteristics(cameraId).get(CameraCharacteristics.LENS_FACING)
        facing == CameraCharacteristics.LENS_FACING_BACK
    } ?: manager.cameraIdList.firstOrNull() ?: return
    val thread = HandlerThread("qr").also { it.start() }
    val handler = Handler(thread.looper)
    qrThread = thread
    val reader = ImageReader.newInstance(1280, 720, android.graphics.ImageFormat.YUV_420_888, 2)
    qrReader = reader
    reader.setOnImageAvailableListener({ images ->
        val image = images.acquireLatestImage() ?: return@setOnImageAvailableListener
        val text = if (qrFound.get()) null else decodeYuv(image)
        image.close()
        if (text != null && text.startsWith("http") && qrFound.compareAndSet(false, true)) {
            Handler(context.mainLooper).post { onResult(text) }
        }
    }, handler)
    texture.setDefaultBufferSize(1280, 720)
    manager.openCamera(id, object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            qrDevice = camera
            val preview = Surface(texture)
            val targets = listOf(preview, reader.surface)
            camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    qrSession = session
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                    request.addTarget(preview)
                    request.addTarget(reader.surface)
                    session.setRepeatingRequest(request.build(), null, handler)
                }
                override fun onConfigureFailed(session: CameraCaptureSession) = Unit
            }, handler)
        }
        override fun onDisconnected(camera: CameraDevice) { camera.close() }
        override fun onError(camera: CameraDevice, error: Int) { camera.close() }
    }, handler)
}

private fun decodeYuv(image: android.media.Image): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val source = PlanarYUVLuminanceSource(
        bytes,
        plane.rowStride,
        image.height,
        0,
        0,
        image.width.coerceAtMost(plane.rowStride),
        image.height,
        false,
    )
    return try {
        qrDecode.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: Exception) {
        null
    } finally {
        qrDecode.reset()
    }
}

private fun tripLine(trip: HeadTrip): String {
    val whenText = if (trip.endedAt > 0L) {
        Instant.ofEpochMilli(trip.endedAt).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
    } else {
        ""
    }
    val battery = when {
        trip.socStart != null && trip.socNow != null ->
            "${trip.socStart.toInt()}%→${trip.socNow.toInt()}%"
        trip.batteryKwh != null -> "${fmt(trip.batteryKwh)} кВт·ч"
        else -> null
    }
    return listOfNotNull(
        whenText.takeIf { it.isNotBlank() },
        "${fmt(trip.km)} км",
        battery,
        trip.fuelL?.let { "${fmt(it)} л" },
    ).joinToString(" · ")
}

private fun span(snap: org.json.JSONObject?, from: String, to: String, unit: String): String? {
    if (snap == null) return null
    val a = snap.optNullableNumber(from) ?: return null
    val b = snap.optNullableNumber(to) ?: return null
    return "${fmt(a)} → ${fmt(b)}$unit"
}

private fun energy(snap: org.json.JSONObject?): String? {
    if (snap == null) return null
    val drive = snap.optNullableNumber("driveKwh") ?: return null
    val air = snap.optNullableNumber("airKwh") ?: 0.0
    val other = snap.optNullableNumber("otherKwh") ?: 0.0
    return "${fmt(drive)} / ${fmt(air)} / ${fmt(other)} кВт·ч"
}

private fun org.json.JSONObject.optNullableNumber(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return optDouble(key)
}

private fun fmt(value: Double): String {
    val text = "%.1f".format(java.util.Locale.US, value)
    return if (text.endsWith(".0")) text.dropLast(2) else text
}
