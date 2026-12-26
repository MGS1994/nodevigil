package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetailSheet(
    service: ServiceInfo,
    cpuHistory: List<Float>,
    inspectInfo: ContainerInspectInfo?,
    backupInfo: io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo? = null,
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
    var cmdText by remember(service.id) { mutableStateOf("") }
    var showRemoveConfirm by remember(service.id) { mutableStateOf(false) }
    var showRestoreConfirm by remember(service.id) { mutableStateOf(false) }
    var showMajorUpgradeConfirm by remember(service.id) { mutableStateOf(false) }
    var showCustomUrlDialog by remember(service.id) { mutableStateOf(false) }
    var customUrlInput by remember(service.id, customUrl) { mutableStateOf(customUrl.orEmpty()) }
    var showAppPickerDialog by remember(service.id) { mutableStateOf(false) }
    var showAllInstalledApps by remember(service.id) { mutableStateOf(false) }
    var showLimitsDialog by remember(service.id) { mutableStateOf(false) }
    var limitMemInput by remember(service.id, service.memoryLimitMb) { mutableStateOf(if (service.memoryLimitMb > 0) service.memoryLimitMb.toString() else "") }
    var limitRestart by remember(service.id) { mutableStateOf("unless-stopped") }
    val cmdHistory = remember(service.id) { mutableStateListOf<String>() }
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatServiceDisplayName(service.name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = service.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ServiceStatusPill(status = service.status)
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            if (service.image.isNotBlank()) DetailRow("Image", service.image)
            if (service.portsSummary.isNotBlank()) DetailRow("Ports", service.portsSummary)
            service.healthNote?.let { DetailRow("Health", it) }
            service.extraSummary?.let { DetailRow("Live Stats", it) }
            DetailRow("Current Version", formatVersionLabel(service.currentVersion))
            DetailRow(
                "Available Update",
                service.availableUpdateVersion?.let { formatVersionLabel(it) } ?: "Up to date"
            )
            DetailRow("PID", service.pid?.toString() ?: "—")
            DetailRow("Port", service.port?.toString() ?: "—")
            DetailRow("Uptime", service.uptime)
            if (service.crashLoop) {
                DetailRow("Status Alert", "Crash Loop (${service.restartCount} restarts)")
            } else if (service.status != ServiceStatus.RUNNING) {
                explainExitCode(service.exitCode, service.oomKilled)?.let { hint ->
                    DetailRow("Crash Hint", hint)
                }
            } else if (service.oomKilled) {
                DetailRow("Failure Reason", "OOM Killed (Exit ${service.exitCode})")
            }
            DetailRow("CPU Usage", String.format(Locale.US, "%.1f%%", service.cpuPercent))
            if (cpuHistory.size >= 2) {
                Spacer(modifier = Modifier.height(4.dp))
                SparklineChart(
                    values = cpuHistory,
                    maxValue = (cpuHistory.maxOrNull() ?: 10f).coerceAtLeast(10f)
                )
            }
            DetailRow("Memory", "${service.memoryMb} MB")
            if (service.netSummary.isNotBlank() || service.netInMbps > 0f || service.netOutMbps > 0f) {
                val netText = buildString {
                    if (service.netInMbps > 0f || service.netOutMbps > 0f) {
                        append(String.format(Locale.US, "↓%.2f / ↑%.2f Mbps", service.netInMbps, service.netOutMbps))
                        if (service.netSummary.isNotBlank()) append(" (${service.netSummary})")
                    } else {
                        append(service.netSummary)
                    }
                }
                DetailRow("Network I/O", netText)
            }
            inspectInfo?.storageSummary?.let { storage ->
                DetailRow("Storage", storage)
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action buttons placed above Recent Logs for immediate access
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (service.status == ServiceStatus.RUNNING) {
                    OutlinedButton(
                        onClick = onPause,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_pause), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pause")
                    }
                    OutlinedButton(
                        onClick = onStop,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Stop")
                    }
                } else {
                    Button(
                        onClick = onStart,
                        enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start")
                    }
                    if (service.status == ServiceStatus.PAUSED) {
                        OutlinedButton(
                            onClick = onStop,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Stop")
                        }
                    }
                }

                OutlinedButton(
                    onClick = onRestart,
                    enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restart")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onUpdate,
                    enabled = !isBusy && service.hasUpdate,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painterResource(R.drawable.ic_system_update), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (service.hasUpdate) "Update" else "Up to date")
                }

                if (webUiUrl != null || !customAppPackage.isNullOrBlank()) {
                    FilledTonalButton(
                        onClick = { onOpenWebUi(webUiUrl.orEmpty()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (!customAppPackage.isNullOrBlank()) "Open App ↗" else "Open Web UI")
                    }
                }
            }

            if (backupInfo?.hasBackup == true) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showRestoreConfirm = true },
                    enabled = !isBusy && !readOnly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val ts = backupInfo.backupTimestamp?.let { " ($it)" } ?: ""
                    val vTag = backupInfo.verifyMessage?.let { " • $it" } ?: ""
                    val countTag = if (backupInfo.backups.size > 1) " [${backupInfo.backups.size} snapshots]" else ""
                    Text("Restore Backup$ts$vTag$countTag")
                }
            }

            if ((service.status != ServiceStatus.RUNNING || service.healthNote == "unhealthy") && !readOnly) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRollback,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("↺ Rollback to Pre-Update Image & Backup")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showCustomUrlDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (customUrl.isNullOrBlank()) "Set Custom UI ↗ URL" else "Edit Custom UI ↗ URL")
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showAppPickerDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                val appLabel = if (customAppPackage.isNullOrBlank()) {
                    "Open In App (Browser)"
                } else {
                    val friendly = KNOWN_HOMELAB_APPS.firstOrNull { it.second == customAppPackage }?.first
                        ?: customAppPackage.substringAfterLast('.')
                    "Open In App ($friendly)"
                }
                Text(appLabel)
            }

            if (!readOnly) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showLimitsDialog = true },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val memLabel = if (service.memoryLimitMb > 0) "${service.memoryLimitMb} MB" else "⚠ Unlimited RAM"
                    Text("Resource Limits & Restart ($memLabel)")
                }
            }

            if (!service.majorUpdateTag.isNullOrBlank() && !readOnly) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showMajorUpgradeConfirm = true },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val verLabel = service.majorUpdateVersion?.let { " (v$it)" } ?: ""
                    Text("⚠ Backup & Switch to :${service.majorUpdateTag}$verLabel")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Logs",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onViewFullLogs) {
                    Text("View Full Logs")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (service.recentLogs.isEmpty()) {
                        Text(
                            text = "No recent logs available.",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        service.recentLogs.forEach { line ->
                            Text(
                                text = stripAnsiCodes(line),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Container Inspector",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        if (inspectInfo.networks.isNotEmpty()) {
                            Text(
                                text = "Networks",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            inspectInfo.networks.forEach { net ->
                                Text(
                                    text = "• ${net.name}${if (net.ip.isNotBlank()) " (${net.ip})" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        if (inspectInfo.mounts.isNotEmpty()) {
                            Text(
                                text = "Mounts",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            inspectInfo.mounts.forEach { m ->
                                val mode = if (m.rw) "rw" else "ro"
                                Text(
                                    text = "• ${m.source} → ${m.destination} ($mode)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        if (inspectInfo.env.isNotEmpty()) {
                            Text(
                                text = "Environment",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            inspectInfo.env.forEach { e ->
                                Text(
                                    text = "${e.key}=${e.value}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            if (service.status == ServiceStatus.RUNNING) {
                var pendingExecCommand by remember { mutableStateOf<String?>(null) }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Container Shell (docker exec)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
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
                    Spacer(modifier = Modifier.height(6.dp))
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
                            }
                        ) {
                            if (isExecutingCommand) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Run")
                            }
                        }
                    }
                    execOutput?.let { out ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = androidx.compose.ui.graphics.Color(0xFF070A10),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = out,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(out)) }) {
                                Text("Copy Output")
                            }
                        }
                    }
                    if (pendingExecCommand != null) {
                        val confirmCmd = pendingExecCommand!!
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { pendingExecCommand = null },
                            title = { Text("Run Container Command?") },
                            text = {
                                Text("Execute inside ${service.name}:\n\n$confirmCmd")
                            },
                            confirmButton = {
                                Button(onClick = {
                                    if (confirmCmd !in cmdHistory) cmdHistory.add(0, confirmCmd)
                                    pendingExecCommand = null
                                    onExecCommand(confirmCmd)
                                }) {
                                    Text("Run")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingExecCommand = null }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }
            }

            if (service.status != ServiceStatus.RUNNING && !readOnly) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { showRemoveConfirm = true },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Remove Container (docker rm)")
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirm = false
                        onRestoreBackup(selectedSnapshot)
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel")
                }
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = backupFirst,
                                onCheckedChange = { backupFirst = it }
                            )
                            Text(
                                text = "Backup /config before deleting",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = deleteData,
                            onCheckedChange = { deleteData = it }
                        )
                        Column {
                            Text(
                                text = "Also delete app data & Compose stack",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (deleteData) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Only removes stack/config inside agent STACKS_DIR; shared media folders are untouched.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                ) {
                    Text(if (deleteData) "Remove & Delete Data" else "Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text("Cancel")
                }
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
                }) {
                    Text("Backup & Switch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMajorUpgradeConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCustomUrlDialog) {
        AlertDialog(
            onDismissRequest = { showCustomUrlDialog = false },
            title = { Text("Custom Web UI URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Override the default http://<server>:<port> link for ${formatServiceDisplayName(service.name)} (leave blank to reset).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomUrlDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAppPickerDialog) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val pm = context.packageManager
        val knownInstalled = remember(showAppPickerDialog) {
            KNOWN_HOMELAB_APPS.filter { (_, pkg) -> pm.getLaunchIntentForPackage(pkg) != null }
        }
        val allInstalled: List<Pair<String, String>> = remember(showAllInstalledApps) {
            if (!showAllInstalledApps) emptyList()
            else runCatching<List<Pair<String, String>>> {
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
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
        AlertDialog(
            onDismissRequest = { showAppPickerDialog = false },
            title = { Text("Open In App") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(
                        onClick = {
                            onSaveCustomApp("")
                            showAppPickerDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (customAppPackage.isNullOrBlank()) "✓ Browser (Default URL)" else "Browser (Default URL)")
                    }
                    if (knownInstalled.isNotEmpty()) {
                        Text(
                            "Detected Homelab Clients",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        knownInstalled.forEach { (label, pkg) ->
                            TextButton(
                                onClick = {
                                    onSaveCustomApp(pkg)
                                    showAppPickerDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (customAppPackage == pkg) "✓ $label" else label)
                            }
                        }
                    }
                    TextButton(
                        onClick = { showAllInstalledApps = !showAllInstalledApps },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (showAllInstalledApps) "Hide All Installed Apps" else "Choose Any Installed App…")
                    }
                    if (showAllInstalledApps) {
                        allInstalled.forEach { (label, pkg) ->
                            TextButton(
                                onClick = {
                                    onSaveCustomApp(pkg)
                                    showAppPickerDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (customAppPackage == pkg) "✓ $label" else label, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPickerDialog = false }) { Text("Close") }
            }
        )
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
                }) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLimitsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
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
