package io.github.mgs1994.nodevigil.data.repository

import io.github.mgs1994.nodevigil.data.model.ContainerEnvVar
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.ContainerMount
import io.github.mgs1994.nodevigil.data.model.ContainerNetwork
import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.MetricsSample
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.random.Random

interface ServerRepository {
    suspend fun fetchSnapshot(): Result<ServerSnapshot>
    fun observeSnapshots(): Flow<Result<ServerSnapshot>>? = null
    suspend fun fetchHistory(range: HistoryRange): Result<List<MetricsSample>>
    suspend fun startService(serviceId: String): Result<ServiceInfo>
    suspend fun pauseService(serviceId: String): Result<ServiceInfo>
    suspend fun stopService(serviceId: String): Result<ServiceInfo>
    suspend fun restartService(serviceId: String): Result<ServiceInfo>
    suspend fun updateService(serviceId: String, createBackup: Boolean = false): Result<ServiceInfo>
    suspend fun majorUpgradeService(serviceId: String, targetTag: String): Result<ServiceInfo> =
        Result.failure(UnsupportedOperationException("Major tag upgrade requires Server Agent mode"))
    suspend fun fetchBackupInfo(serviceId: String): Result<io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo> =
        Result.success(io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo(hasConfig = false))
    suspend fun restoreServiceBackup(serviceId: String, backupFilename: String? = null): Result<ServiceInfo> =
        Result.failure(UnsupportedOperationException("Restore not supported"))
    suspend fun rollbackService(serviceId: String): Result<String> =
        Result.failure(UnsupportedOperationException("Rollback requires Server Agent mode"))
    suspend fun updateServiceLimits(serviceId: String, memoryLimitMb: Int?, restartPolicy: String?): Result<String> =
        Result.failure(UnsupportedOperationException("Updating container limits requires Server Agent mode"))
    suspend fun fetchTopDiskFolders(): Result<List<io.github.mgs1994.nodevigil.data.model.DiskFolderUsage>> =
        Result.success(emptyList())
    suspend fun fetchDockerResources(): Result<io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo> =
        Result.success(io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo())
    suspend fun deleteDockerImage(imageId: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun deleteDockerVolume(volumeName: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun deleteDockerNetwork(networkId: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun removeService(serviceId: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun execInService(serviceId: String, command: String): Result<io.github.mgs1994.nodevigil.data.model.ExecResult> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun updateServerAgent(): Result<String> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun fetchServiceLogs(serviceId: String, tail: Int = 150): Result<List<String>>
    fun streamServiceLogs(serviceId: String, tail: Int = 80): kotlinx.coroutines.flow.Flow<String> =
        kotlinx.coroutines.flow.emptyFlow()
    suspend fun pruneDockerImages(): Result<String>
    suspend fun fetchDiskCleanupPreview(): Result<io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview> =
        Result.failure(UnsupportedOperationException("Disk cleanup preview not supported"))
    suspend fun executeDiskCleanup(itemIds: List<String>): Result<String> =
        Result.failure(UnsupportedOperationException("Disk cleanup not supported"))
    suspend fun checkDockerUpdates(): Result<String> =
        Result.failure(UnsupportedOperationException("Image update check not supported"))
    suspend fun controlComposeStack(project: String, action: String): Result<String> =
        Result.failure(UnsupportedOperationException("Stack control not supported"))
    suspend fun fetchComposeFile(project: String): Result<io.github.mgs1994.nodevigil.data.model.ComposeFileInfo> =
        Result.failure(UnsupportedOperationException("Compose editor requires Server Agent mode"))
    suspend fun saveComposeFile(project: String, content: String, apply: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Compose editor requires Server Agent mode"))
    suspend fun deployNewStack(project: String, content: String): Result<String> =
        Result.failure(UnsupportedOperationException("Stack deployment requires Server Agent mode"))
    suspend fun startServiceUpdateJob(serviceId: String, createBackup: Boolean = false): Result<String> =
        Result.failure(UnsupportedOperationException("Live job progress requires Server Agent mode"))
    suspend fun startDeployStackJob(project: String, content: String): Result<String> =
        Result.failure(UnsupportedOperationException("Live job progress requires Server Agent mode"))
    suspend fun startRemoveServiceJob(serviceId: String, backupFirst: Boolean = false, deleteData: Boolean = false): Result<String> =
        Result.failure(UnsupportedOperationException("Live removal progress requires Server Agent mode"))
    suspend fun startDiskCleanupJob(itemIds: List<String>): Result<String> =
        Result.failure(UnsupportedOperationException("Live cleanup progress requires Server Agent mode"))
    fun streamJobProgress(jobId: String): Flow<io.github.mgs1994.nodevigil.data.model.AgentJobProgress> =
        kotlinx.coroutines.flow.emptyFlow()
    suspend fun fetchJobStatus(jobId: String): Result<io.github.mgs1994.nodevigil.data.model.AgentJobProgress> =
        Result.failure(UnsupportedOperationException("Not supported"))
    suspend fun fetchLatestJob(): Result<io.github.mgs1994.nodevigil.data.model.AgentJobProgress?> =
        Result.success(null)
    suspend fun fetchComposeEnvFile(project: String): Result<io.github.mgs1994.nodevigil.data.model.ComposeEnvInfo> =
        Result.failure(UnsupportedOperationException(".env editor requires Server Agent mode"))
    suspend fun saveComposeEnvFile(project: String, content: String): Result<String> =
        Result.failure(UnsupportedOperationException(".env editor requires Server Agent mode"))
    suspend fun testWebhook(url: String? = null, type: String? = null): Result<String> =
        Result.failure(UnsupportedOperationException("Webhooks require Server Agent mode"))
    suspend fun testConnectionDiagnostics(): Result<io.github.mgs1994.nodevigil.data.model.ConnectionTestResult> =
        Result.failure(UnsupportedOperationException("Connection diagnostics require Server Agent mode"))
    suspend fun fetchBackupSchedule(): Result<io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo> =
        Result.failure(UnsupportedOperationException("Scheduled backups require Server Agent mode"))
    suspend fun saveBackupSchedule(enabled: Boolean, intervalHours: Int, services: List<String>): Result<io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo> =
        Result.failure(UnsupportedOperationException("Scheduled backups require Server Agent mode"))
    suspend fun fetchAllBackups(): Result<io.github.mgs1994.nodevigil.data.model.AllBackupsInfo> =
        Result.success(io.github.mgs1994.nodevigil.data.model.AllBackupsInfo())
    suspend fun deleteBackupFile(filename: String): Result<io.github.mgs1994.nodevigil.data.model.AllBackupsInfo> =
        Result.failure(UnsupportedOperationException("Deleting backups requires Server Agent mode"))
    suspend fun runPinnedBackups(): Result<String> =
        Result.failure(UnsupportedOperationException("Backup requires Server Agent mode"))
    suspend fun fetchBookmarks(): Result<List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>> =
        Result.success(emptyList())
    suspend fun saveBookmarks(bookmarks: List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>): Result<List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>> =
        Result.success(bookmarks)

    suspend fun fetchBookmarkProbes(): Result<Map<String, io.github.mgs1994.nodevigil.data.model.BookmarkProbe>> =
        Result.success(emptyMap())

    suspend fun triggerHostPower(action: String): Result<String> =
        Result.failure(UnsupportedOperationException("Server power controls require Agent mode with ALLOW_POWER=true"))

    suspend fun fetchNetworkUsage(): Result<io.github.mgs1994.nodevigil.data.model.NetworkUsageSummary> =
        Result.success(io.github.mgs1994.nodevigil.data.model.NetworkUsageSummary())

    suspend fun saveNetworkUsageCap(capGb: Double, cycleStartDay: Int? = null): Result<Pair<Double, Int>> =
        Result.success(capGb to (cycleStartDay ?: 1))

    suspend fun fetchKumaStatus(): Result<io.github.mgs1994.nodevigil.data.model.KumaStatusInfo> =
        Result.success(io.github.mgs1994.nodevigil.data.model.KumaStatusInfo())

    suspend fun saveKumaConfig(kumaUrl: String, kumaSlug: String, kumaApiKey: String? = null): Result<Unit> =
        Result.success(Unit)

    suspend fun fetchNetworkDevices(): Result<io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus> =
        Result.success(io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus())

    suspend fun fetchLanDeviceHistory(deviceKey: String, days: Int = 14): Result<io.github.mgs1994.nodevigil.data.model.LanDeviceHistory> =
        Result.success(io.github.mgs1994.nodevigil.data.model.LanDeviceHistory(deviceKey = deviceKey))

    suspend fun saveLanDeviceAlias(deviceKey: String, alias: String): Result<String> =
        Result.success(alias.trim())

    suspend fun saveNtopngConfig(
        ntopngUrl: String,
        ifid: Int = 0,
        ntopngToken: String? = null,
        ntopngUser: String? = null,
        ntopngPassword: String? = null,
        lanSource: String? = null,
        kernelIface: String? = null
    ): Result<Unit> = Result.success(Unit)

    suspend fun fetchDiagnosticLogs(): Result<String> =
        Result.failure(UnsupportedOperationException("Diagnostic logs require Agent mode"))
    suspend fun fetchWebhookConfig(): Result<io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo> =
        Result.failure(UnsupportedOperationException("Webhook config requires Server Agent mode"))
    suspend fun saveWebhookConfig(config: io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo): Result<io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo> =
        Result.failure(UnsupportedOperationException("Webhook config requires Server Agent mode"))
    suspend fun fetchTailscaleStatus(): Result<io.github.mgs1994.nodevigil.data.model.TailscaleStatusInfo> =
        Result.success(io.github.mgs1994.nodevigil.data.model.TailscaleStatusInfo())
    suspend fun fetchUsedHostPorts(): Result<List<Int>> =
        Result.success(emptyList())
    suspend fun fetchSmartDrives(): Result<List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo>> =
        Result.success(emptyList())
    suspend fun fetchSystemdUnits(): Result<List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo>> =
        Result.success(emptyList())
    suspend fun controlSystemdUnit(unit: String, action: String): Result<String> =
        Result.failure(UnsupportedOperationException("Systemd control not supported"))
    suspend fun fetchSystemdLogs(unit: String, tail: Int = 100): Result<List<String>> =
        Result.failure(UnsupportedOperationException("Systemd logs not supported"))
    suspend fun runHostQuickCommand(command: String): Result<io.github.mgs1994.nodevigil.data.model.ExecResult> =
        Result.failure(UnsupportedOperationException("Host quick command not supported"))
    suspend fun rotateAgentToken(): Result<String> =
        Result.failure(UnsupportedOperationException("Token rotation requires Server Agent mode"))
    suspend fun fetchHostProcesses(): Result<List<HostProcess>>
    suspend fun fetchHostTools(): Result<HostToolsInfo>
    suspend fun inspectService(serviceId: String): Result<ContainerInspectInfo>
}

class FakeServerRepository(
    private val simulatedLatencyMs: Long = 350L
) : ServerRepository {

    private var server = ServerStatus(
        name = "homelab-docker",
        host = "192.168.1.100",
        osInfo = "Linux Docker Host",
        uptime = "18d 07h 42m",
        health = ServerHealth.ONLINE,
        cpuUsagePercent = 28.4f,
        cpuModel = "Intel Celeron N5105",
        cpuCores = 4,
        cpuArch = "x86_64",
        cpuTempC = 46.5f,
        memoryUsedGb = 9.8f,
        memoryTotalGb = 32.0f,
        diskUsedGb = 211.0f,
        diskTotalGb = 514.0f,
        diskFreeGb = 277.0f,
        disks = listOf(
            io.github.mgs1994.nodevigil.data.model.DiskInfo(
                mountPoint = "/",
                filesystem = "/dev/mmcblk1p2",
                usedGb = 12.0f,
                totalGb = 56.0f,
                freeGb = 41.0f,
                isLocal = true
            ),
            io.github.mgs1994.nodevigil.data.model.DiskInfo(
                mountPoint = "/mnt/drive1",
                filesystem = "/dev/sda1",
                usedGb = 199.0f,
                totalGb = 458.0f,
                freeGb = 236.0f,
                isLocal = true
            )
        ),
        networkInMbps = 36.2f,
        networkOutMbps = 19.4f,
        dockerDiskSummary = "Images: 6.4GB (1.2GB reclaimable) • Containers: 420MB",
        lastUpdatedEpochMs = System.currentTimeMillis()
    )

    private val services = mutableListOf(
        ServiceInfo(
            id = "pihole",
            name = "pihole",
            description = "Network-wide DNS & ad-blocking",
            image = "pihole/pihole:2026.05.0",
            portsSummary = "53, 8800→80, 8443→443",
            healthNote = "healthy",
            extraSummary = "14,820 queries • 21.3% blocked",
            status = ServiceStatus.RUNNING,
            currentVersion = "2026.05.0",
            availableUpdateVersion = null,
            port = 8800,
            pid = 1402,
            cpuPercent = 1.4f,
            memoryMb = 96,
            uptime = "58m",
            recentLogs = listOf(
                "[INFO] FTL DNS engine healthy",
                "[INFO] 14,820 queries today (21.3% blocked)"
            )
        ),
        ServiceInfo(
            id = "jellyfin",
            name = "jellyfin",
            description = "Media server & hardware transcoding",
            image = "linuxserver/jellyfin:latest",
            portsSummary = "8097→8096, 8921→8920, 7359",
            extraSummary = "Jellyfin v10.10.3",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            availableUpdateVersion = "pull-latest",
            port = 8097,
            pid = 2110,
            cpuPercent = 12.6f,
            memoryMb = 1420,
            netInMbps = 2.4f,
            netOutMbps = 14.8f,
            netSummary = "1.2GB / 8.4GB",
            uptime = "30s",
            recentLogs = listOf(
                "[INF] Startup complete in 1.8s",
                "[INF] Listening on HTTP 8096"
            )
        ),
        ServiceInfo(
            id = "prowlarr",
            name = "prowlarr",
            description = "Indexer manager & proxy",
            image = "linuxserver/prowlarr:latest",
            portsSummary = "9696→9696",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            availableUpdateVersion = null,
            port = 9696,
            pid = 1650,
            cpuPercent = 1.8f,
            memoryMb = 210,
            uptime = "58m",
            recentLogs = listOf("[Info] Synced 6 indexers with Sonarr")
        ),
        ServiceInfo(
            id = "sonarr",
            name = "sonarr",
            description = "TV series PVR & automation",
            image = "linuxserver/sonarr:latest",
            portsSummary = "8989→8989",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            availableUpdateVersion = null,
            port = 8989,
            pid = 1712,
            cpuPercent = 2.3f,
            memoryMb = 340,
            uptime = "58m",
            recentLogs = listOf("[Info] RSS Sync Completed")
        ),
        ServiceInfo(
            id = "uptime-kuma",
            name = "uptime-kuma",
            description = "Self-hosted uptime monitoring",
            image = "louislam/uptime-kuma:2",
            portsSummary = "3001→3001",
            healthNote = "healthy",
            status = ServiceStatus.RUNNING,
            currentVersion = "2",
            availableUpdateVersion = null,
            port = 3001,
            pid = 2290,
            cpuPercent = 1.1f,
            memoryMb = 185,
            uptime = "24s",
            recentLogs = listOf("[INFO] Monitoring 9 endpoints")
        ),
        ServiceInfo(
            id = "mariadb_server",
            name = "mariadb_server",
            description = "Relational database server",
            image = "mariadb:10.7.8",
            portsSummary = "3306/tcp (internal)",
            status = ServiceStatus.RUNNING,
            currentVersion = "10.7.8",
            availableUpdateVersion = "11.4.4",
            port = 3306,
            pid = 1804,
            cpuPercent = 3.2f,
            memoryMb = 620,
            uptime = "58m",
            recentLogs = listOf("[Note] mariadbd: ready for connections")
        ),
        ServiceInfo(
            id = "redis",
            name = "redis",
            description = "In-memory cache & message broker",
            image = "redis:7",
            portsSummary = "6379/tcp (internal)",
            status = ServiceStatus.RUNNING,
            currentVersion = "7",
            availableUpdateVersion = null,
            port = 6379,
            pid = 1899,
            cpuPercent = 0.6f,
            memoryMb = 48,
            uptime = "58m",
            recentLogs = listOf("[1] Ready to accept connections tcp")
        ),
        ServiceInfo(
            id = "qbittorrent",
            name = "qbittorrent",
            description = "Download client",
            image = "linuxserver/qbittorrent:latest",
            portsSummary = "6881, 8080/tcp (internal)",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            availableUpdateVersion = null,
            port = 8190,
            pid = 1945,
            cpuPercent = 4.1f,
            memoryMb = 410,
            uptime = "58m",
            recentLogs = listOf("[INFO] WebUI listening on port 8190")
        ),
        ServiceInfo(
            id = "nginx",
            name = "nginx",
            description = "Reverse proxy web server",
            image = "nginx:1.23.4",
            portsSummary = "80→80",
            status = ServiceStatus.RUNNING,
            currentVersion = "1.23.4",
            availableUpdateVersion = "1.27.3",
            port = 80,
            pid = 1998,
            cpuPercent = 0.9f,
            memoryMb = 42,
            uptime = "58m",
            recentLogs = listOf("[notice] start worker processes")
        )
    )

    override suspend fun fetchSnapshot(): Result<ServerSnapshot> {
        delay(simulatedLatencyMs)
        val jitter = Random.nextFloat() * 4f - 2f
        val updatedCpu = (server.cpuUsagePercent + jitter).coerceIn(5f, 95f)
        val runningCount = services.count { it.status == ServiceStatus.RUNNING }
        val health = when {
            runningCount == 0 -> ServerHealth.OFFLINE
            services.any { it.status == ServiceStatus.ERROR || it.status == ServiceStatus.PAUSED } -> ServerHealth.DEGRADED
            else -> ServerHealth.ONLINE
        }
        server = server.copy(
            cpuUsagePercent = updatedCpu,
            health = health,
            networkInMbps = (server.networkInMbps + jitter).coerceAtLeast(1f),
            networkOutMbps = (server.networkOutMbps + jitter * 0.6f).coerceAtLeast(1f),
            lastUpdatedEpochMs = System.currentTimeMillis()
        )
        return Result.success(ServerSnapshot(server = server, services = services.toList()))
    }

    override suspend fun startService(serviceId: String): Result<ServiceInfo> {
        delay(simulatedLatencyMs)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val updated = current.copy(
            status = ServiceStatus.RUNNING,
            pid = current.pid ?: Random.nextInt(1500, 9500),
            cpuPercent = if (current.cpuPercent == 0f) 1.5f else current.cpuPercent,
            memoryMb = if (current.memoryMb == 0) 128 else current.memoryMb,
            uptime = "0m",
            recentLogs = listOf("[INFO] Container started") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun pauseService(serviceId: String): Result<ServiceInfo> {
        delay(simulatedLatencyMs)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val updated = current.copy(
            status = ServiceStatus.PAUSED,
            pid = null,
            cpuPercent = 0f,
            uptime = "Paused",
            recentLogs = listOf("[WARN] Container paused") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun stopService(serviceId: String): Result<ServiceInfo> {
        delay(simulatedLatencyMs)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val updated = current.copy(
            status = ServiceStatus.STOPPED,
            pid = null,
            cpuPercent = 0f,
            memoryMb = 0,
            netInMbps = 0f,
            netOutMbps = 0f,
            uptime = "Stopped",
            recentLogs = listOf("[WARN] Container stopped") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun restartService(serviceId: String): Result<ServiceInfo> {
        delay(simulatedLatencyMs)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val updated = current.copy(
            status = ServiceStatus.RUNNING,
            uptime = "0m",
            recentLogs = listOf("[INFO] Container restarted") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun updateService(serviceId: String, createBackup: Boolean): Result<ServiceInfo> {
        delay(simulatedLatencyMs * 2)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val targetVersion = current.availableUpdateVersion ?: "latest"

        val updated = current.copy(
            currentVersion = if (targetVersion == "pull-latest") "latest" else targetVersion,
            availableUpdateVersion = null,
            status = if (current.status == ServiceStatus.PAUSED) ServiceStatus.PAUSED else ServiceStatus.RUNNING,
            recentLogs = listOf("[INFO] Pulled latest image ($targetVersion)") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun fetchBackupInfo(serviceId: String): Result<io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo> {
        delay(simulatedLatencyMs / 2)
        return Result.success(
            io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo(
                hasConfig = true,
                configPath = "/home/mgs/services/$serviceId/config",
                estimatedMb = 142.0f,
                freeGb = 277.0f,
                hasBackup = true,
                backupTimestamp = "2026-11-28 14:00",
                backupSizeMb = 64.5f
            )
        )
    }

    override suspend fun restoreServiceBackup(serviceId: String, backupFilename: String?): Result<ServiceInfo> {
        delay(simulatedLatencyMs)
        val index = services.indexOfFirst { it.id == serviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        val current = services[index]
        val updated = current.copy(
            status = ServiceStatus.RUNNING,
            recentLogs = listOf("[INFO] Restored /config backup") + current.recentLogs.take(4)
        )
        services[index] = updated
        return Result.success(updated)
    }

    override suspend fun fetchServiceLogs(serviceId: String, tail: Int): Result<List<String>> {
        delay(simulatedLatencyMs)
        val service = services.find { it.id == serviceId }
            ?: return Result.failure(IllegalArgumentException("Service $serviceId not found"))
        return Result.success(
            service.recentLogs + listOf(
                "[INFO] Health check passed",
                "[INFO] Worker thread pool active",
                "[DEBUG] Listening on configured ports"
            )
        )
    }

    override suspend fun pruneDockerImages(): Result<String> {
        delay(simulatedLatencyMs)
        server = server.copy(dockerDiskSummary = "Images: 5.2GB (0B reclaimable) • Containers: 420MB")
        return Result.success("Total reclaimed space: 1.2GB")
    }

    override suspend fun fetchDockerResources(): Result<io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo> {
        delay(simulatedLatencyMs / 2)
        return Result.success(
            io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo(
                images = listOf(
                    io.github.mgs1994.nodevigil.data.model.DockerImageInfo("abc123", "linuxserver/jellyfin:latest", "900MB", true),
                    io.github.mgs1994.nodevigil.data.model.DockerImageInfo("old999", "nginx:1.23.4", "142MB", false)
                ),
                volumes = listOf(
                    io.github.mgs1994.nodevigil.data.model.DockerVolumeInfo("jellyfin_cache", "local", true),
                    io.github.mgs1994.nodevigil.data.model.DockerVolumeInfo("unused_vol", "local", false)
                ),
                networks = listOf(
                    io.github.mgs1994.nodevigil.data.model.DockerNetworkInfo("net1", "bridge", "bridge", "local", true),
                    io.github.mgs1994.nodevigil.data.model.DockerNetworkInfo("net2", "homelab_net", "bridge", "local", false)
                )
            )
        )
    }

    override suspend fun deleteDockerImage(imageId: String): Result<String> {
        delay(simulatedLatencyMs / 2)
        return Result.success("Removed image $imageId")
    }

    override suspend fun deleteDockerVolume(volumeName: String): Result<String> {
        delay(simulatedLatencyMs / 2)
        return Result.success("Removed volume $volumeName")
    }

    override suspend fun deleteDockerNetwork(networkId: String): Result<String> {
        delay(simulatedLatencyMs / 2)
        return Result.success("Removed network $networkId")
    }

    override suspend fun removeService(serviceId: String): Result<String> {
        delay(simulatedLatencyMs / 2)
        services.removeAll { it.id == serviceId }
        return Result.success("Removed $serviceId")
    }

    override suspend fun execInService(serviceId: String, command: String): Result<io.github.mgs1994.nodevigil.data.model.ExecResult> {
        delay(simulatedLatencyMs / 2)
        return Result.success(io.github.mgs1994.nodevigil.data.model.ExecResult(0, "$ $command\n[demo] executed in $serviceId"))
    }

    override suspend fun updateServerAgent(): Result<String> {
        delay(simulatedLatencyMs)
        return Result.success("Agent updated (demo)")
    }

    override suspend fun fetchHostProcesses(): Result<List<HostProcess>> {
        delay(simulatedLatencyMs)
        return Result.success(
            listOf(
                HostProcess(2110, "jellyfin", 12.6f, 4.4f),
                HostProcess(1945, "qbittorrent-nox", 4.1f, 1.3f),
                HostProcess(1804, "mariadbd", 3.2f, 1.9f),
                HostProcess(1712, "Sonarr", 2.3f, 1.1f),
                HostProcess(1402, "pihole-FTL", 1.4f, 0.3f)
            )
        )
    }

    override suspend fun fetchHostTools(): Result<HostToolsInfo> {
        delay(simulatedLatencyMs)
        return Result.success(
            HostToolsInfo(
                diskDf = "/dev/sda1  1000G  412G  588G  42% /",
                memoryFree = "Mem: 32Gi total, 9.8Gi used, 22.2Gi available",
                tailscaleStatus = "100.64.0.10  server  linux  -"
            )
        )
    }

    override suspend fun fetchHistory(range: HistoryRange): Result<List<MetricsSample>> {
        delay(simulatedLatencyMs)
        val now = System.currentTimeMillis()
        val count = 24
        val stepMs = range.durationMs / count
        val samples = (0 until count).map { i ->
            val ts = now - (count - 1 - i) * stepMs
            MetricsSample(
                timestampMs = ts,
                cpuPercent = (18f + (i % 7) * 3.5f).coerceIn(5f, 95f),
                memoryPercent = (30f + (i % 5) * 1.2f).coerceIn(10f, 95f),
                diskPercent = 41.2f,
                networkInMbps = 12f + (i % 4) * 5f,
                networkOutMbps = 8f + (i % 3) * 4f
            )
        }
        return Result.success(samples)
    }

    override suspend fun inspectService(serviceId: String): Result<ContainerInspectInfo> {
        delay(simulatedLatencyMs)
        return Result.success(
            ContainerInspectInfo(
                mounts = listOf(
                    ContainerMount("/var/lib/casaos/apps/$serviceId/config", "/config", true),
                    ContainerMount("/mnt/media", "/media", false)
                ),
                networks = listOf(ContainerNetwork("homelab_default", "172.18.0.5")),
                env = listOf(
                    ContainerEnvVar("PUID", "1000"),
                    ContainerEnvVar("PGID", "1000"),
                    ContainerEnvVar("TZ", "America/New_York"),
                    ContainerEnvVar("API_TOKEN", "••••••")
                )
            )
        )
    }

    override suspend fun fetchSmartDrives(): Result<List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo>> {
        delay(simulatedLatencyMs)
        return Result.success(
            listOf(
                io.github.mgs1994.nodevigil.data.model.SmartDriveInfo(
                    device = "/dev/nvme0n1",
                    model = "Samsung SSD 980 1TB",
                    size = "931.5G",
                    health = "PASSED",
                    tempC = 36f,
                    powerOnHours = 12480
                ),
                io.github.mgs1994.nodevigil.data.model.SmartDriveInfo(
                    device = "/dev/mmcblk1",
                    model = "eMMC 64G",
                    size = "58.2G",
                    health = "EMMC OK (10-20% wear)",
                    tempC = null,
                    powerOnHours = null
                )
            )
        )
    }

    override suspend fun fetchSystemdUnits(): Result<List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo>> {
        delay(simulatedLatencyMs)
        return Result.success(
            listOf(
                io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo(
                    unit = "docker",
                    activeState = "active",
                    subState = "running",
                    description = "Docker Application Container Engine"
                ),
                io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo(
                    unit = "tailscaled",
                    activeState = "active",
                    subState = "running",
                    description = "Tailscale node agent"
                ),
                io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo(
                    unit = "ssh",
                    activeState = "active",
                    subState = "running",
                    description = "OpenBSD Secure Shell server"
                )
            )
        )
    }
}
