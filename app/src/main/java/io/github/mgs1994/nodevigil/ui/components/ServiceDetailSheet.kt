package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetailSheet(
    service: ServiceInfo,
    cpuHistory: List<Float>,
    inspectInfo: ContainerInspectInfo?,
    backupInfo: ServiceBackupInfo? = null,
    isLoadingInspect: Boolean,
    webUiUrl: String?,
    isBusy: Boolean,
    readOnly: Boolean = false,
    execDisabled: Boolean = false,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onUpdate: () -> Unit,
    onMajorUpgrade: (String) -> Unit = {},
    onRestoreBackup: (String?) -> Unit = {},
    onRemove: (backupFirst: Boolean, deleteData: Boolean) -> Unit = { _, _ -> },
    execOutput: String? = null,
    isExecutingCommand: Boolean = false,
    onExecCommand: (String) -> Unit = {},
    onViewFullLogs: () -> Unit,
    onOpenWebUi: (String) -> Unit,
    customUrl: String? = null,
    onSaveCustomUrl: (String) -> Unit = {},
    customAppPackage: String? = null,
    onSaveCustomApp: (String) -> Unit = {},
    onRollback: () -> Unit = {},
    onUpdateLimits: (memoryLimitMb: Int?, restartPolicy: String?) -> Unit = { _, _ -> }
) {
    var selectedSection by remember(service.id) { mutableIntStateOf(0) } // 0=Details, 1=Logs, 2=Inspect
    var cmdText by remember(service.id) { mutableStateOf("") }
    var showRemoveConfirm by remember(service.id) { mutableStateOf(false) }
    var showRestoreConfirm by remember(service.id) { mutableStateOf(false) }
    var showMajorUpgradeConfirm by remember(service.id) { mutableStateOf(false) }
    var showCustomUrlDialog by remember(service.id) { mutableStateOf(false) }
    var customUrlInput by remember(service.id, customUrl) { mutableStateOf(customUrl.orEmpty()) }
    var showAppPickerDialog by remember(service.id) { mutableStateOf(false) }
    var showAllInstalledApps by remember(service.id) { mutableStateOf(false) }
    var showLimitsDialog by remember(service.id) { mutableStateOf(false) }
    var limitMemInput by remember(service.id, service.memoryLimitMb) {
        mutableStateOf(if (service.memoryLimitMb > 0) service.memoryLimitMb.toString() else "")
    }
    var limitRestart by remember(service.id) { mutableStateOf("unless-stopped") }
    val cmdHistory = remember(service.id) { mutableStateListOf<String>() }
    val clipboard = LocalClipboardManager.current

    val statusColor = when (service.status) {
        ServiceStatus.RUNNING -> StatusColors.running
        ServiceStatus.PAUSED -> StatusColors.paused
        ServiceStatus.UPDATING -> StatusColors.updating
        ServiceStatus.STOPPED, ServiceStatus.ERROR -> StatusColors.stopped
    }
    val sky = MaterialTheme.colorScheme.primary
    val purple = StatusColors.memoryPurple
    val cardBg = StatusColors.cardBg
    val sheetBg = StatusColors.sheetBg
    val border = StatusColors.frostedBorder

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg,
        contentColor = StatusColors.textPrimary
    ) {
        CompositionLocalProvider(LocalContentColor provides StatusColors.textPrimary) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ServiceBrandBadge(
                        serviceName = service.name,
                        image = service.image,
                        statusColor = statusColor,
                        modifier = Modifier.size(44.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = formatServiceDisplayName(service.name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = service.image.ifBlank { service.description },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = StatusColors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ServiceStatusPill(status = service.status)
            }

            // Compact Control Strip (Row 1: Pause / Stop / Restart)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (service.status == ServiceStatus.RUNNING) {
                    SheetActionPill(
                        label = "Pause",
                        enabled = !isBusy,
                        onClick = onPause,
                        leadingIcon = {
                            Icon(
                                painterResource(R.drawable.ic_pause),
                                contentDescription = null,
                                tint = StatusColors.textPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SheetActionPill(
                        label = "Stop",
                        enabled = !isBusy,
                        accent = StatusColors.stopped,
                        onClick = onStop,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    SheetActionPill(
                        label = "Start",
                        enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                        accent = StatusColors.running,
                        onClick = onStart,
                        leadingIcon = {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = StatusColors.running,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (service.status == ServiceStatus.PAUSED) {
                        SheetActionPill(
                            label = "Stop",
                            enabled = !isBusy,
                            accent = StatusColors.stopped,
                            onClick = onStop,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                SheetActionPill(
                    label = "Restart",
                    enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                    onClick = onRestart,
                    leadingIcon = {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = null,
                            tint = StatusColors.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 2: Update / Up to date + Open UI ↗
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetActionPill(
                    label = if (service.hasUpdate) "Update" else "Up to date",
                    enabled = !isBusy && service.hasUpdate,
                    accent = if (service.hasUpdate) StatusColors.running else null,
                    onClick = onUpdate,
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.ic_system_update),
                            contentDescription = null,
                            tint = if (service.hasUpdate) StatusColors.running else StatusColors.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                if (webUiUrl != null || !customAppPackage.isNullOrBlank()) {
                    SheetActionPill(
                        label = if (!customAppPackage.isNullOrBlank()) "Open App ↗" else "Open UI ↗",
                        enabled = true,
                        accent = sky,
                        filledTint = true,
                        onClick = { onOpenWebUi(webUiUrl.orEmpty()) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Alert Banner if Crash Loop / OOM
            if (service.crashLoop || service.oomKilled || (service.status != ServiceStatus.RUNNING && explainExitCode(service.exitCode, service.oomKilled) != null)) {
                val alertText = when {
                    service.crashLoop -> "Crash Loop (${service.restartCount} restarts)"
                    service.oomKilled -> "OOM Killed (Exit ${service.exitCode})"
                    else -> explainExitCode(service.exitCode, service.oomKilled).orEmpty()
                }
                Surface(
                    color = StatusColors.stopped.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusColors.stopped.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = alertText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = StatusColors.stopped,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // 2x2 Bento KPI Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("CPU", style = kpiLabelStyle(), color = StatusColors.textMuted)
                        Text(
                            text = String.format(Locale.US, "%.1f%%", service.cpuPercent),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = sky
                        )
                        LinearProgressIndicator(
                            progress = { (service.cpuPercent / 100f).coerceIn(0f, 1f) },
                            color = sky,
                            trackColor = StatusColors.trackBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier.weight(1f)
                ) {
                    val memFrac = if (service.memoryLimitMb > 0) {
                        (service.memoryMb.toFloat() / service.memoryLimitMb).coerceIn(0f, 1f)
                    } else {
                        (service.memoryMb / 1024f).coerceIn(0.04f, 1f)
                    }
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("MEMORY", style = kpiLabelStyle(), color = StatusColors.textMuted)
                        Text(
                            text = if (service.memoryLimitMb > 0) "${service.memoryMb} / ${service.memoryLimitMb} MB" else "${service.memoryMb} MB",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = purple,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { memFrac },
                            color = purple,
                            trackColor = StatusColors.trackBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("NETWORK I/O", style = kpiLabelStyle(), color = StatusColors.textMuted)
                        val netVal = when {
                            service.netSummary.isNotBlank() -> service.netSummary
                            service.netInMbps > 0f || service.netOutMbps > 0f ->
                                String.format(Locale.US, "↓ %.2f • ↑ %.2f Mbps", service.netInMbps, service.netOutMbps)
                            else -> "—"
                        }
                        Text(
                            text = netVal,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            color = StatusColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("STORAGE", style = kpiLabelStyle(), color = StatusColors.textMuted)
                        Text(
                            text = inspectInfo?.storageSummary?.replace(" image", "")?.replace(" data", "") ?: "—",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            color = StatusColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 3-Segment Mini Tabs: Details | Logs | Inspect
            BentoSegmentedBar(
                options = listOf("Details", "Logs", "Inspect"),
                selectedIndex = selectedSection,
                onSelect = { selectedSection = it }
            )

            when (selectedSection) {
                // ── Details ────────────────────────────────────────────
                0 -> {
                    val detailRows = buildList {
                        add("Version" to formatVersionLabel(service.currentVersion))
                        if (service.availableUpdateVersion != null) {
                            add("Update" to formatVersionLabel(service.availableUpdateVersion))
                        }
                        if (service.port != null) add("Port" to "${service.port}/tcp") else if (service.portsSummary.isNotBlank()) add("Ports" to service.portsSummary)
                        else if (service.port != null) add("Port" to service.port.toString())
                        add("Uptime" to service.uptime)
                        if (service.pid != null) add("PID" to service.pid.toString())
                        service.healthNote?.let { add("Health" to it) }
                        service.extraSummary?.let { add("Live Stats" to it) }
                        inspectInfo?.networks?.firstOrNull()?.let { net ->
                            add("Network" to "${net.name}${if (net.ip.isNotBlank()) " • ${net.ip}" else ""}")
                        }
                        inspectInfo?.mounts?.firstOrNull()?.let { m ->
                            add("Mount" to "${m.source} → ${m.destination}")
                        }
                    }
                    Surface(
                        color = cardBg,
                        contentColor = StatusColors.textPrimary,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            detailRows.forEachIndexed { idx, (label, value) ->
                                DetailRow(label = label, value = value)
                                if (idx < detailRows.lastIndex) {
                                    HorizontalDivider(
                                        color = border,
                                        thickness = 0.75.dp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (cpuHistory.size >= 2) {
                        SparklineChart(
                            values = cpuHistory,
                            maxValue = (cpuHistory.maxOrNull() ?: 10f).coerceAtLeast(10f)
                        )
                    }

                    // Compact 2x2 Quick Actions grid
                    Text(
                        text = "QUICK ACTIONS",
                        style = kpiLabelStyle(),
                        color = StatusColors.textMuted,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    val appLabel = if (customAppPackage.isNullOrBlank()) {
                        "Browser (default)"
                    } else {
                        KNOWN_HOMELAB_APPS.firstOrNull { it.second == customAppPackage }?.first
                            ?: customAppPackage.substringAfterLast('.')
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (backupInfo?.hasBackup == true) {
                                val countSub = if (backupInfo.backups.size > 1) "${backupInfo.backups.size} snapshots" else "Verified"
                                QuickActionTile(
                                    title = "Restore Backup",
                                    subtitle = backupInfo.backupTimestamp?.let { "$it • $countSub" } ?: countSub,
                                    enabled = !isBusy && !readOnly,
                                    onClick = { showRestoreConfirm = true },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                QuickActionTile(
                                    title = "Restore Backup",
                                    subtitle = "No snapshots",
                                    enabled = false,
                                    onClick = {},
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            QuickActionTile(
                                title = "Resource Limits",
                                subtitle = if (service.memoryLimitMb > 0) "${service.memoryLimitMb} MB cap" else "Unlimited RAM",
                                enabled = !isBusy && !readOnly,
                                onClick = { showLimitsDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickActionTile(
                                title = "Custom UI URL",
                                subtitle = if (customUrl.isNullOrBlank()) "Set override" else "Override active",
                                enabled = true,
                                onClick = { showCustomUrlDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionTile(
                                title = "Open In App",
                                subtitle = appLabel,
                                enabled = true,
                                onClick = { showAppPickerDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if ((service.status != ServiceStatus.RUNNING || service.healthNote == "unhealthy") && !readOnly) {
                        SheetActionPill(
                            label = "↺ Rollback to Pre-Update Image & Backup",
                            enabled = !isBusy,
                            accent = StatusColors.paused,
                            onClick = onRollback,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!service.majorUpdateTag.isNullOrBlank() && !readOnly) {
                        val verLabel = service.majorUpdateVersion?.let { " (v$it)" } ?: ""
                        SheetActionPill(
                            label = "⚠ Backup & Switch to :${service.majorUpdateTag}$verLabel",
                            enabled = !isBusy,
                            accent = StatusColors.paused,
                            onClick = { showMajorUpgradeConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (service.status != ServiceStatus.RUNNING && !readOnly) {
                        OutlinedButton(
                            onClick = { showRemoveConfirm = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Remove Container")
                        }
                    }
                }

                // ── Logs ───────────────────────────────────────────────
                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("RECENT LOGS", style = kpiLabelStyle(), color = StatusColors.textMuted)
                        TextButton(onClick = onViewFullLogs) {
                            Text("View Full Logs ›", color = sky)
                        }
                    }
                    Surface(
                        color = Color(0xFF05080F),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (service.recentLogs.isEmpty()) {
                                Text(
                                    text = "No recent logs available.",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = StatusColors.textMuted
                                )
                            } else {
                                service.recentLogs.forEach { line ->
                                    Text(
                                        text = stripAnsiCodes(line),
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                        fontFamily = FontFamily.Monospace,
                                        color = StatusColors.textPrimary,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // ── Inspect & Shell ────────────────────────────────────
                else -> {
                    Surface(
                        color = cardBg,
                        contentColor = StatusColors.textPrimary,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isLoadingInspect && inspectInfo == null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text("Loading mounts, networks & env...", style = MaterialTheme.typography.bodySmall)
                                }
                            } else if (inspectInfo == null) {
                                Text(
                                    text = "Inspect details unavailable.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusColors.textMuted
                                )
                            } else {
                                if (inspectInfo.networks.isNotEmpty()) {
                                    Text("NETWORKS", style = kpiLabelStyle(), color = StatusColors.textMuted)
                                    inspectInfo.networks.forEach { net ->
                                        Text(
                                            text = "${net.name}${if (net.ip.isNotBlank()) " • ${net.ip}" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = StatusColors.textPrimary
                                        )
                                    }
                                }
                                if (inspectInfo.mounts.isNotEmpty()) {
                                    HorizontalDivider(color = border, thickness = 0.75.dp)
                                    Text("MOUNTS", style = kpiLabelStyle(), color = StatusColors.textMuted)
                                    inspectInfo.mounts.forEach { m ->
                                        val mode = if (m.rw) "rw" else "ro"
                                        Text(
                                            text = "${m.source} → ${m.destination} ($mode)",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = StatusColors.textPrimary
                                        )
                                    }
                                }
                                if (inspectInfo.env.isNotEmpty()) {
                                    HorizontalDivider(color = border, thickness = 0.75.dp)
                                    Text("ENVIRONMENT", style = kpiLabelStyle(), color = StatusColors.textMuted)
                                    inspectInfo.env.forEach { e ->
                                        Text(
                                            text = "${e.key}=${e.value}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = StatusColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (service.status == ServiceStatus.RUNNING) {
                        var pendingExecCommand by remember { mutableStateOf<String?>(null) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CONTAINER SHELL", style = kpiLabelStyle(), color = StatusColors.textMuted)
                            if (execOutput != null) {
                                TextButton(onClick = { clipboard.setText(AnnotatedString(execOutput)) }) {
                                    Text("Copy")
                                }
                            }
                        }
                        if (execDisabled) {
                            Text(
                                text = "Container shell is disabled by default (set ALLOW_EXEC=true on the agent to enable).",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusColors.textMuted
                            )
                        } else {
                            val chips = remember(cmdHistory.size) {
                                (cmdHistory.toList() + listOf("ls -la", "ps aux", "df -h", "env")).distinct().take(8)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chips.forEach { quick ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            cmdText = quick
                                            pendingExecCommand = quick
                                        },
                                        label = { Text(quick) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = cmdText,
                                    onValueChange = { cmdText = it },
                                    placeholder = { Text("sh command, e.g. ls -la /config") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = cmdText.isNotBlank() && !isExecutingCommand,
                                    onClick = {
                                        val c = cmdText.trim()
                                        if (c.isNotEmpty()) pendingExecCommand = c
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (isExecutingCommand) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("Run")
                                    }
                                }
                            }
                            execOutput?.let { out ->
                                Surface(
                                    color = Color(0xFF05080F),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = out,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = StatusColors.textPrimary,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            if (pendingExecCommand != null) {
                                val confirmCmd = pendingExecCommand!!
                                AlertDialog(
                                    onDismissRequest = { pendingExecCommand = null },
                                    title = { Text("Run Container Command?") },
                                    text = { Text("Execute inside ${service.name}:\n\n$confirmCmd") },
                                    confirmButton = {
                                        Button(onClick = {
                                            if (confirmCmd !in cmdHistory) cmdHistory.add(0, confirmCmd)
                                            pendingExecCommand = null
                                            onExecCommand(confirmCmd)
                                        }) { Text("Run") }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { pendingExecCommand = null }) { Text("Cancel") }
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

    if (showRestoreConfirm) {
        val snapshots = backupInfo?.backups.orEmpty()
        var selectedSnapshot by remember(snapshots) { mutableStateOf(snapshots.firstOrNull()?.filename) }
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore ${service.name} Backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This stops ${service.name}, restores the selected /config snapshot atomically, and starts the container again.")
                    if (snapshots.isNotEmpty()) {
                        snapshots.forEach { entry ->
                            val isSelected = selectedSnapshot == entry.filename
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedSnapshot = entry.filename }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = entry.timestamp,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = "${entry.sizeMb} MB • ${entry.fileCount} files",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusColors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showRestoreConfirm = false
                    onRestoreBackup(selectedSnapshot)
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showRemoveConfirm) {
        var backupFirst by remember(service.id, backupInfo?.hasConfig) {
            mutableStateOf(backupInfo?.hasConfig == true)
        }
        var deleteData by remember(service.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text("Remove ${formatServiceDisplayName(service.name)}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This stops and removes container `${service.name}` (`docker rm -f`).")
                    if (backupInfo?.hasConfig == true) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = backupFirst, onCheckedChange = { backupFirst = it })
                            Text("Backup /config before deleting", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = deleteData, onCheckedChange = { deleteData = it })
                        Column {
                            Text(
                                text = "Also delete app data & Compose stack",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (deleteData) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Only removes stack/config inside agent STACKS_DIR; shared media folders are untouched.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusColors.textMuted
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showRemoveConfirm = false
                        onRemove(backupFirst, deleteData)
                    }
                ) { Text(if (deleteData) "Remove & Delete Data" else "Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showMajorUpgradeConfirm && !service.majorUpdateTag.isNullOrBlank()) {
        val targetTag = service.majorUpdateTag
        AlertDialog(
            onDismissRequest = { showMajorUpgradeConfirm = false },
            title = { Text("Switch ${service.name} to :$targetTag?") },
            text = {
                Text("This switches the image tag in docker-compose.yml to :$targetTag. Major version upgrades can trigger database migrations or breaking changes.\n\nThe agent will create a verified /config backup first before pulling and recreating the container.")
            },
            confirmButton = {
                Button(onClick = {
                    showMajorUpgradeConfirm = false
                    onMajorUpgrade(targetTag)
                }) { Text("Backup & Switch") }
            },
            dismissButton = {
                TextButton(onClick = { showMajorUpgradeConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showCustomUrlDialog) {
        AlertDialog(
            onDismissRequest = { showCustomUrlDialog = false },
            title = { Text("Custom UI URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Override the default http://<server>:<port> link for ${formatServiceDisplayName(service.name)} (leave blank to reset).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusColors.textMuted
                    )
                    OutlinedTextField(
                        value = customUrlInput,
                        onValueChange = { customUrlInput = it },
                        label = { Text("Custom URL") },
                        placeholder = { Text("https://jellyfin.home or http://192.168.1.7/app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveCustomUrl(customUrlInput)
                    showCustomUrlDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomUrlDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Redesigned Obsidian Bento "Open In App" modal dialog
    if (showAppPickerDialog) {
        val context = LocalContext.current
        val pm = context.packageManager
        val knownInstalled = remember(showAppPickerDialog) {
            KNOWN_HOMELAB_APPS.filter { (_, pkg) -> pm.getLaunchIntentForPackage(pkg) != null }
        }
        val allInstalled: List<Pair<String, String>> = remember(showAllInstalledApps) {
            if (!showAllInstalledApps) emptyList()
            else runCatching<List<Pair<String, String>>> {
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0)
                    .mapNotNull { ri: android.content.pm.ResolveInfo ->
                        val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                        val label = ri.loadLabel(pm).toString()
                        Pair(label, pkg)
                    }
                    .distinctBy { pair -> pair.second }
                    .sortedBy { pair -> pair.first.lowercase() }
            }.getOrDefault(emptyList())
        }

        Dialog(onDismissRequest = { showAppPickerDialog = false }) {
            Surface(
                color = sheetBg,
                contentColor = StatusColors.textPrimary,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, border),
                modifier = Modifier.fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalContentColor provides StatusColors.textPrimary) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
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
                                text = "Open In App",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${formatServiceDisplayName(service.name)} • Default launcher",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusColors.textMuted
                            )
                        }
                        Surface(
                            color = StatusColors.cardBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { showAppPickerDialog = false }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Browser default card
                    Surface(
                        color = cardBg,
                        contentColor = StatusColors.textPrimary,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (customAppPackage.isNullOrBlank()) sky.copy(alpha = 0.45f) else border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSaveCustomApp("")
                                showAppPickerDialog = false
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(sky.copy(alpha = 0.14f))
                                ) {
                                    Text("🌐", fontSize = 16.sp)
                                }
                                Column {
                                    Text("Browser", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Default web URL", style = MaterialTheme.typography.labelSmall, color = StatusColors.textMuted)
                                }
                            }
                            if (customAppPackage.isNullOrBlank()) {
                                Surface(
                                    color = sky.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = "✓ Default",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = sky,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Detected Clients
                    if (knownInstalled.isNotEmpty()) {
                        Text(
                            text = "DETECTED CLIENTS",
                            style = kpiLabelStyle(),
                            color = StatusColors.textMuted
                        )
                        Surface(
                            color = cardBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                knownInstalled.forEachIndexed { idx, (label, pkg) ->
                                    val selected = customAppPackage == pkg
                                    val initials = label.split(" ").take(2).joinToString("") { it.take(1) }.uppercase(Locale.US).ifBlank { label.take(2).uppercase(Locale.US) }
                                    val badgeColor = when (idx % 3) {
                                        0 -> Color(0xFFA78BFA)
                                        1 -> StatusColors.paused
                                        else -> sky
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSaveCustomApp(pkg)
                                                showAppPickerDialog = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(badgeColor.copy(alpha = 0.16f))
                                            ) {
                                                Text(
                                                    text = initials,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = badgeColor
                                                )
                                            }
                                            Column {
                                                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("Homelab client", style = MaterialTheme.typography.labelSmall, color = StatusColors.textMuted)
                                            }
                                        }
                                        Text(
                                            text = if (selected) "✓" else "›",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (selected) StatusColors.running else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (idx < knownInstalled.lastIndex) {
                                        HorizontalDivider(color = border, thickness = 0.75.dp, modifier = Modifier.padding(horizontal = 12.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Toggle all installed apps
                    Surface(
                        color = StatusColors.cardBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAllInstalledApps = !showAllInstalledApps }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp)
                        ) {
                            Text(
                                text = if (showAllInstalledApps) "Hide All Installed Apps" else "Choose Any Installed App…",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = sky
                            )
                        }
                    }

                    if (showAllInstalledApps) {
                        Surface(
                            color = cardBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                allInstalled.forEachIndexed { idx, (label, pkg) ->
                                    val selected = customAppPackage == pkg
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSaveCustomApp(pkg)
                                                showAppPickerDialog = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        if (selected) Text("✓", color = StatusColors.running, fontWeight = FontWeight.Bold)
                                    }
                                    if (idx < allInstalled.lastIndex) {
                                        HorizontalDivider(color = border, thickness = 0.75.dp, modifier = Modifier.padding(horizontal = 12.dp))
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

    if (showLimitsDialog) {
        AlertDialog(
            onDismissRequest = { showLimitsDialog = false },
            title = { Text("Resource Limits & Restart") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = limitMemInput,
                        onValueChange = { limitMemInput = it.filter(Char::isDigit).take(6) },
                        label = { Text("Memory Limit (MB, optional)") },
                        placeholder = { Text("e.g. 512 or 1024") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Restart Policy", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("unless-stopped", "always", "on-failure", "no").forEach { rp ->
                            FilterChip(
                                selected = limitRestart == rp,
                                onClick = { limitRestart = rp },
                                label = { Text(rp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val mem = limitMemInput.toIntOrNull()?.takeIf { it >= 16 }
                    onUpdateLimits(mem, limitRestart)
                    showLimitsDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showLimitsDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun kpiLabelStyle() = MaterialTheme.typography.labelSmall.copy(
    fontSize = 10.sp,
    letterSpacing = 0.8.sp,
    fontWeight = FontWeight.SemiBold
)

@Composable
private fun SheetActionPill(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    accent: Color? = null,
    filledTint: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bg = when {
        filledTint && accent != null -> accent.copy(alpha = 0.16f)
        else -> StatusColors.cardBg
    }
    val borderColor = when {
        accent != null && enabled -> accent.copy(alpha = 0.45f)
        else -> StatusColors.frostedBorder
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        accent != null -> accent
        else -> Color.White
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StatusColors.cardBg,
        contentColor = StatusColors.textPrimary,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = StatusColors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = StatusColors.textMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Medium,
            color = StatusColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

private val KNOWN_HOMELAB_APPS: List<Pair<String, String>> = listOf(
    "NotJustFin" to "com.notjustfin.android",
    "ArrDock" to "io.github.arrdock",
    "Jellyfin" to "org.jellyfin.mobile",
    "Findroid" to "dev.jdtech.jellyfin",
    "Streamyfin" to "com.fredrikburmester.streamyfin",
    "Audiobookshelf" to "com.audiobookshelf.app",
    "Immich" to "app.alextran.immich",
    "Home Assistant" to "io.homeassistant.companion.android",
    "Nextcloud" to "com.nextcloud.client",
    "Bitwarden / Vaultwarden" to "com.x8bit.bitwarden"
)
