package io.github.mgs1994.nodevigil.ui.screens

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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.background
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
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

internal fun LazyListScope.servicesTabItems(
    uiState: ServerMonitorUiState,
    viewModel: ServerMonitorViewModel,
    filtered: List<ServiceInfo>,
    normalizedUrl: String,
    readOnly: Boolean,
    collapsedStacks: SnapshotStateMap<String, Boolean>,
    openUrl: (String) -> Unit,
    onRequestUpdateAll: () -> Unit,
    isWideScreen: Boolean = false,
    onOpenServiceTarget: (String, String?) -> Unit = { _, url -> if (!url.isNullOrBlank()) openUrl(url) }
) {
        item(key = "services_header") {
            var showSortMenu by remember { mutableStateOf(false) }
            var showFilterMenu by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Services",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        val updateSuffix = if (uiState.updatableCount > 0) {
                            " • ${uiState.updatableCount} update${if (uiState.updatableCount == 1) "" else "s"}"
                        } else ""
                        Text(
                            text = "${filtered.size} containers$updateSuffix",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.services.isNotEmpty()) {
                            Surface(
                                color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                shape = CircleShape,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                                )
                            ) {
                                IconButton(
                                    onClick = viewModel::openMultiLogs,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(io.github.mgs1994.nodevigil.R.drawable.ic_nav_services),
                                        contentDescription = "Combined Multi-Logs",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        if (!readOnly && uiState.serverConfig.connectionMode == ConnectionMode.AGENT) {
                            Surface(
                                color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                shape = CircleShape,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                                )
                            ) {
                                IconButton(
                                    onClick = viewModel::openDeployStackDialog,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = "Deploy New Stack",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Surface(
                                color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                                shape = CircleShape,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                                )
                            ) {
                                IconButton(
                                    onClick = viewModel::checkDockerUpdates,
                                    enabled = !uiState.isCheckingDockerUpdates,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    if (uiState.isCheckingDockerUpdates) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        val tintColor = MaterialTheme.colorScheme.onSurface
                                        androidx.compose.foundation.Canvas(modifier = Modifier.size(18.dp)) {
                                            val w = size.width
                                            val h = size.height
                                            val sw = w * 0.13f
                                            drawLine(
                                                color = tintColor,
                                                start = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.15f),
                                                end = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.68f),
                                                strokeWidth = sw,
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                                            )
                                            drawLine(
                                                color = tintColor,
                                                start = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.48f),
                                                end = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.70f),
                                                strokeWidth = sw,
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                                            )
                                            drawLine(
                                                color = tintColor,
                                                start = androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.48f),
                                                end = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.70f),
                                                strokeWidth = sw,
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                                            )
                                            drawLine(
                                                color = tintColor,
                                                start = androidx.compose.ui.geometry.Offset(w * 0.20f, h * 0.85f),
                                                end = androidx.compose.ui.geometry.Offset(w * 0.80f, h * 0.85f),
                                                strokeWidth = sw,
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.updatableCount > 0 && !readOnly) {
                    Surface(
                        color = StatusColors.cardBg,
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, StatusColors.accent.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setFilter(ServiceFilter.UPDATES) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "● ${uiState.updatableCount} update${if (uiState.updatableCount == 1) "" else "s"} ready",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusColors.accent
                            )
                            Surface(
                                color = StatusColors.accent.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable(enabled = !uiState.isUpdatingAll) { onRequestUpdateAll() }
                            ) {
                                Text(
                                    text = if (uiState.isUpdatingAll) "Updating…" else "Update All",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StatusColors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                uiState.activeOperationJob?.takeIf { it.kind != "cleanup" }?.let { job ->
                    io.github.mgs1994.nodevigil.ui.components.OperationProgressCard(
                        job = job,
                        onRetry = viewModel::retryFailedOperation,
                        onViewLogs = if (job.kind == "update") {
                            { viewModel.openFullLogs(job.target) }
                        } else null,
                        onDismiss = viewModel::dismissOperationJob
                    )
                }

                // Unified Borderless Search + Filter Dropdown + Sort Pill
                Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x1F94A3B8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextField(
                        value = uiState.searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search services...", color = StatusColors.textMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = StatusColors.textMuted) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = StatusColors.textPrimary,
                            unfocusedTextColor = StatusColors.textSecondary
                        ),
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { viewModel.setSearchQuery("") },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    }
                                }
                                // Filter Dropdown Pill (default: All)
                                Box {
                                    val filterText = when (uiState.filter) {
                                        ServiceFilter.ALL -> "All"
                                        ServiceFilter.UPDATES -> "Updates"
                                        else -> uiState.filter.label
                                    }
                                    Surface(
                                        color = if (uiState.filter != ServiceFilter.ALL) StatusColors.accent.copy(alpha = 0.18f) else StatusColors.pillBg,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { showFilterMenu = true }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            if (uiState.updatableCount > 0 && uiState.filter == ServiceFilter.ALL) {
                                                Box(modifier = Modifier.size(6.dp).background(Color(0xFFF59E0B), CircleShape))
                                            }
                                            Text(
                                                text = filterText,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (uiState.filter != ServiceFilter.ALL) StatusColors.accent else StatusColors.textPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Filter", modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showFilterMenu,
                                        onDismissRequest = { showFilterMenu = false }
                                    ) {
                                        ServiceFilter.entries.forEach { f ->
                                            val lbl = when (f) {
                                                ServiceFilter.ALL -> "All (${uiState.services.size})"
                                                ServiceFilter.UPDATES -> if (uiState.updatableCount > 0) "Updates (${uiState.updatableCount})" else "Updates"
                                                else -> f.label
                                            }
                                            DropdownMenuItem(
                                                text = { Text(if (uiState.filter == f) "✓ $lbl" else lbl) },
                                                onClick = {
                                                    viewModel.setFilter(f)
                                                    showFilterMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                                // Sort Icon Pill
                                Box {
                                    Surface(
                                        color = StatusColors.pillBg,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .clickable { showSortMenu = true }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("⇅", style = MaterialTheme.typography.labelMedium, color = StatusColors.textPrimary)
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false }
                                    ) {
                                        ServiceSortOrder.entries.forEach { order ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (uiState.serverConfig.sortOrder == order) "✓ ${order.label}"
                                                        else order.label
                                                    )
                                                },
                                                onClick = {
                                                    viewModel.setSortOrder(order)
                                                    showSortMenu = false
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = {
                                                Text(if (uiState.groupByCompose) "✓ Group by Stack" else "Group by Stack")
                                            },
                                            onClick = {
                                                viewModel.toggleComposeGrouping()
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        singleLine = true
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty_services", contentType = "empty") {
                Text(
                    text = "No services match your current filter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else if (uiState.groupByCompose) {
            val grouped = io.github.mgs1994.nodevigil.ui.ServerMonitorHelpers.groupServicesByCompose(filtered)
            grouped.forEach { (stackName, stackServices) ->
                val isCollapsed = collapsedStacks[stackName] == true
                item(key = "stack_header_$stackName", contentType = "stack_header") {
                    val stackBusy = stackName in uiState.stackBusyProjects
                    Surface(
                        color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { collapsedStacks[stackName] = !isCollapsed }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Stack: $stackName",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${stackServices.count { it.status == ServiceStatus.RUNNING }}/${stackServices.size} running ${if (isCollapsed) "▸" else "▾"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (stackName != "Standalone" && !readOnly && uiState.serverConfig.connectionMode == ConnectionMode.AGENT) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("start" to "Start", "restart" to "Restart", "stop" to "Stop", "update" to "Update Stack").forEach { (act, lbl) ->
                                        OutlinedButton(
                                            enabled = !stackBusy,
                                            onClick = { viewModel.controlComposeStack(stackName, act) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Text(if (stackBusy) "..." else lbl, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    OutlinedButton(
                                        enabled = !stackBusy,
                                        onClick = { viewModel.openComposeEditor(stackName) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text("Compose", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                if (!isCollapsed) {
                    items(
                        items = stackServices,
                        key = { "grp_${stackName}_${it.id}" },
                        contentType = { "service_card" }
                    ) { service ->
                        val customUrl = uiState.serverConfig.customServiceUrls[service.id]
                        val webUiUrl = remember(service.id, service.status, service.port, normalizedUrl, customUrl) {
                            service.resolveWebUiUrl(normalizedUrl, customUrl)
                        }
                        val pinnedIds = uiState.serverConfig.pinnedServiceIds
                        val pinIdx = pinnedIds.indexOf(service.id)
                        ServiceCard(
                            service = service,
                            webUiUrl = webUiUrl,
                            isBusy = service.id in uiState.busyServiceIds,
                            readOnly = readOnly,
                            isPinned = pinIdx >= 0,
                            canMoveUp = pinIdx > 0,
                            canMoveDown = pinIdx >= 0 && pinIdx < pinnedIds.lastIndex,
                            onTogglePin = { viewModel.togglePinService(service.id) },
                            onMoveUp = { viewModel.movePinnedService(service.id, -1) },
                            onMoveDown = { viewModel.movePinnedService(service.id, 1) },
                            onClick = { viewModel.selectService(service.id) },
                            onStartClick = { viewModel.startService(service.id) },
                            onPauseClick = { viewModel.pauseService(service.id) },
                            onStopClick = { viewModel.stopService(service.id) },
                            onRestartClick = { viewModel.requestRestartService(service.id) },
                            onUpdateClick = { viewModel.requestUpdateService(service.id) },
                            onOpenWebUiClick = { url -> onOpenServiceTarget(service.id, url) }
                        )
                    }
                }
            }
        } else if (isWideScreen) {
            items(
                items = filtered.chunked(2),
                key = { pair -> "row_${pair.first().id}" }
            ) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { service ->
                        val customUrl = uiState.serverConfig.customServiceUrls[service.id]
                        val webUiUrl = remember(service.id, service.status, service.port, normalizedUrl, customUrl) {
                            service.resolveWebUiUrl(normalizedUrl, customUrl)
                        }
                        val pinnedIds = uiState.serverConfig.pinnedServiceIds
                        val pinIdx = pinnedIds.indexOf(service.id)
                        Box(modifier = Modifier.weight(1f)) {
                            ServiceCard(
                                service = service,
                                webUiUrl = webUiUrl,
                                isBusy = service.id in uiState.busyServiceIds,
                                readOnly = readOnly,
                                isPinned = pinIdx >= 0,
                                canMoveUp = pinIdx > 0,
                                canMoveDown = pinIdx >= 0 && pinIdx < pinnedIds.lastIndex,
                                onTogglePin = { viewModel.togglePinService(service.id) },
                                onMoveUp = { viewModel.movePinnedService(service.id, -1) },
                                onMoveDown = { viewModel.movePinnedService(service.id, 1) },
                                onClick = { viewModel.selectService(service.id) },
                                onStartClick = { viewModel.startService(service.id) },
                                onPauseClick = { viewModel.pauseService(service.id) },
                                onStopClick = { viewModel.stopService(service.id) },
                                onRestartClick = { viewModel.requestRestartService(service.id) },
                                onUpdateClick = { viewModel.requestUpdateService(service.id) },
                                onOpenWebUiClick = { url -> onOpenServiceTarget(service.id, url) }
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(
                items = filtered,
                key = { it.id },
                contentType = { "service_card" }
            ) { service ->
                val customUrl = uiState.serverConfig.customServiceUrls[service.id]
                val webUiUrl = remember(service.id, service.status, service.port, normalizedUrl, customUrl) {
                    service.resolveWebUiUrl(normalizedUrl, customUrl)
                }
                val pinnedIds = uiState.serverConfig.pinnedServiceIds
                val pinIdx = pinnedIds.indexOf(service.id)
                val onTogglePin = remember(service.id) { { viewModel.togglePinService(service.id) } }
                val onMoveUp = remember(service.id) { { viewModel.movePinnedService(service.id, -1) } }
                val onMoveDown = remember(service.id) { { viewModel.movePinnedService(service.id, 1) } }
                val onCardClick = remember(service.id) { { viewModel.selectService(service.id) } }
                val onStart = remember(service.id) { { viewModel.startService(service.id) } }
                val onPause = remember(service.id) { { viewModel.pauseService(service.id) } }
                val onStop = remember(service.id) { { viewModel.stopService(service.id) } }
                val onRestart = remember(service.id) { { viewModel.requestRestartService(service.id) } }
                val onUpdate = remember(service.id) { { viewModel.requestUpdateService(service.id) } }

                ServiceCard(
                    service = service,
                    webUiUrl = webUiUrl,
                    isBusy = service.id in uiState.busyServiceIds,
                    readOnly = readOnly,
                    isPinned = pinIdx >= 0,
                    canMoveUp = pinIdx > 0,
                    canMoveDown = pinIdx >= 0 && pinIdx < pinnedIds.lastIndex,
                    onTogglePin = onTogglePin,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    onClick = onCardClick,
                    onStartClick = onStart,
                    onPauseClick = onPause,
                    onStopClick = onStop,
                    onRestartClick = onRestart,
                    onUpdateClick = onUpdate,
                    onOpenWebUiClick = { url -> onOpenServiceTarget(service.id, url) }
                )
            }
        }
}
