package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

@Composable
fun ServerOverviewCard(
    server: ServerStatus,
    runningCount: Int,
    totalCount: Int,
    cpuHistory: List<Float>,
    memoryHistory: List<Float>,
    netInHistory: List<Float> = emptyList(),
    netOutHistory: List<Float> = emptyList(),
    netInPeakHistory: List<Float> = emptyList(),
    netOutPeakHistory: List<Float> = emptyList(),
    selectedRange: HistoryRange,
    onSelectRange: (HistoryRange) -> Unit,
    isPruning: Boolean,
    readOnly: Boolean = false,
    updatableCount: Int = 0,
    topConsumerTitle: String? = null,
    topConsumerSubtitle: String? = null,
    connectionModeLabel: String = "",
    smartDrives: List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo> = emptyList(),
    lanDevicesStatus: io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus = io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus(),
    useLanNetworkView: Boolean = false,
    onSetUseLanNetworkView: (Boolean) -> Unit = {},
    onOpenServicesTab: () -> Unit = {},
    onOpenUpdatesFilter: () -> Unit = {},
    onOpenTopConsumer: () -> Unit = {},
    onOpenSmartSection: () -> Unit = {},
    onPruneDockerImages: () -> Unit,
    onOpenHostTools: () -> Unit,
    onOpenDockerResources: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showPruneConfirm by remember { mutableStateOf(false) }
    var disksExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Server Identity Card
        Surface(
            color = StatusColors.frostedCardBg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StatusColors.frostedBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_dns),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = server.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${server.host} • ${server.osInfo}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val cleanCpu = server.cpuModel
                                .replace("(R)", "")
                                .replace("(TM)", "")
                                .replace(Regex("\\s+CPU\\s+@.*$"), "")
                                .replace(Regex("\\s+"), " ")
                                .trim()
                            val hwParts = listOfNotNull(
                                cleanCpu.takeIf { it.isNotBlank() },
                                server.cpuCores.takeIf { it > 0 }?.let { "$it cores" },
                                server.cpuTempC?.let { String.format(Locale.US, "%.0f°C", it) }
                            )
                            if (hwParts.isNotEmpty()) {
                                Text(
                                    text = hwParts.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    HealthBadge(health = server.health)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Uptime: ${server.uptime}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$runningCount / $totalCount running",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = StatusColors.sheetBg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color(0x1F94A3B8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        HistoryRange.entries.forEach { range ->
                            val sel = selectedRange == range
                            Surface(
                                color = if (sel) StatusColors.pillBg else Color.Transparent,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectRange(range) }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                ) {
                                    Text(
                                        text = range.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) Color.White else Color(0xFF94A3B8),
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2x2 Bento Telemetry Grid (CPU Gauge + Memory Gauge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BentoGaugeCard(
                title = "CPU",
                centerLabel = String.format(Locale.US, "%.0f%%", server.cpuUsagePercent),
                subtitle = buildList {
                    server.cpuCores.takeIf { it > 0 }?.let { add("$it cores") }
                    server.cpuTempC?.let { add(String.format(Locale.US, "%.0f°C", it)) }
                }.joinToString(" • ").ifBlank { "Load" },
                progress = (server.cpuUsagePercent / 100f).coerceIn(0f, 1f),
                history = cpuHistory,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            BentoGaugeCard(
                title = "Memory",
                centerLabel = String.format(Locale.US, "%.0f%%", server.memoryUsageFraction * 100f),
                subtitle = String.format(Locale.US, "%.1f / %.0f GB", server.memoryUsedGb, server.memoryTotalGb),
                progress = server.memoryUsageFraction,
                history = memoryHistory,
                accentColor = StatusColors.memoryPurple,
                modifier = Modifier.weight(1f)
            )
        }

        // GPU Equalizer Card (placed right under CPU & Memory, above Network)
        server.gpu?.let { g ->
            val util = (g.utilPercent ?: 0f).coerceIn(0f, 100f)
            var showGpuSheet by remember { mutableStateOf(false) }
            val totalBars = 16
            val litBars = kotlin.math.ceil((util / 100f) * totalBars).toInt().coerceIn(0, totalBars)
            Surface(
                color = StatusColors.frostedCardBg,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, StatusColors.frostedBorder),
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
                                Surface(
                                    color = StatusColors.innerCardBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, Color(0x1F94A3B8))
                                ) {
                                    Text(
                                        text = "${g.services.size} ${if (g.services.size == 1) "app" else "apps"} ›",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusColors.accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                "${util.toInt()}%",
                                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                color = StatusColors.accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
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
                                if (i % 2 == 0) StatusColors.accent else Color(0xFF2DD4BF)
                            } else {
                                StatusColors.trackBg
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp)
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
                androidx.compose.ui.window.Dialog(
                    onDismissRequest = { showGpuSheet = false },
                    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Surface(
                        color = StatusColors.sheetBg,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, Color(0x1F94A3B8)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(StatusColors.accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                    ) {
                                        Text("▤", color = StatusColors.accent, fontWeight = FontWeight.Bold)
                                    }
                                    Column {
                                        Text("${g.vendor} GPU", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = StatusColors.textPrimary)
                                        Text(g.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${util.toInt()}%", style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = StatusColors.accent, fontWeight = FontWeight.Bold)
                                    TextButton(onClick = { showGpuSheet = false }) { Text("Done") }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().height(20.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (i in 0 until totalBars) {
                                    val isLit = i < litBars
                                    val col = if (isLit) (if (i % 2 == 0) StatusColors.accent else Color(0xFF2DD4BF)) else StatusColors.trackBg
                                    Box(modifier = Modifier.weight(1f).height(20.dp).background(col, RoundedCornerShape(4.dp)))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val clockOrVram = if (g.memoryTotalMb != null) {
                                    "VRAM" to "${(g.memoryUsedMb ?: 0f).toInt()}/${g.memoryTotalMb.toInt()}M"
                                } else {
                                    "Vendor" to g.vendor
                                }
                                val engOrTemp = if (g.tempC != null) {
                                    "Temp" to "${g.tempC.toInt()}°C"
                                } else {
                                    val activeSvc = g.services.firstOrNull { it.state == "active" }
                                    "Engine" to (activeSvc?.engine?.ifBlank { "Active" } ?: "Idle / Ready")
                                }
                                listOf(
                                    clockOrVram,
                                    engOrTemp,
                                    "Apps" to "${g.services.size} attached"
                                ).forEach { (lbl, v) ->
                                    Surface(
                                        color = StatusColors.innerCardBg,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color(0x1A94A3B8)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                            Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(v, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            Text("ATTACHED CONTAINERS", style = MaterialTheme.typography.labelSmall, color = StatusColors.textMuted, fontWeight = FontWeight.SemiBold)
                            Surface(
                                color = StatusColors.innerCardBg,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, Color(0x1A94A3B8)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (g.services.isEmpty()) {
                                        Text("No containers attached to this GPU.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        g.services.forEach { gs ->
                                            val isAct = gs.state == "active"
                                            val badgeCol = if (isAct) StatusColors.accent else Color(0xFF94A3B8)
                                            val tag = when {
                                                gs.memoryMb != null -> "${gs.memoryMb.toInt()} MB"
                                                gs.engine.isNotBlank() -> gs.engine
                                                isAct -> "Active"
                                                else -> "Passthrough"
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Box(modifier = Modifier.size(7.dp).background(if (isAct) Color(0xFF34D399) else Color(0xFF64748B), CircleShape))
                                                    Text(gs.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = StatusColors.textPrimary)
                                                }
                                                Surface(
                                                    color = badgeCol.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(50),
                                                    border = BorderStroke(1.dp, badgeCol.copy(alpha = 0.28f))
                                                ) {
                                                    Text(tag, style = MaterialTheme.typography.labelSmall, color = badgeCol, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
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

        // Network Bento Card (placed right under GPU)
        Surface(
            color = StatusColors.frostedCardBg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StatusColors.frostedBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            val lanActive = useLanNetworkView && lanDevicesStatus.configured && lanDevicesStatus.error.isBlank() && selectedRange == HistoryRange.LIVE
            val shownRx = if (lanActive) lanDevicesStatus.rxMbps else server.networkInMbps
            val shownTx = if (lanActive) lanDevicesStatus.txMbps else server.networkOutMbps
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Network",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (lanDevicesStatus.configured && selectedRange == HistoryRange.LIVE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = if (!useLanNetworkView) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable { onSetUseLanNetworkView(false) }
                            ) {
                                Text(
                                    "Server",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!useLanNetworkView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                color = if (useLanNetworkView) androidx.compose.ui.graphics.StatusColors.accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable { onSetUseLanNetworkView(true) }
                            ) {
                                Text(
                                    "LAN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (useLanNetworkView) androidx.compose.ui.graphics.StatusColors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val rxSeries = if (lanActive) listOf(0f, shownRx) else if (netInHistory.size >= 2) netInHistory else listOf(0f, shownRx)
                        val rxPeak = if (selectedRange == HistoryRange.LIVE) {
                            rxSeries.maxOrNull() ?: 0f
                        } else {
                            netInPeakHistory.maxOrNull() ?: rxSeries.maxOrNull() ?: 0f
                        }
                        val rxHeadline = if (selectedRange == HistoryRange.LIVE) {
                            String.format(Locale.US, "RX %.1f Mbps", shownRx)
                        } else {
                            val avg = if (netInHistory.isNotEmpty()) netInHistory.average().toFloat() else 0f
                            String.format(Locale.US, "RX Avg %.1f Mbps", avg)
                        }
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = rxHeadline,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = androidx.compose.ui.graphics.StatusColors.accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            SparklineChart(
                                values = rxSeries,
                                lineColor = androidx.compose.ui.graphics.StatusColors.accent,
                                maxValue = ((rxSeries.maxOrNull() ?: 0f) * 1.2f).coerceAtLeast(1f),
                                showGrid = true
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%s • Peak %.1f",
                                    if (lanActive) "LAN Download" else if (selectedRange == HistoryRange.LIVE) "Download" else selectedRange.label,
                                    rxPeak
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val txSeries = if (lanActive) listOf(0f, shownTx) else if (netOutHistory.size >= 2) netOutHistory else listOf(0f, shownTx)
                        val txPeak = if (selectedRange == HistoryRange.LIVE) {
                            txSeries.maxOrNull() ?: 0f
                        } else {
                            netOutPeakHistory.maxOrNull() ?: txSeries.maxOrNull() ?: 0f
                        }
                        val txHeadline = if (selectedRange == HistoryRange.LIVE) {
                            String.format(Locale.US, "TX %.1f Mbps", shownTx)
                        } else {
                            val avg = if (netOutHistory.isNotEmpty()) netOutHistory.average().toFloat() else 0f
                            String.format(Locale.US, "TX Avg %.1f Mbps", avg)
                        }
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = txHeadline,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = androidx.compose.ui.graphics.Color(0xFF818CF8),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            SparklineChart(
                                values = txSeries,
                                lineColor = androidx.compose.ui.graphics.Color(0xFF818CF8),
                                maxValue = ((txSeries.maxOrNull() ?: 0f) * 1.2f).coerceAtLeast(1f),
                                showGrid = true
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%s • Peak %.1f",
                                    if (lanActive) "LAN Upload" else if (selectedRange == HistoryRange.LIVE) "Upload" else selectedRange.label,
                                    txPeak
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (lanActive) {
                    val liveTop = lanDevicesStatus.devices.filter { (it.rxMbps + it.txMbps) > 0.05f }.take(3)
                    if (liveTop.isNotEmpty()) {
                        Text(
                            text = "Top live: " + liveTop.joinToString(" • ") { d ->
                                String.format(Locale.US, "%s %.1f Mbps", d.hostname.ifBlank { d.ip }, d.rxMbps + d.txMbps)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Second Bento Row: Containers Summary + Top Consumer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = StatusColors.frostedCardBg,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, StatusColors.frostedBorder),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onOpenServicesTab)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "CONTAINERS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                            letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$runningCount / $totalCount up",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold
                    )
                    if (updatableCount > 0) {
                        val updWord = if (updatableCount == 1) "update" else "updates"
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenUpdatesFilter)
                        ) {
                            Text(
                                text = "$updatableCount $updWord ›",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Text(
                            text = if (connectionModeLabel.isNotBlank()) connectionModeLabel else "All up to date",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusColors.running,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Surface(
                color = StatusColors.frostedCardBg,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, StatusColors.frostedBorder),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(enabled = topConsumerTitle != null, onClick = onOpenTopConsumer)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "TOP APP",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                            letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = topConsumerTitle?.let { formatServiceDisplayName(it) } ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = topConsumerSubtitle ?: "No active load",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Storage Bento Card
        Surface(
            color = StatusColors.frostedCardBg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StatusColors.frostedBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val diskPct = (server.diskUsageFraction * 100f).toInt()
                val totalUsedGb = if (server.disks.isNotEmpty()) server.disks.sumOf { it.usedGb.toDouble() }.toFloat() else server.diskUsedGb
                val totalCapGb = if (server.disks.isNotEmpty()) server.disks.sumOf { it.totalGb.toDouble() }.toFloat() else server.diskTotalGb
                val fmtCap: (Float) -> String = { gb ->
                    if (gb >= 1000f) String.format(Locale.US, "%.1f TB", gb / 1024f) else String.format(Locale.US, "%.0f GB", gb)
                }
                val smartAllPassed = smartDrives.isNotEmpty() && smartDrives.all { it.health.equals("PASSED", ignoreCase = true) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = server.disks.isNotEmpty()) { disksExpanded = !disksExpanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Storage",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${fmtCap(totalUsedGb)} used • ${fmtCap(totalCapGb)} total",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (smartAllPassed) {
                        Surface(
                            color = androidx.compose.ui.graphics.Color(0xFF34D399).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xFF34D399).copy(alpha = 0.30f)),
                            modifier = Modifier.clickable { onOpenSmartSection() }
                        ) {
                            Text(
                                text = "● SMART Passed",
                                style = MaterialTheme.typography.labelSmall,
                                color = androidx.compose.ui.graphics.Color(0xFF34D399),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "$diskPct% used",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = androidx.compose.ui.graphics.StatusColors.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                val visibleDisks = if (disksExpanded) server.disks else server.disks.take(3)
                if (visibleDisks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        visibleDisks.take(3).forEach { disk ->
                            val dPct = (disk.usageFraction * 100f).toInt()
                            val dColor = when {
                                dPct >= 88 -> StatusColors.stopped
                                dPct >= 75 -> StatusColors.paused
                                !disk.isLocal -> androidx.compose.ui.graphics.Color(0xFF2DD4BF)
                                else -> androidx.compose.ui.graphics.StatusColors.accent
                            }
                            val shortMount = when {
                                disk.mountPoint == "/" -> "/"
                                !disk.isLocal -> "cloud"
                                else -> disk.mountPoint.substringAfterLast('/').ifBlank { disk.mountPoint }.take(8)
                            }
                            val pillLabel = when {
                                !disk.isLocal -> "cloud"
                                disk.filesystem.contains("mmcblk", ignoreCase = true) -> "eMMC"
                                disk.filesystem.contains("nvme", ignoreCase = true) -> "NVMe"
                                disk.filesystem.contains("/dev/sd", ignoreCase = true) -> "SATA"
                                disk.filesystem.contains("/dev/vd", ignoreCase = true) -> "virt"
                                else -> "ext4"
                            }
                            val shortCap: (Float) -> String = { gb ->
                                if (gb >= 1000f) String.format(Locale.US, "%.0fT", gb / 1024f) else String.format(Locale.US, "%.0fG", gb)
                            }
                            Surface(
                                color = androidx.compose.ui.graphics.StatusColors.innerCardBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, StatusColors.frostedBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = androidx.compose.ui.graphics.Color(0x1F94A3B8),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = pillLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                    Text(
                                        text = shortMount,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$dPct%",
                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                        color = dColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                    // Custom capsule progress bar (no Material 3 stop-dot)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(StatusColors.trackBg)
                                    ) {
                                        val fillFrac = disk.usageFraction.coerceIn(0f, 1f)
                                        if (fillFrac > 0.01f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(fillFrac)
                                                    .height(7.dp)
                                                    .background(dColor, RoundedCornerShape(50))
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${shortCap(disk.usedGb)} / ${shortCap(disk.totalGb)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (server.disks.size > 3) {
                        Text(
                            text = if (disksExpanded) "Show fewer drives ▴" else "Show all ${server.disks.size} drives ▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = androidx.compose.ui.graphics.StatusColors.accent,
                            modifier = Modifier.clickable { disksExpanded = !disksExpanded }
                        )
                    }
                } else {
                    Text(
                        text = String.format(Locale.US, "%.0f / %.0f GB (%.0f GB free)", server.diskUsedGb, server.diskTotalGb, server.diskFreeGb),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showPruneConfirm) {
        AlertDialog(
            onDismissRequest = { showPruneConfirm = false },
            title = { Text("Prune Unused Images?") },
            text = { Text("This runs `docker image prune -a -f` on your server to remove unused images and free disk space.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPruneConfirm = false
                        onPruneDockerImages()
                    }
                ) {
                    Text("Prune")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPruneConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BentoGaugeCard(
    title: String,
    centerLabel: String,
    subtitle: String,
    progress: Float,
    history: List<Float>,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 320),
        label = "arcGauge"
    )
    val gaugeColor = when {
        progress >= 0.85f -> MaterialTheme.colorScheme.error
        progress >= 0.70f -> StatusColors.paused
        else -> accentColor
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier.size(74.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(68.dp)) {
                    val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                    val glowStroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke
                    )
                    drawArc(
                        color = gaugeColor.copy(alpha = 0.22f),
                        startAngle = -90f,
                        sweepAngle = 360f * animated,
                        useCenter = false,
                        style = glowStroke
                    )
                    drawArc(
                        color = gaugeColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animated,
                        useCenter = false,
                        style = stroke
                    )
                }
                Text(
                    text = centerLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (history.size >= 2) {
                SparklineChart(
                    values = history,
                    lineColor = gaugeColor,
                    maxValue = 100f
                )
            }
        }
    }
}

@Composable
private fun HealthBadge(health: ServerHealth) {
    val (label, color) = when (health) {
        ServerHealth.ONLINE -> "Online" to StatusColors.running
        ServerHealth.DEGRADED -> "Degraded" to StatusColors.paused
        ServerHealth.OFFLINE -> "Offline" to StatusColors.stopped
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun MetricProgressRow(
    label: String,
    valueLabel: String,
    progress: Float,
    history: List<Float> = emptyList()
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 320),
        label = "metricProgress"
    )
    val barColor: Color = when {
        progress >= 0.85f -> MaterialTheme.colorScheme.error
        progress >= 0.65f -> StatusColors.paused
        else -> MaterialTheme.colorScheme.primary
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        if (history.size >= 2) {
            Spacer(modifier = Modifier.height(4.dp))
            SparklineChart(
                values = history,
                lineColor = barColor,
                maxValue = 100f
            )
        }
    }
}
