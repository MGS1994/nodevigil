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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.data.repository.ServerProfile
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

data class MultiServerSummary(
    val profileId: String,
    val online: Boolean,
    val cpuPercent: Float = 0f,
    val memoryPercent: Float = 0f,
    val diskPercent: Float = 0f,
    val runningContainers: Int = 0,
    val totalContainers: Int = 0,
    val error: String? = null
)

@Composable
fun MultiServerGridDialog(
    profiles: List<ServerProfile>,
    activeProfileId: String,
    summaries: Map<String, MultiServerSummary>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onSelectProfile: (ServerProfile) -> Unit,
    onWakeProfile: ((ServerProfile) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(24.dp),
            color = StatusColors.sheetBg,
            border = BorderStroke(1.dp, StatusColors.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "All Servers",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary
                        )
                        Text(
                            text = "${profiles.size} saved profile(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusColors.textMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = StatusColors.pillBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !isLoading, onClick = onRefresh)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = StatusColors.accent
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Refresh all servers",
                                        tint = StatusColors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            color = StatusColors.pillBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, StatusColors.border),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = StatusColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (profiles.isEmpty()) {
                        Text(
                            text = "No saved server profiles yet. Save a profile in Connection Settings to monitor multiple servers here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        profiles.forEach { profile ->
                            val summary = summaries[profile.id]
                            val isActive = profile.id == activeProfileId
                            val dotColor = when {
                                summary == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                summary.online -> StatusColors.running
                                else -> StatusColors.stopped
                            }
                            Surface(
                                color = StatusColors.cardBg,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(
                                    if (isActive) 1.4.dp else 1.dp,
                                    if (isActive) StatusColors.accent.copy(alpha = 0.75f)
                                    else StatusColors.border
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onSelectProfile(profile) }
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                            Column {
                                                Text(
                                                    text = profile.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StatusColors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = profile.baseUrl,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = StatusColors.textMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (isActive) {
                                            Surface(
                                                color = StatusColors.accent.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, StatusColors.accent.copy(alpha = 0.35f))
                                            ) {
                                                Text(
                                                    text = "Active",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = StatusColors.accent,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    when {
                                        summary == null -> {
                                            Text(
                                                text = if (isLoading) "Checking status..." else "Tap refresh to probe",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusColors.textMuted
                                            )
                                        }
                                        !summary.online -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Offline: ${summary.error ?: "Unreachable"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StatusColors.stopped,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (onWakeProfile != null && profile.wolMac.isNotBlank()) {
                                                    androidx.compose.material3.OutlinedButton(
                                                        onClick = { onWakeProfile(profile) },
                                                        modifier = Modifier.padding(start = 8.dp)
                                                    ) {
                                                        Text("Wake", style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                            }
                                        }
                                        else -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = String.format(Locale.US, "CPU %.0f%%", summary.cpuPercent),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StatusColors.textSecondary
                                                )
                                                Text(
                                                    text = String.format(Locale.US, "RAM %.0f%%", summary.memoryPercent),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StatusColors.textSecondary
                                                )
                                                Text(
                                                    text = String.format(Locale.US, "Disk %.0f%%", summary.diskPercent),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StatusColors.textSecondary
                                                )
                                                Text(
                                                    text = "${summary.runningContainers}/${summary.totalContainers} up",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StatusColors.running,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { (summary.cpuPercent / 100f).coerceIn(0f, 1f) },
                                                color = StatusColors.accent,
                                                trackColor = StatusColors.trackBg,
                                                strokeCap = StrokeCap.Round,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(50))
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
}
