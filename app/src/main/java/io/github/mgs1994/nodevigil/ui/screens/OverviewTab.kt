package io.github.mgs1994.nodevigil.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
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
import androidx.compose.foundation.verticalScroll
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
        val isBetaBuild = io.github.mgs1994.nodevigil.BuildConfig.IS_BETA
        val agentBranch = if (isBetaBuild) "beta" else "main"
        val targetAgentVer = if (isBetaBuild) "5.1.11" else "5.1.3"
        val agentVer = uiState.server?.agentVersion
        val agentBaseVer = agentVer?.substringBefore(".beta")?.trim()
        val isAgentMode = !uiState.serverConfig.useDemoMode &&
            uiState.serverConfig.connectionMode == ConnectionMode.AGENT
        val agentOutdated = isAgentMode &&
            uiState.server != null &&
            (agentBaseVer.isNullOrBlank() || AppUpdater.isVersionNewer(targetAgentVer, agentBaseVer))
        if (agentOutdated) {
            item(key = "agent_outdated_banner") {
                Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StatusColors.accent.copy(alpha = 0.40f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(StatusColors.accent)
                            )
                            Text(
                                text = if (agentVer == null) {
                                    "Server Agent Update Required"
                                } else {
                                    "Agent Update Available: v$agentVer → v$targetAgentVer"
                                },
                                color = StatusColors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = StatusColors.accent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (isBetaBuild) "BETA" else "STABLE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StatusColors.accent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = "Pull the latest signed server_agent.py from the $agentBranch channel to keep metrics & security rules in sync.",
                            color = StatusColors.textMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!readOnly && agentVer != null) {
                                Surface(
                                    color = StatusColors.accent,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable(enabled = !uiState.isUpdatingAgent, onClick = viewModel::updateServerAgent)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (uiState.isUpdatingAgent) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(13.dp),
                                                strokeWidth = 2.dp,
                                                color = Color(0xFF002438)
                                            )
                                            Text("Updating…", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF002438))
                                        } else {
                                            Text("Update Agent", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF002438))
                                        }
                                    }
                                }
                            }
                            Surface(
                                color = StatusColors.pillBg,
                                shape = RoundedCornerShape(50),
                                border = androidx.compose.foundation.BorderStroke(1.dp, StatusColors.border),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        clipboard.setText(
                                            AnnotatedString(
                                                "curl -fsSL https://raw.githubusercontent.com/MGS1994/nodevigil/$agentBranch/server-agent/install.sh | bash"
                                            )
                                        )
                                    }
                            ) {
                                Text(
                                    text = "Copy Command",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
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
            val knownKeys = listOf("data_usage", "lan_devices", "kuma", "bookmarks")
            val orderedKeys = remember(uiState.serverConfig.overviewTileOrder) {
                val base = uiState.serverConfig.overviewTileOrder.filter { it in knownKeys }
                base + knownKeys.filter { it !in base }
            }
            val hidden = uiState.serverConfig.hiddenOverviewTiles
            val tileLabels = mapOf(
                "data_usage" to "Data Usage",
                "lan_devices" to "Devices",
                "kuma" to "Uptime Kuma",
                "bookmarks" to "Bookmarks"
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
                    val dlgBg = StatusColors.sheetBg
                    val dlgCard = StatusColors.cardBg
                    val dlgBorder = androidx.compose.ui.graphics.Color(0x1F94A3B8)
                    val dlgSky = androidx.compose.ui.graphics.Color(0xFF38BDF8)
                    val dlgMuted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                    val dlgDim = androidx.compose.ui.graphics.Color(0xFF64748B)
                    val minimalHidden = setOf("bookmarks", "kuma", "lan_devices", "gpu")
                    val homelabHidden = setOf("lan_devices")
                    val activePreset = when {
                        hidden == minimalHidden -> 0
                        hidden == homelabHidden -> 1
                        hidden.isEmpty() -> 2
                        else -> -1
                    }
                    androidx.compose.ui.window.Dialog(onDismissRequest = { showCustomizeDialog = false }) {
                        androidx.compose.material3.Surface(
                            color = dlgBg,
                            contentColor = androidx.compose.ui.graphics.Color.White,
                            shape = RoundedCornerShape(22.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Header
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Customize Overview",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = StatusColors.textPrimary
                                        )
                                        Text(
                                            text = "Choose visible modules & order",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = dlgMuted
                                        )
                                    }
                                    androidx.compose.material3.Surface(
                                        color = StatusColors.pillBg,
                                        shape = CircleShape,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable { showCustomizeDialog = false }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "×",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = dlgMuted
                                            )
                                        }
                                    }
                                }

                                // Presets segmented bar
                                Text(
                                    text = "PRESETS",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
                                        letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)
                                    ),
                                    color = dlgDim,
                                    fontWeight = FontWeight.SemiBold
                                )
                                androidx.compose.material3.Surface(
                                    color = StatusColors.sheetBg,
                                    shape = RoundedCornerShape(50),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        listOf("Minimal", "Homelab", "Full").forEachIndexed { pIdx, pLabel ->
                                            val sel = activePreset == pIdx
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(
                                                        if (sel) dlgSky.copy(alpha = 0.18f)
                                                        else androidx.compose.ui.graphics.Color.Transparent
                                                    )
                                                    .clickable {
                                                        when (pIdx) {
                                                            0 -> viewModel.updateOverviewLayout(knownKeys, minimalHidden)
                                                            1 -> viewModel.updateOverviewLayout(
                                                                listOf("data_usage", "gpu", "kuma", "bookmarks", "lan_devices"),
                                                                homelabHidden
                                                            )
                                                            else -> viewModel.updateOverviewLayout(knownKeys, emptySet())
                                                        }
                                                    }
                                                    .padding(vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = pLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (sel) dlgSky else dlgMuted,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                // Modules grouped card
                                Text(
                                    text = "MODULES",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
                                        letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)
                                    ),
                                    color = dlgDim,
                                    fontWeight = FontWeight.SemiBold
                                )
                                androidx.compose.material3.Surface(
                                    color = dlgCard,
                                    contentColor = androidx.compose.ui.graphics.Color.White,
                                    shape = RoundedCornerShape(16.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        orderedKeys.forEachIndexed { rIdx, key ->
                                            val isVisible = key !in hidden
                                            val (iconText, iconColor) = when (key) {
                                                "data_usage" -> "◔" to dlgSky
                                                "lan_devices" -> "◉" to androidx.compose.ui.graphics.Color(0xFF34D399)
                                                "bookmarks" -> "★" to androidx.compose.ui.graphics.Color(0xFFA78BFA)
                                                else -> "♥" to dlgMuted
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(iconColor.copy(alpha = if (isVisible) 0.16f else 0.08f))
                                                    ) {
                                                        Text(
                                                            text = iconText,
                                                            color = if (isVisible) iconColor else dlgDim,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    Text(
                                                        text = tileLabels[key] ?: key,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        color = if (isVisible) androidx.compose.ui.graphics.Color.White else dlgMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    androidx.compose.material3.Surface(
                                                        color = StatusColors.pillBg,
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                                        modifier = Modifier
                                                            .size(28.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable(enabled = rIdx > 0) {
                                                                val next = orderedKeys.toMutableList()
                                                                val tmp = next[rIdx]
                                                                next[rIdx] = next[rIdx - 1]
                                                                next[rIdx - 1] = tmp
                                                                viewModel.updateOverviewLayout(next, hidden)
                                                            }
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Text(
                                                                "↑",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = if (rIdx > 0) androidx.compose.ui.graphics.Color.White else dlgDim.copy(alpha = 0.4f)
                                                            )
                                                        }
                                                    }
                                                    androidx.compose.material3.Surface(
                                                        color = StatusColors.pillBg,
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                                        modifier = Modifier
                                                            .size(28.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable(enabled = rIdx < orderedKeys.lastIndex) {
                                                                val next = orderedKeys.toMutableList()
                                                                val tmp = next[rIdx]
                                                                next[rIdx] = next[rIdx + 1]
                                                                next[rIdx + 1] = tmp
                                                                viewModel.updateOverviewLayout(next, hidden)
                                                            }
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Text(
                                                                "↓",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = if (rIdx < orderedKeys.lastIndex) androidx.compose.ui.graphics.Color.White else dlgDim.copy(alpha = 0.4f)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    androidx.compose.material3.Switch(
                                                        checked = isVisible,
                                                        onCheckedChange = { show ->
                                                            val nextHidden = if (show) hidden - key else hidden + key
                                                            viewModel.updateOverviewLayout(orderedKeys, nextHidden)
                                                        },
                                                        colors = androidx.compose.material3.SwitchDefaults.colors(
                                                            checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                                                            checkedTrackColor = dlgSky,
                                                            uncheckedThumbColor = dlgMuted,
                                                            uncheckedTrackColor = StatusColors.border,
                                                            uncheckedBorderColor = dlgBorder
                                                        )
                                                    )
                                                }
                                            }
                                            if (rIdx < orderedKeys.lastIndex) {
                                                HorizontalDivider(
                                                    color = dlgBorder,
                                                    thickness = 0.75.dp,
                                                    modifier = Modifier.padding(horizontal = 12.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Footer
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    androidx.compose.material3.Surface(
                                        color = StatusColors.pillBg,
                                        shape = RoundedCornerShape(12.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, dlgBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { viewModel.resetOverviewLayout() }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 11.dp)
                                        ) {
                                            Text(
                                                "Reset",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = StatusColors.textPrimary
                                            )
                                        }
                                    }
                                    androidx.compose.material3.Surface(
                                        color = dlgSky,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { showCustomizeDialog = false }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 11.dp)
                                        ) {
                                            Text(
                                                "Done",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = androidx.compose.ui.graphics.Color(0xFF04101C)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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
                                    var selectedLanDevice by remember { mutableStateOf<io.github.mgs1994.nodevigil.data.model.NetworkDeviceInfo?>(null) }
                                    var capInput by remember(u.capGb) { mutableStateOf(if (u.capGb > 0) u.capGb.toInt().toString() else "") }
                                    var cycleDayInput by remember(u.cycleStartDay) { mutableStateOf(u.cycleStartDay.coerceIn(1, 28).toString()) }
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
                                                Text("Data Usage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                val capLabel = if (u.capGb > 0.0) {
                                                    val frac = (u.monthTotalGb / u.capGb).toFloat().coerceIn(0f, 1f)
                                                    "${(frac * 100).toInt()}% of ${if (u.capGb >= 1000.0) "${"%.2f".format(u.capGb / 1024.0)} TB" else "${u.capGb.toInt()} GB"} ›"
                                                } else {
                                                    "Details ›"
                                                }
                                                Text(
                                                    text = capLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            // Side-by-side: Big total left + 14-day dark-track stacked chart right
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = "${"%.1f".format(u.monthTotalGb)} GB",
                                                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = "↓ ${"%.1f".format(u.monthRxGb)} • ↑ ${"%.1f".format(u.monthTxGb)} GB",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                val dayMap = u.daily.associateBy { it.day }
                                                val cal = java.util.Calendar.getInstance()
                                                val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                                                val slots = (11 downTo 0).map { offset ->
                                                    val c = cal.clone() as java.util.Calendar
                                                    c.add(java.util.Calendar.DAY_OF_YEAR, -offset)
                                                    val key = fmt.format(c.time)
                                                    dayMap[key] ?: io.github.mgs1994.nodevigil.data.model.DailyDataUsage(key, 0.0, 0.0)
                                                }
                                                val maxDay = slots.maxOf { (it.rxGb + it.txGb) }.coerceAtLeast(0.01)
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.Bottom
                                                ) {
                                                    slots.forEach { d ->
                                                        val rxF = (d.rxGb / maxDay).toFloat().coerceIn(0f, 1f)
                                                        val txF = (d.txGb / maxDay).toFloat().coerceIn(0f, 1f)
                                                        androidx.compose.foundation.layout.Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .background(StatusColors.trackBg, RoundedCornerShape(4.dp)),
                                                            contentAlignment = Alignment.BottomCenter
                                                        ) {
                                                            if (rxF > 0f || txF > 0f) {
                                                                Column(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.Bottom)
                                                                ) {
                                                                    if (txF > 0f) {
                                                                        androidx.compose.foundation.layout.Box(
                                                                            modifier = Modifier
                                                                                .fillMaxWidth()
                                                                                .height((txF * 44f).coerceAtLeast(3f).dp)
                                                                                .background(androidx.compose.ui.graphics.Color(0xFF818CF8), RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                                                        )
                                                                    }
                                                                    if (rxF > 0f) {
                                                                        androidx.compose.foundation.layout.Box(
                                                                            modifier = Modifier
                                                                                .fillMaxWidth()
                                                                                .height((rxF * 44f).coerceAtLeast(3f).dp)
                                                                                .background(androidx.compose.ui.graphics.Color(0xFF38BDF8), RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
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
                                    if (showCapDialog) {
                                        androidx.compose.material3.AlertDialog(
                                            onDismissRequest = { showCapDialog = false },
                                            title = { Text("Data Cap & Billing Cycle") },
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = capInput,
                                                        onValueChange = { capInput = it },
                                                        label = { Text("Cap (GB, 0 to clear)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    androidx.compose.material3.OutlinedTextField(
                                                        value = cycleDayInput,
                                                        onValueChange = { cycleDayInput = it.filter { ch -> ch.isDigit() }.take(2) },
                                                        label = { Text("Billing Cycle Start Day (1–28)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    Text(
                                                        "Alerts fire via webhook once per cycle at 80% and 95%.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            confirmButton = {
                                                Button(onClick = {
                                                    val csd = (cycleDayInput.toIntOrNull() ?: 1).coerceIn(1, 28)
                                                    viewModel.saveNetworkUsageCap(capInput.toDoubleOrNull() ?: 0.0, csd)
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
                                        val emerald = androidx.compose.ui.graphics.Color(0xFF34D399)
                                        val muted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                                        val borderSubtle = androidx.compose.ui.graphics.Color(0x1F94A3B8)
                                        val trackColor = StatusColors.trackBg
                                        val lanStats = uiState.lanDevicesStatus
                                        val showLanTotals = usageTab == "lan" && lanStats.configured
                                        val liveDeviceCount = lanStats.devices.count { it.active }
                                        val capFrac = if (u.capGb > 0.0) (u.monthTotalGb / u.capGb).toFloat().coerceIn(0f, 1f) else 0f
                                        val cycleSub = buildString {
                                            if (u.cycleStart.isNotBlank() && u.cycleEnd.isNotBlank()) {
                                                append("Cycle ${u.cycleStart.takeLast(5)} – ${u.cycleEnd.takeLast(5)}")
                                            } else {
                                                append("Billing Cycle")
                                            }
                                            if (u.capGb > 0.0) {
                                                val capTxt = if (u.capGb >= 1000.0) "${"%.2f".format(u.capGb / 1024.0)} TB" else "${u.capGb.toInt()} GB"
                                                append(" • ${(capFrac * 100).toInt()}% of $capTxt")
                                            }
                                        }
                                        val kpiToday = if (showLanTotals) {
                                            formatLanBytes(lanStats.todayRxBytes + lanStats.todayTxBytes)
                                        } else {
                                            "${"%.1f".format(u.todayRxGb + u.todayTxGb)} GB"
                                        }
                                        val kpi7d = if (showLanTotals) {
                                            formatLanBytes(lanStats.days7RxBytes + lanStats.days7TxBytes)
                                        } else {
                                            "${"%.1f".format(u.days7RxGb + u.days7TxGb)} GB"
                                        }
                                        val kpiMonth = if (showLanTotals) {
                                            formatLanBytes(lanStats.monthRxBytes + lanStats.monthTxBytes)
                                        } else {
                                            "${"%.1f".format(u.monthTotalGb)} GB"
                                        }
                                        val dlLegend = if (showLanTotals) formatLanBytes(lanStats.monthRxBytes) else "${"%.2f".format(u.monthRxGb)} GB"
                                        val ulLegend = if (showLanTotals) formatLanBytes(lanStats.monthTxBytes) else "${"%.2f".format(u.monthTxGb)} GB"

                                        androidx.compose.ui.window.Dialog(
                                            onDismissRequest = { showDetailDialog = false },
                                            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                                        ) {
                                            androidx.compose.material3.Surface(
                                                color = StatusColors.sheetBg,
                                                shape = RoundedCornerShape(26.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 20.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .padding(horizontal = 18.dp, vertical = 14.dp)
                                                        .verticalScroll(rememberScrollState()),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    // Subtle sheet handle
                                                    androidx.compose.foundation.layout.Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(bottom = 2.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        androidx.compose.foundation.layout.Box(
                                                            modifier = Modifier
                                                                .width(36.dp)
                                                                .height(4.dp)
                                                                .clip(RoundedCornerShape(50))
                                                                .background(androidx.compose.ui.graphics.Color(0x3394A3B8))
                                                        )
                                                    }
                                                    // Header row
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.Top
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(
                                                                "Data Usage",
                                                                style = MaterialTheme.typography.titleLarge,
                                                                fontWeight = FontWeight.Bold,
                                                                color = StatusColors.textPrimary
                                                            )
                                                            Text(
                                                                cycleSub,
                                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                color = muted
                                                            )
                                                        }
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            androidx.compose.material3.Surface(
                                                                color = StatusColors.pillBg,
                                                                shape = RoundedCornerShape(50),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                                modifier = Modifier.clickable {
                                                                    showDetailDialog = false
                                                                    showCapDialog = true
                                                                }
                                                            ) {
                                                                Text(
                                                                    "Limit",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = StatusColors.textPrimary,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                                )
                                                            }
                                                            androidx.compose.material3.Surface(
                                                                color = StatusColors.pillBg,
                                                                shape = androidx.compose.foundation.shape.CircleShape,
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                                modifier = Modifier
                                                                    .size(30.dp)
                                                                    .clickable { showDetailDialog = false }
                                                            ) {
                                                                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                                                    Text(
                                                                        "✕",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = muted,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    // Billing cycle gradient progress bar
                                                    if (u.capGb > 0.0) {
                                                        androidx.compose.foundation.layout.Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(6.dp)
                                                                .clip(RoundedCornerShape(50))
                                                                .background(trackColor)
                                                        ) {
                                                            if (capFrac > 0.005f) {
                                                                androidx.compose.foundation.layout.Box(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth(capFrac.coerceAtLeast(0.02f))
                                                                        .fillMaxHeight()
                                                                        .clip(RoundedCornerShape(50))
                                                                        .background(
                                                                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                                                listOf(sky, indigo)
                                                                            )
                                                                        )
                                                                )
                                                            }
                                                        }
                                                    }
                                                    // 3 elevated KPI bento cards
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        val cycleLabel = if (u.cycleStartDay > 1) "CYCLE" else "MONTH"
                                                        listOf(
                                                            "TODAY" to kpiToday,
                                                            "7 DAYS" to kpi7d,
                                                            cycleLabel to kpiMonth
                                                        ).forEach { (lbl, v) ->
                                                            androidx.compose.material3.Surface(
                                                                color = StatusColors.cardBg,
                                                                shape = RoundedCornerShape(14.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                                ) {
                                                                    Text(
                                                                        lbl,
                                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                                            fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                                            letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp)
                                                                        ),
                                                                        color = muted,
                                                                        fontWeight = FontWeight.Medium
                                                                    )
                                                                    Text(
                                                                        v,
                                                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                                        color = StatusColors.textPrimary,
                                                                        fontWeight = FontWeight.Bold,
                                                                        maxLines = 1
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    // Full-width unified segmented pill switcher
                                                    if (lanStats.configured) {
                                                        androidx.compose.material3.Surface(
                                                            color = StatusColors.sheetBg,
                                                            shape = RoundedCornerShape(50),
                                                            border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(3.dp),
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                val svcSel = usageTab == "services"
                                                                androidx.compose.material3.Surface(
                                                                    color = if (svcSel) StatusColors.pillBg else androidx.compose.ui.graphics.Color.Transparent,
                                                                    shape = RoundedCornerShape(50),
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .clickable { usageTab = "services" }
                                                                ) {
                                                                    androidx.compose.foundation.layout.Box(
                                                                        contentAlignment = Alignment.Center,
                                                                        modifier = Modifier.padding(vertical = 8.dp)
                                                                    ) {
                                                                        Text(
                                                                            "Services",
                                                                            style = MaterialTheme.typography.labelMedium,
                                                                            color = if (svcSel) StatusColors.accent else muted,
                                                                            fontWeight = if (svcSel) FontWeight.Bold else FontWeight.Medium
                                                                        )
                                                                    }
                                                                }
                                                                val lanSel = usageTab == "lan"
                                                                androidx.compose.material3.Surface(
                                                                    color = if (lanSel) StatusColors.pillBg else androidx.compose.ui.graphics.Color.Transparent,
                                                                    shape = RoundedCornerShape(50),
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .clickable { usageTab = "lan" }
                                                                ) {
                                                                    Row(
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.Center,
                                                                        modifier = Modifier.padding(vertical = 8.dp)
                                                                    ) {
                                                                        Text(
                                                                            if (liveDeviceCount > 0) "Devices • $liveDeviceCount live" else "Devices (${lanStats.devices.size})",
                                                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                                            color = if (lanSel) StatusColors.accent else muted,
                                                                            fontWeight = if (lanSel) FontWeight.Bold else FontWeight.Medium
                                                                        )
                                                                        if (liveDeviceCount > 0) {
                                                                            Spacer(Modifier.width(6.dp))
                                                                            androidx.compose.foundation.layout.Box(
                                                                                modifier = Modifier
                                                                                    .size(6.dp)
                                                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                                                    .background(emerald)
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    // 14-Day Usage chart card
                                                    androidx.compose.material3.Surface(
                                                        color = StatusColors.cardBg,
                                                        shape = RoundedCornerShape(16.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.padding(12.dp),
                                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Text(
                                                                    "14-Day Usage",
                                                                    style = MaterialTheme.typography.labelLarge,
                                                                    color = StatusColors.textPrimary,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                                    Text("● ↓ $dlLegend", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = sky)
                                                                    Text("● ↑ $ulLegend", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = indigo)
                                                                }
                                                            }
                                                            val dayMap = u.daily.associateBy { it.day }
                                                            val cal = java.util.Calendar.getInstance()
                                                            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                                            val slots = (13 downTo 0).map { offset ->
                                                                val c = cal.clone() as java.util.Calendar
                                                                c.add(java.util.Calendar.DAY_OF_YEAR, -offset)
                                                                val key = fmt.format(c.time)
                                                                dayMap[key] ?: io.github.mgs1994.nodevigil.data.model.DailyDataUsage(key, 0.0, 0.0)
                                                            }
                                                            val maxDay = slots.maxOf { it.rxGb + it.txGb }.coerceAtLeast(0.01)
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(64.dp),
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                                verticalAlignment = Alignment.Bottom
                                                            ) {
                                                                slots.forEach { d ->
                                                                    val tot = d.rxGb + d.txGb
                                                                    val totFrac = (tot / maxDay).toFloat().coerceIn(0f, 1f)
                                                                    val rxRatio = if (tot > 0.0) (d.rxGb / tot).toFloat() else 0.5f
                                                                    androidx.compose.foundation.layout.Box(
                                                                        modifier = Modifier
                                                                            .weight(1f)
                                                                            .fillMaxHeight()
                                                                            .clip(RoundedCornerShape(4.dp))
                                                                            .background(trackColor),
                                                                        contentAlignment = Alignment.BottomCenter
                                                                    ) {
                                                                        if (totFrac > 0.001f) {
                                                                            Column(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .fillMaxHeight(totFrac.coerceAtLeast(0.06f))
                                                                            ) {
                                                                                val txR = (1f - rxRatio).coerceAtLeast(0f)
                                                                                if (txR > 0.01f) {
                                                                                    androidx.compose.foundation.layout.Box(
                                                                                        Modifier.fillMaxWidth().weight(txR).background(indigo)
                                                                                    )
                                                                                }
                                                                                if (rxRatio > 0.01f) {
                                                                                    androidx.compose.foundation.layout.Box(
                                                                                        Modifier.fillMaxWidth().weight(rxRatio).background(sky)
                                                                                    )
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    // Sleek list card (Services or Devices)
                                                    androidx.compose.material3.Surface(
                                                        color = StatusColors.cardBg,
                                                        shape = RoundedCornerShape(16.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, borderSubtle),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                                            if (usageTab == "services") {
                                                                val svcs = u.services.sortedByDescending { it.monthTotalGb }
                                                                if (svcs.isEmpty()) {
                                                                    Text(
                                                                        "No per-service usage recorded yet (updates every 60s).",
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = muted,
                                                                        modifier = Modifier.padding(vertical = 10.dp)
                                                                    )
                                                                } else {
                                                                    val maxS = svcs.maxOf { it.monthTotalGb }.coerceAtLeast(0.001)
                                                                    svcs.take(10).forEachIndexed { idx, s ->
                                                                        val rxF = (s.monthRxGb / maxS).toFloat().coerceIn(0f, 1f)
                                                                        val txF = (s.monthTxGb / maxS).toFloat().coerceIn(0f, 1f)
                                                                        val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                                        Column(
                                                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                            modifier = Modifier
                                                                                .fillMaxWidth()
                                                                                .padding(vertical = 8.dp)
                                                                        ) {
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth(),
                                                                                verticalAlignment = Alignment.CenterVertically,
                                                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                                            ) {
                                                                                androidx.compose.material3.Surface(
                                                                                    color = StatusColors.innerCardBg,
                                                                                    shape = RoundedCornerShape(10.dp),
                                                                                    modifier = Modifier.size(32.dp)
                                                                                ) {
                                                                                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                                                                        Text("⬡", color = sky, style = MaterialTheme.typography.labelLarge)
                                                                                    }
                                                                                }
                                                                                Column(modifier = Modifier.weight(1f)) {
                                                                                    Text(
                                                                                        s.id,
                                                                                        style = MaterialTheme.typography.bodyMedium,
                                                                                        fontWeight = FontWeight.SemiBold,
                                                                                        color = StatusColors.textPrimary,
                                                                                        maxLines = 1,
                                                                                        overflow = TextOverflow.Ellipsis
                                                                                    )
                                                                                    Text(
                                                                                        "↓ ${"%.2f".format(s.monthRxGb)} • ↑ ${"%.2f".format(s.monthTxGb)} GB",
                                                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                                                            fontFeatureSettings = "tnum",
                                                                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                                                        ),
                                                                                        color = muted
                                                                                    )
                                                                                }
                                                                                Text(
                                                                                    "${"%.2f".format(s.monthTotalGb)} GB",
                                                                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                                                    fontWeight = FontWeight.Bold,
                                                                                    color = StatusColors.textPrimary
                                                                                )
                                                                            }
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(trackColor),
                                                                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                                            ) {
                                                                                if (rxF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(rxF.coerceAtLeast(0.01f)).background(sky))
                                                                                if (txF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(txF.coerceAtLeast(0.01f)).background(indigo))
                                                                                if (remF > 0.001f) Spacer(Modifier.weight(remF))
                                                                            }
                                                                        }
                                                                        if (idx < svcs.take(10).lastIndex) {
                                                                            androidx.compose.foundation.layout.Box(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .height(1.dp)
                                                                                    .background(androidx.compose.ui.graphics.Color(0x1494A3B8))
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            } else {
                                                                val devs = lanStats.devices.sortedWith(
                                                                    compareByDescending<io.github.mgs1994.nodevigil.data.model.NetworkDeviceInfo> { it.totalBytes }
                                                                        .thenByDescending { it.rxMbps + it.txMbps }
                                                                )
                                                                if (devs.isEmpty()) {
                                                                    Text(
                                                                        "No active LAN devices reported yet.",
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = muted,
                                                                        modifier = Modifier.padding(vertical = 10.dp)
                                                                    )
                                                                } else {
                                                                    val maxD = devs.maxOf { it.totalBytes }.coerceAtLeast(1L).toDouble()
                                                                    devs.take(12).forEachIndexed { idx, d ->
                                                                        val rxF = (d.rxBytes / maxD).toFloat().coerceIn(0f, 1f)
                                                                        val txF = (d.txBytes / maxD).toFloat().coerceIn(0f, 1f)
                                                                        val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                                        val displayName = d.alias.ifBlank { d.hostname.ifBlank { d.ip } }
                                                                        val lowerName = displayName.lowercase()
                                                                        val devGlyph = when {
                                                                            "tv" in lowerName || "roku" in lowerName || "cast" in lowerName -> "▣"
                                                                            "mac" in lowerName || "pc" in lowerName || "laptop" in lowerName || "desktop" in lowerName -> "▭"
                                                                            "wiz" in lowerName || "bulb" in lowerName || "plug" in lowerName || "cam" in lowerName -> "✦"
                                                                            else -> "▯"
                                                                        }
                                                                        val liveMbps = d.rxMbps + d.txMbps
                                                                        val subRight = if (liveMbps >= 0.1f) String.format(Locale.US, "↓ %.1f Mbps ›", liveMbps) else if (d.active) "Active ›" else "Idle ›"
                                                                        Column(
                                                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                            modifier = Modifier
                                                                                .fillMaxWidth()
                                                                                .clip(RoundedCornerShape(10.dp))
                                                                                .clickable { selectedLanDevice = d }
                                                                                .padding(vertical = 8.dp)
                                                                        ) {
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth(),
                                                                                verticalAlignment = Alignment.CenterVertically,
                                                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                                            ) {
                                                                                androidx.compose.material3.Surface(
                                                                                    color = StatusColors.innerCardBg,
                                                                                    shape = RoundedCornerShape(10.dp),
                                                                                    modifier = Modifier.size(32.dp)
                                                                                ) {
                                                                                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                                                                        Text(devGlyph, color = if (d.active) sky else muted, style = MaterialTheme.typography.labelLarge)
                                                                                    }
                                                                                }
                                                                                Column(modifier = Modifier.weight(1f)) {
                                                                                    Row(
                                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                                    ) {
                                                                                        Text(
                                                                                            displayName,
                                                                                            style = MaterialTheme.typography.bodyMedium,
                                                                                            fontWeight = FontWeight.SemiBold,
                                                                                            color = if (d.active) StatusColors.textPrimary else StatusColors.textSecondary,
                                                                                            maxLines = 1,
                                                                                            overflow = TextOverflow.Ellipsis
                                                                                        )
                                                                                        if (d.active) {
                                                                                            androidx.compose.foundation.layout.Box(
                                                                                                modifier = Modifier
                                                                                                    .size(6.dp)
                                                                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                                                                    .background(emerald)
                                                                                            )
                                                                                        }
                                                                                    }
                                                                                    Text(
                                                                                        d.ip.ifBlank { d.mac.uppercase() },
                                                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                                                            fontFeatureSettings = "tnum",
                                                                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                                                        ),
                                                                                        color = muted,
                                                                                        maxLines = 1
                                                                                    )
                                                                                }
                                                                                Column(horizontalAlignment = Alignment.End) {
                                                                                    Text(
                                                                                        formatLanBytes(d.totalBytes),
                                                                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                                                        fontWeight = FontWeight.Bold,
                                                                                        color = StatusColors.textPrimary
                                                                                    )
                                                                                    Text(
                                                                                        subRight,
                                                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                                        color = if (liveMbps >= 0.1f) sky else muted
                                                                                    )
                                                                                }
                                                                            }
                                                                            Row(
                                                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(trackColor),
                                                                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                                            ) {
                                                                                if (rxF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(rxF.coerceAtLeast(0.01f)).background(sky))
                                                                                if (txF > 0f) androidx.compose.foundation.layout.Box(Modifier.fillMaxHeight().weight(txF.coerceAtLeast(0.01f)).background(indigo))
                                                                                if (remF > 0.001f) Spacer(Modifier.weight(remF))
                                                                            }
                                                                        }
                                                                        if (idx < devs.take(12).lastIndex) {
                                                                            androidx.compose.foundation.layout.Box(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .height(1.dp)
                                                                                    .background(androidx.compose.ui.graphics.Color(0x1494A3B8))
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
                                    }
                                    selectedLanDevice?.let { dev ->
                                        LanDeviceDetailDialog(
                                            device = dev,
                                            viewModel = viewModel,
                                            onDismiss = { selectedLanDevice = null }
                                        )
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
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    km.monitors.chunked(2).forEach { pair ->
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            pair.forEach { m ->
                                                                val isUp = m.status == "up"
                                                                val dotCol = if (isUp) androidx.compose.ui.graphics.Color(0xFF34D399) else io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                                                                val stat = if (m.pingMs != null) "${m.pingMs}ms" else if (m.uptime24h != null) "${"%.1f".format(m.uptime24h)}%" else m.status.uppercase()
                                                                androidx.compose.material3.Surface(
                                                                    color = StatusColors.innerCardBg,
                                                                    shape = RoundedCornerShape(14.dp),
                                                                    border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                                                    modifier = Modifier.weight(1f)
                                                                ) {
                                                                    Row(
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        Row(
                                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            modifier = Modifier.weight(1f)
                                                                        ) {
                                                                            androidx.compose.foundation.layout.Box(
                                                                                modifier = Modifier
                                                                                    .size(7.dp)
                                                                                    .background(dotCol, CircleShape)
                                                                            )
                                                                            Text(m.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                        }
                                                                        Text(stat, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = dotCol, fontWeight = FontWeight.SemiBold)
                                                                    }
                                                                }
                                                            }
                                                            if (pair.size == 1) {
                                                                Spacer(modifier = Modifier.weight(1f))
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
                                    var selectedCardDevice by remember { mutableStateOf<io.github.mgs1994.nodevigil.data.model.NetworkDeviceInfo?>(null) }
                                    var lanModeIn by remember(lan.lanSource) {
                                        mutableStateOf(lan.lanSource.ifBlank { if (lan.ntopngUrl.isNotBlank()) "ntopng" else "off" })
                                    }
                                    var kIfaceIn by remember(lan.kernelIface, lan.defaultIface) {
                                        mutableStateOf(lan.kernelIface.ifBlank { lan.defaultIface })
                                    }
                                    var ntopUrlIn by remember(lan.ntopngUrl) { mutableStateOf(lan.ntopngUrl) }
                                    var ntopIfidIn by remember(lan.ifid) { mutableStateOf(lan.ifid.toString()) }
                                    var ntopTokIn by remember { mutableStateOf("") }
                                    var ntopUserIn by remember(lan.ntopngUser) { mutableStateOf(lan.ntopngUser) }
                                    var ntopPassIn by remember { mutableStateOf("") }
                                    val lanSky = androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                    val lanIndigo = androidx.compose.ui.graphics.Color(0xFF818CF8)
                                    val lanEmerald = androidx.compose.ui.graphics.Color(0xFF34D399)
                                    val lanMuted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                                    val lanBorder = androidx.compose.ui.graphics.Color(0x1F94A3B8)
                                    val lanTrack = StatusColors.trackBg
                                    val lanLiveCount = lan.devices.count { it.active }
                                    androidx.compose.material3.Surface(
                                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                        shape = RoundedCornerShape(20.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "DEVICES",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                        letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)
                                                    ),
                                                    color = lanMuted,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (lanLiveCount > 0) {
                                                        androidx.compose.material3.Surface(
                                                            color = StatusColors.pillBg,
                                                            shape = RoundedCornerShape(50),
                                                            border = androidx.compose.foundation.BorderStroke(1.dp, lanBorder)
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(6.dp)
                                                                        .clip(CircleShape)
                                                                        .background(lanEmerald)
                                                                )
                                                                Text(
                                                                    "$lanLiveCount live",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                    color = StatusColors.textPrimary,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                            }
                                                        }
                                                    }
                                                    androidx.compose.material3.Surface(
                                                        color = StatusColors.pillBg,
                                                        shape = RoundedCornerShape(50),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, lanBorder),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(50))
                                                            .clickable { showNtopCfg = true }
                                                    ) {
                                                        Text(
                                                            "Manage",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = StatusColors.textPrimary,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (lan.error.isNotBlank()) {
                                                Text(lan.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            } else if (lan.devices.isEmpty()) {
                                                Text(
                                                    if (lan.configured) "No active LAN devices reported yet." else "Tap Manage to choose Kernel Counters or ntopng.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = lanMuted
                                                )
                                            } else {
                                                val activeDevs = lan.devices.filter { it.active }
                                                val idleCount = (lan.devices.size - activeDevs.size).coerceAtLeast(0)
                                                if (activeDevs.isEmpty()) {
                                                    Text(
                                                        "No active devices right now.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = lanMuted
                                                    )
                                                } else {
                                                    val sortedDevs = activeDevs.sortedWith(
                                                        compareByDescending<io.github.mgs1994.nodevigil.data.model.NetworkDeviceInfo> { it.totalBytes }
                                                            .thenByDescending { it.rxMbps + it.txMbps }
                                                    )
                                                    val maxDev = sortedDevs.maxOf { it.totalBytes }.coerceAtLeast(1L).toDouble()
                                                    val shown = sortedDevs.take(8)
                                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        shown.forEachIndexed { idx, d ->
                                                            val rxF = (d.rxBytes / maxDev).toFloat().coerceIn(0f, 1f)
                                                            val txF = (d.txBytes / maxDev).toFloat().coerceIn(0f, 1f)
                                                            val remF = (1f - rxF - txF).coerceAtLeast(0f)
                                                            val liveMbps = d.rxMbps + d.txMbps
                                                            Column(
                                                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .clickable { selectedCardDevice = d }
                                                                    .padding(vertical = 7.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Row(
                                                                        modifier = Modifier.weight(1f),
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                    ) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .size(6.dp)
                                                                                .clip(CircleShape)
                                                                                .background(lanEmerald)
                                                                        )
                                                                        Text(
                                                                            text = d.alias.ifBlank { d.hostname.ifBlank { d.ip } },
                                                                            style = MaterialTheme.typography.bodyMedium,
                                                                            fontWeight = FontWeight.Medium,
                                                                            color = StatusColors.textPrimary,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                    }
                                                                    Row(
                                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        Text(
                                                                            text = formatLanBytes(d.totalBytes),
                                                                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            color = StatusColors.textPrimary
                                                                        )
                                                                        if (liveMbps >= 0.1f) {
                                                                            Text(
                                                                                text = String.format(Locale.US, "↓ %.1f Mbps", liveMbps),
                                                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                                color = lanMuted
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .height(4.dp)
                                                                        .clip(RoundedCornerShape(50))
                                                                        .background(lanTrack),
                                                                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                                                                ) {
                                                                    if (rxF > 0f) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .fillMaxHeight()
                                                                                .weight(rxF.coerceAtLeast(0.01f))
                                                                                .background(lanSky)
                                                                        )
                                                                    }
                                                                    if (txF > 0f) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .fillMaxHeight()
                                                                                .weight(txF.coerceAtLeast(0.01f))
                                                                                .background(lanIndigo)
                                                                        )
                                                                    }
                                                                    if (remF > 0.001f) {
                                                                        Spacer(modifier = Modifier.weight(remF))
                                                                    }
                                                                }
                                                                if (d.ip.isNotBlank()) {
                                                                    Text(
                                                                        text = d.ip,
                                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                                            fontFeatureSettings = "tnum",
                                                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                                        ),
                                                                        color = StatusColors.textMuted
                                                                    )
                                                                }
                                                            }
                                                            if (idx < shown.lastIndex) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .height(1.dp)
                                                                        .background(androidx.compose.ui.graphics.Color(0x1494A3B8))
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (idleCount > 0) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(1.dp)
                                                            .background(androidx.compose.ui.graphics.Color(0x1494A3B8))
                                                    )
                                                    Text(
                                                        text = "$idleCount idle hidden • View all in Data Usage",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = lanMuted,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 2.dp),
                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    selectedCardDevice?.let { dev ->
                                        LanDeviceDetailDialog(
                                            device = dev,
                                            viewModel = viewModel,
                                            onDismiss = { selectedCardDevice = null }
                                        )
                                    }
                                    if (showNtopCfg) {
                                        val c = io.github.mgs1994.nodevigil.ui.theme.StatusColors
                                        androidx.compose.ui.window.Dialog(
                                            onDismissRequest = { showNtopCfg = false },
                                            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                                        ) {
                                            Surface(
                                                color = c.sheetBg,
                                                shape = RoundedCornerShape(24.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                modifier = Modifier.fillMaxWidth(0.92f)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .padding(18.dp)
                                                        .verticalScroll(rememberScrollState()),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = "LAN Monitor",
                                                                style = MaterialTheme.typography.titleMedium,
                                                                fontWeight = FontWeight.Bold,
                                                                color = c.textPrimary
                                                            )
                                                            Text(
                                                                text = "Per-device traffic accounting",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = c.textMuted
                                                            )
                                                        }
                                                        Surface(
                                                            color = c.pillBg,
                                                            shape = CircleShape,
                                                            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                            modifier = Modifier
                                                                .size(32.dp)
                                                                .clip(CircleShape)
                                                                .clickable { showNtopCfg = false }
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Default.Clear,
                                                                    contentDescription = "Close",
                                                                    tint = c.textSecondary,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    // Full-width segmented mode bar
                                                    Surface(
                                                        color = c.cardBg,
                                                        shape = RoundedCornerShape(14.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(4.dp),
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            listOf("ntopng" to "ntopng", "kernel" to "Kernel", "off" to "Off").forEach { (k, lbl) ->
                                                                val active = lanModeIn == k
                                                                Surface(
                                                                    color = if (active) c.accent.copy(alpha = 0.16f) else Color.Transparent,
                                                                    shape = RoundedCornerShape(10.dp),
                                                                    border = if (active) androidx.compose.foundation.BorderStroke(1.dp, c.accent.copy(alpha = 0.45f)) else null,
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .clip(RoundedCornerShape(10.dp))
                                                                        .clickable { lanModeIn = k }
                                                                ) {
                                                                    Box(
                                                                        modifier = Modifier.padding(vertical = 8.dp),
                                                                        contentAlignment = Alignment.Center
                                                                    ) {
                                                                        Text(
                                                                            text = lbl,
                                                                            style = MaterialTheme.typography.labelMedium,
                                                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                                            color = if (active) c.accent else c.textMuted
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }

                                                    when (lanModeIn) {
                                                        "ntopng" -> {
                                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                                androidx.compose.material3.OutlinedTextField(
                                                                    value = ntopUrlIn,
                                                                    onValueChange = { ntopUrlIn = it },
                                                                    label = { Text("ntopng URL") },
                                                                    placeholder = { Text("http://127.0.0.1:3000") },
                                                                    singleLine = true,
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                                androidx.compose.material3.OutlinedTextField(
                                                                    value = ntopIfidIn,
                                                                    onValueChange = { ntopIfidIn = it },
                                                                    label = { Text("Interface ID (ifid)") },
                                                                    singleLine = true,
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                                androidx.compose.material3.OutlinedTextField(
                                                                    value = ntopTokIn,
                                                                    onValueChange = { ntopTokIn = it },
                                                                    label = { Text(if (lan.hasToken) "API Token (saved — blank keeps)" else "API Token (recommended)") },
                                                                    singleLine = true,
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                                androidx.compose.material3.OutlinedTextField(
                                                                    value = ntopUserIn,
                                                                    onValueChange = { ntopUserIn = it },
                                                                    label = { Text("Username (optional)") },
                                                                    singleLine = true,
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                                androidx.compose.material3.OutlinedTextField(
                                                                    value = ntopPassIn,
                                                                    onValueChange = { ntopPassIn = it },
                                                                    label = { Text(if (lan.hasPassword) "Password (saved — blank keeps)" else "Password (optional)") },
                                                                    singleLine = true,
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                        "kernel" -> {
                                                            Surface(
                                                                color = c.cardBg,
                                                                shape = RoundedCornerShape(12.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                ) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .size(7.dp)
                                                                            .clip(CircleShape)
                                                                            .background(c.running)
                                                                    )
                                                                    Text(
                                                                        text = "iptables counters • Pi-hole DHCP names",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = c.textSecondary
                                                                    )
                                                                }
                                                            }
                                                            Surface(
                                                                color = c.cardBg,
                                                                shape = RoundedCornerShape(16.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.padding(12.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "Network Interface",
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = c.textPrimary
                                                                    )
                                                                    androidx.compose.material3.OutlinedTextField(
                                                                        value = kIfaceIn,
                                                                        onValueChange = { kIfaceIn = it },
                                                                        placeholder = {
                                                                            Text(
                                                                                lan.defaultIface.ifBlank { "eno1" },
                                                                                fontFamily = FontFamily.Monospace
                                                                            )
                                                                        },
                                                                        supportingText = {
                                                                            Text(
                                                                                "Leave blank for auto-detection",
                                                                                style = MaterialTheme.typography.labelSmall,
                                                                                color = c.textMuted
                                                                            )
                                                                        },
                                                                        singleLine = true,
                                                                        shape = RoundedCornerShape(12.dp),
                                                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                                                        modifier = Modifier.fillMaxWidth()
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        else -> {
                                                            Surface(
                                                                color = c.cardBg,
                                                                shape = RoundedCornerShape(14.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Text(
                                                                    text = "LAN device tracking is disabled. Existing historical totals stay preserved.",
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = c.textMuted,
                                                                    modifier = Modifier.padding(12.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 4.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Turn Off",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = c.stopped,
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable {
                                                                    viewModel.saveNtopngConfig("", 0, "", "", "", "off", "")
                                                                    showNtopCfg = false
                                                                }
                                                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                                        )
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Surface(
                                                                color = c.cardBg,
                                                                shape = RoundedCornerShape(12.dp),
                                                                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(12.dp))
                                                                    .clickable { showNtopCfg = false }
                                                            ) {
                                                                Text(
                                                                    text = "Cancel",
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = c.textSecondary,
                                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                                                )
                                                            }
                                                            Surface(
                                                                color = c.accent,
                                                                shape = RoundedCornerShape(12.dp),
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(12.dp))
                                                                    .clickable {
                                                                        viewModel.saveNtopngConfig(
                                                                            url = ntopUrlIn.trim(),
                                                                            ifid = ntopIfidIn.toIntOrNull() ?: 0,
                                                                            token = ntopTokIn.trim().ifBlank { null },
                                                                            user = ntopUserIn.trim(),
                                                                            password = ntopPassIn.trim().ifBlank { null },
                                                                            lanSource = lanModeIn,
                                                                            kernelIface = kIfaceIn.trim()
                                                                        )
                                                                        showNtopCfg = false
                                                                    }
                                                            ) {
                                                                Text(
                                                                    text = "Save",
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color(0xFF002438),
                                                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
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
                                                                color = StatusColors.innerCardBg,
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
                                                            StatusColors.trackBg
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
                val incAmber = androidx.compose.ui.graphics.Color(0xFFF59E0B)
                val incRed = androidx.compose.ui.graphics.Color(0xFFEF4444)
                val incSky = androidx.compose.ui.graphics.Color(0xFF38BDF8)
                val incMuted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                val incChipBg = StatusColors.pillBg
                val incRail = androidx.compose.ui.graphics.Color(0x3394A3B8)
                val incBorder = androidx.compose.ui.graphics.Color(0x1F94A3B8)
                androidx.compose.material3.Surface(
                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "INCIDENTS",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                                        letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)
                                    ),
                                    color = incMuted,
                                    fontWeight = FontWeight.SemiBold
                                )
                                androidx.compose.material3.Surface(
                                    color = incAmber.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = "${uiState.incidents.size}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = incAmber,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                androidx.compose.material3.Surface(
                                    color = StatusColors.pillBg,
                                    shape = RoundedCornerShape(50),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, incBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { viewModel.clearIncidents() }
                                ) {
                                    Text(
                                        text = "Clear",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusColors.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = if (expanded) "▾" else "▸",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = incMuted
                                )
                            }
                        }

                        val shown = if (expanded) uiState.incidents else uiState.incidents.take(3)
                        Column {
                            shown.forEachIndexed { idx, inc ->
                                val isCritical = inc.cpuPercent >= 95f || inc.memoryPercent >= 95f || inc.diskPercent >= 95f ||
                                    inc.title.contains("down", ignoreCase = true) || inc.title.contains("fail", ignoreCase = true)
                                val isWarn = inc.cpuPercent >= 80f || inc.memoryPercent >= 80f || inc.diskPercent >= 80f ||
                                    inc.title.contains("high", ignoreCase = true)
                                val dotColor = when {
                                    isCritical -> incRed
                                    isWarn -> incAmber
                                    else -> incSky
                                }
                                // Strip leading "host: " and extract trailing "(93%)" into a clean pill
                                val rawTitle = inc.title.substringAfter(": ").trim()
                                val pctMatch = remember(rawTitle) { Regex("\\((\\d+%)\\)\\s*$").find(rawTitle) }
                                val cleanTitle = if (pctMatch != null) rawTitle.removeRange(pctMatch.range).trim() else rawTitle
                                val pctBadge = pctMatch?.groupValues?.getOrNull(1)
                                val timeStr = remember(inc.timestampMs) {
                                    val nowCal = java.util.Calendar.getInstance()
                                    val incCal = java.util.Calendar.getInstance().apply { timeInMillis = inc.timestampMs }
                                    val sameDay = nowCal.get(java.util.Calendar.YEAR) == incCal.get(java.util.Calendar.YEAR) &&
                                        nowCal.get(java.util.Calendar.DAY_OF_YEAR) == incCal.get(java.util.Calendar.DAY_OF_YEAR)
                                    java.text.SimpleDateFormat(if (sameDay) "HH:mm" else "MM-dd HH:mm", Locale.US)
                                        .format(java.util.Date(inc.timestampMs))
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Vertical timeline rail + severity dot
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(12.dp)
                                    ) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        if (idx < shown.lastIndex) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.5.dp)
                                                    .weight(1f)
                                                    .padding(top = 4.dp)
                                                    .background(incRail)
                                            )
                                        }
                                    }

                                    // Incident content
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(bottom = if (idx < shown.lastIndex) 14.dp else 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = cleanTitle,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = StatusColors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (!pctBadge.isNullOrBlank()) {
                                                    androidx.compose.material3.Surface(
                                                        color = dotColor.copy(alpha = 0.16f),
                                                        shape = RoundedCornerShape(50)
                                                    ) {
                                                        Text(
                                                            text = pctBadge,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                            color = dotColor,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = timeStr,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = incMuted
                                            )
                                        }
                                        // Single-row compact metric chips
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf(
                                                "CPU ${inc.cpuPercent.toInt()}%",
                                                "RAM ${inc.memoryPercent.toInt()}%",
                                                "Disk ${inc.diskPercent.toInt()}%"
                                            ).forEach { metric ->
                                                androidx.compose.material3.Surface(
                                                    color = incChipBg,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = metric,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                        color = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (expanded && inc.logSnippet.isNotBlank()) {
                                            androidx.compose.material3.Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = androidx.compose.ui.graphics.Color(0xFF070A10),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, incBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = inc.logSnippet,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                    ),
                                                    color = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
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
            }
        }
}

private fun formatLanBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L).toDouble()
    return when {
        b >= 1_073_741_824.0 -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
        b >= 10_485_760.0 -> String.format(Locale.US, "%.0f MB", b / 1_048_576.0)
        b >= 1_048_576.0 -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
        b >= 1024.0 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
        b > 0.0 -> String.format(Locale.US, "%.0f B", b)
        else -> "0 KB"
    }
}

@androidx.compose.runtime.Composable
private fun LanDeviceDetailDialog(
    device: io.github.mgs1994.nodevigil.data.model.NetworkDeviceInfo,
    viewModel: ServerMonitorViewModel,
    onDismiss: () -> Unit
) {
    val sky = androidx.compose.ui.graphics.Color(0xFF38BDF8)
    val indigo = androidx.compose.ui.graphics.Color(0xFF818CF8)
    val devKey = device.mac.ifBlank { device.ip }.lowercase()
    var history by remember(devKey) { mutableStateOf<io.github.mgs1994.nodevigil.data.model.LanDeviceHistory?>(null) }
    var loading by remember(devKey) { mutableStateOf(true) }
    var aliasInput by remember(devKey, device.alias) { mutableStateOf(device.alias) }
    var saving by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(devKey) {
        loading = true
        viewModel.fetchLanDeviceHistory(devKey, 14) { hist ->
            history = hist
            if (hist != null && aliasInput.isBlank() && hist.alias.isNotBlank()) {
                aliasInput = hist.alias
            }
            loading = false
        }
    }

    val lastSeenText = remember(history?.lastSeenMs, device.lastSeenMs) {
        val ms = maxOf(history?.lastSeenMs ?: 0L, device.lastSeenMs)
        if (ms > 0L) {
            java.text.SimpleDateFormat("MMM d, HH:mm", Locale.US).format(java.util.Date(ms))
        } else "—"
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(
            color = StatusColors.sheetBg,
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            device.alias.ifBlank { device.hostname.ifBlank { device.ip } },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            listOfNotNull(
                                device.ip.takeIf { it.isNotBlank() },
                                device.mac.takeIf { it.isNotBlank() }?.uppercase()
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                // Meta pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Total" to formatLanBytes(device.totalBytes),
                        "Last Seen" to lastSeenText
                    ).forEach { (lbl, valTxt) ->
                        androidx.compose.material3.Surface(
                            color = StatusColors.cardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1A94A3B8)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(valTxt, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Nickname editor
                androidx.compose.material3.Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1A94A3B8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = aliasInput,
                            onValueChange = { aliasInput = it.take(48) },
                            label = { Text("Custom Nickname") },
                            placeholder = { Text("e.g. Living Room TV") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                enabled = !saving,
                                onClick = {
                                    saving = true
                                    aliasInput = ""
                                    viewModel.saveLanDeviceAlias(devKey, "") { ok ->
                                        saving = false
                                        if (ok) onDismiss()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Clear") }
                            Button(
                                enabled = !saving,
                                onClick = {
                                    saving = true
                                    viewModel.saveLanDeviceAlias(devKey, aliasInput.trim()) { ok ->
                                        saving = false
                                        if (ok) onDismiss()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (saving) "Saving…" else "Save Name") }
                        }
                    }
                }

                // 14-day Download/Upload bar chart
                androidx.compose.material3.Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x1A94A3B8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("14-Day History", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("● DL", style = MaterialTheme.typography.labelSmall, color = sky)
                                Text("● UL", style = MaterialTheme.typography.labelSmall, color = indigo)
                            }
                        }
                        if (loading) {
                            Text("Loading…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val dayMap = (history?.daily ?: emptyList()).associateBy { it.day }
                            val cal = java.util.Calendar.getInstance()
                            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                            val slots = (13 downTo 0).map { offset ->
                                val c = cal.clone() as java.util.Calendar
                                c.add(java.util.Calendar.DAY_OF_YEAR, -offset)
                                val k = fmt.format(c.time)
                                dayMap[k] ?: io.github.mgs1994.nodevigil.data.model.LanDeviceDailyUsage(k, 0L, 0L)
                            }
                            val maxB = slots.maxOf { it.rxBytes + it.txBytes }.coerceAtLeast(1L).toDouble()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(78.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                slots.forEach { d ->
                                    val totFrac = ((d.rxBytes + d.txBytes) / maxB).toFloat().coerceIn(0f, 1f)
                                    val rxRatio = if (d.rxBytes + d.txBytes > 0L) (d.rxBytes.toFloat() / (d.rxBytes + d.txBytes).toFloat()) else 0.5f
                                    androidx.compose.foundation.layout.Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(StatusColors.trackBg),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        if (totFrac > 0f) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .fillMaxHeight(totFrac.coerceAtLeast(0.06f))
                                            ) {
                                                val txR = (1f - rxRatio).coerceAtLeast(0f)
                                                if (txR > 0.01f) {
                                                    androidx.compose.foundation.layout.Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .weight(txR)
                                                            .background(indigo)
                                                    )
                                                }
                                                if (rxRatio > 0.01f) {
                                                    androidx.compose.foundation.layout.Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .weight(rxRatio)
                                                            .background(sky)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(slots.first().day.takeLast(5), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(slots.last().day.takeLast(5), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
