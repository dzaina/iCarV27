package dev.icarv27.dash

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Учёт трафика приложения к серверу обновлений/телеметрии.
 */
class TrafficMeter(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("icar_traffic", Context.MODE_PRIVATE)
    private val tx = AtomicLong(prefs.getLong(KEY_TX, 0L))
    private val rx = AtomicLong(prefs.getLong(KEY_RX, 0L))

    val txBytes: Long get() = tx.get()
    val rxBytes: Long get() = rx.get()
    val totalBytes: Long get() = txBytes + rxBytes

    fun add(txBytes: Long = 0L, rxBytes: Long = 0L) {
        if (txBytes <= 0L && rxBytes <= 0L) return
        val nTx = tx.addAndGet(txBytes.coerceAtLeast(0L))
        val nRx = rx.addAndGet(rxBytes.coerceAtLeast(0L))
        prefs.edit().putLong(KEY_TX, nTx).putLong(KEY_RX, nRx).apply()
    }

    fun reset() {
        tx.set(0L)
        rx.set(0L)
        prefs.edit().putLong(KEY_TX, 0L).putLong(KEY_RX, 0L).apply()
    }

    fun label(): String = formatBytes(totalBytes)

    fun detailLabel(): String =
        "↑ ${formatBytes(txBytes)} · ↓ ${formatBytes(rxBytes)} · ∑ ${formatBytes(totalBytes)}"

    companion object {
        private const val KEY_TX = "tx_bytes"
        private const val KEY_RX = "rx_bytes"

        fun formatBytes(bytes: Long): String {
            val n = bytes.toDouble().coerceAtLeast(0.0)
            return when {
                n < 1024 -> "${n.toInt()} Б"
                n < 1024 * 1024 -> String.format(Locale.US, "%.1f КБ", n / 1024.0)
                n < 1024.0 * 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f МБ", n / (1024.0 * 1024.0))
                else -> String.format(Locale.US, "%.2f ГБ", n / (1024.0 * 1024.0 * 1024.0))
            }
        }
    }
}
