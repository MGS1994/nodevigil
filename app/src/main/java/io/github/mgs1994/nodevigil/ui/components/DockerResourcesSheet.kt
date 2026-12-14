package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Docker",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${resources?.images?.size ?: 0} images • ${resources?.volumes?.size ?: 0} volumes • ${resources?.networks?.size ?: 0} networks",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenCleanup != null && !readOnly) {
                    FilledTonalButton(
                        onClick = onOpenCleanup,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Cleanup", maxLines = 1, softWrap = false)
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
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh resources", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("Images (${resources?.images?.size ?: 0})") }
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("Volumes (${resources?.volumes?.size ?: 0})") }
            )
            FilterChip(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                label = { Text("Networks (${resources?.networks?.size ?: 0})") }
            )
            FilterChip(
                selected = unusedOnly,
                onClick = { unusedOnly = !unusedOnly },
                label = { Text("Unused only") }
            )
        }

        if (isLoading && resources == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (resources != null) {
            when (selectedTab) {
                0 -> {
                    val items = if (unusedOnly) resources.images.filter { !it.inUse } else resources.images
                    if (items.isEmpty()) {
                        Text(
                            if (unusedOnly) "No unused images." else "No images found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        items.forEach { img ->
                            ResourceRowCard(
                                title = img.repoTag,
                                subtitle = "${img.size} • ${img.id.take(12)}",
                                inUse = img.inUse || readOnly,
                                inUseLabel = if (img.inUse) "In Use" else "Read Only",
                                onDelete = { onDeleteImage(img.id) }
                            )
                        }
                    }
                }
                1 -> {
                    val items = if (unusedOnly) resources.volumes.filter { !it.inUse } else resources.volumes
                    if (items.isEmpty()) {
                        Text(
                            if (unusedOnly) "No unused volumes." else "No volumes found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        items.forEach { vol ->
                            ResourceRowCard(
                                title = vol.name,
                                subtitle = "Driver: ${vol.driver}",
                                inUse = vol.inUse || readOnly,
                                inUseLabel = if (vol.inUse) "In Use" else "Read Only",
                                onDelete = { onDeleteVolume(vol.name) }
                            )
                        }
                    }
                }
                else -> {
                    val items = if (unusedOnly) resources.networks.filter { !it.inUse } else resources.networks
                    if (items.isEmpty()) {
                        Text(
                            if (unusedOnly) "No unused networks." else "No networks found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        items.forEach { net ->
                            ResourceRowCard(
                                title = net.name,
                                subtitle = "${net.driver} (${net.scope})",
                                inUse = net.inUse || readOnly,
                                inUseLabel = if (net.inUse) "In Use" else "Read Only",
                                onDelete = { onDeleteNetwork(net.id) }
                            )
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
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Docker Resources",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onRefresh, enabled = !isLoading) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh resources")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Images (${resources?.images?.size ?: 0})") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Volumes (${resources?.volumes?.size ?: 0})") }
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    label = { Text("Networks (${resources?.networks?.size ?: 0})") }
                )
            }

            if (isLoading && resources == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (resources != null) {
                when (selectedTab) {
                    0 -> {
                        if (resources.images.isEmpty()) {
                            Text("No images found.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            resources.images.forEach { img ->
                                ResourceRowCard(
                                    title = img.repoTag,
                                    subtitle = "${img.size} • ${img.id.take(12)}",
                                    inUse = img.inUse,
                                    onDelete = { onDeleteImage(img.id) }
                                )
                            }
                        }
                    }
                    1 -> {
                        if (resources.volumes.isEmpty()) {
                            Text("No volumes found.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            resources.volumes.forEach { vol ->
                                ResourceRowCard(
                                    title = vol.name,
                                    subtitle = "Driver: ${vol.driver}",
                                    inUse = vol.inUse,
                                    onDelete = { onDeleteVolume(vol.name) }
                                )
                            }
                        }
                    }
                    else -> {
                        if (resources.networks.isEmpty()) {
                            Text("No networks found.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            resources.networks.forEach { net ->
                                ResourceRowCard(
                                    title = net.name,
                                    subtitle = "${net.driver} (${net.scope})",
                                    inUse = net.inUse,
                                    onDelete = { onDeleteNetwork(net.id) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ResourceRowCard(
    title: String,
    subtitle: String,
    inUse: Boolean,
    inUseLabel: String = "In Use",
    onDelete: () -> Unit
) {
    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (inUse) {
                Surface(
                    color = StatusColors.running.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = inUseLabel,
                        color = StatusColors.running,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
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
}
