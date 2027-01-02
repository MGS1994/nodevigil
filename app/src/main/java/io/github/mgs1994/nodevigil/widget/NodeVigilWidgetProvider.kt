package io.github.mgs1994.nodevigil.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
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
import java.text.SimpleDateFormat
import java.util.Date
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
        private const val KEY_SYNC_TIME = "sync_time"
        private const val KEY_CPU_PCT = "cpu_pct"
        private const val KEY_CPU_SUB = "cpu_sub"
        private const val KEY_RAM_PCT = "ram_pct"
        private const val KEY_RAM_SUB = "ram_sub"
        private const val KEY_DISK_PCT = "disk_pct"
        private const val KEY_DISK_SUB = "disk_sub"
        private const val KEY_NET_LABEL = "net_label"
        private const val KEY_SERVICES = "services"
        private const val KEY_UPDATES_COUNT = "updates_count"
        private const val KEY_PINNED_CHIP = "pinned_chip"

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

            val cpuSub = s.cpuTempC?.let { String.format(Locale.US, "CPU • %.0f°C", it) } ?: "CPU"
            val ramSub = String.format(Locale.US, "RAM • %.1f/%.0fG", s.memoryUsedGb, s.memoryTotalGb)
            val diskSub = String.format(Locale.US, "DISK • %.0fG", s.diskUsedGb)
            val netLabel = String.format(Locale.US, "↓%.1f ↑%.1f Mbps", s.networkInMbps, s.networkOutMbps)
            val syncTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

            val pinnedService = if (pinnedIds.isNotEmpty()) {
                pinnedIds.firstNotNullOfOrNull { id -> snapshot.services.find { it.id == id } }
            } else {
                snapshot.services.firstOrNull()
            }
            val pinnedChip = pinnedService?.let { svc ->
                val dot = if (svc.status == ServiceStatus.RUNNING) "●" else "○"
                "$dot ${svc.name}"
            } ?: "Services"

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_SERVER_NAME, s.name)
                .putString(KEY_HEALTH, s.health.name)
                .putString(KEY_UPTIME, s.uptime)
                .putString(KEY_SYNC_TIME, syncTime)
                .putInt(KEY_CPU_PCT, cpuPct)
                .putString(KEY_CPU_SUB, cpuSub)
                .putInt(KEY_RAM_PCT, ramPct)
                .putString(KEY_RAM_SUB, ramSub)
                .putInt(KEY_DISK_PCT, diskPct)
                .putString(KEY_DISK_SUB, diskSub)
                .putString(KEY_NET_LABEL, netLabel)
                .putString(KEY_SERVICES, "$running/${snapshot.services.size} up")
                .putInt(KEY_UPDATES_COUNT, updatable)
                .putString(KEY_PINNED_CHIP, pinnedChip)
                .apply()

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, NodeVigilWidgetProvider::class.java)
            )
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun renderStatusDotBitmap(color: Int): Bitmap {
            val size = 32
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.argb(70, Color.red(color), Color.green(color), Color.blue(color))
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
            paint.color = color
            canvas.drawCircle(size / 2f, size / 2f, size * 0.34f, paint)
            return bmp
        }

        private fun renderRingGaugeBitmap(
            pct: Int,
            arcColor: Int,
            trackColor: Int,
            textColor: Int
        ): Bitmap {
            val size = 192
            val stroke = 17f
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val pad = stroke / 2f + 6f
            val rect = RectF(pad, pad, size - pad, size - pad)

            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = trackColor
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawArc(rect, 0f, 360f, false, trackPaint)

            val sweep = (pct.coerceIn(0, 100) / 100f) * 360f
            if (sweep > 0f) {
                val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    color = arcColor
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawArc(rect, -90f, sweep, false, arcPaint)
            }

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = 44f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = textPaint.fontMetrics
            val textY = size / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText("${pct.coerceIn(0, 100)}%", size / 2f, textY, textPaint)
            return bmp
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
            val syncTime = prefs.getString(KEY_SYNC_TIME, "") ?: ""
            val cpuPct = prefs.getInt(KEY_CPU_PCT, 0)
            val cpuSub = prefs.getString(KEY_CPU_SUB, "CPU") ?: "CPU"
            val ramPct = prefs.getInt(KEY_RAM_PCT, 0)
            val ramSub = prefs.getString(KEY_RAM_SUB, "RAM") ?: "RAM"
            val diskPct = prefs.getInt(KEY_DISK_PCT, 0)
            val diskSub = prefs.getString(KEY_DISK_SUB, "DISK") ?: "DISK"
            val netLabel = prefs.getString(KEY_NET_LABEL, "↓0.0 ↑0.0 Mbps") ?: "↓0.0 ↑0.0 Mbps"
            val services = prefs.getString(KEY_SERVICES, "Tap to sync") ?: "Tap to sync"
            val updatesCount = prefs.getInt(KEY_UPDATES_COUNT, 0)
            val pinnedChip = prefs.getString(KEY_PINNED_CHIP, "Services") ?: "Services"

            val opts = optionsOverride ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)
            val isCompact4x1 = minHeightDp in 1..94
            val isExpanded4x3 = minHeightDp >= 175

            val openTab = { reqCode: Int, tab: Int ->
                val intent = Intent(context, MainActivity::class.java).apply {
                    putExtra(EXTRA_OPEN_TAB, tab)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                PendingIntent.getActivity(
                    context, reqCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            val overviewPending = openTab(0, 0)
            val servicesPending = openTab(1, 1)
            val dockerPending = openTab(4, 2)
            val hostPending = openTab(5, 3)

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

            val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val textPrimary = ContextCompat.getColor(context, R.color.widget_text_primary)
            val trackColor = ContextCompat.getColor(context, R.color.widget_ring_track)
            val baseCpuColor = ContextCompat.getColor(context, R.color.widget_accent)
            val baseRamColor = ContextCompat.getColor(context, R.color.widget_ram)
            val baseDiskColor = ContextCompat.getColor(context, R.color.widget_disk)
            val amberColor = if (isNight) Color.parseColor("#F59E0B") else Color.parseColor("#D97706")
            val redColor = if (isNight) Color.parseColor("#EF4444") else Color.parseColor("#DC2626")

            fun ringTint(pct: Int, base: Int): Int = when {
                pct >= 85 -> redColor
                pct >= 70 -> amberColor
                else -> base
            }

            val healthColor = when (health) {
                ServerHealth.ONLINE.name -> ContextCompat.getColor(context, R.color.widget_running)
                ServerHealth.DEGRADED.name -> amberColor
                else -> redColor
            }

            val subline = if (syncTime.isNotBlank()) "$uptime • $syncTime" else uptime

            val views = RemoteViews(context.packageName, R.layout.widget_server_monitor).apply {
                setImageViewBitmap(R.id.widget_status_dot, renderStatusDotBitmap(healthColor))
                setTextViewText(R.id.widget_server_name, serverName)
                setTextViewText(R.id.widget_uptime, subline)
                setTextViewText(R.id.widget_health, health)
                setTextColor(R.id.widget_health, healthColor)

                setImageViewBitmap(
                    R.id.widget_cpu_ring,
                    renderRingGaugeBitmap(cpuPct, ringTint(cpuPct, baseCpuColor), trackColor, textPrimary)
                )
                setTextViewText(R.id.widget_cpu_sub, cpuSub)

                setImageViewBitmap(
                    R.id.widget_ram_ring,
                    renderRingGaugeBitmap(ramPct, ringTint(ramPct, baseRamColor), trackColor, textPrimary)
                )
                setTextViewText(R.id.widget_ram_sub, ramSub)

                setImageViewBitmap(
                    R.id.widget_disk_ring,
                    renderRingGaugeBitmap(diskPct, ringTint(diskPct, baseDiskColor), trackColor, textPrimary)
                )
                setTextViewText(R.id.widget_disk_sub, diskSub)

                setTextViewText(R.id.widget_compact_metrics, "CPU $cpuPct% • RAM $ramPct% • Disk $diskPct%")
                setTextViewText(R.id.widget_net, netLabel)
                setTextViewText(R.id.widget_services, services)

                if (updatesCount > 0) {
                    setViewVisibility(R.id.widget_updates_pill, View.VISIBLE)
                    setTextViewText(
                        R.id.widget_updates_pill,
                        if (updatesCount == 1) "1 update" else "$updatesCount updates"
                    )
                } else {
                    setViewVisibility(R.id.widget_updates_pill, View.GONE)
                }

                setViewVisibility(R.id.widget_compact_metrics, if (isCompact4x1) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_bento_row, if (isCompact4x1) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.widget_shortcuts_row, if (isExpanded4x3) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_pinned_chip, pinnedChip)

                setOnClickPendingIntent(R.id.widget_root, overviewPending)
                setOnClickPendingIntent(R.id.widget_server_name, multiServerPending)
                setOnClickPendingIntent(R.id.widget_updates_pill, servicesPending)
                setOnClickPendingIntent(R.id.widget_pinned_chip, servicesPending)
                setOnClickPendingIntent(R.id.widget_docker_chip, dockerPending)
                setOnClickPendingIntent(R.id.widget_host_chip, hostPending)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
