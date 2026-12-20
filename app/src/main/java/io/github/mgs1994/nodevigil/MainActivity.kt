package io.github.mgs1994.nodevigil

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgs1994.nodevigil.ui.ServerMonitorViewModel
import io.github.mgs1994.nodevigil.ui.screens.ServerDashboardScreen
import io.github.mgs1994.nodevigil.ui.theme.ServerMonitorTheme

class MainActivity : FragmentActivity() {

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* No-op: alerts work automatically when granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        enableHighestRefreshRate()
        io.github.mgs1994.nodevigil.notifications.BackgroundHealthWorker.syncSchedule(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val initialTab = intent?.getIntExtra(
            io.github.mgs1994.nodevigil.widget.NodeVigilWidgetProvider.EXTRA_OPEN_TAB,
            -1
        )?.takeIf { it >= 0 }
            ?: intent?.getStringExtra(io.github.mgs1994.nodevigil.widget.NodeVigilWidgetProvider.EXTRA_OPEN_TAB)
                ?.toIntOrNull()
            ?: 0
        val openMultiServer = intent?.getBooleanExtra(
            io.github.mgs1994.nodevigil.widget.NodeVigilWidgetProvider.EXTRA_OPEN_MULTI_SERVER,
            false
        ) == true || intent?.getStringExtra(
            io.github.mgs1994.nodevigil.widget.NodeVigilWidgetProvider.EXTRA_OPEN_MULTI_SERVER
        )?.equals("true", ignoreCase = true) == true

        setContent {
            val vm: ServerMonitorViewModel = viewModel(
                factory = ServerMonitorViewModel.factory(applicationContext)
            )
            val uiState = vm.uiState.collectAsStateWithLifecycle().value
            ServerMonitorTheme(dynamicColor = uiState.serverConfig.dynamicColorsEnabled) {
                ServerDashboardScreen(
                    viewModel = vm,
                    initialTab = initialTab,
                    openMultiServerOnStart = openMultiServer
                )
            }
        }
    }

    private fun enableHighestRefreshRate() {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        } ?: return

        val currentMode = display.mode
        val bestMode = display.supportedModes
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate }

        if (bestMode != null && bestMode.modeId != currentMode.modeId) {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = bestMode.modeId
            }
        }
    }
}
