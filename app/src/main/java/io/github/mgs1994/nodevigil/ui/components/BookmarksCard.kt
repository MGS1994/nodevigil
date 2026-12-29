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
    var editMode by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    val muted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
    val borderSubtle = androidx.compose.ui.graphics.Color(0x1F94A3B8)

    Surface(
        color = StatusColors.frostedCardBg,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, StatusColors.frostedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BOOKMARKS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                        letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)
                    ),
                    color = muted,
                    fontWeight = FontWeight.SemiBold
                )
                if (!readOnly) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (bookmarks.isNotEmpty()) {
                            Surface(
                                color = if (editMode) androidx.compose.ui.graphics.Color(0xFF1A2438) else androidx.compose.ui.graphics.Color(0xFF141D2E),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, borderSubtle),
                                modifier = Modifier.clickable { editMode = !editMode }
                            ) {
                                Text(
                                    text = if (editMode) "Done" else "Edit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (editMode) androidx.compose.ui.graphics.Color(0xFF38BDF8) else androidx.compose.ui.graphics.Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            color = androidx.compose.ui.graphics.Color(0xFF141D2E),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, borderSubtle),
                            modifier = Modifier.clickable { showAdd = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Add",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            if (bookmarks.isEmpty()) {
                Text(
                    text = "No bookmarks yet. Tap + Add to pin your router, Proxmox, or NAS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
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
                                color = androidx.compose.ui.graphics.Color(0xFF141C2B),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (editMode) androidx.compose.ui.graphics.Color(0x33F87171) else borderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (editMode && !readOnly) {
                                            onDeleteBookmark(bm.id)
                                        } else {
                                            onOpenUrl(bm.url)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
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
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = androidx.compose.ui.graphics.Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (editMode && !readOnly) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove bookmark",
                                            tint = StatusColors.stopped,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    } else {
                                        val rightTxt = when (probe?.ok) {
                                            true -> "${probe.latencyMs}ms"
                                            false -> "Down"
                                            null -> "↗"
                                        }
                                        Text(
                                            text = rightTxt,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = when (probe?.ok) {
                                                true -> muted
                                                false -> StatusColors.stopped
                                                null -> muted
                                            },
                                            maxLines = 1
                                        )
                                    }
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
