package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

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
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, StatusColors.frostedBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Container Logs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${selectedIds.size} selected • ${filtered.size} lines",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilterChip(
                        selected = isStreaming,
                        onClick = onToggleStream,
                        label = { Text(if (isStreaming) "Live" else "Paused") }
                    )
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Logs")
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    services.forEach { svc ->
                        FilterChip(
                            selected = svc.id in selectedIds,
                            onClick = { onToggleService(svc.id) },
                            label = { Text(formatServiceDisplayName(svc.name)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Search logs...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL" to "All", "WARN" to "Warn+", "ERR" to "Errors").forEach { (key, lbl) ->
                        FilterChip(
                            selected = levelFilter == key,
                            onClick = { levelFilter = key },
                            label = { Text(lbl) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = Color(0xFF05070C),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusColors.frostedBorder),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (filtered.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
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
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filtered) { raw ->
                                val clean = stripAnsiCodes(raw)
                                val low = clean.lowercase()
                                val lineColor = when {
                                    low.contains("err") || low.contains("fail") || low.contains("fatal") -> Color(0xFFF87171)
                                    low.contains("warn") -> Color(0xFFFBBF24)
                                    else -> Color(0xFFE2E8F0)
                                }
                                Text(
                                    text = clean,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = lineColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
