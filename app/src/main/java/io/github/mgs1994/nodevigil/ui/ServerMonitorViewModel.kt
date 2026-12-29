package io.github.mgs1994.nodevigil.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgs1994.nodevigil.data.local.MetricsHistoryDao
import io.github.mgs1994.nodevigil.data.local.MetricsHistoryDatabase
import io.github.mgs1994.nodevigil.data.local.MetricsHistoryEntity
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.repository.FakeServerRepository
import io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
import io.github.mgs1994.nodevigil.data.repository.ServerConfig
import io.github.mgs1994.nodevigil.data.repository.ServerConfigStore
import io.github.mgs1994.nodevigil.data.repository.ServerRepository
import io.github.mgs1994.nodevigil.data.repository.SharedPrefsServerConfigStore
import io.github.mgs1994.nodevigil.notifications.AndroidServerAlertNotifier
import io.github.mgs1994.nodevigil.notifications.ServerAlertNotifier
import io.github.mgs1994.nodevigil.widget.NodeVigilWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

enum class ServiceFilter(val label: String) {
    ALL("All"),
    RUNNING("Running"),
    PAUSED("Paused"),
    UPDATES("Updates")
}

data class ServerMonitorUiState(
    val server: ServerStatus? = null,
    val services: List<ServiceInfo> = emptyList(),
    val selectedServiceId: String? = null,
    val filter: ServiceFilter = ServiceFilter.ALL,
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isPruning: Boolean = false,
    val isUpdatingAll: Boolean = false,
    val busyServiceIds: Set<String> = emptySet(),
    val snackbarMessage: String? = null,
    val connectionError: String? = null,
    val serverConfig: ServerConfig = ServerConfig(),
    val showConfigSheet: Boolean = false,
    val logsServiceId: String? = null,
    val fullLogs: List<String> = emptyList(),
    val isLoadingLogs: Boolean = false,
    val isStreamingLogs: Boolean = false,
    val activeAlertBanner: String? = null,
    val cpuHistory: List<Float> = emptyList(),
    val memoryHistory: List<Float> = emptyList(),
    val networkInHistory: List<Float> = emptyList(),
    val networkOutHistory: List<Float> = emptyList(),
    val selectedHistoryRange: HistoryRange = HistoryRange.LIVE,
    val historicalCpu: List<Float> = emptyList(),
    val historicalMemory: List<Float> = emptyList(),
    val historicalNetIn: List<Float> = emptyList(),
    val historicalNetOut: List<Float> = emptyList(),
    val historicalNetInPeak: List<Float> = emptyList(),
    val historicalNetOutPeak: List<Float> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val serviceCpuHistory: Map<String, List<Float>> = emptyMap(),
    val showHostToolsSheet: Boolean = false,
    val hostProcesses: List<HostProcess> = emptyList(),
    val hostToolsInfo: HostToolsInfo? = null,
    val isLoadingHostTools: Boolean = false,
    val inspectInfo: ContainerInspectInfo? = null,
    val isLoadingInspect: Boolean = false,
    val detailBackupInfo: io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo? = null,
    val pendingBackupServiceId: String? = null,
    val pendingBackupInfo: io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo? = null,
    val showDockerResourcesSheet: Boolean = false,
    val dockerResources: io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo? = null,
    val isLoadingDockerResources: Boolean = false,
    val execOutput: String? = null,
    val isExecutingCommand: Boolean = false,
    val isUpdatingAgent: Boolean = false,
    val groupByCompose: Boolean = false,
    val pendingCascadeRestartServiceId: String? = null,
    val pendingCascadeDependents: List<String> = emptyList(),
    val showDiskCleanupDialog: Boolean = false,
    val isLoadingDiskCleanup: Boolean = false,
    val isExecutingDiskCleanup: Boolean = false,
    val diskCleanupPreview: io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview? = null,
    val isCheckingDockerUpdates: Boolean = false,
    val alertsMutedUntilMs: Long = 0L,
    val backgroundAlertsEnabled: Boolean = true,
    val sshBackgroundAlertsEnabled: Boolean = false,
    val backgroundIntervalMinutes: Long = 15L,
    val incidents: List<io.github.mgs1994.nodevigil.data.local.IncidentEntity> = emptyList(),
    val pendingDangerousAction: DangerousActionPreview? = null,
    val pendingSshHostKeyChange: io.github.mgs1994.nodevigil.data.repository.SshHostKeyMismatchException? = null,
    val pendingTlsCertChange: io.github.mgs1994.nodevigil.data.repository.TofuTlsMismatchException? = null,
    val isRotatingToken: Boolean = false,
    val smartDrives: List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo> = emptyList(),
    val systemdUnits: List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo> = emptyList(),
    val quickHostOutput: String? = null,
    val isRunningQuickHostCmd: Boolean = false,
    val stackBusyProjects: Set<String> = emptySet(),
    val isWakingServer: Boolean = false,
    val composeEditorProject: String? = null,
    val composeEditorInfo: io.github.mgs1994.nodevigil.data.model.ComposeFileInfo? = null,
    val isLoadingCompose: Boolean = false,
    val isSavingCompose: Boolean = false,
    val showDeployStackDialog: Boolean = false,
    val isDeployingStack: Boolean = false,
    val deployInitialProject: String = "",
    val deployInitialYaml: String? = null,
    val usedHostPorts: Set<Int> = emptySet(),
    val activeOperationJob: io.github.mgs1994.nodevigil.data.model.AgentJobProgress? = null,
    val lastFailedOperationCreateBackup: Boolean = false,
    val lastFailedDeployYaml: String? = null,
    val composeEnvInfo: io.github.mgs1994.nodevigil.data.model.ComposeEnvInfo? = null,
    val isSavingComposeEnv: Boolean = false,
    val isTestingConnection: Boolean = false,
    val connectionTestResult: io.github.mgs1994.nodevigil.data.model.ConnectionTestResult? = null,
    val isTestingWebhook: Boolean = false,
    val backupSchedule: io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo? = null,
    val isSavingBackupSchedule: Boolean = false,
    val showMultiServerGrid: Boolean = false,
    val multiServerSummaries: Map<String, io.github.mgs1994.nodevigil.ui.components.MultiServerSummary> = emptyMap(),
    val isLoadingMultiServer: Boolean = false,
    val bookmarks: List<io.github.mgs1994.nodevigil.data.model.CustomBookmark> = emptyList(),
    val bookmarkProbes: Map<String, io.github.mgs1994.nodevigil.data.model.BookmarkProbe> = emptyMap(),
    val networkUsage: io.github.mgs1994.nodevigil.data.model.NetworkUsageSummary = io.github.mgs1994.nodevigil.data.model.NetworkUsageSummary(),
    val kumaStatus: io.github.mgs1994.nodevigil.data.model.KumaStatusInfo = io.github.mgs1994.nodevigil.data.model.KumaStatusInfo(),
    val lanDevicesStatus: io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus = io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus(),
    val useLanNetworkView: Boolean = false,
    val showMultiLogsDialog: Boolean = false,
    val multiLogsSelectedIds: Set<String> = emptySet(),
    val multiLogsLines: List<String> = emptyList(),
    val isLoadingMultiLogs: Boolean = false,
    val isStreamingMultiLogs: Boolean = false,
    val webhookConfig: io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo? = null,
    val isSavingWebhookConfig: Boolean = false,
    val tailscaleStatus: io.github.mgs1994.nodevigil.data.model.TailscaleStatusInfo? = null,
    val showBackupsManager: Boolean = false,
    val allBackupsInfo: io.github.mgs1994.nodevigil.data.model.AllBackupsInfo = io.github.mgs1994.nodevigil.data.model.AllBackupsInfo(),
    val isLoadingBackups: Boolean = false,
    val topDiskFolders: List<io.github.mgs1994.nodevigil.data.model.DiskFolderUsage> = emptyList(),
    val isLoadingTopDisk: Boolean = false
) {
    val selectedService: ServiceInfo?
        get() = selectedServiceId?.let { id -> services.find { it.id == id } }

    val logsServiceName: String?
        get() = logsServiceId?.let { id -> services.find { it.id == id }?.name ?: id }

    val updatableCount: Int
        get() = services.count { it.hasUpdate }

    val displayedCpuHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) cpuHistory else historicalCpu

    val displayedMemoryHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) memoryHistory else historicalMemory

    val displayedNetInHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) networkInHistory else historicalNetIn

    val displayedNetOutHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) networkOutHistory else historicalNetOut

    val displayedNetInPeakHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) networkInHistory else historicalNetInPeak

    val displayedNetOutPeakHistory: List<Float>
        get() = if (selectedHistoryRange == HistoryRange.LIVE) networkOutHistory else historicalNetOutPeak

    val filteredServices: List<ServiceInfo>
        get() {
            val query = searchQuery.trim().lowercase()
            val matched = services.filter { service ->
                val matchesFilter = when (filter) {
                    ServiceFilter.ALL -> true
                    ServiceFilter.RUNNING -> service.status == ServiceStatus.RUNNING
                    ServiceFilter.PAUSED -> service.status == ServiceStatus.PAUSED || service.status == ServiceStatus.STOPPED
                    ServiceFilter.UPDATES -> service.hasUpdate
                }
                val matchesQuery = query.isEmpty() ||
                    service.name.lowercase().contains(query) ||
                    service.description.lowercase().contains(query)
                matchesFilter && matchesQuery
            }
            val pinned = serverConfig.pinnedServiceIds
            return when (serverConfig.sortOrder) {
                io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.PINNED -> {
                    val pinnedIndex = pinned.withIndex().associate { it.value to it.index }
                    matched.sortedWith(
                        compareBy<ServiceInfo> { pinnedIndex[it.id] ?: Int.MAX_VALUE }
                    )
                }
                io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.NAME_ASC ->
                    matched.sortedBy { it.name.lowercase() }
                io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.RUNNING_FIRST ->
                    matched.sortedBy {
                        when (it.status) {
                            ServiceStatus.RUNNING -> 0
                            ServiceStatus.UPDATING -> 1
                            ServiceStatus.PAUSED -> 2
                            ServiceStatus.STOPPED -> 3
                            ServiceStatus.ERROR -> 4
                        }
                    }
                io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.CPU_DESC ->
                    matched.sortedByDescending { it.cpuPercent }
                io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.MEMORY_DESC ->
                    matched.sortedByDescending { it.memoryMb }
            }
        }
}

sealed class DangerousActionPreview {
    data class RemoveContainer(val serviceId: String, val serviceName: String, val dependents: List<String>) : DangerousActionPreview()
    data class DeleteDockerImage(val imageId: String, val label: String) : DangerousActionPreview()
    data class DeleteDockerVolume(val volumeName: String) : DangerousActionPreview()
    data class DeleteDockerNetwork(val networkId: String, val label: String) : DangerousActionPreview()
    data class RestoreServiceBackup(
        val serviceId: String,
        val serviceName: String,
        val configPath: String,
        val timestamp: String?,
        val sizeMb: Float,
        val verified: Boolean,
        val fileCount: Int,
        val backupFilename: String? = null
    ) : DangerousActionPreview()
}

class ServerMonitorViewModel(
    private val configStore: ServerConfigStore? = null,
    private val metricsHistoryDao: MetricsHistoryDao? = null,
    private val incidentDao: io.github.mgs1994.nodevigil.data.local.IncidentDao? = null,
    private val alertNotifier: ServerAlertNotifier? = null,
    private val onWidgetSync: ((ServerSnapshot) -> Unit)? = null,
    private val autoRefreshIntervalMs: Long = 2_000L,
    private val appContext: Context? = null,
    private val repositoryFactory: (ServerConfig) -> ServerRepository = { cfg ->
        if (cfg.useDemoMode) {
            FakeServerRepository()
        } else if (cfg.connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.SSH && cfg.sshHost.isNotBlank()) {
            io.github.mgs1994.nodevigil.data.repository.SshServerRepository(cfg, appContext)
        } else if (cfg.normalizedBaseUrl.isBlank()) {
            FakeServerRepository()
        } else {
            val tlsStore = appContext?.let { io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore(it) }
            HttpServerRepository(cfg.normalizedBaseUrl, cfg.authToken, cfg.normalizedFallbackUrl, tlsStore)
        }
    }
) : ViewModel() {

    private var currentConfig: ServerConfig = configStore?.load() ?: ServerConfig()
    private var repository: ServerRepository = repositoryFactory(currentConfig)
    private val lastServiceStatuses = mutableMapOf<String, ServiceStatus>()
    private val lastAlertTimestamps = mutableMapOf<String, Long>()
    private var lastWidgetSyncMs = 0L
    private var lastLocalHistorySaveMs = 0L
    private var reconnectBackoffMs = autoRefreshIntervalMs.coerceAtLeast(2_000L)
    private var logStreamJob: Job? = null
    private var multiLogsStreamJob: Job? = null
    private var streamJob: Job? = null
    private var isScrolling = false
    private var pendingSnapshot: ServerSnapshot? = null

    private val _uiState = MutableStateFlow(
        ServerMonitorUiState(
            serverConfig = currentConfig,
            alertsMutedUntilMs = appContext?.let { io.github.mgs1994.nodevigil.notifications.AlertPreferences.getMutedUntilEpochMs(it) } ?: 0L,
            backgroundAlertsEnabled = appContext?.let { io.github.mgs1994.nodevigil.notifications.AlertPreferences.isBackgroundAlertsEnabled(it) } ?: true,
            sshBackgroundAlertsEnabled = appContext?.let { io.github.mgs1994.nodevigil.notifications.AlertPreferences.isSshBackgroundAlertsEnabled(it) } ?: false,
            backgroundIntervalMinutes = appContext?.let { io.github.mgs1994.nodevigil.notifications.AlertPreferences.getIntervalMinutes(it) } ?: 15L
        )
    )
    val uiState: StateFlow<ServerMonitorUiState> = _uiState.asStateFlow()

    init {
        loadSnapshot(initial = true)
        startRealtimeUpdates()
        refreshIncidents()
    }

    private fun effectiveRefreshIntervalMs(): Long {
        if (autoRefreshIntervalMs <= 0L) return 0L
        return if (autoRefreshIntervalMs == 2_000L) {
            (currentConfig.refreshIntervalSec.coerceAtLeast(2) * 1_000L)
        } else {
            autoRefreshIntervalMs
        }
    }

    private var isAppForeground: Boolean = true

    fun setForegroundActive(active: Boolean) {
        isAppForeground = active
        if (active) {
            if (streamJob == null || streamJob?.isActive != true) {
                refresh()
                startRealtimeUpdates()
            }
            val runningJob = _uiState.value.activeOperationJob?.takeIf { it.status == "running" }
            if (runningJob != null) {
                viewModelScope.launch {
                    repository.fetchJobStatus(runningJob.id).onSuccess { latest ->
                        _uiState.update { it.copy(activeOperationJob = latest) }
                        if (latest.status == "done") {
                            appContext?.let { io.github.mgs1994.nodevigil.notifications.JobWatcherWorker.cancel(it, latest.id) }
                            if (latest.kind == "update") {
                                _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - latest.target) }
                            }
                            refresh()
                            if (latest.kind == "cleanup") refreshDockerResources()
                        } else if (latest.status == "failed" && latest.kind == "update") {
                            appContext?.let { io.github.mgs1994.nodevigil.notifications.JobWatcherWorker.cancel(it, latest.id) }
                            _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - latest.target) }
                        }
                    }
                }
            } else if (_uiState.value.activeOperationJob == null) {
                viewModelScope.launch {
                    repository.fetchLatestJob().onSuccess { latest ->
                        if (latest != null && latest.status == "running") {
                            _uiState.update { it.copy(activeOperationJob = latest) }
                            streamAndTrackJob(latest.id)
                        }
                    }
                }
            }
        } else {
            streamJob?.cancel()
            streamJob = null
        }
    }

    private suspend fun streamAndTrackJob(
        jobId: String,
        onDone: () -> Unit = {},
        onFailed: () -> Unit = {}
    ) {
        appContext?.let { io.github.mgs1994.nodevigil.notifications.JobWatcherWorker.enqueue(it, jobId) }
        repository.streamJobProgress(jobId)
            .catch { /* SSE dropped when minimized/backgrounded; recovered via WorkManager & fetchJobStatus */ }
            .collect { progress ->
                _uiState.update { it.copy(activeOperationJob = progress) }
                if (progress.status == "done") {
                    appContext?.let { io.github.mgs1994.nodevigil.notifications.JobWatcherWorker.cancel(it, jobId) }
                    onDone()
                    if (!isAppForeground) {
                        alertNotifier?.notify(
                            "job_${progress.id}",
                            "✓ ${progress.target} complete",
                            progress.message ?: progress.detail.ifBlank { "Operation finished successfully" }
                        )
                    }
                } else if (progress.status == "failed") {
                    appContext?.let { io.github.mgs1994.nodevigil.notifications.JobWatcherWorker.cancel(it, jobId) }
                    onFailed()
                    if (!isAppForeground) {
                        alertNotifier?.notify(
                            "job_${progress.id}",
                            "✕ ${progress.target} failed",
                            progress.error ?: progress.detail.ifBlank { "Operation failed" }
                        )
                    }
                }
            }
    }

    fun startRealtimeUpdates() {
        streamJob?.cancel()
        val intervalMs = effectiveRefreshIntervalMs()
        if (intervalMs <= 0L) return

        streamJob = viewModelScope.launch {
            val sseFlow = if (intervalMs <= 2_000L) repository.observeSnapshots() else null
            if (sseFlow != null) {
                while (isActive) {
                    var receivedAny = false
                    sseFlow.collect { result ->
                        result
                            .onSuccess { snapshot ->
                                receivedAny = true
                                applySnapshotSuccess(snapshot)
                            }
                            .onFailure { err ->
                                applySnapshotFailure(err, silent = true)
                            }
                    }
                    val waitMs = if (receivedAny) 2_000L else reconnectBackoffMs
                    delay(waitMs)
                }
            } else {
                while (isActive) {
                    val waitMs = if (_uiState.value.connectionError != null) {
                        reconnectBackoffMs
                    } else {
                        effectiveRefreshIntervalMs().coerceAtLeast(2_000L)
                    }
                    delay(waitMs)
                    val state = _uiState.value
                    if (!state.isLoading &&
                        !state.isRefreshing &&
                        !state.isUpdatingAll &&
                        !state.showConfigSheet &&
                        state.busyServiceIds.isEmpty()
                    ) {
                        loadSnapshot(initial = false, silent = true)
                    }
                }
            }
        }
    }

    fun refresh() {
        loadSnapshot(initial = false, silent = false)
    }

    private fun loadSnapshot(initial: Boolean, silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.update {
                    if (initial) it.copy(isLoading = true, connectionError = null)
                    else it.copy(isRefreshing = true, connectionError = null)
                }
                loadBookmarks()
            }
            repository.fetchSnapshot()
                .onSuccess { snapshot -> applySnapshotSuccess(snapshot) }
                .onFailure { err -> applySnapshotFailure(err, silent = silent) }
        }
    }

    fun setScrolling(scrolling: Boolean) {
        isScrolling = scrolling
        if (!scrolling) {
            pendingSnapshot?.let { snap ->
                pendingSnapshot = null
                applySnapshotSuccess(snap)
            }
        }
    }

    private fun applySnapshotSuccess(snapshot: ServerSnapshot) {
        if (isScrolling) {
            pendingSnapshot = snapshot
            return
        }
        reconnectBackoffMs = autoRefreshIntervalMs.coerceAtLeast(2_000L)
        val banner = evaluateAlerts(snapshot)
        val now = System.currentTimeMillis()
        if (metricsHistoryDao != null && now - lastLocalHistorySaveMs >= 60_000L) {
            lastLocalHistorySaveMs = now
            val sKey = activeServerKey()
            val memPct = snapshot.server.memoryUsageFraction * 100f
            val diskPct = snapshot.server.diskUsageFraction * 100f
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    metricsHistoryDao.insertAll(
                        listOf(
                            MetricsHistoryEntity(
                                serverKey = sKey,
                                timestampMs = now,
                                cpuPercent = snapshot.server.cpuUsagePercent,
                                memoryPercent = memPct,
                                diskPercent = diskPct,
                                networkInMbps = snapshot.server.networkInMbps,
                                networkOutMbps = snapshot.server.networkOutMbps
                            )
                        )
                    )
                }
            }
        }
        if (onWidgetSync != null && now - lastWidgetSyncMs >= 10_000L) {
            lastWidgetSyncMs = now
            viewModelScope.launch(Dispatchers.IO) {
                onWidgetSync.invoke(snapshot)
            }
        }
        _uiState.update { state ->
            val nextCpu = (state.cpuHistory + snapshot.server.cpuUsagePercent).takeLast(30)
            val nextMem = (state.memoryHistory + (snapshot.server.memoryUsageFraction * 100f)).takeLast(30)
            val nextNetIn = (state.networkInHistory + snapshot.server.networkInMbps).takeLast(30)
            val nextNetOut = (state.networkOutHistory + snapshot.server.networkOutMbps).takeLast(30)
            val nextSvcCpu = snapshot.services.associate { svc ->
                val prev = state.serviceCpuHistory[svc.id].orEmpty()
                svc.id to (prev + svc.cpuPercent).takeLast(30)
            }
            state.copy(
                server = snapshot.server,
                usedHostPorts = if (snapshot.server.usedHostPorts.isNotEmpty()) snapshot.server.usedHostPorts.toSet() else state.usedHostPorts,
                services = snapshot.services,
                isLoading = false,
                isRefreshing = false,
                connectionError = null,
                activeAlertBanner = banner,
                cpuHistory = nextCpu,
                memoryHistory = nextMem,
                networkInHistory = nextNetIn,
                networkOutHistory = nextNetOut,
                serviceCpuHistory = nextSvcCpu
            )
        }
    }

    private fun activeServerKey(): String = when {
        currentConfig.useDemoMode -> "demo"
        currentConfig.connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.SSH ->
            "ssh_${currentConfig.sshHost.trim()}"
        else -> currentConfig.normalizedBaseUrl
    }

    private fun findTlsMismatch(err: Throwable?): io.github.mgs1994.nodevigil.data.repository.TofuTlsMismatchException? {
        var cur: Throwable? = err
        var depth = 0
        while (cur != null && depth < 8) {
            if (cur is io.github.mgs1994.nodevigil.data.repository.TofuTlsMismatchException) return cur
            cur = cur.cause
            depth++
        }
        return null
    }

    private fun applySnapshotFailure(err: Throwable, silent: Boolean) {
        reconnectBackoffMs = (reconnectBackoffMs * 2).coerceAtMost(60_000L)
        val tofuErr = err as? io.github.mgs1994.nodevigil.data.repository.SshHostKeyMismatchException
        val tlsErr = findTlsMismatch(err)
        val message = err.message ?: "Failed to connect to server"
        _uiState.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                connectionError = message,
                pendingSshHostKeyChange = tofuErr ?: it.pendingSshHostKeyChange,
                pendingTlsCertChange = tlsErr ?: it.pendingTlsCertChange,
                snackbarMessage = if (silent) it.snackbarMessage else message
            )
        }
    }

    fun selectHistoryRange(range: HistoryRange) {
        _uiState.update { it.copy(selectedHistoryRange = range) }
        if (range == HistoryRange.LIVE) return

        val serverKey = activeServerKey()
        val sinceMs = System.currentTimeMillis() - range.durationMs

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHistory = true) }

            // Fetch server-aggregated history directly so 2s Live Room samples never pollute 1h/24h/7d buckets;
            // fall back to Room only if the server is temporarily unreachable.
            repository.fetchHistory(range)
                .onSuccess { samples ->
                    _uiState.update {
                        it.copy(
                            historicalCpu = samples.map { s -> s.cpuPercent },
                            historicalMemory = samples.map { s -> s.memoryPercent },
                            historicalNetIn = samples.map { s -> s.networkInMbps },
                            historicalNetOut = samples.map { s -> s.networkOutMbps },
                            historicalNetInPeak = samples.map { s -> s.networkInPeakMbps },
                            historicalNetOutPeak = samples.map { s -> s.networkOutPeakMbps },
                            isLoadingHistory = false
                        )
                    }
                }
                .onFailure {
                    if (metricsHistoryDao != null) {
                        val cached = metricsHistoryDao.getSamplesSince(serverKey, sinceMs)
                        if (cached.isNotEmpty()) {
                            _uiState.update {
                                it.copy(
                                    historicalCpu = cached.map { s -> s.cpuPercent },
                                    historicalMemory = cached.map { s -> s.memoryPercent },
                                    historicalNetIn = cached.map { s -> s.networkInMbps },
                                    historicalNetOut = cached.map { s -> s.networkOutMbps },
                                    historicalNetInPeak = cached.map { s -> s.networkInMbps },
                                    historicalNetOutPeak = cached.map { s -> s.networkOutMbps },
                                    isLoadingHistory = false
                                )
                            }
                            return@launch
                        }
                    }
                    _uiState.update { it.copy(isLoadingHistory = false) }
                }
        }
    }

    private fun evaluateAlerts(snapshot: ServerSnapshot): String? {
        if (System.currentTimeMillis() < _uiState.value.alertsMutedUntilMs) {
            snapshot.services.forEach { lastServiceStatuses[it.id] = it.status }
            return null
        }
        val eval = ServerMonitorHelpers.evaluateSnapshotAlerts(
            snapshot = snapshot,
            previousStatuses = lastServiceStatuses,
            includeTransitionCheck = true
        )
        snapshot.services.forEach { lastServiceStatuses[it.id] = it.status }

        val nowMs = System.currentTimeMillis()
        val memPct = snapshot.server.memoryUsageFraction * 100f
        val diskPct = snapshot.server.diskUsageFraction * 100f
        eval.events.forEach { ev ->
            val fired = maybeNotify(ev.key, ev.title, ev.message)
            if (fired && incidentDao != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        incidentDao.insert(
                            io.github.mgs1994.nodevigil.data.local.IncidentEntity(
                                serverKey = activeServerKey(),
                                timestampMs = nowMs,
                                title = ev.title,
                                summary = ev.message,
                                serviceName = ev.serviceName,
                                exitCode = ev.exitCode,
                                oomKilled = ev.oomKilled,
                                cpuPercent = snapshot.server.cpuUsagePercent,
                                memoryPercent = memPct,
                                diskPercent = diskPct,
                                logSnippet = ev.logSnippet
                            )
                        )
                        val updated = incidentDao.getRecent(50)
                        _uiState.update { it.copy(incidents = updated) }
                    }
                }
            }
        }
        return eval.banner
    }

    private fun maybeNotify(key: String, title: String, message: String): Boolean {
        if (!currentConfig.alertsEnabled) return false
        val isCritical = key.contains("oom", true) || key.contains("offline", true) || key.contains("crash", true) || key.contains("smart", true)
        if (currentConfig.isInQuietHours() && !(currentConfig.quietHoursBypassCritical && isCritical)) {
            return false
        }
        val now = System.currentTimeMillis()
        val last = lastAlertTimestamps[key] ?: 0L
        if (now - last >= 5 * 60_000L) {
            lastAlertTimestamps[key] = now
            alertNotifier?.notify(key, title, message)
            return true
        }
        return false
    }

    fun openConfigSheet() {
        _uiState.update { it.copy(showConfigSheet = true) }
        viewModelScope.launch {
            repository.fetchBackupSchedule().onSuccess { sched ->
                _uiState.update { it.copy(backupSchedule = sched) }
            }
            repository.fetchWebhookConfig().onSuccess { wh ->
                _uiState.update { it.copy(webhookConfig = wh) }
            }
        }
    }

    fun saveWebhookConfig(config: io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingWebhookConfig = true) }
            repository.saveWebhookConfig(config)
                .onSuccess { saved ->
                    _uiState.update {
                        it.copy(
                            isSavingWebhookConfig = false,
                            webhookConfig = saved,
                            snackbarMessage = "Webhook config saved"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingWebhookConfig = false,
                            snackbarMessage = "Webhook save failed: ${err.message}"
                        )
                    }
                }
        }
    }

    fun dismissConfigSheet() {
        _uiState.update { it.copy(showConfigSheet = false) }
    }

    fun openBackupsManager() {
        _uiState.update { it.copy(showBackupsManager = true) }
        refreshAllBackups()
    }

    fun dismissBackupsManager() {
        _uiState.update { it.copy(showBackupsManager = false) }
    }

    fun refreshAllBackups() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingBackups = true) }
            repository.fetchAllBackups()
                .onSuccess { info -> _uiState.update { it.copy(allBackupsInfo = info, isLoadingBackups = false) } }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingBackups = false, snackbarMessage = "Failed to load backups: ${err.message}") }
                }
        }
    }

    fun deleteBackupFile(filename: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingBackups = true) }
            repository.deleteBackupFile(filename)
                .onSuccess { info -> _uiState.update { it.copy(allBackupsInfo = info, isLoadingBackups = false, snackbarMessage = "Deleted $filename") } }
                .onFailure { err -> _uiState.update { it.copy(isLoadingBackups = false, snackbarMessage = "Delete failed: ${err.message}") } }
        }
    }

    fun runPinnedBackupsNow() {
        viewModelScope.launch {
            repository.runPinnedBackups()
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    refreshAllBackups()
                }
                .onFailure { err -> _uiState.update { it.copy(snackbarMessage = "Backup failed: ${err.message}") } }
        }
    }

    fun saveQuietHours(enabled: Boolean, startHour: Int, endHour: Int, bypassCritical: Boolean) {
        val updated = currentConfig.copy(
            quietHoursEnabled = enabled,
            quietHoursStartHour = startHour.coerceIn(0, 23),
            quietHoursEndHour = endHour.coerceIn(0, 23),
            quietHoursBypassCritical = bypassCritical
        )
        currentConfig = updated
        configStore?.save(updated)
        _uiState.update { it.copy(serverConfig = updated) }
    }

    fun saveServerConfig(newConfig: ServerConfig) {
        configStore?.save(newConfig)
        currentConfig = newConfig
        lastServiceStatuses.clear()
        reconnectBackoffMs = autoRefreshIntervalMs.coerceAtLeast(2_000L)
        repository = repositoryFactory(newConfig)
        _uiState.update {
            it.copy(
                serverConfig = newConfig,
                showConfigSheet = false,
                server = null,
                services = emptyList(),
                selectedServiceId = null,
                connectionError = null,
                activeAlertBanner = null,
                cpuHistory = emptyList(),
                memoryHistory = emptyList(),
                selectedHistoryRange = HistoryRange.LIVE,
                historicalCpu = emptyList(),
                historicalMemory = emptyList(),
                serviceCpuHistory = emptyMap()
            )
        }
        loadSnapshot(initial = true)
        startRealtimeUpdates()
    }

    fun startService(serviceId: String) {
        performServiceAction(serviceId, "Started") { repository.startService(serviceId) }
    }

    fun pauseService(serviceId: String) {
        performServiceAction(serviceId, "Paused") { repository.pauseService(serviceId) }
    }

    fun stopService(serviceId: String) {
        performServiceAction(serviceId, "Stopped") { repository.stopService(serviceId) }
    }

    fun restartService(serviceId: String) {
        performServiceAction(
            serviceId = serviceId,
            successVerb = "Restarted",
            optimisticStatus = ServiceStatus.UPDATING
        ) { repository.restartService(serviceId) }
    }

    fun requestRestartService(serviceId: String) {
        val dependents = ServerMonitorHelpers.resolveCascadeDependents(serviceId, _uiState.value.services)
        if (dependents.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    pendingCascadeRestartServiceId = serviceId,
                    pendingCascadeDependents = dependents
                )
            }
        } else {
            restartService(serviceId)
        }
    }

    fun confirmCascadeRestart() {
        val id = _uiState.value.pendingCascadeRestartServiceId ?: return
        _uiState.update { it.copy(pendingCascadeRestartServiceId = null, pendingCascadeDependents = emptyList()) }
        restartService(id)
    }

    fun dismissCascadeRestart() {
        _uiState.update { it.copy(pendingCascadeRestartServiceId = null, pendingCascadeDependents = emptyList()) }
    }

    fun completeOnboarding(openConfig: Boolean, mode: io.github.mgs1994.nodevigil.data.repository.ConnectionMode) {
        val updated = currentConfig.copy(
            hasCompletedOnboarding = true,
            connectionMode = mode,
            useDemoMode = !openConfig
        )
        configStore?.save(updated)
        currentConfig = updated
        _uiState.update {
            it.copy(
                serverConfig = updated,
                showConfigSheet = openConfig
            )
        }
    }

    fun toggleComposeGrouping() {
        _uiState.update { it.copy(groupByCompose = !it.groupByCompose) }
    }

    fun updateService(serviceId: String, createBackup: Boolean = false) {
        viewModelScope.launch {
            val startRes = repository.startServiceUpdateJob(serviceId, createBackup)
            if (startRes.isSuccess) {
                val jobId = startRes.getOrThrow()
                _uiState.update {
                    it.copy(
                        busyServiceIds = it.busyServiceIds + serviceId,
                        lastFailedOperationCreateBackup = createBackup,
                        activeOperationJob = io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
                            id = jobId,
                            kind = "update",
                            target = serviceId,
                            status = "running",
                            step = 0,
                            steps = listOf(
                                if (createBackup) "Backup /config" else "Prepare update",
                                "Pull latest image",
                                "Recreate & start",
                                "Verify health"
                            ),
                            detail = "Starting update..."
                        )
                    )
                }
                streamAndTrackJob(
                    jobId = jobId,
                    onDone = {
                        _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - serviceId) }
                        refresh()
                    },
                    onFailed = {
                        _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - serviceId) }
                    }
                )
            } else {
                // Fallback for older agents / SSH mode
                performServiceAction(
                    serviceId = serviceId,
                    successVerb = if (createBackup) "Backed up & updated" else "Updated",
                    optimisticStatus = ServiceStatus.UPDATING
                ) { repository.updateService(serviceId, createBackup) }
            }
        }
    }

    fun requestUpdateService(serviceId: String) {
        viewModelScope.launch {
            val info = repository.fetchBackupInfo(serviceId).getOrNull()
            if (info != null && info.hasConfig) {
                _uiState.update {
                    it.copy(
                        pendingBackupServiceId = serviceId,
                        pendingBackupInfo = info
                    )
                }
            } else {
                updateService(serviceId, createBackup = false)
            }
        }
    }

    fun confirmUpdateWithBackup(createBackup: Boolean) {
        val serviceId = _uiState.value.pendingBackupServiceId ?: return
        _uiState.update { it.copy(pendingBackupServiceId = null, pendingBackupInfo = null) }
        updateService(serviceId, createBackup = createBackup)
    }

    fun dismissUpdateBackupDialog() {
        _uiState.update { it.copy(pendingBackupServiceId = null, pendingBackupInfo = null) }
    }

    fun restoreServiceBackup(serviceId: String, backupFilename: String? = null) {
        performServiceAction(
            serviceId = serviceId,
            successVerb = "Restored backup for",
            optimisticStatus = ServiceStatus.UPDATING
        ) { repository.restoreServiceBackup(serviceId, backupFilename) }
    }

    fun rollbackService(serviceId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyServiceIds = it.busyServiceIds + serviceId) }
            repository.rollbackService(serviceId)
                .onSuccess { msg ->
                    _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - serviceId, snackbarMessage = msg) }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            busyServiceIds = it.busyServiceIds - serviceId,
                            snackbarMessage = "Rollback failed: ${err.message}"
                        )
                    }
                }
        }
    }

    fun setCustomServiceUrl(serviceId: String, url: String) {
        val clean = url.trim()
        val nextMap = currentConfig.customServiceUrls.toMutableMap()
        if (clean.isEmpty()) nextMap.remove(serviceId) else nextMap[serviceId] = clean
        val updated = currentConfig.copy(customServiceUrls = nextMap)
        currentConfig = updated
        configStore?.save(updated)
        _uiState.update {
            it.copy(
                serverConfig = updated,
                snackbarMessage = if (clean.isEmpty()) "Reset custom UI URL" else "Saved custom UI URL"
            )
        }
    }

    fun setCustomServiceApp(serviceId: String, packageName: String) {
        val clean = packageName.trim()
        val nextMap = currentConfig.customServiceApps.toMutableMap()
        if (clean.isEmpty()) nextMap.remove(serviceId) else nextMap[serviceId] = clean
        val updated = currentConfig.copy(customServiceApps = nextMap)
        currentConfig = updated
        configStore?.save(updated)
        _uiState.update {
            it.copy(
                serverConfig = updated,
                snackbarMessage = if (clean.isEmpty()) "Reset to Browser URL" else "Linked native app"
            )
        }
    }

    fun triggerHostPower(action: String) {
        viewModelScope.launch {
            repository.triggerHostPower(action)
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Power action failed") }
                }
        }
    }

    fun majorUpgradeService(serviceId: String, targetTag: String) {
        performServiceAction(
            serviceId = serviceId,
            successVerb = "Switched to :$targetTag on",
            optimisticStatus = ServiceStatus.UPDATING
        ) { repository.majorUpgradeService(serviceId, targetTag) }
    }

    fun updateAllServices() {
        if (_uiState.value.isUpdatingAll) return
        val targets = _uiState.value.services.filter { it.hasUpdate }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingAll = true) }
            var successCount = 0
            for (svc in targets) {
                _uiState.update { state ->
                    state.copy(
                        busyServiceIds = state.busyServiceIds + svc.id,
                        services = state.services.map {
                            if (it.id == svc.id) it.copy(status = ServiceStatus.UPDATING) else it
                        }
                    )
                }
                repository.updateService(svc.id)
                    .onSuccess { updated ->
                        successCount++
                        _uiState.update { state ->
                            state.copy(
                                services = state.services.map { if (it.id == svc.id) updated else it },
                                busyServiceIds = state.busyServiceIds - svc.id
                            )
                        }
                    }
                    .onFailure {
                        _uiState.update { state ->
                            state.copy(busyServiceIds = state.busyServiceIds - svc.id)
                        }
                    }
            }
            _uiState.update {
                it.copy(
                    isUpdatingAll = false,
                    snackbarMessage = "Updated $successCount / ${targets.size} services"
                )
            }
            refresh()
        }
    }

    fun openHostTools() {
        _uiState.update { it.copy(showHostToolsSheet = true) }
        refreshHostTools()
    }

    fun refreshHostTools() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHostTools = true) }
            val procsDeferred = async { repository.fetchHostProcesses() }
            val toolsDeferred = async { repository.fetchHostTools() }
            val smartDeferred = async { repository.fetchSmartDrives() }
            val systemdDeferred = async { repository.fetchSystemdUnits() }
            val tailscaleDeferred = async { repository.fetchTailscaleStatus() }
            val procs = procsDeferred.await().getOrDefault(_uiState.value.hostProcesses)
            val tools = toolsDeferred.await().getOrNull() ?: _uiState.value.hostToolsInfo
            val smart = smartDeferred.await().getOrDefault(_uiState.value.smartDrives)
            val systemd = systemdDeferred.await().getOrDefault(_uiState.value.systemdUnits)
            val tailscale = tailscaleDeferred.await().getOrNull() ?: _uiState.value.tailscaleStatus
            _uiState.update {
                it.copy(
                    hostProcesses = procs,
                    hostToolsInfo = tools,
                    smartDrives = smart,
                    systemdUnits = systemd,
                    tailscaleStatus = tailscale,
                    isLoadingHostTools = false
                )
            }
        }
    }

    fun dismissHostTools() {
        _uiState.update { it.copy(showHostToolsSheet = false) }
    }

    fun openDockerResources() {
        _uiState.update { it.copy(showDockerResourcesSheet = true) }
        refreshDockerResources()
    }

    fun refreshDockerResources() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDockerResources = true) }
            repository.fetchDockerResources()
                .onSuccess { res ->
                    _uiState.update { it.copy(dockerResources = res, isLoadingDockerResources = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDockerResources = false,
                            snackbarMessage = err.message ?: "Failed to load Docker resources"
                        )
                    }
                }
        }
    }

    fun dismissDockerResources() {
        _uiState.update { it.copy(showDockerResourcesSheet = false) }
    }

    fun deleteDockerImage(imageId: String) {
        viewModelScope.launch {
            repository.deleteDockerImage(imageId)
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    refreshDockerResources()
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to delete image") }
                }
        }
    }

    fun deleteDockerVolume(volumeName: String) {
        viewModelScope.launch {
            repository.deleteDockerVolume(volumeName)
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    refreshDockerResources()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to delete volume") }
                }
        }
    }

    fun deleteDockerNetwork(networkId: String) {
        viewModelScope.launch {
            repository.deleteDockerNetwork(networkId)
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    refreshDockerResources()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to delete network") }
                }
        }
    }

    fun removeService(serviceId: String, backupFirst: Boolean = false, deleteData: Boolean = false) {
        viewModelScope.launch {
            val startRes = repository.startRemoveServiceJob(serviceId, backupFirst, deleteData)
            if (startRes.isSuccess) {
                val jobId = startRes.getOrThrow()
                _uiState.update {
                    it.copy(
                        selectedServiceId = null,
                        inspectInfo = null,
                        detailBackupInfo = null,
                        execOutput = null,
                        activeOperationJob = io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
                            id = jobId,
                            kind = "remove",
                            target = serviceId,
                            status = "running",
                            step = 0,
                            steps = listOf(
                                if (backupFirst) "Backup /config" else "Prepare removal",
                                "Stop & remove container",
                                if (deleteData) "Delete app data" else "Preserve app data",
                                "Refresh server state"
                            ),
                            detail = "Starting removal..."
                        )
                    )
                }
                streamAndTrackJob(
                    jobId = jobId,
                    onDone = { refresh() }
                )
            } else {
                repository.removeService(serviceId)
                    .onSuccess { msg ->
                        _uiState.update {
                            it.copy(
                                selectedServiceId = null,
                                inspectInfo = null,
                                detailBackupInfo = null,
                                execOutput = null,
                                snackbarMessage = msg
                            )
                        }
                        refresh()
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to remove container") }
                    }
            }
        }
    }

    fun execInService(serviceId: String, command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty() || _uiState.value.isExecutingCommand) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingCommand = true) }
            repository.execInService(serviceId, trimmed)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isExecutingCommand = false,
                            execOutput = "$ $trimmed (exit ${res.exitCode})\n${res.output}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isExecutingCommand = false,
                            execOutput = "$ $trimmed\nError: ${err.message ?: "Command failed"}"
                        )
                    }
                }
        }
    }

    fun updateServerAgent() {
        if (_uiState.value.isUpdatingAgent) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingAgent = true) }
            repository.updateServerAgent()
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    delay(2_500L)
                    _uiState.update { it.copy(isUpdatingAgent = false) }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isUpdatingAgent = false,
                            snackbarMessage = err.message ?: "Agent update failed"
                        )
                    }
                }
        }
    }

    fun openFullLogs(serviceId: String) {
        _uiState.update { it.copy(logsServiceId = serviceId, isLoadingLogs = true, fullLogs = emptyList()) }
        refreshFullLogs()
    }

    fun refreshFullLogs() {
        val serviceId = _uiState.value.logsServiceId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLogs = true) }
            val result = if (serviceId.startsWith("systemd:")) {
                repository.fetchSystemdLogs(serviceId.removePrefix("systemd:"), tail = 150)
            } else {
                repository.fetchServiceLogs(serviceId, tail = 200)
            }
            result
                .onSuccess { lines ->
                    _uiState.update { it.copy(fullLogs = lines, isLoadingLogs = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingLogs = false,
                            snackbarMessage = err.message ?: "Failed to load logs"
                        )
                    }
                }
        }
    }

    fun toggleLogStream() {
        val serviceId = _uiState.value.logsServiceId ?: return
        if (serviceId.startsWith("systemd:")) return
        if (_uiState.value.isStreamingLogs) {
            logStreamJob?.cancel()
            logStreamJob = null
            _uiState.update { it.copy(isStreamingLogs = false) }
            return
        }
        logStreamJob?.cancel()
        _uiState.update { it.copy(isStreamingLogs = true, isLoadingLogs = false, fullLogs = emptyList()) }
        logStreamJob = viewModelScope.launch {
            try {
                repository.streamServiceLogs(serviceId, tail = 80)
                    .collect { line: String ->
                        _uiState.update { state ->
                            val next = (state.fullLogs + line).takeLast(500)
                            state.copy(fullLogs = next)
                        }
                    }
            } catch (_: Exception) {
                _uiState.update { it.copy(isStreamingLogs = false) }
            }
        }
    }

    fun dismissFullLogs() {
        logStreamJob?.cancel()
        logStreamJob = null
        _uiState.update {
            it.copy(
                logsServiceId = null,
                fullLogs = emptyList(),
                isLoadingLogs = false,
                isStreamingLogs = false
            )
        }
    }

    fun loadBookmarks() {
        viewModelScope.launch {
            repository.fetchBookmarks().onSuccess { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
            repository.fetchBookmarkProbes().onSuccess { probes ->
                _uiState.update { it.copy(bookmarkProbes = probes) }
            }
            repository.fetchNetworkUsage().onSuccess { usage ->
                _uiState.update { it.copy(networkUsage = usage) }
            }
            repository.fetchKumaStatus().onSuccess { kuma ->
                _uiState.update { it.copy(kumaStatus = kuma) }
            }
            repository.fetchNetworkDevices().onSuccess { lan ->
                _uiState.update { it.copy(lanDevicesStatus = lan) }
            }
        }
    }

    fun saveNetworkUsageCap(capGb: Double, cycleStartDay: Int? = null) {
        viewModelScope.launch {
            repository.saveNetworkUsageCap(capGb, cycleStartDay)
                .onSuccess { (savedCap, savedDay) ->
                    _uiState.update {
                        it.copy(
                            networkUsage = it.networkUsage.copy(capGb = savedCap, cycleStartDay = savedDay),
                            lanDevicesStatus = it.lanDevicesStatus.copy(cycleStartDay = savedDay),
                            snackbarMessage = if (savedCap > 0) "Cap ${savedCap.toInt()} GB (cycle day $savedDay)" else "Cycle day $savedDay saved • cap cleared"
                        )
                    }
                    repository.fetchNetworkUsage().onSuccess { u ->
                        _uiState.update { it.copy(networkUsage = u) }
                    }
                    repository.fetchNetworkDevices().onSuccess { lan ->
                        _uiState.update { it.copy(lanDevicesStatus = lan) }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to save cap") }
                }
        }
    }

    fun saveKumaConfig(url: String, slug: String, apiKey: String? = null) {
        viewModelScope.launch {
            repository.saveKumaConfig(url, slug, apiKey)
                .onSuccess {
                    repository.fetchKumaStatus().onSuccess { kuma ->
                        _uiState.update { it.copy(kumaStatus = kuma, snackbarMessage = if (url.isBlank()) "Cleared Uptime Kuma" else "Saved Uptime Kuma settings") }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to save Uptime Kuma") }
                }
        }
    }

    fun setUseLanNetworkView(useLan: Boolean) {
        _uiState.update { it.copy(useLanNetworkView = useLan) }
    }

    fun fetchLanDeviceHistory(
        deviceKey: String,
        days: Int = 14,
        onResult: (io.github.mgs1994.nodevigil.data.model.LanDeviceHistory?) -> Unit
    ) {
        viewModelScope.launch {
            repository.fetchLanDeviceHistory(deviceKey, days)
                .onSuccess { hist -> onResult(hist) }
                .onFailure { onResult(null) }
        }
    }

    fun saveLanDeviceAlias(deviceKey: String, alias: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveLanDeviceAlias(deviceKey, alias)
                .onSuccess { savedAlias ->
                    _uiState.update { state ->
                        val updatedDevs = state.lanDevicesStatus.devices.map { d ->
                            val k = d.mac.ifBlank { d.ip }.lowercase()
                            if (k == deviceKey.lowercase()) {
                                d.copy(alias = savedAlias, hostname = savedAlias.ifBlank { d.hostname })
                            } else d
                        }
                        state.copy(
                            lanDevicesStatus = state.lanDevicesStatus.copy(devices = updatedDevs),
                            snackbarMessage = if (savedAlias.isBlank()) "Cleared device nickname" else "Renamed to $savedAlias"
                        )
                    }
                    repository.fetchNetworkDevices().onSuccess { lan ->
                        _uiState.update { it.copy(lanDevicesStatus = lan) }
                    }
                    onDone(true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to save nickname") }
                    onDone(false)
                }
        }
    }

    fun saveNtopngConfig(
        url: String,
        ifid: Int = 0,
        token: String? = null,
        user: String? = null,
        password: String? = null,
        lanSource: String? = null,
        kernelIface: String? = null
    ) {
        viewModelScope.launch {
            repository.saveNtopngConfig(url, ifid, token, user, password, lanSource, kernelIface)
                .onSuccess {
                    repository.fetchNetworkDevices().onSuccess { lan ->
                        val modeLabel = when (lan.lanSource) {
                            "kernel" -> "Kernel Counters enabled"
                            "ntopng" -> "Saved ntopng settings"
                            else -> "LAN Monitor disabled"
                        }
                        _uiState.update {
                            it.copy(
                                lanDevicesStatus = lan,
                                useLanNetworkView = if (lan.lanSource == "off") false else it.useLanNetworkView,
                                snackbarMessage = modeLabel
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to save LAN Monitor settings") }
                }
        }
    }

    fun updateOverviewLayout(order: List<String>, hidden: Set<String>) {
        val updated = currentConfig.copy(overviewTileOrder = order, hiddenOverviewTiles = hidden)
        currentConfig = updated
        configStore?.save(updated)
        _uiState.update { it.copy(serverConfig = updated) }
    }

    fun resetOverviewLayout() {
        updateOverviewLayout(ServerConfig.DEFAULT_OVERVIEW_TILE_ORDER, emptySet())
        _uiState.update { it.copy(snackbarMessage = "Reset Overview layout to default") }
    }

    fun exportDiagnosticLogs(onReady: (String) -> Unit) {
        viewModelScope.launch {
            repository.fetchDiagnosticLogs()
                .onSuccess { text -> onReady(text) }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = "Diagnostics failed: ${err.message}") }
                }
        }
    }

    fun addBookmark(title: String, url: String, tag: String) {
        val cleanTitle = title.trim()
        val cleanUrl = url.trim()
        if (cleanTitle.isEmpty() || cleanUrl.isEmpty()) return
        val newBookmark = io.github.mgs1994.nodevigil.data.model.CustomBookmark(
            id = "bm_${System.currentTimeMillis()}",
            title = cleanTitle,
            url = if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) cleanUrl else "http://$cleanUrl",
            tag = tag.trim()
        )
        val updated = _uiState.value.bookmarks + newBookmark
        _uiState.update { it.copy(bookmarks = updated) }
        viewModelScope.launch {
            repository.saveBookmarks(updated)
                .onSuccess { saved -> _uiState.update { it.copy(bookmarks = saved) } }
                .onFailure { err -> _uiState.update { it.copy(snackbarMessage = "Bookmark save failed: ${err.message}") } }
        }
    }

    fun deleteBookmark(id: String) {
        val updated = _uiState.value.bookmarks.filterNot { it.id == id }
        _uiState.update { it.copy(bookmarks = updated) }
        viewModelScope.launch {
            repository.saveBookmarks(updated)
                .onSuccess { saved -> _uiState.update { it.copy(bookmarks = saved) } }
                .onFailure { err -> _uiState.update { it.copy(snackbarMessage = "Bookmark delete failed: ${err.message}") } }
        }
    }

    fun openMultiLogs() {
        val currentSelected = _uiState.value.multiLogsSelectedIds
        val initialSelection = if (currentSelected.isNotEmpty()) {
            currentSelected
        } else {
            _uiState.value.services
                .filter { it.status == ServiceStatus.RUNNING }
                .take(3)
                .map { it.id }
                .toSet()
        }
        _uiState.update {
            it.copy(
                showMultiLogsDialog = true,
                multiLogsSelectedIds = initialSelection
            )
        }
        refreshMultiLogs()
    }

    fun dismissMultiLogs() {
        multiLogsStreamJob?.cancel()
        multiLogsStreamJob = null
        _uiState.update { it.copy(showMultiLogsDialog = false, isStreamingMultiLogs = false) }
    }

    fun toggleMultiLogsStream() {
        val next = !_uiState.value.isStreamingMultiLogs
        multiLogsStreamJob?.cancel()
        multiLogsStreamJob = null
        _uiState.update { it.copy(isStreamingMultiLogs = next) }
        if (!next) return
        multiLogsStreamJob = viewModelScope.launch {
            while (_uiState.value.showMultiLogsDialog && _uiState.value.isStreamingMultiLogs) {
                val selected = _uiState.value.multiLogsSelectedIds
                if (selected.isNotEmpty()) {
                    val svcMap = _uiState.value.services.associateBy { it.id }
                    val combined = mutableListOf<String>()
                    selected.forEach { id ->
                        val name = svcMap[id]?.name ?: id
                        repository.fetchServiceLogs(id, tail = 60).onSuccess { lines ->
                            lines.forEach { line -> combined.add("[$name] $line") }
                        }
                    }
                    _uiState.update { it.copy(multiLogsLines = combined) }
                }
                delay(2500L)
            }
        }
    }

    fun toggleMultiLogService(serviceId: String) {
        val current = _uiState.value.multiLogsSelectedIds
        val next = if (serviceId in current) current - serviceId else current + serviceId
        _uiState.update { it.copy(multiLogsSelectedIds = next) }
        refreshMultiLogs()
    }

    fun refreshMultiLogs() {
        val selected = _uiState.value.multiLogsSelectedIds
        if (selected.isEmpty()) {
            _uiState.update { it.copy(multiLogsLines = emptyList(), isLoadingMultiLogs = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMultiLogs = true) }
            val svcMap = _uiState.value.services.associateBy { it.id }
            val combined = mutableListOf<String>()
            selected.forEach { id ->
                val name = svcMap[id]?.name ?: id
                repository.fetchServiceLogs(id, tail = 60).onSuccess { lines ->
                    lines.forEach { line -> combined.add("[$name] $line") }
                }
            }
            _uiState.update { it.copy(multiLogsLines = combined, isLoadingMultiLogs = false) }
        }
    }

    fun pruneDockerImages() {
        if (_uiState.value.isPruning) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPruning = true) }
            repository.pruneDockerImages()
                .onSuccess { msg ->
                    _uiState.update { it.copy(isPruning = false, snackbarMessage = msg) }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isPruning = false,
                            snackbarMessage = err.message ?: "Prune failed"
                        )
                    }
                }
        }
    }

    private fun performServiceAction(
        serviceId: String,
        successVerb: String,
        optimisticStatus: ServiceStatus? = null,
        block: suspend () -> Result<ServiceInfo>
    ) {
        if (serviceId in _uiState.value.busyServiceIds) return

        viewModelScope.launch {
            _uiState.update { state ->
                val updatedServices = if (optimisticStatus != null) {
                    state.services.map { if (it.id == serviceId) it.copy(status = optimisticStatus) else it }
                } else {
                    state.services
                }
                state.copy(
                    services = updatedServices,
                    busyServiceIds = state.busyServiceIds + serviceId
                )
            }

            block()
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(
                            services = state.services.map { if (it.id == serviceId) updated else it },
                            busyServiceIds = state.busyServiceIds - serviceId,
                            snackbarMessage = "$successVerb ${updated.name}"
                        )
                    }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            busyServiceIds = state.busyServiceIds - serviceId,
                            snackbarMessage = err.message ?: "Action failed"
                        )
                    }
                    refresh()
                }
        }
    }

    fun selectService(serviceId: String) {
        _uiState.update {
            it.copy(
                selectedServiceId = serviceId,
                inspectInfo = null,
                detailBackupInfo = null,
                isLoadingInspect = true
            )
        }
        viewModelScope.launch {
            val inspectDeferred = async { repository.inspectService(serviceId) }
            val backupDeferred = async { repository.fetchBackupInfo(serviceId) }
            val inspectRes = inspectDeferred.await()
            val backupInfo = backupDeferred.await().getOrNull()
            inspectRes
                .onSuccess { info ->
                    _uiState.update {
                        if (it.selectedServiceId == serviceId) {
                            it.copy(
                                inspectInfo = info,
                                detailBackupInfo = backupInfo,
                                isLoadingInspect = false
                            )
                        } else {
                            it
                        }
                    }
                }
                .onFailure {
                    _uiState.update {
                        if (it.selectedServiceId == serviceId) {
                            it.copy(
                                detailBackupInfo = backupInfo,
                                isLoadingInspect = false
                            )
                        } else {
                            it
                        }
                    }
                }
        }
    }

    fun dismissServiceDetail() {
        _uiState.update { it.copy(selectedServiceId = null, inspectInfo = null, isLoadingInspect = false) }
    }

    fun setFilter(filter: ServiceFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(sortOrder: io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder) {
        val updatedCfg = currentConfig.copy(sortOrder = sortOrder)
        currentConfig = updatedCfg
        configStore?.save(updatedCfg)
        _uiState.update { it.copy(serverConfig = updatedCfg) }
    }

    fun togglePinService(serviceId: String) {
        val existing = currentConfig.pinnedServiceIds.toMutableList()
        if (serviceId in existing) {
            existing.remove(serviceId)
        } else {
            existing.add(serviceId)
        }
        val updatedCfg = currentConfig.copy(pinnedServiceIds = existing)
        currentConfig = updatedCfg
        configStore?.save(updatedCfg)
        _uiState.update { it.copy(serverConfig = updatedCfg) }
    }

    fun movePinnedService(serviceId: String, delta: Int) {
        val existing = currentConfig.pinnedServiceIds.toMutableList()
        val idx = existing.indexOf(serviceId)
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, existing.lastIndex)
        if (newIdx == idx) return
        existing.removeAt(idx)
        existing.add(newIdx, serviceId)
        val updatedCfg = currentConfig.copy(pinnedServiceIds = existing)
        currentConfig = updatedCfg
        configStore?.save(updatedCfg)
        _uiState.update { it.copy(serverConfig = updatedCfg) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun openDiskCleanupPreview() {
        if (_uiState.value.isLoadingDiskCleanup) return
        _uiState.update { it.copy(showDiskCleanupDialog = true, isLoadingDiskCleanup = true, diskCleanupPreview = null) }
        viewModelScope.launch {
            repository.fetchDiskCleanupPreview()
                .onSuccess { preview ->
                    _uiState.update { it.copy(isLoadingDiskCleanup = false, diskCleanupPreview = preview) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDiskCleanup = false,
                            showDiskCleanupDialog = false,
                            snackbarMessage = err.message ?: "Failed to inspect disk cleanup items"
                        )
                    }
                }
        }
    }

    fun dismissDiskCleanup() {
        _uiState.update { it.copy(showDiskCleanupDialog = false, diskCleanupPreview = null) }
    }

    fun executeDiskCleanup(itemIds: List<String>) {
        if (itemIds.isEmpty() || _uiState.value.isExecutingDiskCleanup) return
        _uiState.update { it.copy(isExecutingDiskCleanup = true) }
        viewModelScope.launch {
            val startRes = repository.startDiskCleanupJob(itemIds)
            if (startRes.isSuccess) {
                val jobId = startRes.getOrThrow()
                _uiState.update {
                    it.copy(
                        isExecutingDiskCleanup = false,
                        showDiskCleanupDialog = false,
                        diskCleanupPreview = null,
                        activeOperationJob = io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
                            id = jobId,
                            kind = "cleanup",
                            target = "Disk Cleanup",
                            status = "running",
                            step = 0,
                            steps = listOf("Prepare cleanup", "Prune selected items", "Vacuum logs/backups", "Refresh disk metrics"),
                            detail = "Starting cleanup..."
                        )
                    )
                }
                streamAndTrackJob(
                    jobId = jobId,
                    onDone = {
                        refresh()
                        refreshDockerResources()
                    }
                )
            } else {
                repository.executeDiskCleanup(itemIds)
                    .onSuccess { msg ->
                        _uiState.update {
                            it.copy(
                                isExecutingDiskCleanup = false,
                                showDiskCleanupDialog = false,
                                diskCleanupPreview = null,
                                snackbarMessage = msg
                            )
                        }
                        refresh()
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(
                                isExecutingDiskCleanup = false,
                                snackbarMessage = err.message ?: "Disk cleanup failed"
                            )
                        }
                    }
            }
        }
    }

    fun checkDockerUpdates() {
        if (_uiState.value.isCheckingDockerUpdates) return
        _uiState.update { it.copy(isCheckingDockerUpdates = true) }
        viewModelScope.launch {
            repository.checkDockerUpdates()
                .onSuccess { msg ->
                    _uiState.update { it.copy(isCheckingDockerUpdates = false, snackbarMessage = msg) }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isCheckingDockerUpdates = false,
                            snackbarMessage = err.message ?: "Failed to check image updates"
                        )
                    }
                }
        }
    }

    fun muteAlertsForHours(hours: Int) {
        val ctx = appContext
        val until = if (hours <= 0) 0L else System.currentTimeMillis() + hours * 3_600_000L
        if (ctx != null) {
            io.github.mgs1994.nodevigil.notifications.AlertPreferences.muteForHours(ctx, hours)
        }
        val msg = if (hours <= 0) "Alerts unmuted" else "Alerts muted for ${hours}h"
        _uiState.update {
            it.copy(
                alertsMutedUntilMs = until,
                activeAlertBanner = if (hours > 0) null else it.activeAlertBanner,
                snackbarMessage = msg
            )
        }
    }

    fun setBackgroundAlerts(enabled: Boolean, intervalMinutes: Long) {
        val ctx = appContext
        if (ctx != null) {
            io.github.mgs1994.nodevigil.notifications.AlertPreferences.setBackgroundAlertsEnabled(ctx, enabled)
            io.github.mgs1994.nodevigil.notifications.AlertPreferences.setIntervalMinutes(ctx, intervalMinutes)
            io.github.mgs1994.nodevigil.notifications.BackgroundHealthWorker.syncSchedule(ctx)
        }
        _uiState.update {
            it.copy(
                backgroundAlertsEnabled = enabled,
                backgroundIntervalMinutes = intervalMinutes.coerceAtLeast(15L),
                snackbarMessage = if (enabled) "Background health checks enabled (every ${intervalMinutes}m)" else "Background health checks disabled"
            )
        }
    }

    fun setSshBackgroundAlerts(enabled: Boolean) {
        val ctx = appContext
        if (ctx != null) {
            io.github.mgs1994.nodevigil.notifications.AlertPreferences.setSshBackgroundAlertsEnabled(ctx, enabled)
            io.github.mgs1994.nodevigil.notifications.BackgroundHealthWorker.syncSchedule(ctx)
        }
        _uiState.update {
            it.copy(
                sshBackgroundAlertsEnabled = enabled,
                snackbarMessage = if (enabled) "SSH background health checks enabled" else "SSH background health checks disabled"
            )
        }
    }

    fun triggerTestBackgroundAlert() {
        val ctx = appContext
        if (ctx != null) {
            io.github.mgs1994.nodevigil.notifications.BackgroundHealthWorker.runImmediateCheckAndNotifyTest(ctx)
            _uiState.update { it.copy(snackbarMessage = "Test notification sent & background check triggered") }
        }
    }

    fun refreshIncidents() {
        val dao = incidentDao ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val list = runCatching { dao.getRecent(50) }.getOrDefault(emptyList())
            _uiState.update { it.copy(incidents = list) }
        }
    }

    fun clearIncidents() {
        val dao = incidentDao ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.clearAll() }
            _uiState.update { it.copy(incidents = emptyList(), snackbarMessage = "Incident timeline cleared") }
        }
    }

    fun trustChangedSshHostKey() {
        val mismatch = _uiState.value.pendingSshHostKeyChange ?: return
        val ctx = appContext ?: return
        io.github.mgs1994.nodevigil.data.repository.SshHostKeyStore(ctx)
            .trustHostKey(mismatch.hostPort, mismatch.actualFingerprint)
        _uiState.update { it.copy(pendingSshHostKeyChange = null, connectionError = null) }
        refresh()
    }

    fun dismissSshHostKeyChange() {
        _uiState.update { it.copy(pendingSshHostKeyChange = null) }
    }

    fun trustChangedTlsCert() {
        val mismatch = _uiState.value.pendingTlsCertChange ?: return
        val ctx = appContext ?: return
        io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore(ctx)
            .trustCert(mismatch.hostPort, mismatch.actualFingerprint)
        _uiState.update { it.copy(pendingTlsCertChange = null, connectionError = null) }
        refresh()
    }

    fun dismissTlsCertChange() {
        _uiState.update { it.copy(pendingTlsCertChange = null) }
    }

    fun openComposeEditor(project: String) {
        _uiState.update {
            it.copy(
                composeEditorProject = project,
                composeEditorInfo = null,
                composeEnvInfo = null,
                isLoadingCompose = true
            )
        }
        viewModelScope.launch {
            repository.fetchComposeFile(project)
                .onSuccess { info ->
                    _uiState.update { it.copy(composeEditorInfo = info, isLoadingCompose = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingCompose = false,
                            snackbarMessage = err.message ?: "Failed to load compose file"
                        )
                    }
                }
            repository.fetchComposeEnvFile(project)
                .onSuccess { env ->
                    _uiState.update { it.copy(composeEnvInfo = env) }
                }
        }
    }

    fun saveComposeEnvFile(content: String) {
        val project = _uiState.value.composeEditorProject ?: return
        if (_uiState.value.isSavingComposeEnv) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingComposeEnv = true) }
            repository.saveComposeEnvFile(project, content)
                .onSuccess { msg ->
                    _uiState.update {
                        it.copy(
                            isSavingComposeEnv = false,
                            composeEnvInfo = it.composeEnvInfo?.copy(content = content, exists = true),
                            snackbarMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingComposeEnv = false,
                            snackbarMessage = err.message ?: "Failed to save .env"
                        )
                    }
                }
        }
    }

    fun testConnectionDiagnostics() {
        if (_uiState.value.isTestingConnection) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true) }
            repository.testConnectionDiagnostics()
                .onSuccess { res ->
                    _uiState.update { it.copy(isTestingConnection = false, connectionTestResult = res) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isTestingConnection = false,
                            snackbarMessage = err.message ?: "Connection test failed"
                        )
                    }
                }
        }
    }

    fun testWebhook(url: String?, type: String?) {
        if (_uiState.value.isTestingWebhook) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingWebhook = true) }
            repository.testWebhook(url, type)
                .onSuccess { msg ->
                    _uiState.update { it.copy(isTestingWebhook = false, snackbarMessage = msg) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isTestingWebhook = false,
                            snackbarMessage = err.message ?: "Webhook test failed"
                        )
                    }
                }
        }
    }

    fun saveBackupSchedule(enabled: Boolean, intervalHours: Int) {
        if (_uiState.value.isSavingBackupSchedule) return
        val pinned = currentConfig.pinnedServiceIds.toList()
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingBackupSchedule = true) }
            repository.saveBackupSchedule(enabled, intervalHours, pinned)
                .onSuccess { sched ->
                    _uiState.update {
                        it.copy(
                            isSavingBackupSchedule = false,
                            backupSchedule = sched,
                            snackbarMessage = if (sched.enabled) {
                                "Scheduled backups enabled (${sched.services.size} pinned, every ${sched.intervalHours}h)"
                            } else {
                                "Scheduled backups disabled"
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingBackupSchedule = false,
                            snackbarMessage = err.message ?: "Failed to save backup schedule"
                        )
                    }
                }
        }
    }

    fun openMultiServerGrid() {
        _uiState.update { it.copy(showMultiServerGrid = true) }
        refreshMultiServerGrid()
    }

    fun dismissMultiServerGrid() {
        _uiState.update { it.copy(showMultiServerGrid = false) }
    }

    fun refreshMultiServerGrid() {
        val cfg = _uiState.value.serverConfig
        if (cfg.profiles.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMultiServer = true) }
            val results = MultiServerGridFetcher.fetchAll(cfg, repositoryFactory)
            _uiState.update { it.copy(isLoadingMultiServer = false, multiServerSummaries = results) }
        }
    }

    fun saveComposeFile(content: String, apply: Boolean) {
        val project = _uiState.value.composeEditorProject ?: return
        if (_uiState.value.isSavingCompose) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingCompose = true) }
            repository.saveComposeFile(project, content, apply)
                .onSuccess { msg ->
                    _uiState.update {
                        it.copy(
                            isSavingCompose = false,
                            composeEditorProject = null,
                            composeEditorInfo = null,
                            snackbarMessage = msg
                        )
                    }
                    if (apply) refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingCompose = false,
                            snackbarMessage = err.message ?: "Failed to save compose file"
                        )
                    }
                }
        }
    }

    fun dismissComposeEditor() {
        _uiState.update { it.copy(composeEditorProject = null, composeEditorInfo = null, isLoadingCompose = false, isSavingCompose = false) }
    }

    fun openDeployStackDialog() {
        _uiState.update {
            it.copy(
                showDeployStackDialog = true,
                deployInitialProject = "",
                deployInitialYaml = null
            )
        }
        viewModelScope.launch {
            repository.fetchUsedHostPorts().onSuccess { ports ->
                if (ports.isNotEmpty()) {
                    _uiState.update { it.copy(usedHostPorts = ports.toSet()) }
                }
            }
        }
    }

    fun dismissDeployStackDialog() {
        _uiState.update { it.copy(showDeployStackDialog = false, isDeployingStack = false) }
    }

    fun dismissOperationJob() {
        _uiState.update { it.copy(activeOperationJob = null) }
    }

    fun retryFailedOperation() {
        val job = _uiState.value.activeOperationJob ?: return
        if (job.kind == "deploy") {
            _uiState.update {
                it.copy(
                    activeOperationJob = null,
                    showDeployStackDialog = true,
                    deployInitialProject = job.target,
                    deployInitialYaml = it.lastFailedDeployYaml
                )
            }
        } else {
            val backup = _uiState.value.lastFailedOperationCreateBackup
            updateService(job.target, createBackup = backup)
        }
    }

    fun deployNewStack(project: String, content: String) {
        if (_uiState.value.isDeployingStack) return
        val trimmedProject = project.trim()
        if (trimmedProject.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Stack name is required") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDeployingStack = true, lastFailedDeployYaml = content) }
            val startRes = repository.startDeployStackJob(trimmedProject, content)
            if (startRes.isSuccess) {
                val jobId = startRes.getOrThrow()
                _uiState.update {
                    it.copy(
                        isDeployingStack = false,
                        showDeployStackDialog = false,
                        activeOperationJob = io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
                            id = jobId,
                            kind = "deploy",
                            target = trimmedProject,
                            status = "running",
                            step = 0,
                            steps = listOf("Validate policy & YAML", "Pull images", "Start stack", "Verify containers"),
                            detail = "Checking security policy & YAML syntax..."
                        )
                    )
                }
                streamAndTrackJob(
                    jobId = jobId,
                    onDone = { refresh() }
                )
            } else {
                val err = startRes.exceptionOrNull()
                val msg = err?.message ?: ""
                if ("Not found" in msg || err is UnsupportedOperationException) {
                    repository.deployNewStack(trimmedProject, content)
                        .onSuccess { resMsg ->
                            _uiState.update {
                                it.copy(
                                    isDeployingStack = false,
                                    showDeployStackDialog = false,
                                    snackbarMessage = resMsg
                                )
                            }
                            refresh()
                        }
                        .onFailure { deployErr ->
                            _uiState.update {
                                it.copy(
                                    isDeployingStack = false,
                                    snackbarMessage = deployErr.message ?: "Failed to deploy stack"
                                )
                            }
                        }
                } else {
                    _uiState.update {
                        it.copy(
                            isDeployingStack = false,
                            snackbarMessage = msg.ifBlank { "Failed to start stack deployment" }
                        )
                    }
                }
            }
        }
    }

    fun rotateAgentToken() {
        if (_uiState.value.isRotatingToken) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRotatingToken = true) }
            repository.rotateAgentToken()
                .onSuccess { newToken ->
                    val updatedProfiles = currentConfig.profiles.map { prof ->
                        if (prof.id == currentConfig.activeProfileId) prof.copy(authToken = newToken) else prof
                    }
                    val updated = currentConfig.copy(authToken = newToken, profiles = updatedProfiles)
                    saveServerConfig(updated)
                    _uiState.update {
                        it.copy(
                            isRotatingToken = false,
                            snackbarMessage = "Bearer token rotated & saved securely"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRotatingToken = false,
                            snackbarMessage = err.message ?: "Token rotation failed"
                        )
                    }
                }
        }
    }

    fun requestRemoveService(serviceId: String) {
        val svc = _uiState.value.services.find { it.id == serviceId }
        val deps = ServerMonitorHelpers.resolveCascadeDependents(serviceId, _uiState.value.services)
        _uiState.update {
            it.copy(
                pendingDangerousAction = DangerousActionPreview.RemoveContainer(
                    serviceId = serviceId,
                    serviceName = svc?.name ?: serviceId,
                    dependents = deps
                )
            )
        }
    }

    fun requestDeleteImage(imageId: String, label: String) {
        _uiState.update {
            it.copy(pendingDangerousAction = DangerousActionPreview.DeleteDockerImage(imageId, label))
        }
    }

    fun requestDeleteVolume(volumeName: String) {
        _uiState.update {
            it.copy(pendingDangerousAction = DangerousActionPreview.DeleteDockerVolume(volumeName))
        }
    }

    fun requestDeleteNetwork(networkId: String, label: String) {
        _uiState.update {
            it.copy(pendingDangerousAction = DangerousActionPreview.DeleteDockerNetwork(networkId, label))
        }
    }

    fun requestRestoreBackup(serviceId: String, backupFilename: String? = null) {
        val svcName = _uiState.value.services.find { it.id == serviceId }?.name ?: serviceId
        val info = _uiState.value.detailBackupInfo
        val selectedEntry = info?.backups?.find { it.filename == backupFilename }
        _uiState.update {
            it.copy(
                pendingDangerousAction = DangerousActionPreview.RestoreServiceBackup(
                    serviceId = serviceId,
                    serviceName = svcName,
                    configPath = info?.configPath ?: "/config",
                    timestamp = selectedEntry?.timestamp ?: info?.backupTimestamp,
                    sizeMb = selectedEntry?.sizeMb ?: info?.backupSizeMb ?: 0f,
                    verified = selectedEntry?.verified ?: info?.verified ?: false,
                    fileCount = selectedEntry?.fileCount ?: info?.backupFileCount ?: 0,
                    backupFilename = backupFilename
                )
            )
        }
    }

    fun dismissDangerousAction() {
        _uiState.update { it.copy(pendingDangerousAction = null) }
    }

    fun confirmDangerousAction() {
        val action = _uiState.value.pendingDangerousAction ?: return
        _uiState.update { it.copy(pendingDangerousAction = null) }
        when (action) {
            is DangerousActionPreview.RemoveContainer -> removeService(action.serviceId)
            is DangerousActionPreview.DeleteDockerImage -> deleteDockerImage(action.imageId)
            is DangerousActionPreview.DeleteDockerVolume -> deleteDockerVolume(action.volumeName)
            is DangerousActionPreview.DeleteDockerNetwork -> deleteDockerNetwork(action.networkId)
            is DangerousActionPreview.RestoreServiceBackup -> restoreServiceBackup(action.serviceId, action.backupFilename)
        }
    }

    fun wakeServer() {
        val mac = currentConfig.wolMac.trim()
        if (mac.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "Set a WoL MAC address in Server Settings first") }
            return
        }
        if (_uiState.value.isWakingServer) return
        _uiState.update { it.copy(isWakingServer = true) }
        viewModelScope.launch {
            io.github.mgs1994.nodevigil.data.repository.WakeOnLanHelper
                .sendMagicPacket(mac, currentConfig.wolBroadcast)
                .onSuccess { msg ->
                    _uiState.update { it.copy(isWakingServer = false, snackbarMessage = "$msg. Waiting for boot...") }
                    delay(4_000L)
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isWakingServer = false, snackbarMessage = err.message ?: "Wake-on-LAN failed") }
                }
        }
    }

    fun wakeProfile(profile: io.github.mgs1994.nodevigil.data.repository.ServerProfile) {
        val mac = profile.wolMac.trim()
        if (mac.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "No WoL MAC saved for ${profile.name}") }
            return
        }
        viewModelScope.launch {
            io.github.mgs1994.nodevigil.data.repository.WakeOnLanHelper
                .sendMagicPacket(mac, profile.wolBroadcast.ifBlank { "255.255.255.255" })
                .onSuccess { msg -> _uiState.update { it.copy(snackbarMessage = "Sent Wake packet to ${profile.name}: $msg") } }
                .onFailure { err -> _uiState.update { it.copy(snackbarMessage = "Wake failed: ${err.message}") } }
        }
    }

    fun scanTopDiskFolders() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTopDisk = true) }
            repository.fetchTopDiskFolders()
                .onSuccess { list -> _uiState.update { it.copy(topDiskFolders = list, isLoadingTopDisk = false) } }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingTopDisk = false, snackbarMessage = "Disk scan failed: ${err.message}") }
                }
        }
    }

    fun updateServiceLimits(serviceId: String, memoryLimitMb: Int?, restartPolicy: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyServiceIds = it.busyServiceIds + serviceId) }
            repository.updateServiceLimits(serviceId, memoryLimitMb, restartPolicy)
                .onSuccess { msg ->
                    _uiState.update { it.copy(busyServiceIds = it.busyServiceIds - serviceId, snackbarMessage = msg) }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            busyServiceIds = it.busyServiceIds - serviceId,
                            snackbarMessage = "Limits update failed: ${err.message}"
                        )
                    }
                }
        }
    }

    fun controlComposeStack(project: String, action: String) {
        if (project in _uiState.value.stackBusyProjects) return
        _uiState.update { it.copy(stackBusyProjects = it.stackBusyProjects + project) }
        viewModelScope.launch {
            repository.controlComposeStack(project, action)
                .onSuccess { msg ->
                    _uiState.update {
                        it.copy(
                            stackBusyProjects = it.stackBusyProjects - project,
                            snackbarMessage = msg
                        )
                    }
                    refresh()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            stackBusyProjects = it.stackBusyProjects - project,
                            snackbarMessage = err.message ?: "Stack $action failed"
                        )
                    }
                }
        }
    }

    fun controlSystemdUnit(unit: String, action: String) {
        viewModelScope.launch {
            repository.controlSystemdUnit(unit, action)
                .onSuccess { msg ->
                    _uiState.update { it.copy(snackbarMessage = msg) }
                    refreshHostTools()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Systemd $action failed") }
                }
        }
    }

    fun openSystemdLogs(unit: String) {
        _uiState.update { it.copy(logsServiceId = "systemd:$unit", fullLogs = emptyList(), isLoadingLogs = true) }
        viewModelScope.launch {
            repository.fetchSystemdLogs(unit, tail = 150)
                .onSuccess { lines ->
                    _uiState.update { it.copy(fullLogs = lines, isLoadingLogs = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingLogs = false, snackbarMessage = err.message ?: "Failed to load journal") }
                }
        }
    }

    fun runQuickHostCommand(command: String) {
        if (_uiState.value.isRunningQuickHostCmd) return
        _uiState.update { it.copy(isRunningQuickHostCmd = true, quickHostOutput = null) }
        viewModelScope.launch {
            repository.runHostQuickCommand(command)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isRunningQuickHostCmd = false,
                            quickHostOutput = "[exit ${res.exitCode}]\n${res.output}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRunningQuickHostCmd = false,
                            quickHostOutput = "Error: ${err.message ?: "command failed"}"
                        )
                    }
                }
        }
    }

    fun clearQuickHostOutput() {
        _uiState.update { it.copy(quickHostOutput = null) }
    }

    fun exportProfilesJson(): String = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.exportJson(currentConfig)

    fun importProfilesJson(rawJson: String) {
        runCatching {
            val imported = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.importJson(rawJson, currentConfig)
            saveServerConfig(imported)
        }.onFailure { err ->
            _uiState.update { it.copy(snackbarMessage = "Import failed: ${err.message}") }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    val db = MetricsHistoryDatabase.getInstance(appContext)
                    return ServerMonitorViewModel(
                        configStore = SharedPrefsServerConfigStore(appContext),
                        metricsHistoryDao = db.metricsHistoryDao(),
                        incidentDao = db.incidentDao(),
                        alertNotifier = AndroidServerAlertNotifier(appContext),
                        appContext = appContext,
                        onWidgetSync = { snapshot ->
                            val latestCfg = SharedPrefsServerConfigStore(appContext).load()
                            NodeVigilWidgetProvider.saveSnapshotAndRefresh(
                                context = appContext,
                                snapshot = snapshot,
                                pinnedIds = latestCfg.pinnedServiceIds
                            )
                        }
                    ) as T
                }
            }
    }
}
