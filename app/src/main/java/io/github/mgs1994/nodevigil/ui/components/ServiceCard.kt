package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.R
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

private val CardShape = RoundedCornerShape(20.dp)
private val BadgeShape = RoundedCornerShape(12.dp)
private val PillShape = RoundedCornerShape(50)
private val UpdateShape = RoundedCornerShape(8.dp)
private val ActionPillPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)

@Composable
fun ServiceCard(
    service: ServiceInfo,
    webUiUrl: String?,
    isBusy: Boolean,
    readOnly: Boolean = false,
    isPinned: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onTogglePin: () -> Unit = {},
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onClick: () -> Unit,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onStopClick: () -> Unit,
    onRestartClick: () -> Unit = {},
    onUpdateClick: () -> Unit,
    onOpenWebUiClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (service.status) {
        ServiceStatus.RUNNING -> StatusColors.running
        ServiceStatus.PAUSED -> StatusColors.paused
        ServiceStatus.STOPPED, ServiceStatus.ERROR -> StatusColors.stopped
        ServiceStatus.UPDATING -> StatusColors.updating
    }

    var actionsExpanded by rememberSaveable(service.id) { mutableStateOf(false) }

    Surface(
        color = StatusColors.frostedCardBg,
        shape = CardShape,
        border = BorderStroke(
            1.dp,
            if (isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else StatusColors.frostedBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ServiceBrandBadge(
                    serviceName = service.name,
                    image = service.image,
                    statusColor = statusColor
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatServiceDisplayName(service.name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = formatVersionLabel(service.currentVersion),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (service.hasUpdate) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = PillShape,
                                modifier = Modifier
                                    .clip(PillShape)
                                    .clickable(enabled = !readOnly && !isBusy, onClick = onUpdateClick)
                            ) {
                                Text(
                                    text = "↑ Update ${formatVersionLabel(service.availableUpdateVersion)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (service.healthNote?.contains("restarting", ignoreCase = true) == true ||
                            service.healthNote?.contains("unhealthy", ignoreCase = true) == true
                        ) {
                            Surface(
                                color = StatusColors.stopped.copy(alpha = 0.16f),
                                shape = PillShape
                            ) {
                                Text(
                                    text = service.healthNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.stopped,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (!service.majorUpdateTag.isNullOrBlank()) {
                            Surface(
                                color = StatusColors.paused.copy(alpha = 0.16f),
                                shape = PillShape
                            ) {
                                Text(
                                    text = "⚠ Major :${service.majorUpdateTag}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.paused,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (service.status != ServiceStatus.RUNNING) {
                            explainExitCode(service.exitCode, service.oomKilled)?.let { hint ->
                                Surface(
                                    color = StatusColors.stopped.copy(alpha = 0.14f),
                                    shape = PillShape
                                ) {
                                    Text(
                                        text = hint,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = StatusColors.stopped,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (service.cpuPercent / 100f).coerceIn(0.02f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(2.dp)
                            .clip(PillShape),
                        color = if (service.status == ServiceStatus.RUNNING) statusColor else MaterialTheme.colorScheme.outlineVariant,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        strokeCap = StrokeCap.Round
                    )

                    val netText = if (service.netInMbps > 0f || service.netOutMbps > 0f) {
                        String.format(Locale.US, " • ↓%.1f ↑%.1fM", service.netInMbps, service.netOutMbps)
                    } else ""
                    val isOomRisk = service.memoryLimitMb > 0 && service.memoryMb >= (service.memoryLimitMb * 0.85f)
                    val memText = if (isOomRisk) {
                        "${service.memoryMb}/${service.memoryLimitMb} MB"
                    } else {
                        "${service.memoryMb} MB"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f%% • %s%s",
                                service.cpuPercent,
                                memText,
                                netText
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (isOomRisk) StatusColors.paused else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isOomRisk) {
                            Surface(
                                color = StatusColors.stopped.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "OOM RISK",
                                    color = StatusColors.stopped,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (webUiUrl != null) {
                        Surface(
                            color = StatusColors.frostedCardBg,
                            shape = PillShape,
                            border = BorderStroke(1.dp, StatusColors.frostedBorder),
                            modifier = Modifier
                                .clip(PillShape)
                                .clickable { onOpenWebUiClick(webUiUrl) }
                        ) {
                            Text(
                                text = "UI ↗",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    IconButton(onClick = onTogglePin, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = if (isPinned) "Unpin" else "Pin",
                            tint = if (isPinned) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    if (!readOnly) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else if (service.hasUpdate) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onUpdateClick)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_system_update),
                                        contentDescription = "Update",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else if (service.status == ServiceStatus.RUNNING) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onPauseClick)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_pause),
                                        contentDescription = "Pause",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        } else if (service.status != ServiceStatus.UPDATING) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onStartClick)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Start",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { actionsExpanded = !actionsExpanded },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = if (actionsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (actionsExpanded) "Collapse actions" else "Expand actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (service.crashLoop || service.oomKilled || (service.exitCode != 0 && service.status != ServiceStatus.RUNNING)) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = UpdateShape
                ) {
                    Text(
                        text = when {
                            service.crashLoop -> "Crash Loop (${service.restartCount} restarts)"
                            service.oomKilled -> "OOM Killed (Exit ${service.exitCode})"
                            else -> "Exited with code ${service.exitCode}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            AnimatedVisibility(visible = actionsExpanded && !readOnly) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = StatusColors.frostedBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (service.status == ServiceStatus.RUNNING) {
                            OutlinedButton(
                                onClick = onPauseClick,
                                enabled = !isBusy,
                                shape = PillShape,
                                contentPadding = ActionPillPadding,
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(painterResource(R.drawable.ic_pause), contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pause", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onStopClick,
                                enabled = !isBusy,
                                shape = PillShape,
                                contentPadding = ActionPillPadding,
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Stop", style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onStartClick,
                                enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                                shape = PillShape,
                                contentPadding = ActionPillPadding,
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Start", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        OutlinedButton(
                            onClick = onRestartClick,
                            enabled = !isBusy && service.status != ServiceStatus.UPDATING,
                            shape = PillShape,
                            contentPadding = ActionPillPadding,
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restart", style = MaterialTheme.typography.labelSmall)
                        }

                        if (service.hasUpdate) {
                            FilledTonalButton(
                                onClick = onUpdateClick,
                                enabled = !isBusy,
                                shape = PillShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                contentPadding = ActionPillPadding,
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(painterResource(R.drawable.ic_system_update), contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Update", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (isPinned && canMoveUp) {
                            IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (isPinned && canMoveDown) {
                            IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ServiceStatusPill(status: ServiceStatus) {
    val (label, color) = when (status) {
        ServiceStatus.RUNNING -> "Running" to StatusColors.running
        ServiceStatus.PAUSED -> "Paused" to StatusColors.paused
        ServiceStatus.STOPPED -> "Stopped" to StatusColors.stopped
        ServiceStatus.UPDATING -> "Updating" to StatusColors.updating
        ServiceStatus.ERROR -> "Error" to StatusColors.stopped
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = PillShape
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
