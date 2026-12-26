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
import androidx.compose.foundation.layout.height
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

        item {
            io.github.mgs1994.nodevigil.ui.components.BookmarksCard(
                bookmarks = uiState.bookmarks,
                readOnly = readOnly || uiState.serverConfig.connectionMode != ConnectionMode.AGENT,
                onOpenUrl = openUrl,
                onAddBookmark = viewModel::addBookmark,
                onDeleteBookmark = viewModel::deleteBookmark,
                probesById = uiState.bookmarkProbes
            )
        }

        if (uiState.networkUsage.monthTotalGb > 0.0 || uiState.networkUsage.capGb > 0.0) {
            item(key = "data_usage_card") {
                val u = uiState.networkUsage
                var showCapDialog by remember { mutableStateOf(false) }
                var capInput by remember(u.capGb) { mutableStateOf(if (u.capGb > 0) u.capGb.toInt().toString() else "") }
                ElevatedCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Monthly Data Usage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { showCapDialog = true }) {
                                Text("Set Cap")
                            }
                        }
                        Text(
                            text = "${"%.2f".format(u.monthTotalGb)} GB this month (Today ${"%.2f".format(u.todayRxGb + u.todayTxGb)} GB • 7d ${"%.1f".format(u.days7RxGb + u.days7TxGb)} GB)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (u.capGb > 0.0) {
                            val frac = (u.monthTotalGb / u.capGb).toFloat().coerceIn(0f, 1f)
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${(frac * 100).toInt()}% of ${u.capGb.toInt()} GB ISP cap",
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
            }
        }

        if (uiState.kumaStatus.configured) {
            item(key = "uptime_kuma_card") {
                val km = uiState.kumaStatus
                ElevatedCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Uptime Kuma", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (km.error.isNotBlank()) {
                            Text(km.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        } else if (km.monitors.isEmpty()) {
                            Text("No monitors returned from status page.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            km.monitors.forEach { m ->
                                val isUp = m.status == "up"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(m.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    val stats = buildString {
                                        if (m.pingMs != null) append("${m.pingMs}ms")
                                        if (m.uptime24h != null) {
                                            if (isNotEmpty()) append(" • ")
                                            append("${"%.1f".format(m.uptime24h)}%")
                                        }
                                        if (isEmpty()) append(m.status.uppercase())
                                    }
                                    Text(
                                        text = stats,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUp) io.github.mgs1994.nodevigil.ui.theme.StatusColors.running else io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                                    )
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
