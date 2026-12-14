package io.github.mgs1994.nodevigil.ui

import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.model.resolveWebUiUrl
import io.github.mgs1994.nodevigil.data.repository.FakeServerRepository
import io.github.mgs1994.nodevigil.data.repository.ServerConfig
import io.github.mgs1994.nodevigil.data.repository.ServerConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ServerMonitorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class InMemoryConfigStore(
        initial: ServerConfig = ServerConfig()
    ) : ServerConfigStore {
        var stored: ServerConfig = initial
        override fun load(): ServerConfig = stored
        override fun save(config: ServerConfig) {
            stored = config
        }
    }

    private fun createViewModel(store: ServerConfigStore = InMemoryConfigStore()): ServerMonitorViewModel {
        return ServerMonitorViewModel(
            configStore = store,
            metricsHistoryDao = null,
            alertNotifier = null,
            onWidgetSync = null,
            autoRefreshIntervalMs = 0L,
            repositoryFactory = { FakeServerRepository(simulatedLatencyMs = 0L) }
        )
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialLoad_populatesServerAndServicesAndHistory() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.server)
        assertEquals(9, state.services.size)
        assertEquals(1, state.cpuHistory.size)
        assertEquals(1, state.memoryHistory.size)
    }

    @Test
    fun pauseAndStartService_updatesStatus() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.pauseService("nginx")
        advanceUntilIdle()
        assertEquals(
            ServiceStatus.PAUSED,
            vm.uiState.value.services.first { it.id == "nginx" }.status
        )

        vm.startService("nginx")
        advanceUntilIdle()
        assertEquals(
            ServiceStatus.RUNNING,
            vm.uiState.value.services.first { it.id == "nginx" }.status
        )
    }

    @Test
    fun restartService_resetsUptime() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.restartService("nginx")
        advanceUntilIdle()
        val nginx = vm.uiState.value.services.first { it.id == "nginx" }
        assertEquals(ServiceStatus.RUNNING, nginx.status)
        assertEquals("0m", nginx.uptime)
    }

    @Test
    fun updateService_bumpsVersionAndClearsUpdateFlag() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.updateService("nginx")
        advanceUntilIdle()

        val nginx = vm.uiState.value.services.first { it.id == "nginx" }
        assertEquals("1.27.3", nginx.currentVersion)
        assertNull(nginx.availableUpdateVersion)
        assertFalse(nginx.hasUpdate)
    }

    @Test
    fun updateAllServices_updatesAllOutdatedServices() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.updatableCount)

        vm.updateAllServices()
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.updatableCount)
        assertFalse(vm.uiState.value.isUpdatingAll)
    }

    @Test
    fun openHostTools_loadsProcessesAndToolsInfo() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.openHostTools()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.showHostToolsSheet)
        assertTrue(vm.uiState.value.hostProcesses.isNotEmpty())
        assertNotNull(vm.uiState.value.hostToolsInfo)
        vm.dismissHostTools()
        assertFalse(vm.uiState.value.showHostToolsSheet)
    }

    @Test
    fun filterUpdates_returnsOnlyServicesWithUpdates() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.setFilter(ServiceFilter.UPDATES)
        val filtered = vm.uiState.value.filteredServices
        assertEquals(3, filtered.size)
        assertEquals(setOf("jellyfin", "mariadb_server", "nginx"), filtered.map { it.id }.toSet())
    }

    @Test
    fun openFullLogs_loadsServiceLogs() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.openFullLogs("pihole")
        advanceUntilIdle()

        assertEquals("pihole", vm.uiState.value.logsServiceId)
        assertTrue(vm.uiState.value.fullLogs.isNotEmpty())
        vm.dismissFullLogs()
        assertNull(vm.uiState.value.logsServiceId)
    }

    @Test
    fun pruneDockerImages_updatesSnackbar() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.pruneDockerImages()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.snackbarMessage?.contains("reclaimed") == true)
    }

    @Test
    fun selectHistoryRange_loadsHistoricalMetrics() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.selectHistoryRange(HistoryRange.TWENTY_FOUR_HOURS)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(HistoryRange.TWENTY_FOUR_HOURS, state.selectedHistoryRange)
        assertTrue(state.displayedCpuHistory.size > 1)
        assertTrue(state.displayedMemoryHistory.size > 1)
    }

    @Test
    fun selectService_loadsContainerInspectInfo() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.selectService("jellyfin")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("jellyfin", state.selectedServiceId)
        assertNotNull(state.inspectInfo)
        assertTrue(state.inspectInfo!!.mounts.isNotEmpty())
        assertTrue(state.inspectInfo!!.env.any { it.key == "API_TOKEN" && it.value == "••••••" })
        vm.dismissServiceDetail()
        assertNull(vm.uiState.value.inspectInfo)
    }

    @Test
    fun stopService_updatesStatusToStoppedAndZeroesMetrics() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.stopService("jellyfin")
        advanceUntilIdle()

        val jellyfin = vm.uiState.value.services.first { it.id == "jellyfin" }
        assertEquals(ServiceStatus.STOPPED, jellyfin.status)
        assertEquals(0f, jellyfin.cpuPercent)
        assertEquals(0, jellyfin.memoryMb)
        assertEquals("Stopped", jellyfin.uptime)
        assertTrue(vm.uiState.value.server?.disks?.isNotEmpty() == true)
    }

    @Test
    fun jellyfinWebUi_uses8097InsteadOf7359() {
        val svc = ServiceInfo(
            id = "jellyfin",
            name = "jellyfin",
            description = "Media server",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            port = 7359,
            pid = 123,
            cpuPercent = 1.0f,
            memoryMb = 100,
            uptime = "1h"
        )
        assertEquals("http://192.168.1.7:8097", svc.resolveWebUiUrl("http://192.168.1.7:8085"))
        val pihole = svc.copy(id = "pihole", name = "pihole", port = 53)
        val sonarr = svc.copy(id = "sonarr", name = "sonarr", port = 80)
        val prowlarr = svc.copy(id = "prowlarr", name = "prowlarr", port = null)
        assertEquals("http://192.168.1.7:8800/admin", pihole.resolveWebUiUrl("http://192.168.1.7:8085"))
        assertEquals("http://192.168.1.7:8989", sonarr.resolveWebUiUrl("http://192.168.1.7:8085"))
        assertEquals("http://192.168.1.7:9696", prowlarr.resolveWebUiUrl("http://192.168.1.7:8085"))
    }

    @Test
    fun appUpdater_versionComparisonWorks() {
        assertTrue(io.github.mgs1994.nodevigil.data.updater.AppUpdater.isVersionNewer("1.4.0", "1.3.0"))
        assertFalse(io.github.mgs1994.nodevigil.data.updater.AppUpdater.isVersionNewer("1.3.0", "1.3.0"))
        assertFalse(io.github.mgs1994.nodevigil.data.updater.AppUpdater.isVersionNewer("1.2.0", "1.3.0"))
    }

    @Test
    fun requestUpdateService_opensBackupPromptAndConfirms() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.requestUpdateService("jellyfin")
        advanceUntilIdle()

        assertEquals("jellyfin", vm.uiState.value.pendingBackupServiceId)
        assertNotNull(vm.uiState.value.pendingBackupInfo)

        vm.confirmUpdateWithBackup(createBackup = true)
        advanceUntilIdle()

        assertNull(vm.uiState.value.pendingBackupServiceId)
        val jellyfin = vm.uiState.value.services.first { it.id == "jellyfin" }
        assertNull(jellyfin.availableUpdateVersion)
    }

    @Test
    fun pinAndSortServices_reordersFilteredServices() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.togglePinService("jellyfin")
        vm.togglePinService("sonarr")
        vm.movePinnedService("sonarr", -1)

        val ordered = vm.uiState.value.filteredServices
        assertEquals("sonarr", ordered[0].id)
        assertEquals("jellyfin", ordered[1].id)

        vm.setSortOrder(io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder.MEMORY_DESC)
        val byMem = vm.uiState.value.filteredServices
        assertTrue(byMem[0].memoryMb >= byMem[1].memoryMb)
    }

    @Test
    fun execAndDockerResources_workInViewModel() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.execInService("jellyfin", "ls -la")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.execOutput?.contains("ls -la") == true)

        vm.openDockerResources()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.dockerResources)
        assertTrue(vm.uiState.value.dockerResources!!.images.isNotEmpty())

        vm.updateServerAgent()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isUpdatingAgent)
    }

    @Test
    fun saveServerConfig_persistsAndClosesSheet() = runTest {
        val store = InMemoryConfigStore()
        val vm = createViewModel(store)
        advanceUntilIdle()

        vm.openConfigSheet()
        val newConfig = ServerConfig(
            baseUrl = "http://192.168.1.99:8085",
            fallbackUrl = "http://100.64.0.10:8085",
            authToken = "secret-token",
            useDemoMode = false,
            refreshIntervalSec = 10
        )
        vm.saveServerConfig(newConfig)
        advanceUntilIdle()

        assertEquals(newConfig, store.stored)
        assertEquals("http://100.64.0.10:8085", vm.uiState.value.serverConfig.normalizedFallbackUrl)
        assertEquals(newConfig, vm.uiState.value.serverConfig)
        assertFalse(vm.uiState.value.showConfigSheet)
    }

    @Test
    fun lifecycleForegroundToggle_runsCleanly() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()
        vm.setForegroundActive(false)
        vm.setForegroundActive(true)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.server)
    }

    @Test
    fun toggleComposeGrouping_flipsFlag() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.groupByCompose)
        vm.toggleComposeGrouping()
        assertTrue(vm.uiState.value.groupByCompose)
        vm.toggleComposeGrouping()
        assertFalse(vm.uiState.value.groupByCompose)
    }

    @Test
    fun muteAlertsForHours_updatesMutedUntilAndUnmutes() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()
        vm.muteAlertsForHours(4)
        assertTrue(vm.uiState.value.alertsMutedUntilMs > System.currentTimeMillis())
        vm.muteAlertsForHours(0)
        assertEquals(0L, vm.uiState.value.alertsMutedUntilMs)
    }

    @Test
    fun helpers_resolveCascadeAndAlerts_coverCpuRamOomAndUnhealthy() {
        val parent = io.github.mgs1994.nodevigil.data.model.ServiceInfo(
            id = "gluetun",
            name = "gluetun",
            description = "qmcgaw/gluetun",
            status = ServiceStatus.RUNNING,
            currentVersion = "latest",
            port = null,
            pid = null,
            cpuPercent = 1f,
            memoryMb = 64,
            composeProject = "media",
            uptime = "Up 2h"
        )
        val child = parent.copy(
            id = "qbittorrent",
            name = "qbittorrent",
            networkParent = "gluetun",
            oomKilled = true,
            exitCode = 137,
            healthNote = "unhealthy"
        )
        val deps = ServerMonitorHelpers.resolveCascadeDependents("gluetun", listOf(parent, child))
        assertEquals(listOf("qbittorrent"), deps)

        val grouped = ServerMonitorHelpers.groupServicesByCompose(listOf(parent, child))
        assertEquals(2, grouped["media"]?.size)

        val server = io.github.mgs1994.nodevigil.data.model.ServerStatus(
            name = "homelab",
            host = "192.168.1.7",
            osInfo = "Linux",
            uptime = "1d",
            health = io.github.mgs1994.nodevigil.data.model.ServerHealth.ONLINE,
            cpuUsagePercent = 95f,
            memoryUsedGb = 15f,
            memoryTotalGb = 16f,
            diskUsedGb = 90f,
            diskTotalGb = 100f,
            diskFreeGb = 10f,
            networkInMbps = 1f,
            networkOutMbps = 1f,
            lastUpdatedEpochMs = 0L
        )
        val eval = ServerMonitorHelpers.evaluateSnapshotAlerts(
            snapshot = io.github.mgs1994.nodevigil.data.model.ServerSnapshot(server, listOf(parent, child)),
            previousStatuses = emptyMap(),
            includeTransitionCheck = false
        )
        val keys = eval.events.map { it.key }.toSet()
        assertTrue("cpu_high" in keys)
        assertTrue("mem_high" in keys)
        assertTrue("disk_high" in keys)
        assertTrue("svc_qbittorrent" in keys)
        assertTrue("unhealthy_qbittorrent" in keys)
    }

    @Test
    fun wolValidation_rejectsInvalidMacAddress() = runTest {
        val bad = io.github.mgs1994.nodevigil.data.repository.WakeOnLanHelper.sendMagicPacket("invalid-mac")
        assertTrue(bad.isFailure)
        val cfg = ServerConfig(
            baseUrl = "http://192.168.1.7:8085",
            wolMac = "AA:BB:CC:DD:EE:FF",
            biometricSafeMode = true
        )
        assertEquals("AA:BB:CC:DD:EE:FF", cfg.wolMac)
        assertTrue(cfg.biometricSafeMode)
    }

    @Test
    fun cleartextGuard_allowsLanAndTailscaleOnly() {
        val repo = io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("192.168.1.7"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("10.0.0.5"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("172.16.10.2"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("100.64.0.10"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("homelab.ts.net"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("nas.local"))
        assertTrue(repo.isPrivateOrLocalCleartextAllowed("localhost"))

        assertFalse(repo.isPrivateOrLocalCleartextAllowed("example.com"))
        assertFalse(repo.isPrivateOrLocalCleartextAllowed("8.8.8.8"))
        assertFalse(repo.isPrivateOrLocalCleartextAllowed("172.32.0.1"))
        assertFalse(repo.isPrivateOrLocalCleartextAllowed("100.128.0.1"))
    }
}
