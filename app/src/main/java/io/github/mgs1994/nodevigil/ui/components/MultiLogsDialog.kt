package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

private val LOG_CONTAINER_PALETTE = listOf(
    Color(0xFF38BDF8), // cyan
    Color(0xFFA78BFA), // purple
    Color(0xFF34D399), // emerald
    Color(0xFFFBBF24), // amber
    Color(0xFFF472B6), // pink
    Color(0xFF2DD4BF)  // teal
)

@Composable
fun MultiLogsDialog(
    services: List<ServiceInfo>,
    selectedIds: Set<String>,
    lines: List<String>,
    isLoading: Boolean,
    onToggleService: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    isStreaming: Boolean = false,
    onToggleStream: () -> Unit = {}
) {
    var search by remember { mutableStateOf("") }
    var levelFilter by remember { mutableStateOf("ALL") } // ALL, WARN, ERR

    // Stable color assignment per container name/id
    val colorByPrefix = remember(services) {
        buildMap {
            services.forEachIndexed { idx, svc ->
                val c = LOG_CONTAINER_PALETTE[idx % LOG_CONTAINER_PALETTE.size]
                put(svc.id.lowercase(), c)
                put(svc.name.lowercase(), c)
            }
        }
    }

    val filtered = remember(lines, search, levelFilter) {
        val q = search.trim().lowercase()
        lines.filter { raw ->
            val clean = stripAnsiCodes(raw)
            val low = clean.lowercase()
            val matchQ = q.isEmpty() || low.contains(q)
            val matchLevel = when (levelFilter) {
                "ERR" -> low.contains("err") || low.contains("fail") || low.contains("fatal")
                "WARN" -> low.contains("warn") || low.contains("err") || low.contains("fail")
                else -> true
            }
            matchQ && matchLevel
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = StatusColors.sheetBg,
            border = BorderStroke(1.dp, StatusColors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Container Logs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isStreaming) StatusColors.running else StatusColors.textMuted)
                            )
                            Text(
                                text = "${selectedIds.size} selected • ${filtered.size} lines",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusColors.textMuted
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val streamColor = if (isStreaming) StatusColors.running else StatusColors.paused
                        Surface(
                            color = streamColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, streamColor.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onToggleStream)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(streamColor)
                                )
                                Text(
                                    text = if (isStreaming) "Live" else "Paused",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = streamColor
                                )
                            }
                        }
                        Surface(
                            color = StatusColors.pillBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !isLoading, onClick = onRefresh)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = StatusColors.accent
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Refresh Logs",
                                        tint = StatusColors.textSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            color = StatusColors.pillBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = StatusColors.textSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                // Color-coded container pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    services.forEachIndexed { idx, svc ->
                        val selected = svc.id in selectedIds
                        val pillAccent = LOG_CONTAINER_PALETTE[idx % LOG_CONTAINER_PALETTE.size]
                        Surface(
                            color = if (selected) pillAccent.copy(alpha = 0.14f) else StatusColors.cardBg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                1.dp,
                                if (selected) pillAccent.copy(alpha = 0.60f) else StatusColors.border
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onToggleService(svc.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) pillAccent else StatusColors.textMuted.copy(alpha = 0.45f))
                                )
                                Text(
                                    text = formatServiceDisplayName(svc.name),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) StatusColors.textPrimary else StatusColors.textMuted
                                )
                            }
                        }
                    }
                }

                // Compact search bar
                Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusColors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = StatusColors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (search.isEmpty()) {
                                Text(
                                    text = "Search logs...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusColors.textMuted
                                )
                            }
                            BasicTextField(
                                value = search,
                                onValueChange = { search = it },
                                singleLine = true,
                                textStyle = TextStyle(color = StatusColors.textPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(StatusColors.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (search.isNotEmpty()) {
                            Icon(
                                Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = StatusColors.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { search = "" }
                            )
                        }
                    }
                }

                // Full-width segmented severity bar
                Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf("ALL" to "All", "WARN" to "Warn+", "ERR" to "Errors").forEach { (key, lbl) ->
                            val active = levelFilter == key
                            val segColor = when (key) {
                                "ERR" -> StatusColors.stopped
                                "WARN" -> StatusColors.paused
                                else -> StatusColors.accent
                            }
                            Surface(
                                color = if (active) segColor.copy(alpha = 0.16f) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { levelFilter = key }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) segColor else StatusColors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                // Terminal log viewer (always recessed dark for crisp color contrast)
                Surface(
                    color = StatusColors.terminalBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusColors.border),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (filtered.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (selectedIds.isEmpty()) "Select one or more containers above" else "No matching log lines",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(filtered) { raw ->
                                val clean = stripAnsiCodes(raw)
                                val low = clean.lowercase()
                                val isError = low.contains("err") || low.contains("fail") || low.contains("fatal")
                                val isWarn = !isError && low.contains("warn")
                                val bodyColor = when {
                                    isError -> Color(0xFFFCA5A5)
                                    isWarn -> Color(0xFFFCD34D)
                                    else -> Color(0xFFE2E8F0)
                                }
                                val rowBg = when {
                                    isError -> Color(0xFFF43F5E).copy(alpha = 0.12f)
                                    isWarn -> Color(0xFFF59E0B).copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                }
                                val prefixEnd = if (clean.startsWith("[")) clean.indexOf(']') else -1
                                val annotated = if (prefixEnd > 1) {
                                    val prefixToken = clean.substring(0, prefixEnd + 1)
                                    val prefixName = clean.substring(1, prefixEnd).trim().lowercase()
                                    val prefixColor = colorByPrefix[prefixName] ?: Color(0xFF38BDF8)
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(color = prefixColor, fontWeight = FontWeight.SemiBold)) {
                                            append(prefixToken)
                                        }
                                        withStyle(SpanStyle(color = bodyColor)) {
                                            append(clean.substring(prefixEnd + 1))
                                        }
                                    }
                                } else {
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(color = bodyColor)) {
                                            append(clean)
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = annotated,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        fontFamily = FontFamily.Monospace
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
