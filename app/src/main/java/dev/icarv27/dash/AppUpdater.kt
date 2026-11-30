package dev.icarv27.dash

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String = "",
)

sealed class AppUpdateResult {
    data object NoServer : AppUpdateResult()
    data class UpToDate(val currentCode: Int, val currentName: String) : AppUpdateResult()
    data class Available(val manifest: UpdateManifest) : AppUpdateResult()
    data class Error(val message: String) : AppUpdateResult()
}

typealias TrafficSink = (tx: Long, rx: Long) -> Unit

object AppUpdater {
    private const val MANIFEST_PATH = "app-update.json"

    fun currentVersion(context: Context): Pair<Int, String> {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        return code to (info.versionName ?: "?")
    }

    suspend fun check(
        app: Application,
        baseUrl: String,
        onTraffic: TrafficSink? = null,
    ): AppUpdateResult = withContext(Dispatchers.IO) {
        val root = baseUrl.trim().trimEnd('/')
        if (root.isEmpty()) return@withContext AppUpdateResult.NoServer
        try {
            val (code, name) = currentVersion(app)
            val json = httpGet("$root/$MANIFEST_PATH", onTraffic)
            val manifest = parseManifest(json, root)
            if (manifest.versionCode <= code) {
                AppUpdateResult.UpToDate(code, name)
            } else {
                AppUpdateResult.Available(manifest)
            }
        } catch (t: Throwable) {
            AppUpdateResult.Error(t.message ?: t.javaClass.simpleName)
        }
    }

    suspend fun downloadAndInstall(
        app: Application,
        manifest: UpdateManifest,
        onTraffic: TrafficSink? = null,
    ): AppUpdateResult =
        withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
                    withContext(Dispatchers.Main) {
                        val intent = Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${app.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        app.startActivity(intent)
                    }
                    return@withContext AppUpdateResult.Error("Разрешите установку из этого источника")
                }
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val apk = File(dir, "dash-${manifest.versionName}.apk")
                httpDownload(manifest.apkUrl, apk, onTraffic)
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
                withContext(Dispatchers.Main) {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    app.startActivity(intent)
                }
                AppUpdateResult.Available(manifest)
            } catch (t: Throwable) {
                AppUpdateResult.Error(t.message ?: t.javaClass.simpleName)
            }
        }

    private fun parseManifest(raw: String, baseUrl: String): UpdateManifest {
        val o = JSONObject(raw)
        val apk = o.getString("apkUrl")
        val absolute = when {
            apk.startsWith("http://") || apk.startsWith("https://") -> apk
            apk.startsWith("/") -> baseUrl + apk
            else -> "$baseUrl/$apk"
        }
        return UpdateManifest(
            versionCode = o.getInt("versionCode"),
            versionName = o.getString("versionName"),
            apkUrl = absolute,
            changelog = o.optString("changelog", ""),
        )
    }

    private fun httpGet(url: String, onTraffic: TrafficSink?): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            requestMethod = "GET"
            instanceFollowRedirects = true
        }
        try {
            val bytes = conn.inputStream.readBytes()
            onTraffic?.invoke(0L, bytes.size.toLong())
            return bytes.toString(Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDownload(url: String, dest: File, onTraffic: TrafficSink?) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 120_000
            requestMethod = "GET"
            instanceFollowRedirects = true
        }
        try {
            var read = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        read += n
                    }
                }
            }
            onTraffic?.invoke(0L, read)
        } finally {
            conn.disconnect()
        }
        if (!dest.exists() || dest.length() < 1024) {
            error("APK слишком маленький или пустой")
        }
    }
}
