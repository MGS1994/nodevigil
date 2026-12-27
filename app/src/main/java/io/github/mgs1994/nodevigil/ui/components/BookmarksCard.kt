package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.model.BookmarkProbe
import io.github.mgs1994.nodevigil.data.model.CustomBookmark
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape

@Composable
fun BookmarksCard(
    bookmarks: List<CustomBookmark>,
    readOnly: Boolean,
    onOpenUrl: (String) -> Unit,
    onAddBookmark: (title: String, url: String, tag: String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    probesById: Map<String, BookmarkProbe> = emptyMap()
) {
    var showAdd by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }

    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = Modifier.fillMaxWidth()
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
                        text = "Homelab Bookmarks",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Router, Proxmox, NAS & non-Docker links",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!readOnly) {
                    TextButton(onClick = { showAdd = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Add")
                    }
                }
            }

            if (bookmarks.isEmpty()) {
                Text(
                    text = "No bookmarks yet. Tap + Add to pin your router, Proxmox, or NAS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                bookmarks.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { bm ->
                            val probe = probesById[bm.id]
                            Surface(
                                color = androidx.compose.ui.graphics.Color(0xFF161E30),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, StatusColors.frostedBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenUrl(bm.url) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(
                                                        when (probe?.ok) {
                                                            true -> StatusColors.running
                                                            false -> StatusColors.stopped
                                                            null -> androidx.compose.ui.graphics.Color(0xFF64748B)
                                                        },
                                                        CircleShape
                                                    )
                                            )
                                            Text(
                                                text = bm.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!readOnly) {
                                            IconButton(
                                                onClick = { onDeleteBookmark(bm.id) },
                                                modifier = Modifier.size(20.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove bookmark",
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                    val sub = if (probe?.ok == true) {
                                        "${probe.latencyMs}ms • ↗"
                                    } else if (probe?.ok == false) {
                                        "Down • ↗"
                                    } else {
                                        bm.url.removePrefix("http://").removePrefix("https://").take(18) + " ↗"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = when (probe?.ok) {
                                            true -> StatusColors.running
                                            false -> StatusColors.stopped
                                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        val cleanUrl = url.trim().let {
            if (it.isNotEmpty() && !it.startsWith("http://") && !it.startsWith("https://")) "http://$it" else it
        }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add Homelab Bookmark") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title (e.g. Proxmox, Router)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL (e.g. https://192.168.1.2:8006)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tag,
                        onValueChange = { tag = it },
                        label = { Text("Tag (optional, e.g. Hypervisor)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && cleanUrl.startsWith("http"),
                    onClick = {
                        onAddBookmark(title.trim(), cleanUrl, tag.trim())
                        title = ""
                        url = ""
                        tag = ""
                        showAdd = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
