package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.DiskFolderUsage
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.SmartDriveInfo
import io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo
import io.github.mgs1994.nodevigil.data.model.TailscaleStatusInfo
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
    smartDrives: List<SmartDriveInfo> = emptyList(),
    systemdUnits: List<SystemdUnitInfo> = emptyList(),
    quickOutput: String? = null,
    isRunningQuickCmd: Boolean = false,
    readOnly: Boolean = false,
    onControlSystemd: (String, String) -> Unit = { _, _ -> },
    onViewSystemdLogs: (String) -> Unit = {},
    onRunQuickCommand: (String) -> Unit = {},
    selectedTabOverride: Int? = null,
    onSelectTabOverride: ((Int) -> Unit)? = null,
    tailscaleStatus: TailscaleStatusInfo? = null,
    topDiskFolders: List<DiskFolderUsage> = emptyList(),
    isLoadingTopDisk: Boolean = false,
    onScanTopDisk: () -> Unit = {},
    onHostPower: (String) -> Unit = {}
) {
    var localSelectedTab by remember { mutableIntStateOf(0) }
    val selectedTab = selectedTabOverride ?: localSelectedTab
    val setSelectedTab: (Int) -> Unit = onSelectTabOverride ?: { localSelectedTab = it }
    var sortByMem by remember { mutableStateOf(false) }
    var customCmd by remember { mutableStateOf("") }
    var pendingPowerAction by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Host",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Surface(
                color = StatusColors.frostedCardBg,
                shape = CircleShape,
                border = BorderStroke(1.dp, StatusColors.frostedBorder)
            ) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh host info",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // Full-width 4-segment pill bar (zero clipping)
        BentoSegmentedBar(
            options = listOf("Processes", "System", "SMART", "Actions"),
            selectedIndex = selectedTab,
            onSelect = setSelectedTab
        )

        if (isLoading && processes.isEmpty() && toolsInfo == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
        } else when (selectedTab) {
            // ── Processes ──────────────────────────────────────────────
            0 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("TOP PROCESSES")
                    Surface(
                        color = StatusColors.frostedCardBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, StatusColors.frostedBorder)
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            listOf("CPU" to false, "MEM" to true).forEach { (label, isMem) ->
                                val active = sortByMem == isMem
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                                            else Color.Transparent
                                        )
                                        .clickable { sortByMem = isMem }
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                val sortedProcs = remember(processes, sortByMem) {
                    if (sortByMem) processes.sortedByDescending { it.memoryPercent }
                    else processes.sortedByDescending { it.cpuPercent }
                }
                if (sortedProcs.isEmpty()) {
                    EmptyBentoMessage("No process data available.")
                } else {
                    BentoGroupCard {
                        sortedProcs.forEachIndexed { idx, proc ->
                            ProcessRow(proc)
                            if (idx < sortedProcs.lastIndex) {
                                HorizontalDivider(
                                    color = StatusColors.frostedBorder,
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── SMART & Units ──────────────────────────────────────────
            2 -> {
                SectionLabel("S.M.A.R.T. HEALTH")
                if (smartDrives.isEmpty()) {
                    EmptyBentoMessage("No physical drives detected (install smartmontools on host for S.M.A.R.T. stats).")
                } else {
                    if (smartDrives.any { it.health == "NO SMARTCTL" }) {
                        Text(
                            text = "Tip: Install smartmontools (sudo apt install smartmontools) for S.M.A.R.T. health & temps.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BentoGroupCard {
                        smartDrives.forEachIndexed { idx, d ->
                            val healthColor = when (d.health.uppercase(Locale.US)) {
                                "PASSED" -> StatusColors.running
                                "FAILED" -> StatusColors.stopped
                                "EMMC", "NO SMART" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> StatusColors.paused
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${d.device} • ${d.size}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildList {
                                        if (d.model.isNotBlank()) add(d.model)
                                        d.tempC?.let { add("${it.toInt()}°C") }
                                        d.powerOnHours?.let { add("${String.format(Locale.US, "%,d", it)}h") }
                                    }.joinToString(" • ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(text = d.health, color = healthColor)
                            }
                            if (idx < smartDrives.lastIndex) {
                                HorizontalDivider(
                                    color = StatusColors.frostedBorder,
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                SectionLabel("SYSTEMD UNITS")
                if (systemdUnits.isEmpty()) {
                    EmptyBentoMessage("No systemd units reported.")
                } else {
                    BentoGroupCard {
                        systemdUnits.forEachIndexed { idx, u ->
                            val isActive = u.activeState == "active"
                            val stColor = if (isActive) StatusColors.running else StatusColors.stopped
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(stColor)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            text = u.unit,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (u.description.isNotBlank()) u.description else u.activeState,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, StatusColors.frostedBorder),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onViewSystemdLogs(u.unit) }
                                    ) {
                                        Text(
                                            text = "Logs",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    if (!readOnly) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, StatusColors.frostedBorder),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    onControlSystemd(u.unit, if (isActive) "restart" else "start")
                                                }
                                        ) {
                                            if (isActive) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Refresh,
                                                        contentDescription = "Restart ${u.unit}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = "Start",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = StatusColors.running,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (idx < systemdUnits.lastIndex) {
                                HorizontalDivider(
                                    color = StatusColors.frostedBorder,
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── Actions ────────────────────────────────────────────────
            3 -> {
                SectionLabel("QUICK ACTIONS")
                val presets = listOf(
                    "Uptime" to "uptime -p",
                    "Apt Upgrades" to "apt list --upgradable 2>/dev/null | head -n 25",
                    "Tailscale" to "tailscale status",
                    "Listening Ports" to "ss -tulpn | head -n 20"
                )
                // Clean 2x2 grid so no button wraps alone onto a second row
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { (label, cmd) ->
                                val enabled = !isRunningQuickCmd && !readOnly
                                Surface(
                                    color = StatusColors.frostedCardBg,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, StatusColors.frostedBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = enabled) { onRunQuickCommand(cmd) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (enabled) MaterialTheme.colorScheme.onSurface
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (label == "Apt Upgrades" && (server?.osUpdatesCount ?: 0) > 0) {
                                            Surface(
                                                color = StatusColors.paused.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    text = "${server?.osUpdatesCount}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StatusColors.paused,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Command input bar (Bento styled)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customCmd,
                        onValueChange = { customCmd = it },
                        placeholder = {
                            Text(
                                "Custom host command (e.g. df -hT)",
                                color = StatusColors.textMuted
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            color = StatusColors.textPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = if (customCmd.isNotBlank() && !isRunningQuickCmd && !readOnly) StatusColors.accent else StatusColors.pillBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = customCmd.isNotBlank() && !isRunningQuickCmd && !readOnly) {
                                onRunQuickCommand(customCmd)
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isRunningQuickCmd) "…" else "Run",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (customCmd.isNotBlank() && !isRunningQuickCmd && !readOnly) Color(0xFF002438) else StatusColors.textMuted
                            )
                        }
                    }
                }

                quickOutput?.let { out ->
                    val hostClip = androidx.compose.ui.platform.LocalClipboardManager.current
                    Surface(
                        color = StatusColors.terminalBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StatusColors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "OUTPUT",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF64748B)
                                )
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            hostClip.setText(androidx.compose.ui.text.AnnotatedString(out))
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            Text(
                                text = out,
                                color = Color(0xFFE2E8F0),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (tailscaleStatus?.installed == true) {
                    Spacer(modifier = Modifier.height(2.dp))
                    SectionLabel("TAILSCALE MESH")
                    BentoGroupCard {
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
                                    text = tailscaleStatus.selfIp ?: "—",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.SemiBold
                                )
                                tailscaleStatus.selfDns?.let { dns ->
                                    Text(
                                        text = dns,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                            if (tailscaleStatus.peers.isNotEmpty()) {
                                HorizontalDivider(color = StatusColors.frostedBorder, thickness = 0.75.dp)
                                tailscaleStatus.peers.take(10).forEach { peer ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (peer.online) StatusColors.running
                                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                                    )
                                            )
                                            Text(
                                                text = peer.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = peer.ip,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = if (peer.relay.isNotBlank()) "DERP ${peer.relay}" else "Direct",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (peer.relay.isNotBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                                            else StatusColors.running
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("TOP DISK CONSUMERS")
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !isLoadingTopDisk) { onScanTopDisk() }
                    ) {
                        Text(
                            text = if (isLoadingTopDisk) "Scanning…" else "Scan",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
                BentoGroupCard {
                    if (topDiskFolders.isEmpty()) {
                        Text(
                            text = "Tap Scan to measure /var/lib/docker, /var/log, /DATA, /opt, and /home.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    } else {
                        topDiskFolders.forEachIndexed { idx, f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = f.path,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (f.sizeMb >= 1024) String.format(Locale.US, "%.1f GB", f.sizeMb / 1024f) else "${f.sizeMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (idx < topDiskFolders.lastIndex) {
                                HorizontalDivider(
                                    color = StatusColors.frostedBorder,
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── System ─────────────────────────────────────────────────
            else -> {
                server?.let { srv ->
                    if (srv.rebootRequired || srv.osUpdatesCount > 0) {
                        val accent = if (srv.rebootRequired) MaterialTheme.colorScheme.error else StatusColors.paused
                        Surface(
                            color = accent.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "OS Updates & Reboot",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                                Text(
                                    text = buildString {
                                        if (srv.osUpdatesCount > 0) append("${srv.osUpdatesCount} apt package(s) upgradable")
                                        if (srv.rebootRequired) {
                                            if (isNotEmpty()) append(" • ")
                                            append("Reboot required")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Grouped HARDWARE Bento card (CPU + GPU + Memory)
                    val hasCpu = srv.cpuModel.isNotBlank() || srv.cpuCores > 0 || srv.cpuTempC != null
                    val hasGpu = srv.gpu != null
                    val hasMem = toolsInfo != null
                    if (hasCpu || hasGpu || hasMem) {
                        SectionLabel("HARDWARE")
                        BentoGroupCard {
                            var needsDivider = false
                            if (hasCpu) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "CPU",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        srv.cpuTempC?.let { temp ->
                                            val tempColor = if (temp >= 75f) MaterialTheme.colorScheme.error else StatusColors.running
                                            StatusPill(
                                                text = String.format(Locale.US, "%.1f°C", temp),
                                                color = tempColor
                                            )
                                        }
                                    }
                                    if (srv.cpuModel.isNotBlank()) {
                                        Text(
                                            text = srv.cpuModel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val meta = listOfNotNull(
                                        srv.cpuCores.takeIf { it > 0 }?.let { "$it cores" },
                                        srv.cpuArch.takeIf { it.isNotBlank() },
                                        String.format(Locale.US, "Load %.1f%%", srv.cpuUsagePercent)
                                    ).joinToString(" • ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                needsDivider = true
                            }

                            srv.gpu?.let { g ->
                                if (needsDivider) {
                                    HorizontalDivider(
                                        color = StatusColors.frostedBorder,
                                        thickness = 0.75.dp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "GPU • ${g.vendor}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${(g.utilPercent ?: 0f).toInt()}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = g.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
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
                                            text = "Passthrough: $svcText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                needsDivider = true
                            }

                            toolsInfo?.let { info ->
                                if (needsDivider) {
                                    HorizontalDivider(
                                        color = StatusColors.frostedBorder,
                                        thickness = 0.75.dp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (info.memTotalMb > 0) {
                                        UsageBarRow(
                                            label = "RAM",
                                            value = "${info.memUsedMb} / ${info.memTotalMb} MB",
                                            fraction = (info.memUsedMb.toFloat() / info.memTotalMb).coerceIn(0f, 1f),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (info.swapTotalMb > 0) {
                                            UsageBarRow(
                                                label = "Swap",
                                                value = "${info.swapUsedMb} / ${info.swapTotalMb} MB",
                                                fraction = (info.swapUsedMb.toFloat() / info.swapTotalMb).coerceIn(0f, 1f),
                                                color = StatusColors.memoryPurple
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = info.memoryFree.ifBlank { "No memory details" },
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Mounted Drives
                    toolsInfo?.let { info ->
                        Spacer(modifier = Modifier.height(2.dp))
                        SectionLabel("STORAGE")
                        BentoGroupCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val disks = srv.disks
                                if (disks.isNotEmpty()) {
                                    disks.forEach { disk ->
                                        val tag = if (disk.isLocal) "" else " • Cloud"
                                        UsageBarRow(
                                            label = "${disk.mountPoint}$tag",
                                            value = String.format(
                                                Locale.US,
                                                "%.0f / %.0f GB (%.0f free)",
                                                disk.usedGb,
                                                disk.totalGb,
                                                disk.freeGb
                                            ),
                                            fraction = disk.usageFraction,
                                            color = if (disk.usageFraction >= 0.85f) StatusColors.paused else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else {
                                    Text(
                                        text = info.diskDf.ifBlank { "No disk data" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                    )
                                }
                            }
                        }

                        // Tailscale summary
                        Spacer(modifier = Modifier.height(2.dp))
                        SectionLabel("TAILSCALE")
                        BentoGroupCard {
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
                                        text = if (info.tailscaleOnline) "Connected" else "Offline",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    val tsColor = if (info.tailscaleOnline) StatusColors.running else StatusColors.stopped
                                    StatusPill(
                                        text = if (info.tailscaleOnline) info.tailscaleIp.ifBlank { "Online" } else "Offline",
                                        color = tsColor
                                    )
                                }
                                if (info.tailscalePeers.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        info.tailscalePeers.forEach { peer ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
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
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Server Power (compact destructive footer card)
                    Spacer(modifier = Modifier.height(2.dp))
                    SectionLabel("POWER")
                    BentoGroupCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (srv.powerEnabled) {
                                    "Reboot or shut down ${srv.name}. Shutdown requires Wake-on-LAN or physical power to turn back on."
                                } else {
                                    "Disabled by default. Set ALLOW_POWER=true in agent.env and add a sudoers rule for systemctl reboot/poweroff if running non-root."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!readOnly && srv.powerEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { pendingPowerAction = "reboot" },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Reboot", fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedButton(
                                        onClick = { pendingPowerAction = "shutdown" },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_power_settings_new),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "Shutdown",
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (pendingPowerAction != null) {
                        val act = pendingPowerAction!!
                        AlertDialog(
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
                                Button(onClick = {
                                    onHostPower(act)
                                    pendingPowerAction = null
                                }) {
                                    Text(if (act == "shutdown") "Shut Down" else "Reboot")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingPowerAction = null }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            letterSpacing = 1.1.sp,
            fontWeight = FontWeight.SemiBold
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ProcessRow(proc: HostProcess) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1.1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = proc.command,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "PID ${proc.pid}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("CPU", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        String.format(Locale.US, "%.1f%%", proc.cpuPercent),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = { (proc.cpuPercent / 100f).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("MEM", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        String.format(Locale.US, "%.1f%%", proc.memoryPercent),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = StatusColors.memoryPurple
                    )
                }
                LinearProgressIndicator(
                    progress = { (proc.memoryPercent / 100f).coerceIn(0f, 1f) },
                    color = StatusColors.memoryPurple,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

@Composable
private fun UsageBarRow(
    label: String,
    value: String,
    fraction: Float,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
        )
    }
}
