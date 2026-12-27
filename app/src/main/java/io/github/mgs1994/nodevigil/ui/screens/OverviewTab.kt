package io.github.mgs1994.nodevigil.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.model.resolveWebUiUrl
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.ServiceSortOrder
import io.github.mgs1994.nodevigil.data.updater.AppUpdater
import io.github.mgs1994.nodevigil.ui.ServerMonitorUiState
import io.github.mgs1994.nodevigil.ui.ServerMonitorViewModel
import io.github.mgs1994.nodevigil.ui.ServiceFilter
import io.github.mgs1994.nodevigil.ui.components.ServerOverviewCard
import io.github.mgs1994.nodevigil.ui.components.ServiceCard
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.overviewTabItems(
    context: Context,
    uiState: ServerMonitorUiState,
    viewModel: ServerMonitorViewModel,
    readOnly: Boolean,
    clipboard: ClipboardManager,
    openUrl: (String) -> Unit,
    onNavigateTab: (Int) -> Unit,
    onNavigateHostSubTab: (Int) -> Unit
) {
        val appVer = AppUpdater.currentVersionName(context)
        val agentVer = uiState.server?.agentVersion
        val isAgentMode = !uiState.serverConfig.useDemoMode &&
            uiState.serverConfig.connectionMode == ConnectionMode.AGENT
        val agentOutdated = isAgentMode &&
            uiState.server != null &&
            (agentVer == null || AppUpdater.isVersionNewer(appVer, agentVer))
        if (agentOutdated) {
            item(key = "agent_outdated_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (agentVer == null) {
                                "Server agent is older than app v$appVer — update server_agent.py for all features."
                            } else {
                                "Server agent v$agentVer is older than app v$appVer — update server_agent.py."
                            },
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!readOnly && agentVer != null) {
                                Button(
                                    enabled = !uiState.isUpdatingAgent,
                                    onClick = viewModel::updateServerAgent
                                ) {
                                    if (uiState.isUpdatingAgent) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Updating...")
                                    } else {
                                        Text("Update Agent")
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(
                                        AnnotatedString(
                                            "curl -fsSL https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/install.sh | bash"
                                        )
                                    )
                                }
                            ) {
                                Text("Copy Command")
                            }
                        }
                    }
                }
            }
        }

        if (readOnly) {
            item(key = "read_only_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Agent is running in READ_ONLY mode (control actions disabled).",
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        uiState.activeAlertBanner?.let { alert ->
            item(key = "alert_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Alert: $alert",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        item(key = "maintenance_alerts_bar") {
            var showMuteMenu by remember { mutableStateOf(false) }
            val isMuted = uiState.alertsMutedUntilMs > System.currentTimeMillis()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    FilterChip(
                        selected = isMuted,
                        onClick = { showMuteMenu = true },
                        label = {
                            Text(
                                if (isMuted) {
                                    val minsLeft = ((uiState.alertsMutedUntilMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                                    if (minsLeft >= 60) "Muted (${minsLeft / 60}h)" else "Muted (${minsLeft}m)"
                                } else {
                                    "Mute Alerts"
                                }
                            )
                        }
                    )
                    DropdownMenu(
                        expanded = showMuteMenu,
                        onDismissRequest = { showMuteMenu = false }
                    ) {
                        if (isMuted) {
                            DropdownMenuItem(
                                text = { Text("Unmute Alerts") },
                                onClick = {
                                    showMuteMenu = false
                                    viewModel.muteAlertsForHours(0)
                                }
                            )
                        }
                        listOf(1, 4, 24).forEach { hrs ->
                            DropdownMenuItem(
                                text = { Text("Mute for ${hrs}h") },
                                onClick = {
                                    showMuteMenu = false
                                    viewModel.muteAlertsForHours(hrs)
                                }
                            )
                        }
                    }
                }

                FilterChip(
                    selected = uiState.backgroundAlertsEnabled,
                    onClick = {
                        val nextEnabled = !uiState.backgroundAlertsEnabled
                        viewModel.setBackgroundAlerts(nextEnabled, uiState.backgroundIntervalMinutes)
                    },
                    label = {
                        Text(
                            if (uiState.backgroundAlertsEnabled) "BG Checks: ${uiState.backgroundIntervalMinutes}m"
                            else "BG Checks: Off"
                        )
                    }
                )

                if (uiState.backgroundAlertsEnabled) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val nextInt = if (uiState.backgroundIntervalMinutes == 15L) 30L else 15L
                            viewModel.setBackgroundAlerts(true, nextInt)
                        },
                        label = { Text(if (uiState.backgroundIntervalMinutes == 15L) "Switch to 30m" else "Switch to 15m") }
                    )
                }

                if (uiState.serverConfig.connectionMode == ConnectionMode.SSH) {
                    FilterChip(
                        selected = uiState.sshBackgroundAlertsEnabled,
                        onClick = { viewModel.setSshBackgroundAlerts(!uiState.sshBackgroundAlertsEnabled) },
                        label = { Text(if (uiState.sshBackgroundAlertsEnabled) "SSH BG: On" else "SSH BG: Off") }
                    )
                }

                FilterChip(
                    selected = false,
                    onClick = viewModel::triggerTestBackgroundAlert,
                    label = { Text("Test Alert") }
                )
            }
        }

        uiState.server?.let { server ->
            item(key = "server_overview") {
                val runningCount = uiState.services.count { it.status == ServiceStatus.RUNNING }
                val topService = uiState.services
                    .filter { it.status == ServiceStatus.RUNNING }
                    .maxByOrNull { it.cpuPercent + (it.memoryMb / 256f) }
                val modeTag = when {
                    uiState.serverConfig.useDemoMode -> "Demo Mode"
                    uiState.serverConfig.connectionMode == ConnectionMode.SSH -> "SSH (TOFU)"
                    uiState.serverConfig.normalizedBaseUrl.startsWith("https://", ignoreCase = true) -> "Agent • HTTPS"
                    uiState.serverConfig.normalizedBaseUrl.contains("100.") ||
                        uiState.serverConfig.normalizedBaseUrl.contains(".ts.net", ignoreCase = true) -> "Agent • Tailscale"
                    else -> "Agent • LAN HTTP"
                }
                ServerOverviewCard(
                    server = server,
                    runningCount = runningCount,
                    totalCount = uiState.services.size,
                    cpuHistory = uiState.displayedCpuHistory,
                    memoryHistory = uiState.displayedMemoryHistory,
                    netInHistory = uiState.displayedNetInHistory,
                    netOutHistory = uiState.displayedNetOutHistory,
                    netInPeakHistory = uiState.displayedNetInPeakHistory,
                    netOutPeakHistory = uiState.displayedNetOutPeakHistory,
                    selectedRange = uiState.selectedHistoryRange,
                    onSelectRange = viewModel::selectHistoryRange,
                    isPruning = uiState.isPruning,
                    readOnly = readOnly,
                    updatableCount = uiState.updatableCount,
                    topConsumerTitle = topService?.name,
                    topConsumerSubtitle = topService?.let {
                        String.format(Locale.US, "CPU %.1f%% • %d MB", it.cpuPercent, it.memoryMb)
                    },
                    connectionModeLabel = modeTag,
                    smartDrives = uiState.smartDrives,
                    lanDevicesStatus = uiState.lanDevicesStatus,
                    useLanNetworkView = uiState.useLanNetworkView,
                    onSetUseLanNetworkView = viewModel::setUseLanNetworkView,
                    onOpenServicesTab = { onNavigateTab(1) },
                    onOpenUpdatesFilter = {
                        viewModel.setFilter(ServiceFilter.UPDATES)
                        onNavigateTab(1)
                    },
                    onOpenTopConsumer = { topService?.let { viewModel.selectService(it.id) } },
                    onOpenSmartSection = {
                        onNavigateHostSubTab(2)
                        onNavigateTab(3)
                    },
                    onPruneDockerImages = viewModel::openDiskCleanupPreview,
                    onOpenHostTools = { onNavigateTab(3) },
                    onOpenDockerResources = { onNavigateTab(2) }
                )
            }
        }

        item(key = "overview_custom_tiles") {
            var editMode by remember { mutableStateOf(false) }
            var draggingTile by remember { mutableStateOf<String?>(null) }
            var dragOffsetY by remember { mutableStateOf(0f) }
            val knownKeys = listOf("bookmarks", "data_usage", "kuma", "lan_devices", "gpu")
            val orderedKeys = remember(uiState.serverConfig.overviewTileOrder) {
                val base = uiState.serverConfig.overviewTileOrder.filter { it in knownKeys }
                base + knownKeys.filter { it !in base }
            }
            val hidden = uiState.serverConfig.hiddenOverviewTiles
            val tileLabels = mapOf(
                "bookmarks" to "Homelab Bookmarks",
                "data_usage" to "Monthly Data Usage",
                "kuma" to "Uptime Kuma",
                "lan_devices" to "Network Devices (LAN)",
                "gpu" to "GPU Utilization"
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var showCustomizeDialog by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Modules",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { showCustomizeDialog = true }) {
                        Text("Customize")
                    }
                }

                if (showCustomizeDialog) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { showCustomizeDialog = false },
                        title = { Text("Customize Overview") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Presets",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            viewModel.updateOverviewLayout(
                                                knownKeys,
                                                setOf("bookmarks", "kuma", "lan_devices", "gpu")
                                            )
                                        },
                                        label = { Text("Minimal") }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            viewModel.updateOverviewLayout(
                                                listOf("data_usage", "gpu", "kuma", "bookmarks", "lan_devices"),
                                                setOf("lan_devices")
                                            )
                                        },
                                        label = { Text("Homelab") }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { viewModel.updateOverviewLayout(knownKeys, emptySet()) },
                                        label = { Text("Full") }
                                    )
                                }
                                HorizontalDivider()
                                orderedKeys.forEachIndexed { rIdx, key ->
                                    val isVisible = key !in hidden
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = tileLabels[key] ?: key,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            enabled = rIdx > 0,
                                            onClick = {
                                                val next = orderedKeys.toMutableList()
                                                val tmp = next[rIdx]
                                                next[rIdx] = next[rIdx - 1]
                                                next[rIdx - 1] = tmp
                                                viewModel.updateOverviewLayout(next, hidden)
                                            }
                                        ) { Text("↑") }
                                        TextButton(
                                            enabled = rIdx < orderedKeys.lastIndex,
                                            onClick = {
                                                val next = orderedKeys.toMutableList()
                                                val tmp = next[rIdx]
                                                next[rIdx] = next[rIdx + 1]
                                                next[rIdx + 1] = tmp
                                                viewModel.updateOverviewLayout(next, hidden)
                                            }
                                        ) { Text("↓") }
                                        androidx.compose.material3.Switch(
                                            checked = isVisible,
                                            onCheckedChange = { show ->
                                                val nextHidden = if (show) hidden - key else hidden + key
                                                viewModel.updateOverviewLayout(orderedKeys, nextHidden)
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { showCustomizeDialog = false }) { Text("Done") }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.resetOverviewLayout() }) { Text("Reset") }
                        }
                    )
                }

                orderedKeys.forEachIndexed { idx, tileKey ->
                    if (tileKey in hidden && !editMode) return@forEachIndexed
                    val shouldRender = when (tileKey) {
                        "bookmarks" -> true
                        "data_usage" -> uiState.networkUsage.monthTotalGb > 0.0 || uiState.networkUsage.capGb > 0.0 || editMode
                        "kuma" -> uiState.kumaStatus.configured || editMode
                        "lan_devices" -> uiState.lanDevicesStatus.configured || editMode
                        "gpu" -> uiState.server?.gpu != null
                        else -> false
                    }
                    if (!shouldRender) return@forEachIndexed
                    if (tileKey in hidden) return@forEachIndexed

                    val isDragging = draggingTile == tileKey
                    val borderColor = if (editMode) {
                        androidx.compose.ui.graphics.Color(0xFF38BDF8)
                    } else {
                        androidx.compose.ui.graphics.Color.Transparent
                    }

                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (editMode) {
                                    Modifier
                                        .border(
                                            width = 1.dp,
                                            color = borderColor,
                                            shape = RoundedCornerShape(22.dp)
                                        )
                                        .pointerInput(tileKey, orderedKeys) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggingTile = tileKey
                                                    dragOffsetY = 0f
                                                },
                                                onDragEnd = {
                                                    draggingTile = null
                                                    dragOffsetY = 0f
                                                },
                                                onDragCancel = {
                                                    draggingTile = null
                                                    dragOffsetY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetY += dragAmount.y
                                                    val threshold = 160f
                                                    val curIdx = orderedKeys.indexOf(tileKey)
                                                    if (dragOffsetY > threshold && curIdx in 0 until orderedKeys.lastIndex) {
                                                        val next = orderedKeys.toMutableList()
                                                        val tmp = next[curIdx]
                                                        next[curIdx] = next[curIdx + 1]
                                                        next[curIdx + 1] = tmp
                                                        viewModel.updateOverviewLayout(next, hidden)
                                                        dragOffsetY = 0f
                                                    } else if (dragOffsetY < -threshold && curIdx > 0) {
                                                        val next = orderedKeys.toMutableList()
                                                        val tmp = next[curIdx]
                                                        next[curIdx] = next[curIdx - 1]
                                                        next[curIdx - 1] = tmp
                                                        viewModel.updateOverviewLayout(next, hidden)
                                                        dragOffsetY = 0f
                                                    }
                                                }
                                            )
                                        }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Column {
                            if (editMode) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isDragging) "Moving…" else "⋮⋮ Long-press & drag • ${tileLabels[tileKey] ?: tileKey}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                    )
                                    TextButton(onClick = { viewModel.updateOverviewLayout(orderedKeys, hidden + tileKey) }) {
                                        Text("Hide")
                                    }
                                }
                            }
                            when (tileKey) {
                                "bookmarks" -> {
                                    io.github.mgs1994.nodevigil.ui.components.BookmarksCard(
                                        bookmarks = uiState.bookmarks,
                                        readOnly = readOnly || uiState.serverConfig.connectionMode != ConnectionMode.AGENT,
                                        onOpenUrl = openUrl,
                                        onAddBookmark = viewModel::addBookmark,
                                        onDeleteBookmark = viewModel::deleteBookmark,
                                        probesById = uiState.bookmarkProbes
                                    )
                                }
                                "data_usage" -> {
                                    val u = uiState.networkUsage
                                    var showCapDialog by remember { mutableStateOf(false) }
                                    var showDetailDialog by remember { mutableStateOf(false) }
                                    var capInput by remember(u.capGb) { mutableStateOf(if (u.capGb > 0) u.capGb.toInt().toString() else "") }
                                    androidx.compose.material3.Surface(
                                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                        shape = RoundedCornerShape(20.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showDetailDialog = true }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Monthly Data Usage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                TextButton(onClick = { showCapDialog = true }) { Text("Set Cap") }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.Bottom
                                            ) {
                                                Text(
                                                    text = "${"%.2f".format(u.monthTotalGb)} GB",
                                                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "↓ ${"%.1f".format(u.monthRxGb)} • ↑ ${"%.1f".format(u.monthTxGb)} GB",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (u.daily.isNotEmpty()) {
                                                val dayMap = u.daily.associateBy { it.day }
                                                val cal = java.util.Calendar.getInstance()
                                                val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                                                val slots = (13 downTo 0).map { offset ->
                                                    val c = cal.clone() as java.util.Calendar
                                                    c.add(java.util.Calendar.DAY_OF_YEAR, -offset)
                                                    val key = fmt.format(c.time)
                                                    dayMap[key] ?: io.github.mgs1994.nodevigil.data.model.DailyDataUsage(key, 0.0, 0.0)
                                                }
                                                val maxDay = slots.maxOf { (it.rxGb + it.txGb) }.coerceAtLeast(0.01)
                                                val rxBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    listOf(
                                                        androidx.compose.ui.graphics.Color(0xFF38BDF8),
                                                        androidx.compose.ui.graphics.Color(0x7A38BDF8)
                                                    )
                                                )
                                                val txBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    listOf(
                                                        androidx.compose.ui.graphics.Color(0xFF818CF8),
                                                        androidx.compose.ui.graphics.Color(0x73818CF8)
                                                    )
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.Bottom
                                                ) {
                                                    slots.forEach { d ->
                                                        val rxF = (d.rxGb / maxDay).toFloat().coerceIn(0f, 1f)
                                                        val txF = (d.txGb / maxDay).toFloat().coerceIn(0f, 1f)
                                                        Column(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight(),
                                                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
                                                            horizontalAlignment = Alignment.CenterHorizontally
                                                        ) {
                                                            if (rxF <= 0f && txF <= 0f) {
                                                                androidx.compose.foundation.layout.Box(
                                                                    modifier = Modifier
                                                                        .width(12.dp)
                                                                        .height(2.dp)
                                                                        .background(
                                                                            androidx.compose.ui.graphics.Color(0x2E94A3B8),
                                                                            RoundedCornerShape(2.dp)
                                                                        )
                                                                )
                                                            } else {
                                                                if (rxF > 0f) {
                                                                    androidx.compose.foundation.layout.Box(
                                                                        modifier = Modifier
                                                                            .width(14.dp)
                                                                            .height((rxF * 42f).coerceAtLeast(3f).dp)
                                                                            .background(rxBrush, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                                                    )
                                                                }
                                                                if (txF > 0f) {
                                                                    androidx.compose.foundation.layout.Box(
                                                                        modifier = Modifier
                                                                            .width(14.dp)
                                                                            .height((txF * 42f).coerceAtLeast(3f).dp)
                                                                            .background(txBrush, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (u.capGb > 0.0) {
                                                val frac = (u.monthTotalGb / u.capGb).toFloat().coerceIn(0f, 1f)
                                                androidx.compose.material3.LinearProgressIndicator(
                                                    progress = { frac },
                                                    color = when {
                                                        frac >= 0.9f -> io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                                                        frac >= 0.75f -> io.github.mgs1994.nodevigil.ui.theme.StatusColors.paused
                                                        else -> androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(7.dp)
                                                        .clip(RoundedCornerShape(50))
                                                )
                                                Text(
                                                    text = "${(frac * 100).toInt()}% of ${if (u.capGb >= 1000.0) "${"%.2f".format(u.capGb / 1024.0)} TB" else "${u.capGb.toInt()} GB"} ›",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                Text(
                                                    text = "Tap for 14-day graph & per-service usage",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (showCapDialog) {
                                        androidx.compose.material3.AlertDialog(
                                            onDismissRequest = { showCapDialog = false },
                                            title = { Text("Monthly ISP Data Cap") },
                                            text = {
                                                androidx.compose.material3.OutlinedTextField(
                                                    value = capInput,
                                                    onValueChange = { capInput = it },
                                                    label = { Text("Cap (GB, 0 to clear)") },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            },
                                            confirmButton = {
                                                Button(onClick = {
                                                    viewModel.saveNetworkUsageCap(capInput.toDoubleOrNull() ?: 0.0)
                                                    showCapDialog = false
                                                }) { Text("Save") }
                                            },
                                            dismissButton = {
                                                TextButton(onClick = { showCapDialog = false }) { Text("Cancel") }
                                            }
                                        )
                                    }
                                    if (showDetailDialog) {
                                        var usageTab by remember { mutableStateOf("services") }
                                        val sky = androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                        val indigo = androidx.compose.ui.graphics.Color(0xFF818CF8)
                                        androidx.compose.ui.window.Dialog(
                                            onDismissRequest = { showDetailDialog = false },
                                            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                                        ) {
                                            androidx.compose.material3.Surface(
                                                color = androidx.compose.ui.graphics.Color(0xFF0A0F1B),
                                                shape = RoundedCornerShape(24.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1F94A3B8)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 24.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(18.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "Data Usage",
                                                            style = MaterialTheme.typography.titleLarge,
                                                            fontWeight = FontWeight.Bold,
                                                            color = androidx.compose.ui.graphics.Color.White
                                                        )
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            androidx.compose.material3.Surface(
                                                                color = androidx.compose.ui.graphics.Color(0xFF161E30),
                                                                shape = RoundedCornerShape(50),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1F94A3B8)),
                                                                modifier = Modifier.clickable {
                                                                    showDetailDialog = false
                                                                    showCapDialog = true
                                                                }
                                                            ) {
                                                                Text(
                                                                    "Set Limit",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = sky,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                                )
                                                            }
                                                            TextButton(onClick = { showDetailDialog = false }) { Text("Done") }
                                                        }
                                                    }
                                                    // 3 KPI pills
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        listOf(
                                                            "Today" to "${"%.1f".format(u.todayRxGb + u.todayTxGb)} GB",
                                                            "7 Days" to "${"%.1f".format(u.days7RxGb + u.days7TxGb)} GB",
                                                            "Month" to "${"%.1f".format(u.monthTotalGb)} GB"
                                                        ).forEach { (lbl, v) ->
                                                            androidx.compose.material3.Surface(
                                                                color = androidx.compose.ui.graphics.Color(0xFF121A2B),
                                                                shape = RoundedCornerShape(14.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1A94A3B8)),
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                                ) {
                                                                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    Text(v, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    // Legend row
                                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                        Text("● Download ${"%.2f".format(u.monthRxGb)} GB", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = sky)
                                                        Text("● Upload ${"%.2f".format(u.monthTxGb)} GB", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = indigo)
                                                    }
                                                    // Segmented toggle
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        FilterChip(
                                                            selected = usageTab == "services",
                                                            onClick = { usageTab = "services" },
                                                            label = { Text("Services (${u.services.size})") }
                                                        )
                                                        if (uiState.lanDevicesStatus.configured) {
                                                            FilterChip(
                                                                selected = usageTab == "lan",
                                                                onClick = { usageTab = "lan" },
                                                                label = { Text("LAN Devices (${uiState.lanDevicesStatus.devices.size})") }
                                                            )
                                                        }
                                                    }
                                                    // List card
                                                    androidx.compose.material3.Surface(
                                                        color = androidx.compose.ui.graphics.Color(0xFF101624),
                                                        shape = RoundedCornerShape(16.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1A94A3B8)),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.padding(12.dp),
                                                            verticalArrangement = Arrangement.spacedBy(9.dp)
                                                        ) {
                                                            if (usageTab == "services") {
                                                                if (u.services.isEmpty()) {
                                                                    Text("No per-service usage recorded yet (updates every 60s).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                } else {
                                                                    val maxS = u.services.maxOf { it.monthTotalGb }.coerceAtLeast(0.001)
                                                                    u.services.take(8).forEach { s ->
                                                                        val rxF = (s.monthRxGb / maxS).toFloat().coerceIn(0f, 1f)
                                                                        val txF = (s.monthTxGb / maxS).toFloat().coerceIn(0f, 1f)
                                                                        val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                                Text(s.id, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                                                                                Text("↓ ${"%.2f".format(s.monthRxGb)} • ↑ ${"%.2f".format(s.monthTxGb)} GB", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                            }
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color(0xFF1D2638)),
                                                                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                                            ) {
                                                                                if (rxF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(rxF.coerceAtLeast(0.01f)).background(sky))
                                                                                if (txF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(txF.coerceAtLeast(0.01f)).background(indigo))
                                                                                if (remF > 0.001f) Spacer(Modifier.weight(remF))
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            } else {
                                                                val devs = uiState.lanDevicesStatus.devices
                                                                if (devs.isEmpty()) {
                                                                    Text("No active LAN devices reported.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                } else {
                                                                    val maxD = devs.maxOf { it.totalGb }.coerceAtLeast(0.001)
                                                                    devs.take(8).forEach { d ->
                                                                        val rxF = (d.rxGb / maxD).toFloat().coerceIn(0f, 1f)
                                                                        val txF = (d.txGb / maxD).toFloat().coerceIn(0f, 1f)
                                                                        val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                                Text((if (d.active) "● " else "○ ") + d.hostname.ifBlank { d.ip }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                                                Text(if (d.totalGb >= 1.0) "${"%.2f".format(d.totalGb)} GB" else "${(d.totalGb * 1024).toInt()} MB", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                            }
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color(0xFF1D2638)),
                                                                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                                            ) {
                                                                                if (rxF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(rxF.coerceAtLeast(0.01f)).background(sky))
                                                                                if (txF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(txF.coerceAtLeast(0.01f)).background(indigo))
                                                                                if (remF > 0.001f) Spacer(Modifier.weight(remF))
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                "kuma" -> {
                                    val km = uiState.kumaStatus
                                    var showKumaCfg by remember { mutableStateOf(false) }
                                    var kumaUrlIn by remember(km.kumaUrl) { mutableStateOf(km.kumaUrl) }
                                    var kumaSlugIn by remember(km.kumaSlug) { mutableStateOf(km.kumaSlug.ifBlank { "default" }) }
                                    var kumaKeyIn by remember { mutableStateOf("") }
                                    androidx.compose.material3.Surface(
                                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                        shape = RoundedCornerShape(20.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Uptime Kuma", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                TextButton(onClick = { showKumaCfg = true }) { Text("Configure") }
                                            }
                                            if (km.error.isNotBlank()) {
                                                Text(km.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            } else if (km.monitors.isEmpty()) {
                                                Text(
                                                    if (km.configured) "No monitors returned from Uptime Kuma." else "Tap Configure to add a Status Page slug or API key.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                androidx.compose.foundation.layout.FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    km.monitors.forEach { m ->
                                                        val isUp = m.status == "up"
                                                        val dotCol = if (isUp) androidx.compose.ui.graphics.Color(0xFF34D399) else io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                                                        val stat = if (m.pingMs != null) "${m.pingMs}ms" else if (m.uptime24h != null) "${"%.1f".format(m.uptime24h)}%" else m.status.uppercase()
                                                        androidx.compose.material3.Surface(
                                                            color = androidx.compose.ui.graphics.Color(0xFF161E30),
                                                            shape = RoundedCornerShape(50),
                                                            border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder)
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                androidx.compose.foundation.layout.Box(
                                                                    modifier = Modifier
                                                                        .size(7.dp)
                                                                        .background(dotCol, CircleShape)
                                                                )
                                                                Text(m.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                                                                Text(stat, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = dotCol)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (showKumaCfg) {
                                        androidx.compose.material3.AlertDialog(
                                            onDismissRequest = { showKumaCfg = false },
                                            title = { Text("Uptime Kuma Integration") },
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        "Enter a Status Page slug (no API key) OR an API key (reads /metrics directly).",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = kumaUrlIn,
                                                        onValueChange = { kumaUrlIn = it },
                                                        label = { Text("Uptime Kuma URL") },
                                                        placeholder = { Text("http://192.168.1.7:3001") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = kumaSlugIn,
                                                        onValueChange = { kumaSlugIn = it },
                                                        label = { Text("Status Page Slug") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = kumaKeyIn,
                                                        onValueChange = { kumaKeyIn = it },
                                                        label = { Text(if (km.hasApiKey) "API Key (saved — blank keeps)" else "API Key (optional)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            },
                                            confirmButton = {
                                                Button(onClick = {
                                                    viewModel.saveKumaConfig(
                                                        kumaUrlIn.trim(),
                                                        kumaSlugIn.trim().ifBlank { "default" },
                                                        kumaKeyIn.trim().ifBlank { null }
                                                    )
                                                    showKumaCfg = false
                                                }) { Text("Save") }
                                            },
                                            dismissButton = {
                                                Row {
                                                    TextButton(onClick = {
                                                        viewModel.saveKumaConfig("", "default", "")
                                                        showKumaCfg = false
                                                    }) { Text("Clear") }
                                                    TextButton(onClick = { showKumaCfg = false }) { Text("Cancel") }
                                                }
                                            }
                                        )
                                    }
                                }
                                "lan_devices" -> {
                                    val lan = uiState.lanDevicesStatus
                                    var showNtopCfg by remember { mutableStateOf(false) }
                                    var ntopUrlIn by remember(lan.ntopngUrl) { mutableStateOf(lan.ntopngUrl) }
                                    var ntopIfidIn by remember(lan.ifid) { mutableStateOf(lan.ifid.toString()) }
                                    var ntopTokIn by remember { mutableStateOf("") }
                                    var ntopUserIn by remember(lan.ntopngUser) { mutableStateOf(lan.ntopngUser) }
                                    var ntopPassIn by remember { mutableStateOf("") }
                                    androidx.compose.material3.Surface(
                                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                        shape = RoundedCornerShape(20.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Network Devices (LAN)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                TextButton(onClick = { showNtopCfg = true }) { Text("Configure") }
                                            }
                                            if (lan.error.isNotBlank()) {
                                                Text(lan.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            } else if (lan.devices.isEmpty()) {
                                                Text(
                                                    if (lan.configured) "No active LAN devices reported yet." else "Tap Configure to connect ntopng + Pi-hole DHCP.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                val maxDev = lan.devices.maxOf { it.totalGb }.coerceAtLeast(0.001)
                                                lan.devices.take(6).forEach { d ->
                                                    val rxF = (d.rxGb / maxDev).toFloat().coerceIn(0f, 1f)
                                                    val txF = (d.txGb / maxDev).toFloat().coerceIn(0f, 1f)
                                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = (if (d.active) "● " else "○ ") + d.hostname.ifBlank { d.ip },
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            Text(
                                                                text = if (d.totalGb >= 1.0) "${"%.2f".format(d.totalGb)} GB" else "${(d.totalGb * 1024).toInt()} MB",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(4.dp)
                                                                .clip(RoundedCornerShape(50))
                                                                .background(androidx.compose.ui.graphics.Color(0x1F94A3B8)),
                                                            horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                        ) {
                                                            val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                            if (rxF > 0f) {
                                                                androidx.compose.foundation.layout.Box(
                                                                    modifier = Modifier
                                                                        .fillMaxHeight()
                                                                        .weight(rxF.coerceAtLeast(0.01f))
                                                                        .background(androidx.compose.ui.graphics.Color(0xFF38BDF8))
                                                                )
                                                            }
                                                            if (txF > 0f) {
                                                                androidx.compose.foundation.layout.Box(
                                                                    modifier = Modifier
                                                                        .fillMaxHeight()
                                                                        .weight(txF.coerceAtLeast(0.01f))
                                                                        .background(androidx.compose.ui.graphics.Color(0xFF818CF8))
                                                                )
                                                            }
                                                            if (remF > 0.001f) {
                                                                Spacer(modifier = Modifier.weight(remF))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (showNtopCfg) {
                                        androidx.compose.material3.AlertDialog(
                                            onDismissRequest = { showNtopCfg = false },
                                            title = { Text("ntopng LAN Devices") },
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        "Connect ntopng for real-time LAN throughput & per-device usage (Pi-hole DHCP hostnames auto-applied).",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = ntopUrlIn,
                                                        onValueChange = { ntopUrlIn = it },
                                                        label = { Text("ntopng URL") },
                                                        placeholder = { Text("http://127.0.0.1:3000") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = ntopIfidIn,
                                                        onValueChange = { ntopIfidIn = it },
                                                        label = { Text("Interface ID (ifid)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = ntopTokIn,
                                                        onValueChange = { ntopTokIn = it },
                                                        label = { Text(if (lan.hasToken) "API Token (saved — blank keeps)" else "API Token (recommended)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = ntopUserIn,
                                                        onValueChange = { ntopUserIn = it },
                                                        label = { Text("Username (optional)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = ntopPassIn,
                                                        onValueChange = { ntopPassIn = it },
                                                        label = { Text(if (lan.hasPassword) "Password (saved — blank keeps)" else "Password (optional)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            },
                                            confirmButton = {
                                                Button(onClick = {
                                                    viewModel.saveNtopngConfig(
                                                        url = ntopUrlIn.trim(),
                                                        ifid = ntopIfidIn.toIntOrNull() ?: 0,
                                                        token = ntopTokIn.trim().ifBlank { null },
                                                        user = ntopUserIn.trim(),
                                                        password = ntopPassIn.trim().ifBlank { null }
                                                    )
                                                    showNtopCfg = false
                                                }) { Text("Save") }
                                            },
                                            dismissButton = {
                                                Row {
                                                    TextButton(onClick = {
                                                        viewModel.saveNtopngConfig("", 0, "", "", "")
                                                        showNtopCfg = false
                                                    }) { Text("Clear") }
                                                    TextButton(onClick = { showNtopCfg = false }) { Text("Cancel") }
                                                }
                                            }
                                        )
                                    }
                                }
                                "gpu" -> {
                                    uiState.server?.gpu?.let { g ->
                                        val util = (g.utilPercent ?: 0f).coerceIn(0f, 100f)
                                        var showGpuSheet by remember { mutableStateOf(false) }
                                        val totalBars = 16
                                        val litBars = kotlin.math.ceil((util / 100f) * totalBars).toInt().coerceIn(0, totalBars)
                                        androidx.compose.material3.Surface(
                                            color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                            shape = RoundedCornerShape(20.dp),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { showGpuSheet = true }
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            "GPU",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Text(
                                                            "${g.vendor} GPU",
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (g.services.isNotEmpty()) {
                                                            androidx.compose.material3.Surface(
                                                                color = androidx.compose.ui.graphics.Color(0xFF161E30),
                                                                shape = RoundedCornerShape(50),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1F94A3B8))
                                                            ) {
                                                                Text(
                                                                    text = "${g.services.size} ${if (g.services.size == 1) "app" else "apps"} ›",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            "${util.toInt()}%",
                                                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                                            color = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                // Clean 16-bar illuminated equalizer frequency meter
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(22.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    for (i in 0 until totalBars) {
                                                        val isLit = i < litBars
                                                        val barCol = if (isLit) {
                                                            if (i % 2 == 0) androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                                            else androidx.compose.ui.graphics.Color(0xFF2DD4BF)
                                                        } else {
                                                            androidx.compose.ui.graphics.Color(0xFF1D2638)
                                                        }
                                                        androidx.compose.foundation.layout.Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .background(barCol, RoundedCornerShape(4.dp))
                                                        )
                                                    }
                                                }
                                                val meta = buildString {
                                                    append(g.name)
                                                    if (g.memoryTotalMb != null) append(" • ${(g.memoryUsedMb ?: 0f).toInt()}/${g.memoryTotalMb.toInt()} MB")
                                                    if (g.tempC != null) append(" • ${g.tempC.toInt()}°C")
                                                    if (g.powerW != null) append(" • ${g.powerW.toInt()}W")
                                                }
                                                Text(
                                                    meta,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (showGpuSheet) {
                                            androidx.compose.material3.AlertDialog(
                                                onDismissRequest = { showGpuSheet = false },
                                                title = { Text("${g.vendor} GPU Details") },
                                                text = {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text(g.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        Text("Utilization: ${util.toInt()}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                        if (g.services.isEmpty()) {
                                                            Text("No containers attached to this GPU.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        } else {
                                                            HorizontalDivider()
                                                            Text("Attached Services", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                                            g.services.forEach { gs ->
                                                                val isAct = gs.state == "active"
                                                                val tag = when {
                                                                    gs.memoryMb != null -> "${gs.memoryMb.toInt()} MB"
                                                                    gs.engine.isNotBlank() -> gs.engine
                                                                    else -> gs.state
                                                                }
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    Text(
                                                                        (if (isAct) "● " else "○ ") + gs.name,
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        fontWeight = FontWeight.Medium
                                                                    )
                                                                    Text(
                                                                        tag,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = if (isAct) androidx.compose.ui.graphics.Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSurfaceVariant
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                },
                                                confirmButton = {
                                                    TextButton(onClick = { showGpuSheet = false }) { Text("Close") }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.incidents.isNotEmpty()) {
            item(key = "incident_timeline") {
                var expanded by remember { mutableStateOf(false) }
                ElevatedCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Incident Timeline (${uiState.incidents.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = viewModel::clearIncidents) {
                                    Text("Clear")
                                }
                                Text(
                                    text = if (expanded) "▾" else "▸",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                        val shown = if (expanded) uiState.incidents else uiState.incidents.take(3)
                        shown.forEach { inc ->
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            val timeStr = remember(inc.timestampMs) {
                                java.text.SimpleDateFormat("MM-dd HH:mm", Locale.US)
                                    .format(java.util.Date(inc.timestampMs))
                            }
                            Text(
                                text = "$timeStr • ${inc.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${inc.summary} (CPU ${inc.cpuPercent.toInt()}% • RAM ${inc.memoryPercent.toInt()}% • Disk ${inc.diskPercent.toInt()}%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (expanded && inc.logSnippet.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = inc.logSnippet,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
}
