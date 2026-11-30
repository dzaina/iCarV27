package dev.icarv27.dash

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import org.json.JSONObject

/**
 * Точки маршрута в ту же jsonl-сессию. Пишем старт, финиш и редкие точки по пути.
 * Команд машине нет.
 */
class GpsTrace(
    context: Context,
    private val recorder: TelemetryRecorder,
) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)
    private var listening = false
    private var lastWriteMs = 0L
    var onFix: ((lat: Double, lon: Double) -> Unit)? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val now = System.currentTimeMillis()
            if (now - lastWriteMs < MIN_GAP_MS) return
            write(location, "update")
        }

        @Deprecated("LocationListener")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit
    }

    fun start() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            recorder.appendProbe(false, "gps: нет разрешения на координаты")
            return
        }
        val last = lastKnown()
        if (last != null) write(last, "start")
        else recorder.appendProbe(false, "gps: последней точки нет, ждём спутник")
        try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                MIN_GAP_MS,
                15f,
                listener,
                Looper.getMainLooper(),
            )
            listening = true
        } catch (t: Throwable) {
            recorder.appendProbe(false, "gps: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    fun stop() {
        if (listening) {
            runCatching { manager.removeUpdates(listener) }
            listening = false
        }
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        lastKnown()?.let { write(it, "finish") }
    }

    private fun lastKnown(): Location? {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        return providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    private fun write(location: Location, reason: String) {
        lastWriteMs = System.currentTimeMillis()
        val event = JSONObject()
            .put("type", "gps")
            .put("reason", reason)
            .put("lat", location.latitude)
            .put("lon", location.longitude)
            .put("accM", location.accuracy.toDouble())
            .put("provider", location.provider ?: "")
            .put("fixTime", location.time)
        if (location.hasSpeed()) event.put("speedMps", location.speed.toDouble())
        if (location.hasBearing()) event.put("bearing", location.bearing.toDouble())
        recorder.append(
            event,
            msg = "gps $reason ${location.latitude}, ${location.longitude}",
        )
        onFix?.invoke(location.latitude, location.longitude)
    }

    private companion object {
        const val MIN_GAP_MS = 5_000L
    }
}
