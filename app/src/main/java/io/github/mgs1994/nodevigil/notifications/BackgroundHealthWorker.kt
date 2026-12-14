package io.github.mgs1994.nodevigil.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.mgs1994.nodevigil.data.local.IncidentEntity
import io.github.mgs1994.nodevigil.data.local.MetricsHistoryDatabase
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
import io.github.mgs1994.nodevigil.data.repository.ServerProfile
import io.github.mgs1994.nodevigil.data.repository.SharedPrefsServerConfigStore
import io.github.mgs1994.nodevigil.data.repository.SshServerRepository
import io.github.mgs1994.nodevigil.ui.ServerMonitorHelpers
import java.util.concurrent.TimeUnit

object AlertPreferences {
    private const val PREFS_NAME = "server_alert_prefs"
    private const val KEY_BG_ENABLED = "bg_alerts_enabled"
    private const val KEY_BG_SSH_ENABLED = "bg_ssh_alerts_enabled"
    private const val KEY_BG_INTERVAL_MIN = "bg_interval_minutes"
    private const val KEY_MUTED_UNTIL = "alerts_muted_until_ms"
    private const val KEY_ACTIVE_ALERTS = "active_alert_keys"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isBackgroundAlertsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_ENABLED, true)

    fun setBackgroundAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BG_ENABLED, enabled).apply()
    }

    fun isSshBackgroundAlertsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_SSH_ENABLED, false)

    fun setSshBackgroundAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BG_SSH_ENABLED, enabled).apply()
    }

    fun getIntervalMinutes(context: Context): Long =
        prefs(context).getLong(KEY_BG_INTERVAL_MIN, 15L).coerceAtLeast(15L)

    fun setIntervalMinutes(context: Context, minutes: Long) {
        prefs(context).edit().putLong(KEY_BG_INTERVAL_MIN, minutes.coerceAtLeast(15L)).apply()
    }

    fun getMutedUntilEpochMs(context: Context): Long =
        prefs(context).getLong(KEY_MUTED_UNTIL, 0L)

    fun isMutedNow(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean =
        getMutedUntilEpochMs(context) > nowMs

    fun muteForHours(context: Context, hours: Int) {
        val until = if (hours <= 0) 0L else System.currentTimeMillis() + hours * 3_600_000L
        prefs(context).edit().putLong(KEY_MUTED_UNTIL, until).apply()
    }

    fun getActiveAlertKeys(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ACTIVE_ALERTS, emptySet()) ?: emptySet()

    fun setActiveAlertKeys(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_ACTIVE_ALERTS, keys).apply()
    }
}

class BackgroundHealthWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!AlertPreferences.isBackgroundAlertsEnabled(applicationContext)) {
            return Result.success()
        }
        if (AlertPreferences.isMutedNow(applicationContext)) {
            return Result.success()
        }

        val cfg = SharedPrefsServerConfigStore(applicationContext).load()
        if (cfg.useDemoMode) {
            return Result.success()
        }

        val snapshots = mutableListOf<Pair<String, ServerSnapshot>>()

        if (cfg.connectionMode == ConnectionMode.AGENT) {
            val targets = cfg.profiles
                .filter { it.baseUrl.isNotBlank() }
                .ifEmpty {
                    if (cfg.normalizedBaseUrl.isNotBlank()) {
                        listOf(
                            ServerProfile(
                                id = "default",
                                name = "Server",
                                baseUrl = cfg.normalizedBaseUrl,
                                authToken = cfg.authToken,
                                fallbackUrl = cfg.normalizedFallbackUrl
                            )
                        )
                    } else emptyList()
                }
            for (profile in targets) {
                val primaryUrl = profile.baseUrl.trim().trimEnd('/').let {
                    if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
                }
                val fallbackUrl = profile.fallbackUrl.trim().trimEnd('/').let {
                    if (it.isBlank()) "" else if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
                }
                val repo = HttpServerRepository(
                    baseUrl = primaryUrl,
                    authToken = profile.authToken,
                    fallbackBaseUrl = fallbackUrl,
                    tlsKeyStore = io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore(applicationContext)
                )
                val snap = repo.fetchSnapshot().getOrNull() ?: continue
                snapshots += (profile.id to snap)
            }
        } else if (cfg.connectionMode == ConnectionMode.SSH &&
            AlertPreferences.isSshBackgroundAlertsEnabled(applicationContext) &&
            cfg.sshHost.isNotBlank()
        ) {
            val sshRepo = SshServerRepository(cfg, applicationContext)
            val snap = sshRepo.fetchLightweightHealthSnapshot().getOrNull()
            if (snap != null) {
                snapshots += ("ssh_${cfg.sshHost.trim()}" to snap)
            }
        }

        if (snapshots.isEmpty()) return Result.success()

        val notifier = AndroidServerAlertNotifier(applicationContext)
        val incidentDao = MetricsHistoryDatabase.getInstance(applicationContext).incidentDao()
        val previousKeys = AlertPreferences.getActiveAlertKeys(applicationContext)
        val currentKeys = mutableSetOf<String>()

        for ((targetKey, snap) in snapshots) {
            val eval = ServerMonitorHelpers.evaluateSnapshotAlerts(
                snapshot = snap,
                previousStatuses = emptyMap(),
                includeTransitionCheck = false
            )
            val nowMs = System.currentTimeMillis()
            val memPct = snap.server.memoryUsageFraction * 100f
            val diskPct = snap.server.diskUsageFraction * 100f

            for (ev in eval.events) {
                val scopedKey = "bg_${targetKey}_${ev.key}"
                currentKeys.add(scopedKey)
                if (scopedKey !in previousKeys) {
                    notifier.notify(key = scopedKey, title = ev.title, message = ev.message)
                    runCatching {
                        incidentDao.insert(
                            IncidentEntity(
                                serverKey = targetKey,
                                timestampMs = nowMs,
                                title = ev.title,
                                summary = ev.message,
                                serviceName = ev.serviceName,
                                exitCode = ev.exitCode,
                                oomKilled = ev.oomKilled,
                                cpuPercent = snap.server.cpuUsagePercent,
                                memoryPercent = memPct,
                                diskPercent = diskPct,
                                logSnippet = ev.logSnippet
                            )
                        )
                    }
                }
            }
        }

        AlertPreferences.setActiveAlertKeys(applicationContext, currentKeys)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "server_monitor_bg_health"
        private const val TEST_WORK_NAME = "server_monitor_bg_test"

        fun syncSchedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (!AlertPreferences.isBackgroundAlertsEnabled(context)) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val intervalMin = AlertPreferences.getIntervalMinutes(context)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<BackgroundHealthWorker>(intervalMin, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheckAndNotifyTest(context: Context) {
            AndroidServerAlertNotifier(context).notify(
                key = "test_bg_alert",
                title = "NodeVigil: Background Alerts Active",
                message = "Notifications are working. High CPU (>=90%), RAM (>=90%), Disk (>=85%), OOM, and container alerts will appear here."
            )
            val request = OneTimeWorkRequestBuilder<BackgroundHealthWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                TEST_WORK_NAME,
                androidx.work.ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
