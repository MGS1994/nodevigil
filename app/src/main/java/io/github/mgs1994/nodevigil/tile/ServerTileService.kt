package io.github.mgs1994.nodevigil.tile

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.mgs1994.nodevigil.MainActivity
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
import io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore
import io.github.mgs1994.nodevigil.data.repository.SharedPrefsServerConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ServerTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val cfg = SharedPrefsServerConfigStore(applicationContext).load()
        if (cfg.useDemoMode) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "NodeVigil"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Demo Mode"
            }
            tile.updateTile()
            return
        }
        if (cfg.connectionMode != ConnectionMode.AGENT || cfg.normalizedBaseUrl.isBlank()) {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "NodeVigil"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (cfg.connectionMode == ConnectionMode.SSH) "SSH Mode" else "Not configured"
            }
            tile.updateTile()
            return
        }

        scope.launch {
            val repo = HttpServerRepository(
                baseUrl = cfg.normalizedBaseUrl,
                authToken = cfg.authToken,
                fallbackBaseUrl = cfg.normalizedFallbackUrl,
                tlsKeyStore = HttpTlsKeyStore(applicationContext)
            )
            val snap = repo.fetchSnapshot().getOrNull()
            tile.label = snap?.server?.name ?: "NodeVigil"
            if (snap != null) {
                val running = snap.services.count { it.status == io.github.mgs1994.nodevigil.data.model.ServiceStatus.RUNNING }
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "CPU ${snap.server.cpuUsagePercent.toInt()}% • $running/${snap.services.size} up"
                }
            } else {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Offline"
                }
            }
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = android.app.PendingIntent.getActivity(
                this,
                0,
                intent,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
