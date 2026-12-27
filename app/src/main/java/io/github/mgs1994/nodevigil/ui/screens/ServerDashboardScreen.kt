package io.github.mgs1994.nodevigil.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import io.github.mgs1994.nodevigil.ui.components.DiskCleanupDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.model.resolveWebUiUrl
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder
import io.github.mgs1994.nodevigil.data.updater.AppUpdater
import io.github.mgs1994.nodevigil.ui.ServerMonitorViewModel
import io.github.mgs1994.nodevigil.ui.ServiceFilter
import io.github.mgs1994.nodevigil.ui.components.DockerResourcesContent
import io.github.mgs1994.nodevigil.ui.components.DockerResourcesSheet
import io.github.mgs1994.nodevigil.ui.components.HostToolsContent
import io.github.mgs1994.nodevigil.ui.components.HostToolsSheet
import io.github.mgs1994.nodevigil.ui.components.ServerConfigSheet
import io.github.mgs1994.nodevigil.ui.components.ServerOverviewCard
import io.github.mgs1994.nodevigil.ui.components.ServiceCard
import io.github.mgs1994.nodevigil.ui.components.ServiceDetailSheet
import io.github.mgs1994.nodevigil.ui.components.ServiceLogsDialog
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDashboardScreen(
    viewModel: ServerMonitorViewModel,
    initialTab: Int = 0,
    openMultiServerOnStart: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showUpdateAllConfirm by remember { mutableStateOf(false) }
    var selectedNavTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var showServerMenu by remember { mutableStateOf(false) }
    var pendingAppUpdate by remember { mutableStateOf<io.github.mgs1994.nodevigil.data.updater.AppReleaseInfo?>(null) }
    var isDownloadingAppUpdate by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(openMultiServerOnStart) {
        if (openMultiServerOnStart && uiState.serverConfig.profiles.size > 1) {
            viewModel.openMultiServerGrid()
        }
    }

    LaunchedEffect(Unit) {
        if (io.github.mgs1994.nodevigil.BuildConfig.ENABLE_SELF_UPDATE) {
            AppUpdater.markChecked(context)
            AppUpdater.checkForUpdate(context).onSuccess { info ->
                if (info.isNewer && !AppUpdater.isDismissed(context, info.latestVersion)) {
                    pendingAppUpdate = info
                }
            }
        }
    }

    val openUrl: (String) -> Unit = { url ->
        if (url.isNotBlank()) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    val openServiceTarget: (String, String?) -> Unit = { serviceId, fallbackUrl ->
        val pkg = uiState.serverConfig.customServiceApps[serviceId]?.trim().orEmpty()
        val launched = if (pkg.isNotEmpty()) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                runCatching { context.startActivity(launchIntent) }.isSuccess
            } else {
                false
            }
        } else {
            false
        }
        if (!launched && !fallbackUrl.isNullOrBlank()) {
            openUrl(fallbackUrl)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        viewModel.setForegroundActive(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.setForegroundActive(false)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(selectedNavTab) {
        when (selectedNavTab) {
            0, 3 -> if (uiState.hostToolsInfo == null && !uiState.isLoadingHostTools) {
                viewModel.refreshHostTools()
            }
            2 -> if (uiState.dockerResources == null && !uiState.isLoadingDockerResources) {
                viewModel.refreshDockerResources()
            }
        }
    }

    val activeProfileName = uiState.serverConfig.profiles
        .firstOrNull { it.id == uiState.serverConfig.activeProfileId }?.name

    val connectionLabel = when {
        uiState.serverConfig.useDemoMode -> "Demo Mode"
        uiState.serverConfig.connectionMode == ConnectionMode.SSH ->
            "SSH • ${uiState.serverConfig.sshUser}@${uiState.serverConfig.sshHost}"
        activeProfileName != null -> "$activeProfileName • ${uiState.serverConfig.normalizedBaseUrl}"
        else -> uiState.serverConfig.normalizedBaseUrl
    }

    val readOnly = uiState.server?.readOnly == true
    val execDisabled = uiState.server?.execDisabled == true

    Scaffold(
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Surface(
                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                    shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NodeVigil",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Box {
                                val dotColor = when (uiState.server?.health) {
                                    ServerHealth.ONLINE -> io.github.mgs1994.nodevigil.ui.theme.StatusColors.running
                                    ServerHealth.DEGRADED -> io.github.mgs1994.nodevigil.ui.theme.StatusColors.paused
                                    ServerHealth.OFFLINE -> io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { showServerMenu = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = connectionLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = "Switch server",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showServerMenu,
                                    onDismissRequest = { showServerMenu = false }
                                ) {
                                    uiState.serverConfig.profiles.forEach { profile ->
                                        DropdownMenuItem(
                                            text = { Text(profile.name) },
                                            onClick = {
                                                showServerMenu = false
                                                viewModel.saveServerConfig(
                                                    uiState.serverConfig.copy(
                                                        useDemoMode = false,
                                                        connectionMode = ConnectionMode.AGENT,
                                                        activeProfileId = profile.id,
                                                        baseUrl = profile.baseUrl,
                                                        fallbackUrl = profile.fallbackUrl,
                                                        authToken = profile.authToken
                                                    )
                                                )
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Demo Mode") },
                                        onClick = {
                                            showServerMenu = false
                                            viewModel.saveServerConfig(uiState.serverConfig.copy(useDemoMode = true))
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("All Servers Grid...") },
                                        onClick = {
                                            showServerMenu = false
                                            viewModel.openMultiServerGrid()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Connection Settings...") },
                                        onClick = {
                                            showServerMenu = false
                                            viewModel.openConfigSheet()
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = CircleShape
                            ) {
                                IconButton(
                                    onClick = { viewModel.openConfigSheet() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = "Server settings", modifier = Modifier.size(18.dp))
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = CircleShape
                            ) {
                                IconButton(
                                    onClick = {
                                        when (selectedNavTab) {
                                            2 -> viewModel.refreshDockerResources()
                                            3 -> viewModel.refreshHostTools()
                                            else -> viewModel.refresh()
                                        }
                                    },
                                    enabled = !uiState.isRefreshing,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                    shape = RoundedCornerShape(28.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                    ),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val navItems = listOf(
                            Triple(0, "Overview", io.github.mgs1994.nodevigil.R.drawable.ic_nav_overview),
                            Triple(1, "Services", io.github.mgs1994.nodevigil.R.drawable.ic_nav_services),
                            Triple(2, "Docker", io.github.mgs1994.nodevigil.R.drawable.ic_nav_docker),
                            Triple(3, "Host", io.github.mgs1994.nodevigil.R.drawable.ic_nav_host)
                        )
                        navItems.forEach { (idx, label, iconRes) ->
                            val selected = selectedNavTab == idx
                            val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedNavTab = idx }
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(iconRes),
                                        contentDescription = label,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = tint
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Surface(
                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                    ),
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        data.visuals.actionLabel?.let { actionLbl ->
                            TextButton(onClick = { data.performAction() }) {
                                Text(actionLbl)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (uiState.isLoading && uiState.server == null && uiState.connectionError == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (uiState.connectionError != null && uiState.server == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                ElevatedCard(
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Could not connect to server",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = uiState.connectionError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { viewModel.openConfigSheet() }) {
                                Text("Server Settings")
                            }
                            OutlinedButton(onClick = { viewModel.refresh() }) {
                                Text("Retry")
                            }
                            if (uiState.serverConfig.wolMac.isNotBlank()) {
                                FilledTonalButton(
                                    enabled = !uiState.isWakingServer,
                                    onClick = viewModel::wakeServer
                                ) {
                                    Text(if (uiState.isWakingServer) "Waking..." else "Wake (WoL)")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val filtered = remember(uiState.services, uiState.filter, uiState.searchQuery, uiState.serverConfig) {
                uiState.filteredServices
            }
            val normalizedUrl = if (uiState.serverConfig.connectionMode == ConnectionMode.SSH) {
                "http://${uiState.serverConfig.sshHost}"
            } else {
                uiState.serverConfig.normalizedBaseUrl
            }
            val listState = rememberLazyListState()
            var hostSubTab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val collapsedStacks = remember { mutableStateMapOf<String, Boolean>() }

            LaunchedEffect(listState.isScrollInProgress) {
                viewModel.setScrolling(listState.isScrollInProgress)
            }

            LaunchedEffect(uiState.activeOperationJob?.id) {
                val job = uiState.activeOperationJob ?: return@LaunchedEffect
                selectedNavTab = if (job.kind == "cleanup") 2 else 1
                listState.animateScrollToItem(0)
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = {
                    when (selectedNavTab) {
                        2 -> viewModel.refreshDockerResources()
                        3 -> viewModel.refreshHostTools()
                        else -> viewModel.refresh()
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWideScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 720
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (selectedNavTab == 0) {
                        overviewTabItems(
                            context = context,
                            uiState = uiState,
                            viewModel = viewModel,
                            readOnly = readOnly,
                            clipboard = clipboard,
                            openUrl = openUrl,
                            onNavigateTab = { selectedNavTab = it },
                            onNavigateHostSubTab = { hostSubTab = it }
                        )
                    }

                    if (selectedNavTab == 1) {
                        servicesTabItems(
                            uiState = uiState,
                            viewModel = viewModel,
                            filtered = filtered,
                            normalizedUrl = normalizedUrl,
                            readOnly = readOnly,
                            collapsedStacks = collapsedStacks,
                            openUrl = openUrl,
                            onOpenServiceTarget = openServiceTarget,
                            onRequestUpdateAll = { showUpdateAllConfirm = true },
                            isWideScreen = isWideScreen
                        )
                    }

                    if (selectedNavTab == 2) {
                        val cleanupJob = uiState.activeOperationJob?.takeIf { it.kind == "cleanup" }
                        if (cleanupJob != null) {
                            item(key = "docker_cleanup_progress") {
                                io.github.mgs1994.nodevigil.ui.components.OperationProgressCard(
                                    job = cleanupJob,
                                    onRetry = viewModel::openDiskCleanupPreview,
                                    onDismiss = viewModel::dismissOperationJob
                                )
                            }
                        }
                        item(key = "docker_tab") {
                            DockerResourcesContent(
                                resources = uiState.dockerResources,
                                isLoading = uiState.isLoadingDockerResources,
                                readOnly = readOnly,
                                onRefresh = viewModel::refreshDockerResources,
                                onOpenCleanup = viewModel::openDiskCleanupPreview,
                                onDeleteImage = { imgId ->
                                    val img = uiState.dockerResources?.images?.find { it.id == imgId }
                                    viewModel.requestDeleteImage(imgId, img?.repoTag ?: imgId)
                                },
                                onDeleteVolume = viewModel::requestDeleteVolume,
                                onDeleteNetwork = { netId ->
                                    val net = uiState.dockerResources?.networks?.find { it.id == netId }
                                    viewModel.requestDeleteNetwork(netId, net?.name ?: netId)
                                }
                            )
                        }
                    }

                    if (selectedNavTab == 3) {
                        item(key = "host_tab") {
                            HostToolsContent(
                                server = uiState.server,
                                processes = uiState.hostProcesses,
                                toolsInfo = uiState.hostToolsInfo,
                                isLoading = uiState.isLoadingHostTools,
                                onRefresh = viewModel::refreshHostTools,
                                smartDrives = uiState.smartDrives,
                                systemdUnits = uiState.systemdUnits,
                                quickOutput = uiState.quickHostOutput,
                                isRunningQuickCmd = uiState.isRunningQuickHostCmd,
                                readOnly = readOnly,
                                onControlSystemd = viewModel::controlSystemdUnit,
                                onViewSystemdLogs = viewModel::openSystemdLogs,
                                onRunQuickCommand = viewModel::runQuickHostCommand,
                                selectedTabOverride = hostSubTab,
                                onSelectTabOverride = { hostSubTab = it },
                                tailscaleStatus = uiState.tailscaleStatus,
                                topDiskFolders = uiState.topDiskFolders,
                                isLoadingTopDisk = uiState.isLoadingTopDisk,
                                onScanTopDisk = viewModel::scanTopDiskFolders,
                                onHostPower = viewModel::triggerHostPower
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.selectedService?.let { selected ->
        ServiceDetailSheet(
            service = selected,
            cpuHistory = uiState.serviceCpuHistory[selected.id].orEmpty(),
            inspectInfo = uiState.inspectInfo,
            backupInfo = uiState.detailBackupInfo,
            isLoadingInspect = uiState.isLoadingInspect,
            webUiUrl = selected.resolveWebUiUrl(
                if (uiState.serverConfig.connectionMode == ConnectionMode.SSH) {
                    "http://${uiState.serverConfig.sshHost}"
                } else {
                    uiState.serverConfig.normalizedBaseUrl
                },
                uiState.serverConfig.customServiceUrls[selected.id]
            ),
            customUrl = uiState.serverConfig.customServiceUrls[selected.id],
            onSaveCustomUrl = { url -> viewModel.setCustomServiceUrl(selected.id, url) },
            customAppPackage = uiState.serverConfig.customServiceApps[selected.id],
            onSaveCustomApp = { pkg -> viewModel.setCustomServiceApp(selected.id, pkg) },
            onRollback = { viewModel.rollbackService(selected.id) },
            onUpdateLimits = { mem, rp -> viewModel.updateServiceLimits(selected.id, mem, rp) },
            isBusy = selected.id in uiState.busyServiceIds,
            readOnly = readOnly,
            execDisabled = execDisabled,
            onDismiss = viewModel::dismissServiceDetail,
            onStart = { viewModel.startService(selected.id) },
            onPause = { viewModel.pauseService(selected.id) },
            onStop = { viewModel.stopService(selected.id) },
            onRestart = { viewModel.requestRestartService(selected.id) },
            onUpdate = { viewModel.requestUpdateService(selected.id) },
            onMajorUpgrade = { tag -> viewModel.majorUpgradeService(selected.id, tag) },
            onRestoreBackup = { fname -> viewModel.requestRestoreBackup(selected.id, fname) },
            onRemove = { backupFirst, deleteData -> viewModel.removeService(selected.id, backupFirst, deleteData) },
            execOutput = uiState.execOutput,
            isExecutingCommand = uiState.isExecutingCommand,
            onExecCommand = { cmd -> viewModel.execInService(selected.id, cmd) },
            onViewFullLogs = { viewModel.openFullLogs(selected.id) },
            onOpenWebUi = { url -> openServiceTarget(selected.id, url) }
        )
    }

    if (uiState.showHostToolsSheet) {
        HostToolsSheet(
            server = uiState.server,
            processes = uiState.hostProcesses,
            toolsInfo = uiState.hostToolsInfo,
            isLoading = uiState.isLoadingHostTools,
            onRefresh = viewModel::refreshHostTools,
            onDismiss = viewModel::dismissHostTools
        )
    }

    if (uiState.showDockerResourcesSheet) {
        DockerResourcesSheet(
            resources = uiState.dockerResources,
            isLoading = uiState.isLoadingDockerResources,
            onRefresh = viewModel::refreshDockerResources,
            onDeleteImage = viewModel::deleteDockerImage,
            onDeleteVolume = viewModel::deleteDockerVolume,
            onDeleteNetwork = viewModel::deleteDockerNetwork,
            onDismiss = viewModel::dismissDockerResources
        )
    }

    if (showUpdateAllConfirm) {
        AlertDialog(
            onDismissRequest = { showUpdateAllConfirm = false },
            title = { Text("Update ${uiState.updatableCount} Services?") },
            text = { Text("This will sequentially pull and recreate all containers with available updates.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUpdateAllConfirm = false
                        viewModel.updateAllServices()
                    }
                ) {
                    Text("Update All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateAllConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (uiState.showDiskCleanupDialog) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        DiskCleanupDialog(
            preview = uiState.diskCleanupPreview,
            isLoading = uiState.isLoadingDiskCleanup,
            isExecuting = uiState.isExecutingDiskCleanup,
            onDismiss = viewModel::dismissDiskCleanup,
            onExecute = { itemIds ->
                if (uiState.serverConfig.biometricSafeMode) {
                    io.github.mgs1994.nodevigil.ui.BiometricHelper.authenticate(
                        context = ctx,
                        title = "Confirm Disk Cleanup",
                        subtitle = "Authenticate to remove selected items",
                        onSuccess = { viewModel.executeDiskCleanup(itemIds) },
                        onError = { /* cancelled */ }
                    )
                } else {
                    viewModel.executeDiskCleanup(itemIds)
                }
            }
        )
    }

    uiState.pendingCascadeRestartServiceId?.let { parentId ->
        val parentName = uiState.services.find { it.id == parentId }?.name ?: parentId
        val depsText = uiState.pendingCascadeDependents.joinToString(", ")
        AlertDialog(
            onDismissRequest = viewModel::dismissCascadeRestart,
            title = { Text("Restart $parentName?") },
            text = {
                Text(
                    "Other containers depend on or share networking with $parentName:\n\n• $depsText\n\nRestarting $parentName may temporarily disrupt these services."
                )
            },
            confirmButton = {
                Button(onClick = viewModel::confirmCascadeRestart) {
                    Text("Restart Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCascadeRestart) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.pendingDangerousAction?.let { action ->
        val (title, body, confirmLabel) = when (action) {
            is io.github.mgs1994.nodevigil.ui.DangerousActionPreview.RemoveContainer -> Triple(
                "Remove ${action.serviceName}?",
                buildString {
                    append("This runs `docker rm -f ${action.serviceName}`.\n\n")
                    append("• Container writable layer will be deleted.\n")
                    append("• External volumes & bind mounts stay on disk.")
                    if (action.dependents.isNotEmpty()) {
                        append("\n• Dependent containers affected: ${action.dependents.joinToString(", ")}")
                    }
                },
                "Remove Container"
            )
            is io.github.mgs1994.nodevigil.ui.DangerousActionPreview.DeleteDockerImage -> Triple(
                "Delete Docker Image?",
                "Remove image `${action.label}` (${action.imageId.take(12)}). Any new container using this tag will need to re-pull it.",
                "Delete Image"
            )
            is io.github.mgs1994.nodevigil.ui.DangerousActionPreview.DeleteDockerVolume -> Triple(
                "Delete Docker Volume?",
                "Permanently delete volume `${action.volumeName}` and all data stored inside it. This cannot be undone.",
                "Delete Volume"
            )
            is io.github.mgs1994.nodevigil.ui.DangerousActionPreview.DeleteDockerNetwork -> Triple(
                "Delete Docker Network?",
                "Remove Docker network `${action.label}` (${action.networkId.take(12)}).",
                "Delete Network"
            )
            is io.github.mgs1994.nodevigil.ui.DangerousActionPreview.RestoreServiceBackup -> Triple(
                "Restore ${action.serviceName} Backup?",
                buildString {
                    append("Target path: ${action.configPath}\n")
                    append("Archive size: ${String.format(Locale.US, "%.1f", action.sizeMb)} MB\n")
                    action.timestamp?.let { append("Created: $it\n") }
                    append(
                        if (action.verified) "Integrity: Verified (${action.fileCount} entries)\n\n"
                        else "Integrity: Unverified\n\n"
                    )
                    append("${action.serviceName} will be stopped, its config overwritten, and restarted.")
                },
                "Restore Backup"
            )
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissDangerousAction,
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                Button(
                    onClick = {
                        if (uiState.serverConfig.biometricSafeMode) {
                            io.github.mgs1994.nodevigil.ui.BiometricHelper.authenticate(
                                context = ctx,
                                title = title,
                                subtitle = "Authenticate to execute destructive action",
                                onSuccess = viewModel::confirmDangerousAction,
                                onError = { /* cancelled */ }
                            )
                        } else {
                            viewModel::confirmDangerousAction.invoke()
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDangerousAction) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.pendingSshHostKeyChange?.let { mismatch ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSshHostKeyChange,
            title = { Text("SSH Host Key Changed") },
            text = {
                Text(
                    "The SSH key for ${mismatch.hostPort} does not match the previously trusted fingerprint.\n\n" +
                        "Expected: ${mismatch.expectedFingerprint}\n" +
                        "Actual: ${mismatch.actualFingerprint}\n\n" +
                        "If you reinstalled the server or rotated SSH keys, tap Trust New Key. Otherwise cancel to stay safe."
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::trustChangedSshHostKey,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Trust New Key")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSshHostKeyChange) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.pendingTlsCertChange?.let { mismatch ->
        AlertDialog(
            onDismissRequest = viewModel::dismissTlsCertChange,
            title = { Text("TLS Certificate Changed") },
            text = {
                Text(
                    "The HTTPS certificate for ${mismatch.hostPort} does not match the previously trusted fingerprint.\n\n" +
                        "Expected: ${mismatch.expectedFingerprint}\n" +
                        "Actual: ${mismatch.actualFingerprint}\n\n" +
                        "If you regenerated the server's self-signed TLS cert, tap Trust New Certificate."
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::trustChangedTlsCert,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Trust New Certificate")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissTlsCertChange) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.logsServiceName?.let { serviceName ->
        val isDockerLog = uiState.logsServiceId?.startsWith("systemd:") == false
        val canStream = isDockerLog &&
            !uiState.serverConfig.useDemoMode &&
            uiState.serverConfig.connectionMode == ConnectionMode.AGENT
        ServiceLogsDialog(
            serviceName = serviceName,
            logs = uiState.fullLogs,
            isLoading = uiState.isLoadingLogs,
            onRefresh = viewModel::refreshFullLogs,
            onDismiss = viewModel::dismissFullLogs,
            isStreaming = uiState.isStreamingLogs,
            canStream = canStream,
            onToggleStream = viewModel::toggleLogStream
        )
    }

    if (uiState.showMultiLogsDialog) {
        io.github.mgs1994.nodevigil.ui.components.MultiLogsDialog(
            services = uiState.services,
            selectedIds = uiState.multiLogsSelectedIds,
            lines = uiState.multiLogsLines,
            isLoading = uiState.isLoadingMultiLogs,
            onToggleService = viewModel::toggleMultiLogService,
            onRefresh = viewModel::refreshMultiLogs,
            onDismiss = viewModel::dismissMultiLogs,
            isStreaming = uiState.isStreamingMultiLogs,
            onToggleStream = viewModel::toggleMultiLogsStream
        )
    }

    uiState.composeEditorProject?.let { project ->
        io.github.mgs1994.nodevigil.ui.components.ComposeEditorDialog(
            project = project,
            composeInfo = uiState.composeEditorInfo,
            envInfo = uiState.composeEnvInfo,
            isLoading = uiState.isLoadingCompose,
            isSaving = uiState.isSavingCompose,
            isSavingEnv = uiState.isSavingComposeEnv,
            readOnly = readOnly,
            onSave = viewModel::saveComposeFile,
            onSaveEnv = viewModel::saveComposeEnvFile,
            onDismiss = viewModel::dismissComposeEditor
        )
    }

    if (uiState.showMultiServerGrid) {
        io.github.mgs1994.nodevigil.ui.components.MultiServerGridDialog(
            profiles = uiState.serverConfig.profiles,
            activeProfileId = uiState.serverConfig.activeProfileId ?: "",
            summaries = uiState.multiServerSummaries,
            isLoading = uiState.isLoadingMultiServer,
            onRefresh = viewModel::refreshMultiServerGrid,
            onWakeProfile = viewModel::wakeProfile,
            onSelectProfile = { profile ->
                viewModel.dismissMultiServerGrid()
                viewModel.saveServerConfig(
                    uiState.serverConfig.copy(
                        useDemoMode = false,
                        connectionMode = ConnectionMode.AGENT,
                        activeProfileId = profile.id,
                        baseUrl = profile.baseUrl,
                        fallbackUrl = profile.fallbackUrl,
                        authToken = profile.authToken
                    )
                )
            },
            onDismiss = viewModel::dismissMultiServerGrid
        )
    }

    if (uiState.showDeployStackDialog) {
        io.github.mgs1994.nodevigil.ui.components.DeployStackDialog(
            isDeploying = uiState.isDeployingStack,
            usedHostPorts = uiState.usedHostPorts,
            installedServices = uiState.services,
            stackDeployEnabled = uiState.server?.stackDeployEnabled ?: true,
            initialProject = uiState.deployInitialProject,
            initialYaml = uiState.deployInitialYaml,
            onDeploy = viewModel::deployNewStack,
            onDismiss = viewModel::dismissDeployStackDialog
        )
    }

    if (uiState.showConfigSheet) {
        ServerConfigSheet(
            currentConfig = uiState.serverConfig,
            serverStatus = uiState.server,
            onDismiss = viewModel::dismissConfigSheet,
            onSave = viewModel::saveServerConfig,
            onRotateToken = viewModel::rotateAgentToken,
            isRotatingToken = uiState.isRotatingToken,
            onTestConnection = viewModel::testConnectionDiagnostics,
            isTestingConnection = uiState.isTestingConnection,
            connectionTestResult = uiState.connectionTestResult,
            onTestWebhook = viewModel::testWebhook,
            isTestingWebhook = uiState.isTestingWebhook,
            backupSchedule = uiState.backupSchedule,
            onSaveBackupSchedule = viewModel::saveBackupSchedule,
            isSavingBackupSchedule = uiState.isSavingBackupSchedule,
            webhookConfig = uiState.webhookConfig,
            onSaveWebhookConfig = viewModel::saveWebhookConfig,
            isSavingWebhookConfig = uiState.isSavingWebhookConfig,
            onUpdateAgent = viewModel::updateServerAgent,
            isUpdatingAgent = uiState.isUpdatingAgent,
            onOpenBackupsManager = viewModel::openBackupsManager,
            onSaveQuietHours = viewModel::saveQuietHours,
            backgroundAlertsEnabled = uiState.backgroundAlertsEnabled,
            backgroundIntervalMinutes = uiState.backgroundIntervalMinutes,
            onSetBackgroundAlerts = viewModel::setBackgroundAlerts,
            alertsMutedUntilMs = uiState.alertsMutedUntilMs,
            onMuteAlertsForHours = viewModel::muteAlertsForHours,
            kumaStatus = uiState.kumaStatus,
            onSaveKumaConfig = viewModel::saveKumaConfig,
            lanDevicesStatus = uiState.lanDevicesStatus,
            onSaveNtopngConfig = viewModel::saveNtopngConfig,
            onOpenMultiServerGrid = {
                viewModel.dismissConfigSheet()
                viewModel.openMultiServerGrid()
            },
            onExportDiagnostics = {
                viewModel.exportDiagnosticLogs { logs ->
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(logs))
                }
            }
        )
    }

    if (uiState.showBackupsManager) {
        io.github.mgs1994.nodevigil.ui.components.BackupsManagerDialog(
            info = uiState.allBackupsInfo,
            isLoading = uiState.isLoadingBackups,
            readOnly = readOnly,
            onRefresh = viewModel::refreshAllBackups,
            onBackupPinned = viewModel::runPinnedBackupsNow,
            onRestore = { svcId, fname ->
                viewModel.dismissBackupsManager()
                viewModel.requestRestoreBackup(svcId, fname)
            },
            onDelete = viewModel::deleteBackupFile,
            onDismiss = viewModel::dismissBackupsManager
        )
    }

    if (!uiState.serverConfig.hasCompletedOnboarding && !uiState.showConfigSheet) {
        AlertDialog(
            onDismissRequest = {
                viewModel.completeOnboarding(openConfig = false, mode = ConnectionMode.AGENT)
            },
            title = { Text("Welcome to NodeVigil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose how you want to connect to your Linux / Docker homelab (zero telemetry, all credentials stay encrypted on-device):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.completeOnboarding(openConfig = true, mode = ConnectionMode.AGENT)
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Server Agent (Recommended)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Real-time SSE, 1h/24h/7d history, backups & QR onboarding", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.completeOnboarding(openConfig = true, mode = ConnectionMode.SSH)
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Agentless SSH (TOFU)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Connect over SSH with password or Ed25519/RSA key", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.completeOnboarding(openConfig = false, mode = ConnectionMode.AGENT)
                }) {
                    Text("Try Demo Mode")
                }
            }
        )
    }

    uiState.pendingBackupServiceId?.let { svcId ->
        val info = uiState.pendingBackupInfo
        val svcName = uiState.services.find { it.id == svcId }?.name ?: svcId
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdateBackupDialog,
            title = { Text("Update $svcName?") },
            text = {
                val estText = info?.let {
                    String.format(
                        Locale.US,
                        "Config: %s\nEstimated size: %.0f MB • Free disk: %.1f GB",
                        it.configPath,
                        it.estimatedMb,
                        it.freeGb
                    )
                } ?: "Would you like to back up /config before updating?"
                Text(estText)
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmUpdateWithBackup(createBackup = true) }) {
                    Text("Backup & Update")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = viewModel::dismissUpdateBackupDialog) {
                        Text("Cancel")
                    }
                    TextButton(onClick = { viewModel.confirmUpdateWithBackup(createBackup = false) }) {
                        Text("Update Only")
                    }
                }
            }
        )
    }

    pendingAppUpdate?.let { rel ->
        AlertDialog(
            onDismissRequest = {
                if (!isDownloadingAppUpdate) {
                    pendingAppUpdate = null
                }
            },
            title = { Text("Update Available: v${rel.latestVersion}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = rel.releaseNotes.ifBlank { "A new version of NodeVigil is ready to install." },
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        enabled = !isDownloadingAppUpdate,
                        onClick = {
                            AppUpdater.dismissVersion(context, rel.latestVersion)
                            pendingAppUpdate = null
                        },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = "Skip v${rel.latestVersion}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloadingAppUpdate,
                    onClick = {
                        isDownloadingAppUpdate = true
                        coroutineScope.launch {
                            AppUpdater.downloadAndInstall(context, rel.downloadUrl)
                                .onSuccess { pendingAppUpdate = null }
                            isDownloadingAppUpdate = false
                        }
                    }
                ) {
                    Text(if (isDownloadingAppUpdate) "Downloading..." else "Download & Install")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDownloadingAppUpdate,
                    onClick = {
                        pendingAppUpdate = null
                    }
                ) {
                    Text("Later")
                }
            }
        )
    }
}
