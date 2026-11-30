package dev.icarv27.dash

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private var dashModel: DashViewModel? = null
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* Wi‑Fi SSID may appear after grant */ }
    private val replayPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) dashModel?.loadReplay(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        requestWifiRelatedPermissions()
        setContent {
            // Макет нарисован в 2560×1600 при density 320 (1280×800 dp).
            // Голова отдаёт density 160, и без этого кегль на стекле вдвое мельче макета.
            val designDensity = if (resources.displayMetrics.widthPixels >= 2000) 2f else resources.displayMetrics.density
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = designDensity,
                    fontScale = resources.configuration.fontScale,
                ),
            ) {
                val model: DashViewModel = viewModel()
                dashModel = model
                model.bindReplayPicker {
                    replayPicker.launch(arrayOf("*/*", "application/octet-stream", "application/json"))
                }
                LaunchedEffect(intent) {
                    if (intent.getStringExtra(EXTRA_CMD) == CMD_CHARGE_LIMIT) {
                        model.probeChargeLimit()
                    }
                    dispatchSetLimit(intent, model)
                    dispatchDriveWrite(intent, model)
                }
                ICarApp(model)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra(EXTRA_CMD) == CMD_CHARGE_LIMIT) {
            dashModel?.probeChargeLimit()
        }
        dashModel?.let {
            dispatchSetLimit(intent, it)
            dispatchDriveWrite(intent, it)
        }
    }

    private fun dispatchSetLimit(intent: Intent, model: DashViewModel) {
        if (intent.getStringExtra(EXTRA_CMD) != CMD_SET_LIMIT) return
        val percent = intent.getIntExtra(EXTRA_LIMIT, -1)
        if (percent !in 50..100) return
        model.saveChargeLimit(percent) { }
    }

    private fun dispatchDriveWrite(intent: Intent, model: DashViewModel) {
        when (intent.getStringExtra(EXTRA_CMD)) {
            CMD_RECORD -> model.startRecording("adb")
            CMD_SET_RECOVERY -> {
                val code = intent.getIntExtra(EXTRA_CODE, -1)
                if (code in 0..3) model.setRecoveryLevel(code)
            }
            CMD_SET_ENERGY -> {
                val code = intent.getIntExtra(EXTRA_CODE, -1)
                if (code in 0..2) model.setEnergyMode(code)
            }
            CMD_SET_AVAS -> {
                model.togglePedestrianSound()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
    }

    private fun requestWifiRelatedPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.NEARBY_WIFI_DEVICES
        }
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
    }

    companion object {
        const val EXTRA_CMD = "cmd"
        const val EXTRA_LIMIT = "limit"
        const val EXTRA_CODE = "code"
        const val CMD_CHARGE_LIMIT = "charge-limit"
        const val CMD_SET_LIMIT = "set-limit"
        const val CMD_RECORD = "record"
        const val CMD_SET_RECOVERY = "set-recovery"
        const val CMD_SET_ENERGY = "set-energy"
        const val CMD_SET_AVAS = "set-avas"
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
