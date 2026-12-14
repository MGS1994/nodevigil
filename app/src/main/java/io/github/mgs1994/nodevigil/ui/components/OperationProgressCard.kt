package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.model.AgentJobProgress
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

@Composable
fun OperationProgressCard(
    job: AgentJobProgress,
    onRetry: () -> Unit,
    onViewLogs: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDone = job.status == "done"
    val isFailed = job.status == "failed"
    val isRunning = !isDone && !isFailed

    val accentColor by animateColorAsState(
        targetValue = when {
            isDone -> StatusColors.running
            isFailed -> StatusColors.stopped
            else -> MaterialTheme.colorScheme.primary
        },
        label = "opAccent"
    )

    val totalSteps = job.steps.size.coerceAtLeast(1)
    val rawFraction = when {
        isDone -> 1f
        isFailed -> ((job.step + 1).toFloat() / totalSteps).coerceIn(0.15f, 1f)
        else -> ((job.step + 0.5f) / totalSteps).coerceIn(0.1f, 0.95f)
    }
    val animatedProgress by animateFloatAsState(targetValue = rawFraction, label = "opProgress")

    val title = when (job.kind) {
        "deploy" -> "Deploying ${job.target}"
        "remove" -> "Removing ${formatServiceDisplayName(job.target)}"
        "cleanup" -> "Disk Cleanup"
        else -> "Updating ${formatServiceDisplayName(job.target)}"
    }

    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = job.error ?: job.message ?: job.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFailed) StatusColors.stopped else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isDone && job.kind == "cleanup") 6 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isRunning) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                color = accentColor,
                trackColor = accentColor.copy(alpha = 0.16f),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                job.steps.forEachIndexed { idx, label ->
                    val stepDone = isDone || idx < job.step
                    val stepFailed = isFailed && idx == job.step
                    val stepActive = isRunning && idx == job.step
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when {
                            stepDone -> Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = StatusColors.running,
                                modifier = Modifier.size(14.dp)
                            )
                            stepFailed -> Icon(
                                Icons.Default.Close,
                                contentDescription = null,
                                tint = StatusColors.stopped,
                                modifier = Modifier.size(14.dp)
                            )
                            stepActive -> CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            else -> Spacer(modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (stepActive || stepFailed) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                stepFailed -> StatusColors.stopped
                                stepDone || stepActive -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            }
                        )
                    }
                }
            }

            if (isFailed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Text(if (job.kind == "deploy") "Edit & Retry" else "Retry")
                    }
                    if (onViewLogs != null) {
                        OutlinedButton(
                            onClick = onViewLogs,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                        ) {
                            Text("View Logs")
                        }
                    }
                }
            }
        }
    }
}
