package io.github.mgs1994.nodevigil.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import io.github.mgs1994.nodevigil.MainActivity
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.FakeServerRepository
import io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
import io.github.mgs1994.nodevigil.data.repository.SharedPrefsServerConfigStore
import io.github.mgs1994.nodevigil.data.repository.SshServerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

class NodeVigilWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val cfg = SharedPrefsServerConfigStore(context.applicationContext).load()
                    val repo = when {
                        cfg.useDemoMode -> FakeServerRepository(simulatedLatencyMs = 0L)
                        cfg.connectionMode == ConnectionMode.SSH && cfg.sshHost.isNotBlank() -> SshServerRepository(cfg)
                        cfg.normalizedBaseUrl.isNotBlank() -> HttpServerRepository(
                            cfg.normalizedBaseUrl,
                            cfg.authToken,
                            cfg.normalizedFallbackUrl,
                            io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore(context.applicationContext)
                        )
                        else -> FakeServerRepository(simulatedLatencyMs = 0L)
                    }
                    repo.fetchSnapshot().onSuccess { snapshot ->
                        saveSnapshotAndRefresh(context.applicationContext, snapshot, cfg.pinnedServiceIds)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "io.github.mgs1994.nodevigil.ACTION_REFRESH_WIDGET"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_MULTI_SERVER = "extra_open_multi_server"

        private const val PREFS_NAME = "server_monitor_widget"
        private const val KEY_SERVER_NAME = "server_name"
        private const val KEY_HEALTH = "health"
        private const val KEY_UPTIME = "uptime"
        private const val KEY_CPU_PCT = "cpu_pct"
        private const val KEY_CPU_TEMP = "cpu_temp"
        private const val KEY_RAM_PCT = "ram_pct"
        private const val KEY_RAM_LABEL = "ram_label"
        private const val KEY_DISK_PCT = "disk_pct"
        private const val KEY_DISK_LABEL = "disk_label"
        private const val KEY_NET_LABEL = "net_label"
        private const val KEY_SERVICES = "services"
        private const val KEY_UPDATES_COUNT = "updates_count"
        private const val KEY_PINNED_LINE = "pinned_line"

        fun saveSnapshotAndRefresh(
            context: Context,
            snapshot: ServerSnapshot,
            pinnedIds: List<String> = emptyList()
        ) {
            val s = snapshot.server
            val running = snapshot.services.count { it.status == ServiceStatus.RUNNING }
            val updatable = snapshot.services.count { it.hasUpdate }
            val cpuPct = s.cpuUsagePercent.toInt().coerceIn(0, 100)
            val ramPct = (s.memoryUsageFraction * 100f).toInt().coerceIn(0, 100)
            val diskPct = (s.diskUsageFraction * 100f).toInt().coerceIn(0, 100)

            val tempSuffix = s.cpuTempC?.let { String.format(Locale.US, " • %.0f°C", it) } ?: ""
            val ramLabel = String.format(Locale.US, "%d%% • %.1f/%.0fG", ramPct, s.memoryUsedGb, s.memoryTotalGb)
            val diskLabel = String.format(Locale.US, "%.0f/%.0fG", s.diskUsedGb, s.diskTotalGb)
            val netLabel = String.format(Locale.US, "↓%.1f ↑%.1f Mbps", s.networkInMbps, s.networkOutMbps)

            val pinnedServices = if (pinnedIds.isNotEmpty()) {
                pinnedIds.mapNotNull { id -> snapshot.services.find { it.id == id } }
            } else {
                snapshot.services.take(3)
            }
            val pinnedLine = pinnedServices.take(3).joinToString("   ") { svc ->
                val dot = if (svc.status == ServiceStatus.RUNNING) "●" else "○"
                "$dot ${svc.name}"
            }.ifBlank { "No services" }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_SERVER_NAME, s.name)
                .putString(KEY_HEALTH, s.health.name)
                .putString(KEY_UPTIME, s.uptime)
                .putInt(KEY_CPU_PCT, cpuPct)
                .putString(KEY_CPU_TEMP, "$cpuPct%$tempSuffix")
                .putInt(KEY_RAM_PCT, ramPct)
                .putString(KEY_RAM_LABEL, ramLabel)
                .putInt(KEY_DISK_PCT, diskPct)
                .putString(KEY_DISK_LABEL, diskLabel)
                .putString(KEY_NET_LABEL, netLabel)
                .putString(KEY_SERVICES, "$running/${snapshot.services.size} running")
                .putInt(KEY_UPDATES_COUNT, updatable)
                .putString(KEY_PINNED_LINE, pinnedLine)
                .apply()

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, NodeVigilWidgetProvider::class.java)
            )
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            optionsOverride: Bundle? = null
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val serverName = prefs.getString(KEY_SERVER_NAME, "NodeVigil") ?: "NodeVigil"
            val health = prefs.getString(KEY_HEALTH, ServerHealth.ONLINE.name) ?: ServerHealth.ONLINE.name
            val uptime = prefs.getString(KEY_UPTIME, "—") ?: "—"
            val cpuPct = prefs.getInt(KEY_CPU_PCT, 0)
            val cpuLabel = prefs.getString(KEY_CPU_TEMP, "—") ?: "—"
            val ramPct = prefs.getInt(KEY_RAM_PCT, 0)
            val ramLabel = prefs.getString(KEY_RAM_LABEL, "—") ?: "—"
            val diskPct = prefs.getInt(KEY_DISK_PCT, 0)
            val diskLabel = prefs.getString(KEY_DISK_LABEL, "—") ?: "—"
            val netLabel = prefs.getString(KEY_NET_LABEL, "↓0.0 ↑0.0 Mbps") ?: "↓0.0 ↑0.0 Mbps"
            val services = prefs.getString(KEY_SERVICES, "Tap to sync") ?: "Tap to sync"
            val updatesCount = prefs.getInt(KEY_UPDATES_COUNT, 0)
            val pinnedLine = prefs.getString(KEY_PINNED_LINE, "—") ?: "—"

            val opts = optionsOverride ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)
            val isCompact4x1 = minHeightDp in 1..94
            val isExpanded4x3 = minHeightDp >= 175

            val openOverviewIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_TAB, 0)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val overviewPending = PendingIntent.getActivity(
                context, 0, openOverviewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openServicesIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_TAB, 1)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val servicesPending = PendingIntent.getActivity(
                context, 1, openServicesIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val refreshIntent = Intent(context, NodeVigilWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            val refreshPending = PendingIntent.getBroadcast(
                context, 2, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val multiServerIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_MULTI_SERVER, true)
            }
            val multiServerPending = PendingIntent.getActivity(
                context, 3, multiServerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val healthColor = when (health) {
                ServerHealth.ONLINE.name -> Color.parseColor("#22C55E")
                ServerHealth.DEGRADED.name -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#EF4444")
            }

            fun thresholdColor(pct: Int): Int = when {
                pct >= 85 -> Color.parseColor("#EF4444")
                pct >= 65 -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#F1F5F9")
            }

            val views = RemoteViews(context.packageName, R.layout.widget_server_monitor).apply {
                setTextViewText(R.id.widget_server_name, serverName)
                setTextViewText(R.id.widget_health, health)
                setTextColor(R.id.widget_health, healthColor)
                setTextViewText(R.id.widget_uptime, uptime)

                setTextViewText(R.id.widget_cpu_val, cpuLabel)
                setTextColor(R.id.widget_cpu_val, thresholdColor(cpuPct))
                setProgressBar(R.id.widget_cpu_bar, 100, cpuPct, false)

                setTextViewText(R.id.widget_ram_val, ramLabel)
                setTextColor(R.id.widget_ram_val, thresholdColor(ramPct))
                setProgressBar(R.id.widget_ram_bar, 100, ramPct, false)

                setTextViewText(R.id.widget_disk_val, diskLabel)
                setTextColor(R.id.widget_disk_val, thresholdColor(diskPct))
                setProgressBar(R.id.widget_disk_bar, 100, diskPct, false)

                setTextViewText(R.id.widget_compact_metrics, "CPU $cpuLabel • RAM $ramLabel • Disk $diskLabel")
                setTextViewText(R.id.widget_net, netLabel)
                setTextViewText(R.id.widget_services, services)

                if (updatesCount > 0) {
                    setViewVisibility(R.id.widget_updates_pill, View.VISIBLE)
                    setTextViewText(R.id.widget_updates_pill, "$updatesCount updates")
                } else {
                    setViewVisibility(R.id.widget_updates_pill, View.GONE)
                }

                setViewVisibility(R.id.widget_compact_metrics, if (isCompact4x1) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_bento_row, if (isCompact4x1) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.widget_pinned_strip, if (isExpanded4x3) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_pinned_strip, pinnedLine)

                setOnClickPendingIntent(R.id.widget_root, overviewPending)
                setOnClickPendingIntent(R.id.widget_server_name, multiServerPending)
                setOnClickPendingIntent(R.id.widget_updates_pill, servicesPending)
                setOnClickPendingIntent(R.id.widget_pinned_strip, servicesPending)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
