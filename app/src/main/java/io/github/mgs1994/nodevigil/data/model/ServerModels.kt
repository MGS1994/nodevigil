package io.github.mgs1994.nodevigil.data.model

import androidx.compose.runtime.Immutable

enum class ServerHealth {
    ONLINE,
    DEGRADED,
    OFFLINE
}

enum class ServiceStatus {
    RUNNING,
    PAUSED,
    STOPPED,
    UPDATING,
    ERROR
}

@Immutable
data class DiskInfo(
    val mountPoint: String,
    val filesystem: String,
    val usedGb: Float,
    val totalGb: Float,
    val freeGb: Float,
    val isLocal: Boolean = true
) {
    val usageFraction: Float
        get() = if (totalGb > 0f) (usedGb / totalGb).coerceIn(0f, 1f) else 0f
}

@Immutable
data class ServerStatus(
    val name: String,
    val host: String,
    val osInfo: String,
    val uptime: String,
    val health: ServerHealth,
    val cpuUsagePercent: Float,
    val cpuModel: String = "",
    val cpuCores: Int = 0,
    val cpuArch: String = "",
    val cpuTempC: Float? = null,
    val memoryUsedGb: Float,
    val memoryTotalGb: Float,
    val diskUsedGb: Float,
    val diskTotalGb: Float,
    val diskFreeGb: Float = 0f,
    val disks: List<DiskInfo> = emptyList(),
    val networkInMbps: Float,
    val networkOutMbps: Float,
    val dockerDiskSummary: String? = null,
    val agentVersion: String? = null,
    val readOnly: Boolean = false,
    val execDisabled: Boolean = false,
    val execEnabled: Boolean = false,
    val stackDeployEnabled: Boolean = false,
    val powerEnabled: Boolean = false,
    val tlsEnabled: Boolean = false,
    val usedHostPorts: List<Int> = emptyList(),
    val osUpdatesCount: Int = 0,
    val rebootRequired: Boolean = false,
    val gpu: GpuInfo? = null,
    val lastUpdatedEpochMs: Long
) {
    val memoryUsageFraction: Float
        get() = if (memoryTotalGb > 0f) (memoryUsedGb / memoryTotalGb).coerceIn(0f, 1f) else 0f

    val diskUsageFraction: Float
        get() = if (diskTotalGb > 0f) (diskUsedGb / diskTotalGb).coerceIn(0f, 1f) else 0f
}

@Immutable
data class ServiceInfo(
    val id: String,
    val name: String,
    val description: String,
    val image: String = "",
    val portsSummary: String = "",
    val healthNote: String? = null,
    val extraSummary: String? = null,
    val status: ServiceStatus,
    val currentVersion: String,
    val availableUpdateVersion: String? = null,
    val majorUpdateTag: String? = null,
    val majorUpdateVersion: String? = null,
    val port: Int?,
    val pid: Int?,
    val cpuPercent: Float,
    val memoryMb: Int,
    val memoryLimitMb: Int = 0,
    val netInMbps: Float = 0f,
    val netOutMbps: Float = 0f,
    val netSummary: String = "",
    val oomKilled: Boolean = false,
    val exitCode: Int = 0,
    val restartCount: Int = 0,
    val crashLoop: Boolean = false,
    val composeProject: String? = null,
    val networkParent: String? = null,
    val dependsOn: List<String> = emptyList(),
    val uptime: String,
    val recentLogs: List<String> = emptyList()
) {
    val hasUpdate: Boolean
        get() = !availableUpdateVersion.isNullOrBlank() && availableUpdateVersion != currentVersion
}

@Immutable
data class DiskCleanupItem(
    val id: String,
    val category: String,
    val title: String,
    val detail: String,
    val sizeBytes: Long,
    val sizeFormatted: String,
    val inUse: Boolean,
    val canClean: Boolean,
    val selectedByDefault: Boolean
)

@Immutable
data class DiskCleanupPreview(
    val items: List<DiskCleanupItem> = emptyList(),
    val totalReclaimableBytes: Long = 0L,
    val totalReclaimableFormatted: String = "0 B"
)

@Immutable
data class SmartDriveInfo(
    val device: String,
    val model: String,
    val size: String,
    val health: String,
    val tempC: Float? = null,
    val powerOnHours: Int? = null
)

@Immutable
data class SystemdUnitInfo(
    val unit: String,
    val activeState: String,
    val subState: String,
    val description: String
)

@Immutable
data class QuickHostCommand(
    val id: String,
    val label: String,
    val command: String
)

data class ServerSnapshot(
    val server: ServerStatus,
    val services: List<ServiceInfo>
)

@Immutable
data class HostProcess(
    val pid: Int,
    val command: String,
    val cpuPercent: Float,
    val memoryPercent: Float
)

@Immutable
data class HostToolsInfo(
    val diskDf: String,
    val memoryFree: String,
    val tailscaleStatus: String,
    val memUsedMb: Int = 0,
    val memTotalMb: Int = 0,
    val swapUsedMb: Int = 0,
    val swapTotalMb: Int = 0,
    val tailscaleOnline: Boolean = false,
    val tailscaleIp: String = "",
    val tailscalePeers: List<String> = emptyList()
)

@Immutable
data class ContainerMount(
    val source: String,
    val destination: String,
    val rw: Boolean
)

@Immutable
data class ContainerNetwork(
    val name: String,
    val ip: String
)

@Immutable
data class ContainerEnvVar(
    val key: String,
    val value: String
)

@Immutable
data class DockerImageInfo(
    val id: String,
    val repoTag: String,
    val size: String,
    val inUse: Boolean
)

@Immutable
data class DockerVolumeInfo(
    val name: String,
    val driver: String,
    val inUse: Boolean
)

@Immutable
data class DockerNetworkInfo(
    val id: String,
    val name: String,
    val driver: String,
    val scope: String,
    val inUse: Boolean
)

@Immutable
data class DockerResourcesInfo(
    val images: List<DockerImageInfo> = emptyList(),
    val volumes: List<DockerVolumeInfo> = emptyList(),
    val networks: List<DockerNetworkInfo> = emptyList()
)

@Immutable
data class ExecResult(
    val exitCode: Int,
    val output: String
)

@Immutable
data class ServiceBackupEntry(
    val filename: String,
    val timestamp: String,
    val sizeMb: Float = 0f,
    val verified: Boolean = false,
    val fileCount: Int = 0
)

@Immutable
data class ServiceBackupInfo(
    val hasConfig: Boolean,
    val configPath: String = "",
    val estimatedMb: Float = 0f,
    val freeGb: Float = 0f,
    val hasBackup: Boolean = false,
    val backupTimestamp: String? = null,
    val backupSizeMb: Float = 0f,
    val verified: Boolean = false,
    val backupFileCount: Int = 0,
    val verifyMessage: String? = null,
    val backups: List<ServiceBackupEntry> = emptyList()
)

@Immutable
data class ComposeFileInfo(
    val project: String,
    val path: String,
    val content: String,
    val writable: Boolean
)

@Immutable
data class ComposeEnvInfo(
    val project: String,
    val path: String,
    val content: String,
    val writable: Boolean,
    val exists: Boolean
)

@Immutable
data class ConnectionTestResult(
    val primaryUrl: String,
    val primaryReachable: Boolean,
    val primaryLatencyMs: Long? = null,
    val primaryError: String? = null,
    val fallbackUrl: String = "",
    val fallbackReachable: Boolean = false,
    val fallbackLatencyMs: Long? = null,
    val fallbackError: String? = null,
    val authValid: Boolean = false,
    val agentVersion: String? = null
)

@Immutable
data class BackupScheduleInfo(
    val enabled: Boolean = false,
    val intervalHours: Int = 24,
    val services: List<String> = emptyList(),
    val lastStatus: String = ""
)

@Immutable
data class BackupListItem(
    val filename: String,
    val serviceId: String,
    val sizeMb: Float = 0f,
    val timestamp: String = ""
)

@Immutable
data class AllBackupsInfo(
    val backups: List<BackupListItem> = emptyList(),
    val totalSizeMb: Float = 0f
)

@Immutable
data class DiskFolderUsage(
    val path: String,
    val sizeMb: Int
)

@Immutable
data class CustomBookmark(
    val id: String,
    val title: String,
    val url: String,
    val tag: String = ""
)

@Immutable
data class BookmarkProbe(
    val id: String,
    val ok: Boolean?,
    val latencyMs: Int = 0,
    val statusCode: Int = 0,
    val uptime24h: Double? = null,
    val error: String = ""
)

@Immutable
data class GpuServiceUsage(
    val name: String,
    val pid: Int? = null,
    val memoryMb: Float? = null,
    val engine: String = "",
    val state: String = "active"
)

@Immutable
data class GpuInfo(
    val vendor: String = "",
    val name: String = "",
    val utilPercent: Float? = null,
    val memoryUsedMb: Float? = null,
    val memoryTotalMb: Float? = null,
    val tempC: Float? = null,
    val powerW: Float? = null,
    val services: List<GpuServiceUsage> = emptyList()
)

@Immutable
data class DailyDataUsage(
    val day: String,
    val rxGb: Double,
    val txGb: Double
)

@Immutable
data class ServiceDataUsage(
    val id: String,
    val todayRxGb: Double = 0.0,
    val todayTxGb: Double = 0.0,
    val monthRxGb: Double = 0.0,
    val monthTxGb: Double = 0.0,
    val monthTotalGb: Double = 0.0
)

@Immutable
data class NetworkUsageSummary(
    val todayRxGb: Double = 0.0,
    val todayTxGb: Double = 0.0,
    val days7RxGb: Double = 0.0,
    val days7TxGb: Double = 0.0,
    val days30RxGb: Double = 0.0,
    val days30TxGb: Double = 0.0,
    val monthRxGb: Double = 0.0,
    val monthTxGb: Double = 0.0,
    val monthTotalGb: Double = 0.0,
    val capGb: Double = 0.0,
    val cycleStartDay: Int = 1,
    val cycleStart: String = "",
    val cycleEnd: String = "",
    val daily: List<DailyDataUsage> = emptyList(),
    val services: List<ServiceDataUsage> = emptyList()
)

@Immutable
data class KumaMonitorInfo(
    val id: String,
    val name: String,
    val status: String,
    val pingMs: Int? = null,
    val uptime24h: Double? = null
)

@Immutable
data class KumaStatusInfo(
    val configured: Boolean = false,
    val hasApiKey: Boolean = false,
    val monitors: List<KumaMonitorInfo> = emptyList(),
    val error: String = "",
    val kumaUrl: String = "",
    val kumaSlug: String = "default"
)

@Immutable
data class NetworkDeviceInfo(
    val ip: String = "",
    val mac: String = "",
    val hostname: String = "",
    val alias: String = "",
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val todayRxBytes: Long = 0L,
    val todayTxBytes: Long = 0L,
    val monthRxBytes: Long = 0L,
    val monthTxBytes: Long = 0L,
    val rxGb: Double = 0.0,
    val txGb: Double = 0.0,
    val totalGb: Double = 0.0,
    val rxMbps: Float = 0f,
    val txMbps: Float = 0f,
    val active: Boolean = false,
    val lastSeenMs: Long = 0L
)

@Immutable
data class LanDeviceDailyUsage(
    val day: String = "",
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L
)

@Immutable
data class LanDeviceHistory(
    val deviceKey: String = "",
    val ip: String = "",
    val mac: String = "",
    val hostname: String = "",
    val alias: String = "",
    val firstSeenMs: Long = 0L,
    val lastSeenMs: Long = 0L,
    val daily: List<LanDeviceDailyUsage> = emptyList()
)

@Immutable
data class NetworkDevicesStatus(
    val configured: Boolean = false,
    val lanSource: String = "off",
    val kernelIface: String = "",
    val defaultIface: String = "",
    val kernelIpForward: Boolean = false,
    val kernelIptablesOk: Boolean = false,
    val cycleStartDay: Int = 1,
    val cycleStart: String = "",
    val cycleEnd: String = "",
    val ntopngUrl: String = "",
    val ifid: Int = 0,
    val ntopngUser: String = "",
    val hasToken: Boolean = false,
    val hasPassword: Boolean = false,
    val rxMbps: Float = 0f,
    val txMbps: Float = 0f,
    val todayRxBytes: Long = 0L,
    val todayTxBytes: Long = 0L,
    val days7RxBytes: Long = 0L,
    val days7TxBytes: Long = 0L,
    val monthRxBytes: Long = 0L,
    val monthTxBytes: Long = 0L,
    val devices: List<NetworkDeviceInfo> = emptyList(),
    val error: String = ""
)

@Immutable
data class WebhookConfigInfo(
    val webhookUrl: String = "",
    val cpuThreshold: Int = 92,
    val memThreshold: Int = 92,
    val diskThreshold: Int = 90,
    val notifyUpdates: Boolean = false,
    val notifyBackupFailure: Boolean = true,
    val notifyNewDevice: Boolean = true
)

@Immutable
data class TailscalePeerInfo(
    val name: String,
    val ip: String,
    val os: String = "",
    val online: Boolean = false,
    val relay: String = "",
    val curAddr: String = ""
)

@Immutable
data class TailscaleStatusInfo(
    val installed: Boolean = false,
    val selfIp: String? = null,
    val selfDns: String? = null,
    val peers: List<TailscalePeerInfo> = emptyList()
)

@Immutable
data class AgentJobProgress(
    val id: String,
    val kind: String,
    val target: String,
    val status: String,
    val step: Int = 0,
    val steps: List<String> = emptyList(),
    val detail: String = "",
    val error: String? = null,
    val message: String? = null
)

@Immutable
data class ContainerInspectInfo(
    val mounts: List<ContainerMount>,
    val networks: List<ContainerNetwork>,
    val env: List<ContainerEnvVar>,
    val storageSummary: String? = null
)

enum class HistoryRange(val label: String, val apiKey: String, val durationMs: Long) {
    LIVE("Live", "live", 60_000L),
    ONE_HOUR("1h", "1h", 3_600_000L),
    TWENTY_FOUR_HOURS("24h", "24h", 86_400_000L),
    SEVEN_DAYS("7d", "7d", 7L * 86_400_000L)
}

@Immutable
data class MetricsSample(
    val timestampMs: Long,
    val cpuPercent: Float,
    val memoryPercent: Float,
    val diskPercent: Float,
    val networkInMbps: Float,
    val networkOutMbps: Float,
    val networkInPeakMbps: Float = networkInMbps,
    val networkOutPeakMbps: Float = networkOutMbps
)

/**
 * Resolves a clickable Web UI URL for a service based on the active server host.
 */
fun ServiceInfo.resolveWebUiUrl(serverBaseUrl: String, customUrl: String? = null): String? {
    val override = customUrl?.trim()?.takeIf { it.isNotBlank() }
    if (override != null) {
        return if (override.startsWith("http://", ignoreCase = true) || override.startsWith("https://", ignoreCase = true)) {
            override
        } else {
            "http://$override"
        }
    }
    if (status != ServiceStatus.RUNNING) return null
    val host = runCatching { java.net.URI(serverBaseUrl).host }.getOrNull()
        ?.takeIf { it.isNotBlank() } ?: return null

    return when (name.lowercase()) {
        "qbittorrent" -> "http://$host/torrent/"
        "pihole" -> "http://$host:${port?.takeIf { it != 53 && it != 67 && it != 123 } ?: 8800}/admin"
        "jellyfin" -> "http://$host:${port?.takeIf { it != 7359 && it != 1900 } ?: 8097}"
        "sonarr" -> "http://$host:${port?.takeIf { it > 1024 } ?: 8989}"
        "prowlarr" -> "http://$host:${port?.takeIf { it > 1024 } ?: 9696}"
        "uptime-kuma" -> "http://$host:${port?.takeIf { it > 1024 } ?: 3001}"
        "nginx" -> "http://$host/"
        "mariadb_server", "redis" -> null
        else -> port?.let { "http://$host:$it" }
    }
}
