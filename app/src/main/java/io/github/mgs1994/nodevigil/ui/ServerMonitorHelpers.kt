package io.github.mgs1994.nodevigil.ui

import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus

data class AlertEvent(
    val key: String,
    val title: String,
    val message: String,
    val serviceName: String = "",
    val exitCode: Int = 0,
    val oomKilled: Boolean = false,
    val logSnippet: String = ""
)

data class SnapshotAlertEvaluation(
    val banner: String?,
    val events: List<AlertEvent>
)

object ServerMonitorHelpers {

    fun resolveCascadeDependents(serviceId: String, services: List<ServiceInfo>): List<String> {
        return services.filter { other ->
            other.id != serviceId && (
                other.networkParent == serviceId ||
                    other.dependsOn.any { it.equals(serviceId, ignoreCase = true) }
                )
        }.map { it.name }
    }

    fun groupServicesByCompose(services: List<ServiceInfo>): Map<String, List<ServiceInfo>> {
        return services.groupBy { it.composeProject?.takeIf { p -> p.isNotBlank() } ?: "Standalone" }
    }

    fun evaluateSnapshotAlerts(
        snapshot: ServerSnapshot,
        previousStatuses: Map<String, ServiceStatus>,
        includeTransitionCheck: Boolean = true
    ): SnapshotAlertEvaluation {
        val alerts = mutableListOf<String>()
        val events = mutableListOf<AlertEvent>()
        val server = snapshot.server

        val diskPct = (server.diskUsageFraction * 100f).toInt()
        if (diskPct >= 85) {
            val msg = "Disk usage high ($diskPct%)"
            alerts += msg
            events += AlertEvent(
                key = "disk_high",
                title = "${server.name}: Disk usage high ($diskPct%)",
                message = "Storage is at $diskPct% (${String.format("%.1f", server.diskFreeGb)} GB free)."
            )
        }

        if (server.cpuUsagePercent >= 90f) {
            val pct = server.cpuUsagePercent.toInt()
            val msg = "CPU usage high ($pct%)"
            alerts += msg
            events += AlertEvent(
                key = "cpu_high",
                title = "${server.name}: High CPU ($pct%)",
                message = "Host CPU usage reached $pct%."
            )
        }

        val memPct = (server.memoryUsageFraction * 100f).toInt()
        if (memPct >= 90) {
            val msg = "Memory usage high ($memPct%)"
            alerts += msg
            events += AlertEvent(
                key = "mem_high",
                title = "${server.name}: High RAM ($memPct%)",
                message = "Memory usage reached $memPct%."
            )
        }

        for (svc in snapshot.services) {
            val prev = previousStatuses[svc.id]
            val isOom = svc.oomKilled || svc.exitCode == 137
            val isDown = svc.status == ServiceStatus.STOPPED || svc.status == ServiceStatus.ERROR
            val transitionedDown = if (includeTransitionCheck) (prev == ServiceStatus.RUNNING && isDown) else isDown

            if (isOom || transitionedDown) {
                val reason = when {
                    isOom -> "OOM killed (ExitCode 137)"
                    svc.status == ServiceStatus.ERROR -> "entered ERROR state (exit ${svc.exitCode})"
                    else -> "went ${svc.status.name.lowercase()}"
                }
                val msg = "${svc.name} $reason"
                alerts += msg
                events += AlertEvent(
                    key = "svc_${svc.id}",
                    title = "${server.name}: ${svc.name} alert",
                    message = msg,
                    serviceName = svc.name,
                    exitCode = svc.exitCode,
                    oomKilled = isOom,
                    logSnippet = svc.recentLogs.takeLast(15).joinToString("\n")
                )
            }
            if (svc.healthNote?.equals("unhealthy", ignoreCase = true) == true) {
                val msg = "${svc.name} is unhealthy"
                alerts += msg
                events += AlertEvent(
                    key = "unhealthy_${svc.id}",
                    title = "${server.name}: ${svc.name} unhealthy",
                    message = msg,
                    serviceName = svc.name,
                    exitCode = svc.exitCode,
                    oomKilled = isOom,
                    logSnippet = svc.recentLogs.takeLast(15).joinToString("\n")
                )
            }
        }

        val banner = if (alerts.isEmpty()) null else alerts.take(2).joinToString(" • ")
        return SnapshotAlertEvaluation(banner = banner, events = events)
    }
}
