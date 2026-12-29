package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.sp
import io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import java.util.Locale

private val ANON_VOLUME_REGEX = Regex("^[0-9a-fA-F]{40,}$")

private fun parseDockerSizeMb(raw: String): Double {
    val match = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([a-zA-Z]+)").find(raw.trim()) ?: return 0.0
    val value = match.groupValues[1].toDoubleOrNull() ?: return 0.0
    return when (match.groupValues[2].uppercase(Locale.US)) {
        "B" -> value / (1024.0 * 1024.0)
        "KB", "KIB" -> value / 1024.0
        "MB", "MIB" -> value
        "GB", "GIB" -> value * 1024.0
        "TB", "TIB" -> value * 1024.0 * 1024.0
        else -> 0.0
    }
}

private fun formatTotalMb(mb: Double): String {
    return when {
        mb <= 0.0 -> "0 MB"
        mb >= 1024.0 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
        else -> String.format(Locale.US, "%.0f MB", mb)
    }
}

private fun formatVolumeDisplay(name: String): Pair<String, Boolean> {
    return if (ANON_VOLUME_REGEX.matches(name)) {
        "${name.take(8)}…${name.takeLast(4)}" to true
    } else {
        name to false
    }
}

@Composable
fun DockerResourcesContent(
    resources: DockerResourcesInfo?,
    isLoading: Boolean,
    readOnly: Boolean = false,
    onRefresh: () -> Unit,
    onDeleteImage: (String) -> Unit,
    onDeleteVolume: (String) -> Unit,
    onDeleteNetwork: (String) -> Unit,
    onOpenCleanup: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var unusedOnly by remember { mutableStateOf(false) }

    val totalImageMb = remember(resources?.images) {
        resources?.images?.sumOf { parseDockerSizeMb(it.size) } ?: 0.0
    }
    val anonVolumesCount = remember(resources?.volumes) {
        resources?.volumes?.count { ANON_VOLUME_REGEX.matches(it.name) } ?: 0
    }
    val unusedImagesCount = remember(resources?.images) {
        resources?.images?.count { !it.inUse } ?: 0
    }
    val unusedVolumesCount = remember(resources?.volumes) {
        resources?.volumes?.count { !it.inUse } ?: 0
    }
    val unusedNetworksCount = remember(resources?.networks) {
        resources?.networks?.count { !it.inUse } ?: 0
    }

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
                text = "Docker",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenCleanup != null && !readOnly) {
                    FilledTonalButton(
                        onClick = onOpenCleanup,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = "Cleanup",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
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
                                contentDescription = "Refresh resources",
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }

        // Compact 3-column Bento KPI strip (tappable to switch sections)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DockerKpiTile(
                label = "${resources?.images?.size ?: 0} IMAGES",
                value = formatTotalMb(totalImageMb),
                active = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.weight(1f)
            )
            DockerKpiTile(
                label = "${resources?.volumes?.size ?: 0} VOLUMES",
                value = if (anonVolumesCount > 0) "$anonVolumesCount anon" else "All named",
                active = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.weight(1f)
            )
            DockerKpiTile(
                label = "${resources?.networks?.size ?: 0} NETWORKS",
                value = if (unusedNetworksCount > 0) "$unusedNetworksCount unused" else "All in use",
                active = selectedTab == 2,
                onClick = { selectedTab = 2 },
                modifier = Modifier.weight(1f)
            )
        }

        // Full-width 3-segment pill toggle (no clipping / no horizontal scroll)
        BentoSegmentedBar(
            options = listOf("Images", "Volumes", "Networks"),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )

        val currentUnusedCount = when (selectedTab) {
            0 -> unusedImagesCount
            1 -> unusedVolumesCount
            else -> unusedNetworksCount
        }
        val sectionTitle = when (selectedTab) {
            0 -> "IMAGES"
            1 -> "VOLUMES"
            else -> "NETWORKS"
        }

        // Section header + compact Unused toggle pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.1.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                color = if (unusedOnly) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    StatusColors.frostedCardBg
                },
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    1.dp,
                    if (unusedOnly) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else StatusColors.frostedBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { unusedOnly = !unusedOnly }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (unusedOnly) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                    )
                    Text(
                        text = if (currentUnusedCount > 0) "Unused ($currentUnusedCount)" else "Unused only",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (unusedOnly) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (unusedOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        if (isLoading && resources == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
        } else if (resources != null) {
            when (selectedTab) {
                0 -> {
                    val items = if (unusedOnly) resources.images.filter { !it.inUse } else resources.images
                    if (items.isEmpty()) {
                        EmptyBentoMessage(if (unusedOnly) "No unused images." else "No images found.")
                    } else {
                        BentoGroupCard {
                            items.forEachIndexed { idx, img ->
                                DockerResourceRow(
                                    title = img.repoTag,
                                    subtitle = "${img.size} • ${img.id.take(12)}",
                                    monoSubtitle = true,
                                    inUse = img.inUse || readOnly,
                                    inUseLabel = if (img.inUse) "In Use" else "Read Only",
                                    onDelete = { onDeleteImage(img.id) }
                                )
                                if (idx < items.lastIndex) {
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
                1 -> {
                    val items = if (unusedOnly) resources.volumes.filter { !it.inUse } else resources.volumes
                    if (items.isEmpty()) {
                        EmptyBentoMessage(if (unusedOnly) "No unused volumes." else "No volumes found.")
                    } else {
                        BentoGroupCard {
                            items.forEachIndexed { idx, vol ->
                                val (displayName, isAnon) = formatVolumeDisplay(vol.name)
                                DockerResourceRow(
                                    title = displayName,
                                    subtitle = if (isAnon) "${vol.driver} • Anonymous" else "${vol.driver} • Named",
                                    monoTitle = isAnon,
                                    inUse = vol.inUse || readOnly,
                                    inUseLabel = if (vol.inUse) "In Use" else "Read Only",
                                    onDelete = { onDeleteVolume(vol.name) }
                                )
                                if (idx < items.lastIndex) {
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
                else -> {
                    val items = if (unusedOnly) resources.networks.filter { !it.inUse } else resources.networks
                    if (items.isEmpty()) {
                        EmptyBentoMessage(if (unusedOnly) "No unused networks." else "No networks found.")
                    } else {
                        BentoGroupCard {
                            items.forEachIndexed { idx, net ->
                                DockerResourceRow(
                                    title = net.name,
                                    subtitle = "${net.driver} (${net.scope})",
                                    inUse = net.inUse || readOnly,
                                    inUseLabel = if (net.inUse) "In Use" else "Read Only",
                                    onDelete = { onDeleteNetwork(net.id) }
                                )
                                if (idx < items.lastIndex) {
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
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DockerResourcesSheet(
    resources: DockerResourcesInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDeleteImage: (String) -> Unit,
    onDeleteVolume: (String) -> Unit,
    onDeleteNetwork: (String) -> Unit,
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
            DockerResourcesContent(
                resources = resources,
                isLoading = isLoading,
                onRefresh = onRefresh,
                onDeleteImage = onDeleteImage,
                onDeleteVolume = onDeleteVolume,
                onDeleteNetwork = onDeleteNetwork
            )
        }
    }
}

@Composable
private fun DockerKpiTile(
    label: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else StatusColors.frostedCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else StatusColors.frostedBorder
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 0.7.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun BentoSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                            else Color.Transparent
                        )
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun BentoGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
internal fun EmptyBentoMessage(text: String) {
    BentoGroupCard {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
        )
    }
}

@Composable
private fun DockerResourceRow(
    title: String,
    subtitle: String,
    monoTitle: Boolean = false,
    monoSubtitle: Boolean = false,
    inUse: Boolean,
    inUseLabel: String = "In Use",
    onDelete: () -> Unit
) {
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
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = if (monoTitle) FontFamily.Monospace else FontFamily.Default
                ),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = if (monoSubtitle) FontFamily.Monospace else FontFamily.Default
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (inUse) {
            Surface(
                color = StatusColors.running.copy(alpha = 0.14f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(StatusColors.running)
                    )
                    Text(
                        text = inUseLabel,
                        color = StatusColors.running,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        } else {
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
