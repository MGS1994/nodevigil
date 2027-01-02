package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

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

    val issueCount = remember(logs) {
        logs.count { line ->
            line.contains("err", ignoreCase = true) ||
                line.contains("warn", ignoreCase = true) ||
                line.contains("fail", ignoreCase = true)
        }
    }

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
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(24.dp),
            color = StatusColors.sheetBg,
            border = BorderStroke(1.dp, StatusColors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$serviceName Logs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${filteredLogs.size} lines",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusColors.textMuted
                            )
                            if (isStreaming) {
                                Text("•", style = MaterialTheme.typography.labelSmall, color = StatusColors.textMuted)
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(StatusColors.running)
                                )
                                Text(
                                    text = "live",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.running
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = StatusColors.pillBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = filteredLogs.isNotEmpty()) {
                                    clipboard.setText(AnnotatedString(filteredLogs.joinToString("\n")))
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (filteredLogs.isNotEmpty()) StatusColors.textSecondary else StatusColors.textMuted.copy(alpha = 0.45f)
                                )
                            }
                        }
                        Surface(
                            color = StatusColors.pillBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isLoading, onClick = onRefresh)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Refresh logs",
                                    tint = StatusColors.textSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Surface(
                            color = StatusColors.pillBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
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
                            if (query.isEmpty()) {
                                Text(
                                    text = "Filter logs...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusColors.textMuted
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = StatusColors.textPrimary,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(StatusColors.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Default.Clear,
                                contentDescription = "Clear filter",
                                tint = StatusColors.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { query = "" }
                            )
                        }
                    }
                }

                // Single-row segmented control bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = StatusColors.cardBg,
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, StatusColors.border)
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            Surface(
                                color = if (!errorsOnly) StatusColors.accent.copy(alpha = 0.18f) else Color.Transparent,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { errorsOnly = false }
                            ) {
                                Text(
                                    text = "All",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (!errorsOnly) StatusColors.accent else StatusColors.textMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Surface(
                                color = if (errorsOnly) StatusColors.paused.copy(alpha = 0.18f) else Color.Transparent,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { errorsOnly = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "Issues",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (errorsOnly) StatusColors.paused else StatusColors.textMuted
                                    )
                                    if (issueCount > 0) {
                                        Surface(
                                            color = StatusColors.paused.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = issueCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = StatusColors.paused,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 0.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = StatusColors.cardBg,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, StatusColors.border)
                        ) {
                            Row(modifier = Modifier.padding(3.dp)) {
                                Surface(
                                    color = if (liveTail) StatusColors.accent.copy(alpha = 0.18f) else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { liveTail = !liveTail }
                                ) {
                                    Text(
                                        text = "Tail",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (liveTail) StatusColors.accent else StatusColors.textMuted,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                if (canStream) {
                                    Surface(
                                        color = if (isStreaming) StatusColors.running.copy(alpha = 0.18f) else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onToggleStream)
                                    ) {
                                        Text(
                                            text = if (isStreaming) "● Live" else "Stream",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isStreaming) StatusColors.running else StatusColors.textMuted,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            color = StatusColors.cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = filteredLogs.isNotEmpty()) {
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
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "Share logs",
                                    tint = if (filteredLogs.isNotEmpty()) StatusColors.textSecondary else StatusColors.textMuted.copy(alpha = 0.45f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                LaunchedEffect(filteredLogs.size, liveTail) {
                    if (liveTail && filteredLogs.isNotEmpty()) {
                        listState.scrollToItem(filteredLogs.lastIndex)
                    }
                }

                Surface(
                    color = StatusColors.terminalBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusColors.border),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        isLoading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = StatusColors.accent, strokeWidth = 2.dp)
                            }
                        }
                        filteredLogs.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "No matching log lines.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(filteredLogs) { line ->
                                    val cleanLine = stripAnsiCodes(line)
                                    val isError = cleanLine.contains("err", ignoreCase = true) || cleanLine.contains("fail", ignoreCase = true)
                                    val isWarn = !isError && cleanLine.contains("warn", ignoreCase = true)
                                    val lineColor = when {
                                        isError -> Color(0xFFFCA5A5)
                                        isWarn -> Color(0xFFFCD34D)
                                        else -> Color(0xFFE2E8F0)
                                    }
                                    val rowBg = when {
                                        isError -> Color(0xFFF43F5E).copy(alpha = 0.12f)
                                        isWarn -> Color(0xFFF59E0B).copy(alpha = 0.08f)
                                        else -> Color.Transparent
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBg)
                                            .padding(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = cleanLine,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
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
}
