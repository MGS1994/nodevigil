package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostToolsSheet(
    server: ServerStatus?,
    processes: List<HostProcess>,
    toolsInfo: HostToolsInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            HostToolsContent(
                server = server,
                processes = processes,
                toolsInfo = toolsInfo,
                isLoading = isLoading,
                onRefresh = onRefresh
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostToolsContent(
    server: ServerStatus?,
    processes: List<HostProcess>,
    toolsInfo: HostToolsInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    smartDrives: List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo> = emptyList(),
    systemdUnits: List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo> = emptyList(),
    quickOutput: String? = null,
    isRunningQuickCmd: Boolean = false,
    readOnly: Boolean = false,
    onControlSystemd: (String, String) -> Unit = { _, _ -> },
    onViewSystemdLogs: (String) -> Unit = {},
    onRunQuickCommand: (String) -> Unit = {},
    selectedTabOverride: Int? = null,
    onSelectTabOverride: ((Int) -> Unit)? = null,
    tailscaleStatus: io.github.mgs1994.nodevigil.data.model.TailscaleStatusInfo? = null,
    topDiskFolders: List<io.github.mgs1994.nodevigil.data.model.DiskFolderUsage> = emptyList(),
    isLoadingTopDisk: Boolean = false,
    onScanTopDisk: () -> Unit = {},
    onHostPower: (String) -> Unit = {}
) {
    var localSelectedTab by remember { mutableIntStateOf(0) }
    val selectedTab = selectedTabOverride ?: localSelectedTab
    val setSelectedTab: (Int) -> Unit = onSelectTabOverride ?: { localSelectedTab = it }
    var customCmd by remember { mutableStateOf("") }
    var pendingPowerAction by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Host Processes & Tools",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onRefresh, enabled = !isLoading) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh host info")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { setSelectedTab(0) },
                    label = { Text("Processes") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { setSelectedTab(1) },
                    label = { Text("System") }
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { setSelectedTab(2) },
                    label = { Text("SMART & Units") }
                )
                FilterChip(
                    selected = selectedTab == 3,
                    onClick = { setSelectedTab(3) },
                    label = { Text("Actions") }
                )
            }

            if (isLoading && processes.isEmpty() && toolsInfo == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (selectedTab == 0) {
                if (processes.isEmpty()) {
                    Text("No process data available.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        processes.forEach { proc ->
                            ProcessCard(proc)
                        }
                    }
                }
            } else if (selectedTab == 2) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "S.M.A.R.T. Drive Health",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (smartDrives.isEmpty()) {
                        Text(
                            text = "No physical drives detected (install `smartmontools` on host for S.M.A.R.T. stats).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        if (smartDrives.any { it.health == "NO SMARTCTL" }) {
                            Text(
                                text = "Tip: Install `smartmontools` (`sudo apt install smartmontools`) for S.M.A.R.T. health & temps.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        smartDrives.forEach { d ->
                            val healthColor = when (d.health.uppercase()) {
                                "PASSED" -> StatusColors.running
                                "FAILED" -> StatusColors.stopped
                                "EMMC", "NO SMART" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> StatusColors.paused
                            }
                            Surface(
                                color = StatusColors.frostedCardBg,
                                shape = RoundedCornerShape(16.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, StatusColors.frostedBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${d.device} • ${d.size}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(d.model, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        val extra = buildList {
                                            d.tempC?.let { add("${it.toInt()}°C") }
                                            d.powerOnHours?.let { add("${it}h on") }
                                        }.joinToString(" • ")
                                        if (extra.isNotBlank()) {
                                            Text(extra, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Surface(
                                        color = healthColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = d.health,
                                            color = healthColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Systemd Host Services",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (systemdUnits.isEmpty()) {
                        Text(
                            text = "No systemd units reported.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        systemdUnits.forEach { u ->
                            val isActive = u.activeState == "active"
                            val stColor = if (isActive) StatusColors.running else StatusColors.stopped
                            Surface(
                                color = StatusColors.frostedCardBg,
                                shape = RoundedCornerShape(16.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, StatusColors.frostedBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(u.unit, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Text(u.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Surface(
                                            color = stColor.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = u.activeState,
                                                color = stColor,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        androidx.compose.material3.OutlinedButton(onClick = { onViewSystemdLogs(u.unit) }) {
                                            Text("Logs")
                                        }
                                        if (!readOnly) {
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = { onControlSystemd(u.unit, if (isActive) "restart" else "start") }
                                            ) {
                                                Text(if (isActive) "Restart" else "Start")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedTab == 3) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "1-Tap Host Quick Actions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val presets = listOf(
                        "Uptime" to "uptime -p",
                        "Apt Upgrades" to "apt list --upgradable 2>/dev/null | head -n 25",
                        "Tailscale" to "tailscale status",
                        "Listening Ports" to "ss -tulpn | head -n 20"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { (label, cmd) ->
                            androidx.compose.material3.FilledTonalButton(
                                enabled = !isRunningQuickCmd && !readOnly,
                                onClick = { onRunQuickCommand(cmd) }
                            ) {
                                Text(label)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = customCmd,
                            onValueChange = { customCmd = it },
                            label = { Text("Custom host command") },
                            placeholder = { Text("df -hT") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.Button(
                            enabled = customCmd.isNotBlank() && !isRunningQuickCmd && !readOnly,
                            onClick = { onRunQuickCommand(customCmd) }
                        ) {
                            Text(if (isRunningQuickCmd) "..." else "Run")
                        }
                    }
                    quickOutput?.let { out ->
                        Surface(
                            color = Color(0xFF070A10),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = out,
                                color = Color(0xFFE2E8F0),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                ),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    if (tailscaleStatus?.installed == true) {
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Tailscale Mesh",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "This node: ${tailscaleStatus.selfIp ?: "—"} ${tailscaleStatus.selfDns?.let { "($it)" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                tailscaleStatus.peers.take(10).forEach { peer ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${if (peer.online) "●" else "○"} ${peer.name} (${peer.ip})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (peer.online) StatusColors.running else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (peer.relay.isNotBlank()) "DERP ${peer.relay}" else "Direct",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Top Disk Consumers",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                androidx.compose.material3.OutlinedButton(
                                    onClick = onScanTopDisk,
                                    enabled = !isLoadingTopDisk
                                ) {
                                    Text(if (isLoadingTopDisk) "Scanning..." else "Scan")
                                }
                            }
                            if (topDiskFolders.isEmpty()) {
                                Text(
                                    text = "Tap Scan to measure /var/lib/docker, /var/log, /DATA, /opt, and /home.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                topDiskFolders.forEach { f ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(f.path, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            text = if (f.sizeMb >= 1024) String.format(Locale.US, "%.1f GB", f.sizeMb / 1024f) else "${f.sizeMb} MB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                server?.let { srv ->
                    if (srv.rebootRequired || srv.osUpdatesCount > 0) {
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("OS Updates & Reboot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = buildString {
                                            if (srv.osUpdatesCount > 0) append("${srv.osUpdatesCount} apt package(s) upgradable")
                                            if (srv.rebootRequired) {
                                                if (isNotEmpty()) append(" • ")
                                                append("Reboot required")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (srv.rebootRequired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Server Power", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (srv.powerEnabled) {
                                    "Reboot or shut down ${srv.name}. Shutdown requires Wake-on-LAN or physical power to turn back on."
                                } else {
                                    "Disabled by default. Set ALLOW_POWER=true in agent.env and add a narrow sudoers rule for systemctl reboot/poweroff if running non-root."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!readOnly && srv.powerEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { pendingPowerAction = "reboot" },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Reboot")
                                    }
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { pendingPowerAction = "shutdown" },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            painter = androidx.compose.ui.res.painterResource(
                                                io.github.mgs1994.nodevigil.R.drawable.ic_power_settings_new
                                            ),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Shutdown", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    if (pendingPowerAction != null) {
                        val act = pendingPowerAction!!
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { pendingPowerAction = null },
                            title = { Text(if (act == "shutdown") "Shut Down Server?" else "Reboot Server?") },
                            text = {
                                Text(
                                    if (act == "shutdown") {
                                        "Are you sure you want to shut down ${srv.name}? You will need Wake-on-LAN or physical power to turn it back on."
                                    } else {
                                        "Are you sure you want to reboot ${srv.name}? All containers and services will briefly go offline."
                                    }
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.Button(onClick = {
                                    onHostPower(act)
                                    pendingPowerAction = null
                                }) {
                                    Text(if (act == "shutdown") "Shut Down" else "Reboot")
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { pendingPowerAction = null }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                    srv.gpu?.let { g ->
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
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
                                    Text("GPU • ${g.vendor}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("${(g.utilPercent ?: 0f).toInt()}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                                Text(g.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val meta = buildString {
                                    if (g.memoryTotalMb != null) append("VRAM ${(g.memoryUsedMb ?: 0f).toInt()}/${g.memoryTotalMb.toInt()} MB")
                                    if (g.tempC != null) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${g.tempC.toInt()}°C")
                                    }
                                    if (g.powerW != null) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${g.powerW.toInt()}W")
                                    }
                                }
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (g.services.isNotEmpty()) {
                                    val svcText = g.services.joinToString(" • ") { gs ->
                                        val tag = when {
                                            gs.memoryMb != null -> "${gs.memoryMb.toInt()} MB"
                                            gs.engine.isNotBlank() -> gs.engine
                                            else -> gs.state
                                        }
                                        "${gs.name} ($tag)"
                                    }
                                    Text(
                                        text = "Services: $svcText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (srv.cpuModel.isNotBlank() || srv.cpuCores > 0 || srv.cpuTempC != null) {
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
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
                                    Text(
                                        text = "CPU Info",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    srv.cpuTempC?.let { temp ->
                                        val tempColor = if (temp >= 75f) MaterialTheme.colorScheme.error else StatusColors.running
                                        Surface(
                                            color = tempColor.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = String.format(Locale.US, "%.1f°C", temp),
                                                color = tempColor,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                if (srv.cpuModel.isNotBlank()) {
                                    Text(
                                        text = srv.cpuModel,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                val meta = listOfNotNull(
                                    srv.cpuCores.takeIf { it > 0 }?.let { "$it cores / threads" },
                                    srv.cpuArch.takeIf { it.isNotBlank() },
                                    String.format(Locale.US, "Load %.1f%%", srv.cpuUsagePercent)
                                ).joinToString(" • ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                toolsInfo?.let { info ->
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Memory & Swap",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (info.memTotalMb > 0) {
                                UsageBarRow(
                                    label = "RAM",
                                    value = "${info.memUsedMb} / ${info.memTotalMb} MB",
                                    fraction = (info.memUsedMb.toFloat() / info.memTotalMb).coerceIn(0f, 1f)
                                )
                                if (info.swapTotalMb > 0) {
                                    UsageBarRow(
                                        label = "Swap",
                                        value = "${info.swapUsedMb} / ${info.swapTotalMb} MB",
                                        fraction = (info.swapUsedMb.toFloat() / info.swapTotalMb).coerceIn(0f, 1f)
                                    )
                                }
                            } else {
                                Text(
                                    text = info.memoryFree.ifBlank { "No memory details" },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Mounted Drives",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val disks = server?.disks.orEmpty()
                            if (disks.isNotEmpty()) {
                                disks.forEach { disk ->
                                    val tag = if (disk.isLocal) "" else " • Cloud"
                                    UsageBarRow(
                                        label = "${disk.mountPoint}$tag",
                                        value = String.format(
                                            Locale.US,
                                            "%.0f / %.0f GB (%.0f GB free)",
                                            disk.usedGb,
                                            disk.totalGb,
                                            disk.freeGb
                                        ),
                                        fraction = disk.usageFraction
                                    )
                                }
                            } else {
                                Text(
                                    text = info.diskDf.ifBlank { "No disk data" },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Tailscale",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val tsColor = if (info.tailscaleOnline) StatusColors.running else StatusColors.stopped
                                Surface(
                                    color = tsColor.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = if (info.tailscaleOnline) {
                                            info.tailscaleIp.ifBlank { "Connected" }
                                        } else {
                                            "Offline"
                                        },
                                        color = tsColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (info.tailscalePeers.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    info.tailscalePeers.forEach { peer ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = peer,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            } else if (!info.tailscaleOnline) {
                                Text(
                                    text = info.tailscaleStatus.ifBlank { "Tailscale not available" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun ProcessCard(proc: HostProcess) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = proc.command,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "PID ${proc.pid}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = String.format(Locale.US, "CPU %.1f%%", proc.cpuPercent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { (proc.cpuPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = String.format(Locale.US, "MEM %.1f%%", proc.memoryPercent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { (proc.memoryPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageBarRow(label: String, value: String, fraction: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
    }
}
