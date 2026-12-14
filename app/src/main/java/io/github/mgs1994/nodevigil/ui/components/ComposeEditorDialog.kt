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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.data.model.ComposeFileInfo

@Composable
fun ComposeEditorDialog(
    project: String,
    composeInfo: ComposeFileInfo?,
    envInfo: io.github.mgs1994.nodevigil.data.model.ComposeEnvInfo? = null,
    isLoading: Boolean,
    isSaving: Boolean,
    isSavingEnv: Boolean = false,
    readOnly: Boolean,
    onSave: (String, Boolean) -> Unit,
    onSaveEnv: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeFileTab by remember { mutableStateOf(0) } // 0 = compose.yaml, 1 = .env
    var editedContent by remember(composeInfo?.content) { mutableStateOf(composeInfo?.content ?: "") }
    var editedEnvContent by remember(envInfo?.content) { mutableStateOf(envInfo?.content ?: "") }
    var pendingApply by remember { mutableStateOf<Boolean?>(null) }
    val canEdit = composeInfo?.writable == true && !readOnly
    val canEditEnv = envInfo?.writable == true && !readOnly
    val hasChanges = composeInfo != null && editedContent != composeInfo.content
    val hasEnvChanges = envInfo != null && editedEnvContent != envInfo.content

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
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
                            text = "Compose: $project",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = composeInfo?.path?.ifBlank { "docker-compose.yml" } ?: "Loading...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(
                        selected = activeFileTab == 0,
                        onClick = { activeFileTab = 0 },
                        label = { Text("compose.yaml") }
                    )
                    androidx.compose.material3.FilterChip(
                        selected = activeFileTab == 1,
                        onClick = { activeFileTab = 1 },
                        label = { Text(".env") }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (activeFileTab == 1) {
                    if (isLoading && envInfo == null) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (envInfo == null) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(".env editor requires Server Agent v3.1+.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        if (!canEditEnv) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (readOnly) "Read-Only mode: viewing only" else ".env is read-only for agent user",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = editedEnvContent,
                            onValueChange = { if (canEditEnv) editedEnvContent = it },
                            readOnly = !canEditEnv,
                            placeholder = { Text("KEY=value") },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        if (canEditEnv) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onSaveEnv(editedEnvContent) },
                                enabled = hasEnvChanges && !isSavingEnv,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isSavingEnv) "Saving .env..." else "Save .env")
                            }
                        }
                    }
                } else when {
                    isLoading -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    composeInfo == null -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("Compose file unavailable.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        if (!canEdit) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (readOnly) "Read-Only mode: viewing only" else "File is read-only for agent user: viewing only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        OutlinedTextField(
                            value = editedContent,
                            onValueChange = { if (canEdit) editedContent = it },
                            readOnly = !canEdit,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )

                        if (canEdit) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { pendingApply = false },
                                    enabled = hasChanges && !isSaving,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isSaving) "..." else "Save Only")
                                }
                                Button(
                                    onClick = { pendingApply = true },
                                    enabled = hasChanges && !isSaving,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isSaving) "Applying..." else "Save & Apply")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingApply?.let { applyChanges ->
        AlertDialog(
            onDismissRequest = { pendingApply = null },
            title = { Text(if (applyChanges) "Save & Apply Compose?" else "Save Compose File?") },
            text = {
                Text(
                    if (applyChanges) {
                        "The agent will validate syntax with `docker compose config -q`, back up the current file to `.bak`, save your changes, and run `docker compose up -d`."
                    } else {
                        "The agent will validate syntax with `docker compose config -q`, back up the current file to `.bak`, and save your changes without restarting containers."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingApply = null
                    onSave(editedContent, applyChanges)
                }) {
                    Text(if (applyChanges) "Save & Apply" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingApply = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
