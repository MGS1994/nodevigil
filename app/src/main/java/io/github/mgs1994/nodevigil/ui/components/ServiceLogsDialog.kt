package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun ServiceLogsDialog(
    serviceName: String,
    logs: List<String>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    isStreaming: Boolean = false,
    canStream: Boolean = false,
    onToggleStream: () -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    var errorsOnly by remember { mutableStateOf(false) }
    var liveTail by remember { mutableStateOf(true) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val listState = rememberLazyListState()

    val filteredLogs = remember(logs, query, errorsOnly) {
        val q = query.trim().lowercase()
        logs.filter { line ->
            val matchesError = !errorsOnly ||
                line.contains("err", ignoreCase = true) ||
                line.contains("warn", ignoreCase = true) ||
                line.contains("fail", ignoreCase = true)
            val matchesQuery = q.isEmpty() || line.lowercase().contains(q)
            matchesError && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$serviceName Logs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${filteredLogs.size} lines",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh logs")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter logs...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !errorsOnly,
                        onClick = { errorsOnly = false },
                        label = { Text("All") }
                    )
                    FilterChip(
                        selected = errorsOnly,
                        onClick = { errorsOnly = true },
                        label = { Text("Errors & Warnings") }
                    )
                    FilterChip(
                        selected = liveTail,
                        onClick = { liveTail = !liveTail },
                        label = { Text("Tail") }
                    )
                    if (canStream) {
                        FilterChip(
                            selected = isStreaming,
                            onClick = onToggleStream,
                            label = { Text(if (isStreaming) "● Live" else "Stream") }
                        )
                    }
                    TextButton(
                        enabled = filteredLogs.isNotEmpty(),
                        onClick = { clipboard.setText(AnnotatedString(filteredLogs.joinToString("\n"))) }
                    ) {
                        Text("Copy")
                    }
                    TextButton(
                        enabled = filteredLogs.isNotEmpty(),
                        onClick = {
                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, "$serviceName logs")
                                putExtra(android.content.Intent.EXTRA_TEXT, filteredLogs.takeLast(200).joinToString("\n"))
                            }
                            context.startActivity(
                                android.content.Intent.createChooser(sendIntent, "Share $serviceName logs")
                            )
                        }
                    ) {
                        Text("Share")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LaunchedEffect(filteredLogs.size, liveTail) {
                    if (liveTail && filteredLogs.isNotEmpty()) {
                        listState.scrollToItem(filteredLogs.lastIndex)
                    }
                }

                Surface(
                    color = Color(0xFF070A10),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    when {
                        isLoading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        filteredLogs.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "No matching log lines.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(filteredLogs) { line ->
                                    val cleanLine = stripAnsiCodes(line)
                                    val lineColor = when {
                                        cleanLine.contains("err", ignoreCase = true) || cleanLine.contains("fail", ignoreCase = true) -> Color(0xFFF87171)
                                        cleanLine.contains("warn", ignoreCase = true) -> Color(0xFFFBBF24)
                                        else -> Color(0xFFE2E8F0)
                                    }
                                    Text(
                                        text = cleanLine,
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
}
