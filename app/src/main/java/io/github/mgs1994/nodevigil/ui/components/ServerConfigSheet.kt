package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.mgs1994.nodevigil.data.repository.ServerConfig
import io.github.mgs1994.nodevigil.data.repository.ServerProfile
import io.github.mgs1994.nodevigil.data.updater.AppReleaseInfo
import io.github.mgs1994.nodevigil.data.updater.AppUpdater
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerConfigSheet(
    currentConfig: ServerConfig,
    serverStatus: io.github.mgs1994.nodevigil.data.model.ServerStatus? = null,
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit,
    onRotateToken: (() -> Unit)? = null,
    isRotatingToken: Boolean = false,
    onTestConnection: (() -> Unit)? = null,
    isTestingConnection: Boolean = false,
    connectionTestResult: io.github.mgs1994.nodevigil.data.model.ConnectionTestResult? = null,
    onTestWebhook: ((String?, String?) -> Unit)? = null,
    isTestingWebhook: Boolean = false,
    backupSchedule: io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo? = null,
    onSaveBackupSchedule: ((Boolean, Int) -> Unit)? = null,
    isSavingBackupSchedule: Boolean = false,
    webhookConfig: io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo? = null,
    onSaveWebhookConfig: ((io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo) -> Unit)? = null,
    isSavingWebhookConfig: Boolean = false,
    onUpdateAgent: (() -> Unit)? = null,
    isUpdatingAgent: Boolean = false,
    onOpenBackupsManager: (() -> Unit)? = null,
    onSaveQuietHours: ((enabled: Boolean, startHour: Int, endHour: Int, bypassCritical: Boolean) -> Unit)? = null
) {
    var baseUrl by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var fallbackUrl by remember(currentConfig) { mutableStateOf(currentConfig.fallbackUrl) }
    var authToken by remember(currentConfig) { mutableStateOf(currentConfig.authToken) }
    var useDemoMode by remember(currentConfig) { mutableStateOf(currentConfig.useDemoMode) }
    var alertsEnabled by remember(currentConfig) { mutableStateOf(currentConfig.alertsEnabled) }
    var refreshIntervalSec by remember(currentConfig) { mutableStateOf(currentConfig.refreshIntervalSec) }
    var connectionMode by remember(currentConfig) { mutableStateOf(currentConfig.connectionMode) }
    var sshHost by remember(currentConfig) { mutableStateOf(currentConfig.sshHost) }
    var sshPort by remember(currentConfig) { mutableStateOf(currentConfig.sshPort.toString()) }
    var sshUser by remember(currentConfig) { mutableStateOf(currentConfig.sshUser) }
    var sshPassword by remember(currentConfig) { mutableStateOf(currentConfig.sshPassword) }
    var sshPrivateKey by remember(currentConfig) { mutableStateOf(currentConfig.sshPrivateKey) }
    var sshPassphrase by remember(currentConfig) { mutableStateOf(currentConfig.sshPassphrase) }
    var profiles by remember(currentConfig) { mutableStateOf(currentConfig.profiles) }
    var activeProfileId by remember(currentConfig) { mutableStateOf(currentConfig.activeProfileId) }
    var profileName by remember { mutableStateOf("") }
    var wolMac by remember(currentConfig) { mutableStateOf(currentConfig.wolMac) }
    var wolBroadcast by remember(currentConfig) { mutableStateOf(currentConfig.wolBroadcast) }
    var biometricSafeMode by remember(currentConfig) { mutableStateOf(currentConfig.biometricSafeMode) }
    var dynamicColorsEnabled by remember(currentConfig) { mutableStateOf(currentConfig.dynamicColorsEnabled) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var backupPassphrase by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var qrStatus by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val qrLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = com.journeyapps.barcodescanner.ScanContract()
    ) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        val parsed = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.parseQrUri(raw)
        if (parsed != null) {
            baseUrl = parsed.first
            authToken = parsed.second
            useDemoMode = false
            connectionMode = io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT
            qrStatus = "Imported URL & token from QR code"
        } else {
            qrStatus = "Unrecognized QR format (expected servermonitor://connect?...)"
        }
    }
    val scope = rememberCoroutineScope()
    val currentAppVersion = remember { AppUpdater.currentVersionName(context) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var releaseInfo by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }

    val trimmedUrl = baseUrl.trim().trimEnd('/')
    val normalizedUrl = if (trimmedUrl.isNotEmpty() && !trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
        "http://$trimmedUrl"
    } else {
        trimmedUrl
    }
    val urlValid = useDemoMode ||
        (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.SSH && sshHost.isNotBlank() && sshUser.isNotBlank()) ||
        (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && (normalizedUrl.startsWith("http://") || normalizedUrl.startsWith("https://")))

    var activeSection by remember { mutableStateOf<String?>(null) }
    val sectionTitles = mapOf(
        "connection" to "Connection & Agent",
        "alerts" to "Alerts & Webhooks",
        "backups" to "Backups & Recovery",
        "security" to "Security & Appearance",
        "about" to "About & Updates"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val obsidianBg = Color(0xFF07090F)
        val bentoCardBg = Color(0xFF101624)
        val bentoBorder = Color(0x1F94A3B8)
        val sky = Color(0xFF38BDF8)
        val indigo = Color(0xFF818CF8)
        val emerald = Color(0xFF34D399)
        val amber = Color(0xFFF59E0B)
        val slate = Color(0xFF94A3B8)

        Surface(
            color = obsidianBg,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeSection != null) {
                            Surface(
                                color = bentoCardBg,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, bentoBorder),
                                modifier = Modifier.size(36.dp)
                            ) {
                                IconButton(onClick = { activeSection = null }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = activeSection?.let { sectionTitles[it] } ?: "Settings",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Surface(
                        color = bentoCardBg,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, bentoBorder),
                        modifier = Modifier.size(36.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (activeSection == null) {
                    @Composable
                    fun SettingRow(
                        badgeText: String,
                        badgeColor: Color,
                        title: String,
                        trailingText: String = "",
                        trailingPillColor: Color? = null,
                        onClick: () -> Unit
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onClick)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(11.dp))
                            ) {
                                Text(
                                    text = badgeText,
                                    color = badgeColor,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.weight(1f)
                            )
                            if (trailingText.isNotBlank()) {
                                if (trailingPillColor != null) {
                                    Surface(
                                        color = trailingPillColor.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, trailingPillColor.copy(alpha = 0.30f))
                                    ) {
                                        Text(
                                            text = trailingText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = trailingPillColor,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = trailingText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = slate
                                    )
                                }
                            }
                            Text(
                                text = "›",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color(0xFF64748B)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Hero Server Status Card
                        Surface(
                            color = bentoCardBg,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, bentoBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .background(sky.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                    ) {
                                        Text("▤", color = sky, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = serverStatus?.name?.ifBlank { "NodeVigil" } ?: "NodeVigil",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = if (useDemoMode) "Demo Mode" else normalizedUrl.ifBlank { sshHost.ifBlank { "Not configured" } },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = slate,
                                            maxLines = 1
                                        )
                                        val pillColor = if (serverStatus != null) emerald else amber
                                        val pillText = if (serverStatus != null) {
                                            "● Online • Agent v${serverStatus.agentVersion ?: "?"}"
                                        } else if (useDemoMode) {
                                            "● Demo"
                                        } else {
                                            "● Setup Needed"
                                        }
                                        Text(
                                            text = pillText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = pillColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && !useDemoMode) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (onTestConnection != null) {
                                            Surface(
                                                color = Color(0xFF172033),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, bentoBorder),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable(enabled = !isTestingConnection) { onTestConnection() }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text(
                                                        text = if (isTestingConnection) "Testing…" else "Test Connection",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = Color(0xFFE2E8F0)
                                                    )
                                                }
                                            }
                                        }
                                        if (onUpdateAgent != null && serverStatus?.readOnly != true) {
                                            Surface(
                                                color = sky.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, sky.copy(alpha = 0.30f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable(enabled = !isUpdatingAgent) { onUpdateAgent() }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text(
                                                        text = if (isUpdatingAgent) "Updating…" else "Update Agent",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = sky,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // CONNECTION Group
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "CONNECTION",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                            Surface(
                                color = bentoCardBg,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, bentoBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    SettingRow("◈", sky, "Server Profiles", "${profiles.size.coerceAtLeast(1)} saved") {
                                        activeSection = "connection"
                                    }
                                    HorizontalDivider(color = bentoBorder, modifier = Modifier.padding(start = 62.dp))
                                    SettingRow(
                                        "⇄", indigo, "Connection & Auth",
                                        if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.SSH) "SSH" else "Agent"
                                    ) { activeSection = "connection" }
                                    HorizontalDivider(color = bentoBorder, modifier = Modifier.padding(start = 62.dp))
                                    SettingRow("⚡", amber, "Wake-on-LAN", if (wolMac.isNotBlank()) "Configured" else "Not set") {
                                        activeSection = "security"
                                    }
                                }
                            }
                        }

                        // ALERTS & BACKUPS Group
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "ALERTS & BACKUPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                            Surface(
                                color = bentoCardBg,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, bentoBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    val whSet = !webhookConfig?.webhookUrl.isNullOrBlank()
                                    SettingRow(
                                        "◈", indigo, "Push Webhooks",
                                        if (whSet) "● Active" else "Configure",
                                        trailingPillColor = if (whSet) emerald else null
                                    ) { activeSection = "alerts" }
                                    HorizontalDivider(color = bentoBorder, modifier = Modifier.padding(start = 62.dp))
                                    SettingRow(
                                        "☾", amber, "Quiet Hours",
                                        if (currentConfig.quietHoursEnabled) "● On" else "Off",
                                        trailingPillColor = if (currentConfig.quietHoursEnabled) sky else null
                                    ) { activeSection = "alerts" }
                                    HorizontalDivider(color = bentoBorder, modifier = Modifier.padding(start = 62.dp))
                                    SettingRow(
                                        "⛨", emerald, "Backups & Restore",
                                        if (backupSchedule?.enabled == true) "Every ${backupSchedule.intervalHours}h" else "Manual"
                                    ) { activeSection = "backups" }
                                }
                            }
                        }

                        // APP & SYSTEM Group
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "APP & SYSTEM",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                            Surface(
                                color = bentoCardBg,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, bentoBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    SettingRow(
                                        "◐", indigo, "Appearance & Security",
                                        if (dynamicColorsEnabled) "Material You" else "Obsidian"
                                    ) { activeSection = "security" }
                                    HorizontalDivider(color = bentoBorder, modifier = Modifier.padding(start = 62.dp))
                                    SettingRow("↑", slate, "App Updates", "v$currentAppVersion") {
                                        activeSection = "about"
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (activeSection == "connection") {

            if (serverStatus != null && !currentConfig.useDemoMode && connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Agent Capabilities (v${serverStatus.agentVersion ?: "?"})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        val stackLabel = if (serverStatus.stackDeployEnabled) "Enabled" else "Disabled"
                        val execLabel = if (serverStatus.execEnabled) "Enabled" else "Disabled"
                        val roLabel = if (serverStatus.readOnly) "On" else "Off"
                        val tlsLabel = if (serverStatus.tlsEnabled) "HTTPS" else "HTTP"
                        Text(
                            text = "Stack Deploy: $stackLabel • Shell Exec: $execLabel\nRead-Only: $roLabel • Transport: $tlsLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                io.github.mgs1994.nodevigil.data.repository.ConnectionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = connectionMode == mode,
                        onClick = { connectionMode = mode },
                        label = { Text(mode.label) }
                    )
                }
            }

            if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val opts = com.journeyapps.barcodescanner.ScanOptions().apply {
                                setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                                setPrompt("Scan `server_agent.py --qr` code")
                                setBeepEnabled(false)
                            }
                            qrLauncher.launch(opts)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Scan QR")
                    }
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            val parsed = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.parseQrUri(clip)
                            if (parsed != null) {
                                baseUrl = parsed.first
                                authToken = parsed.second
                                useDemoMode = false
                                qrStatus = "Imported URL & token from clipboard"
                            } else {
                                qrStatus = "Copy `servermonitor://connect?...` URI first"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Paste QR URI")
                    }
                }
                qrStatus?.let { msg ->
                    Text(text = msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        activeProfileId = null
                        if (it.isNotBlank()) useDemoMode = false
                    },
                    label = { Text("Server IP or URL") },
                    placeholder = { Text("192.168.1.100:8085 or http://192.168.1.100:8085") },
                    supportingText = {
                        val trimmedUrl = baseUrl.trim().lowercase()
                        val exposureText = when {
                            trimmedUrl.isBlank() || useDemoMode -> "Entering an IP/URL automatically switches off Demo Mode"
                            trimmedUrl.startsWith("https://") -> "Encrypted HTTPS connection"
                            trimmedUrl.contains("100.") || trimmedUrl.contains(".ts.net") -> "Protected by Tailscale tunnel"
                            else -> "Cleartext LAN HTTP: Bearer token is unencrypted on Wi-Fi. Prefer HTTPS or Tailscale."
                        }
                        Text(exposureText)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = authToken,
                    onValueChange = { authToken = it },
                    label = { Text("Bearer Token (optional)") },
                    placeholder = { Text("my-secret-token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (onRotateToken != null && !useDemoMode && baseUrl.isNotBlank()) {
                    var showRotateConfirm by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { showRotateConfirm = true },
                        enabled = !isRotatingToken,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRotatingToken) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp), strokeWidth = 2.dp)
                        }
                        Text(if (isRotatingToken) "Rotating Token..." else "Rotate Agent Bearer Token")
                    }
                    if (showRotateConfirm) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showRotateConfirm = false },
                            title = { Text("Rotate Bearer Token?") },
                            text = {
                                Text("Generates a new 32-character token on the server and updates this device's saved token. Any other devices using the old token will need the new one.")
                            },
                            confirmButton = {
                                Button(onClick = {
                                    showRotateConfirm = false
                                    onRotateToken()
                                }) {
                                    Text("Rotate")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showRotateConfirm = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }

                val trimmedFallback = fallbackUrl.trim()
                val fallbackInvalid = trimmedFallback.isNotEmpty() &&
                    !trimmedFallback.startsWith("http://", ignoreCase = true) &&
                    !trimmedFallback.startsWith("https://", ignoreCase = true) &&
                    !trimmedFallback.contains(".")

                OutlinedTextField(
                    value = fallbackUrl,
                    onValueChange = { fallbackUrl = it },
                    label = { Text("Fallback URL (e.g. Tailscale, optional)") },
                    placeholder = { Text("http://100.x.x.x:8085") },
                    isError = fallbackInvalid,
                    supportingText = if (fallbackInvalid) {
                        { Text("Enter a valid URL like http://100.x.x.x:8085 (not a token)") }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = sshHost,
                    onValueChange = {
                        sshHost = it
                        if (it.isNotBlank()) useDemoMode = false
                    },
                    label = { Text("SSH Host / IP") },
                    placeholder = { Text("192.168.1.7") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sshUser,
                        onValueChange = { sshUser = it },
                        label = { Text("SSH User") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sshPort,
                        onValueChange = { sshPort = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.6f)
                    )
                }
                OutlinedTextField(
                    value = sshPassword,
                    onValueChange = { sshPassword = it },
                    label = { Text("SSH Password (optional if using key)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sshPrivateKey,
                    onValueChange = { sshPrivateKey = it },
                    label = { Text("SSH Private Key (Ed25519 / RSA, optional)") },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (sshPrivateKey.isNotBlank()) {
                    OutlinedTextField(
                        value = sshPassphrase,
                        onValueChange = { sshPassphrase = it },
                        label = { Text("Key Passphrase (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (profiles.isNotEmpty()) {
                Text(
                    text = "Saved Profiles",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    profiles.forEach { profile ->
                        FilterChip(
                            selected = !useDemoMode && activeProfileId == profile.id,
                            onClick = {
                                useDemoMode = false
                                activeProfileId = profile.id
                                baseUrl = profile.baseUrl
                                fallbackUrl = profile.fallbackUrl
                                authToken = profile.authToken
                                profileName = profile.name
                            },
                            label = { Text(profile.name) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        profiles = profiles.filterNot { it.id == profile.id }
                                        if (activeProfileId == profile.id) activeProfileId = null
                                    },
                                    modifier = Modifier.height(20.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Delete profile")
                                }
                            }
                        )
                    }
                }
            }

            if (normalizedUrl.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Profile Name (e.g. Home Wi-Fi)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val name = profileName.trim().ifEmpty { "Server ${profiles.size + 1}" }
                            val existingIdx = activeProfileId?.let { id -> profiles.indexOfFirst { it.id == id } } ?: -1
                            if (existingIdx >= 0) {
                                val updated = profiles[existingIdx].copy(
                                    name = name,
                                    baseUrl = normalizedUrl,
                                    fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                                    authToken = authToken.trim()
                                )
                                profiles = profiles.toMutableList().apply { set(existingIdx, updated) }
                            } else {
                                val newProfile = ServerProfile(
                                    name = name,
                                    baseUrl = normalizedUrl,
                                    fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                                    authToken = authToken.trim()
                                )
                                profiles = profiles + newProfile
                                activeProfileId = newProfile.id
                            }
                        }
                    ) {
                        Text(if (activeProfileId != null) "Update Profile" else "Save Profile")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Demo Mode", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Use built-in sample server data",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = useDemoMode, onCheckedChange = { useDemoMode = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Health & Resource Alerts", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Notify when containers stop or disk/CPU is high",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = alertsEnabled, onCheckedChange = { alertsEnabled = it })
            }

            Text(
                text = "Refresh Interval",
                style = MaterialTheme.typography.titleMedium
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(2 to "2s", 5 to "5s", 10 to "10s", 30 to "30s", 60 to "1m").forEach { (sec, label) ->
                    FilterChip(
                        selected = refreshIntervalSec == sec,
                        onClick = { refreshIntervalSec = sec },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val finalProfiles = if (!useDemoMode && activeProfileId != null) {
                            val idx = profiles.indexOfFirst { it.id == activeProfileId }
                            if (idx >= 0) {
                                val editedName = profileName.trim().ifEmpty { profiles[idx].name }
                                val updated = profiles[idx].copy(
                                    name = editedName,
                                    baseUrl = normalizedUrl,
                                    fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                                    authToken = authToken.trim(),
                                    wolMac = wolMac.trim(),
                                    wolBroadcast = wolBroadcast.trim().ifBlank { "255.255.255.255" }
                                )
                                profiles.toMutableList().apply { set(idx, updated) }
                            } else {
                                profiles
                            }
                        } else {
                            profiles
                        }
                        onSave(
                            ServerConfig(
                                baseUrl = if (useDemoMode) trimmedUrl else normalizedUrl,
                                fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                                authToken = authToken.trim(),
                                useDemoMode = useDemoMode,
                                profiles = finalProfiles,
                                activeProfileId = activeProfileId,
                                alertsEnabled = alertsEnabled,
                                refreshIntervalSec = refreshIntervalSec,
                                pinnedServiceIds = currentConfig.pinnedServiceIds,
                                sortOrder = currentConfig.sortOrder,
                                connectionMode = connectionMode,
                                sshHost = sshHost.trim(),
                                sshPort = sshPort.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                                sshUser = sshUser.trim(),
                                sshPassword = sshPassword,
                                sshPrivateKey = sshPrivateKey,
                                sshPassphrase = sshPassphrase,
                                wolMac = wolMac.trim(),
                                wolBroadcast = wolBroadcast.trim().ifBlank { "255.255.255.255" },
                                biometricSafeMode = biometricSafeMode,
                                dynamicColorsEnabled = dynamicColorsEnabled,
                                hasCompletedOnboarding = true
                            )
                        )
                    },
                    enabled = urlValid,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Connect")
                }
            }

            if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && onTestConnection != null && !useDemoMode) {
                OutlinedButton(
                    onClick = onTestConnection,
                    enabled = !isTestingConnection && urlValid,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isTestingConnection) "Testing Connection..." else "Test Connection & Latency")
                }
                connectionTestResult?.let { res ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val primaryLine = if (res.primaryReachable) {
                                "✓ Primary: ${res.primaryLatencyMs ?: 0}ms"
                            } else {
                                "✕ Primary: ${res.primaryError ?: "Unreachable"}"
                            }
                            Text(
                                text = primaryLine,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (res.primaryReachable) io.github.mgs1994.nodevigil.ui.theme.StatusColors.running
                                else io.github.mgs1994.nodevigil.ui.theme.StatusColors.stopped
                            )
                            if (res.fallbackUrl.isNotBlank()) {
                                val fbLine = if (res.fallbackReachable) {
                                    "✓ Fallback: ${res.fallbackLatencyMs ?: 0}ms"
                                } else {
                                    "• Fallback: ${res.fallbackError ?: "Off / Unreachable"}"
                                }
                                Text(
                                    text = fbLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Auth: ${if (res.authValid) "Valid" else "Failed / Unauthorized"} • Agent: v${res.agentVersion ?: "?"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!res.primaryReachable) {
                                Text(
                                    text = "Tip: Check UFW (sudo ufw allow 8085/tcp), verify agent is running (sudo systemctl status nodevigil-agent), or check Tailscale.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.paused
                                )
                            } else if (!res.authValid) {
                                Text(
                                    text = "Tip: Token mismatch — run 'python3 ~/server-monitor/server_agent.py --qr' on your server to copy the exact Bearer token.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.paused
                                )
                            }
                        }
                    }
                }
            }

                        }
                        if (activeSection == "backups") {
            if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && onSaveBackupSchedule != null && !useDemoMode) {
                var schedEnabled by remember(backupSchedule) { mutableStateOf(backupSchedule?.enabled ?: false) }
                var schedInterval by remember(backupSchedule) { mutableStateOf(backupSchedule?.intervalHours ?: 24) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Scheduled /config Backups", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Auto-backup ${currentConfig.pinnedServiceIds.size} pinned/starred service(s) (keeps 5 snapshots)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = schedEnabled,
                                enabled = !isSavingBackupSchedule,
                                onCheckedChange = { next ->
                                    schedEnabled = next
                                    onSaveBackupSchedule(next, schedInterval)
                                }
                            )
                        }
                        if (schedEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(12 to "Every 12h", 24 to "Daily", 72 to "Every 3d").forEach { (hrs, lbl) ->
                                    FilterChip(
                                        selected = schedInterval == hrs,
                                        onClick = {
                                            schedInterval = hrs
                                            onSaveBackupSchedule(true, hrs)
                                        },
                                        label = { Text(lbl) }
                                    )
                                }
                            }
                        }
                        if (!backupSchedule?.lastStatus.isNullOrBlank()) {
                            Text(
                                text = "Last run: ${backupSchedule?.lastStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (onOpenBackupsManager != null) {
                            OutlinedButton(
                                onClick = onOpenBackupsManager,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Manage All Backups")
                            }
                        }
                    }
                }
            }

                        }
                        if (activeSection == "alerts") {
            if (onSaveQuietHours != null) {
                var qEnabled by remember(currentConfig) { mutableStateOf(currentConfig.quietHoursEnabled) }
                var qStart by remember(currentConfig) { mutableIntStateOf(currentConfig.quietHoursStartHour) }
                var qEnd by remember(currentConfig) { mutableIntStateOf(currentConfig.quietHoursEndHour) }
                var qBypass by remember(currentConfig) { mutableStateOf(currentConfig.quietHoursBypassCritical) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Quiet Hours", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = String.format(java.util.Locale.US, "Mute routine alerts %02d:00–%02d:00", qStart, qEnd),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = qEnabled,
                                onCheckedChange = {
                                    qEnabled = it
                                    onSaveQuietHours(it, qStart, qEnd, qBypass)
                                }
                            )
                        }
                        if (qEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(Pair(22, 6), Pair(23, 7), Pair(0, 8)).forEach { (st, en) ->
                                    FilterChip(
                                        selected = qStart == st && qEnd == en,
                                        onClick = {
                                            qStart = st; qEnd = en
                                            onSaveQuietHours(true, st, en, qBypass)
                                        },
                                        label = { Text(String.format(java.util.Locale.US, "%02d–%02d", st, en)) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Allow critical (OOM / offline / SMART)", style = MaterialTheme.typography.labelSmall)
                                Switch(
                                    checked = qBypass,
                                    onCheckedChange = {
                                        qBypass = it
                                        onSaveQuietHours(true, qStart, qEnd, it)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && onTestWebhook != null && !useDemoMode) {
                var webhookTestUrl by remember(webhookConfig) { mutableStateOf(webhookConfig?.webhookUrl ?: "") }
                var cpuThr by remember(webhookConfig) { mutableStateOf((webhookConfig?.cpuThreshold ?: 92).toString()) }
                var memThr by remember(webhookConfig) { mutableStateOf((webhookConfig?.memThreshold ?: 92).toString()) }
                var diskThr by remember(webhookConfig) { mutableStateOf((webhookConfig?.diskThreshold ?: 90).toString()) }
                var notifyUpd by remember(webhookConfig) { mutableStateOf(webhookConfig?.notifyUpdates ?: false) }
                var notifyBkFail by remember(webhookConfig) { mutableStateOf(webhookConfig?.notifyBackupFailure ?: true) }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Agent Push Webhooks (ntfy / Gotify / Discord / Telegram)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "For Telegram: https://api.telegram.org/botYOUR_TOKEN/sendMessage?chat_id=YOUR_ID (no < > brackets).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = webhookTestUrl,
                    onValueChange = { webhookTestUrl = it },
                    label = { Text("Webhook URL") },
                    placeholder = { Text("https://ntfy.sh/my-homelab") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cpuThr,
                        onValueChange = { cpuThr = it.filter(Char::isDigit).take(2) },
                        label = { Text("CPU %") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = memThr,
                        onValueChange = { memThr = it.filter(Char::isDigit).take(2) },
                        label = { Text("Mem %") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = diskThr,
                        onValueChange = { diskThr = it.filter(Char::isDigit).take(2) },
                        label = { Text("Disk %") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notify on container updates", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = notifyUpd, onCheckedChange = { notifyUpd = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notify on backup failure", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = notifyBkFail, onCheckedChange = { notifyBkFail = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (onSaveWebhookConfig != null) {
                        Button(
                            onClick = {
                                onSaveWebhookConfig(
                                    io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo(
                                        webhookUrl = webhookTestUrl.trim(),
                                        cpuThreshold = cpuThr.toIntOrNull()?.coerceIn(50, 99) ?: 92,
                                        memThreshold = memThr.toIntOrNull()?.coerceIn(50, 99) ?: 92,
                                        diskThreshold = diskThr.toIntOrNull()?.coerceIn(50, 99) ?: 90,
                                        notifyUpdates = notifyUpd,
                                        notifyBackupFailure = notifyBkFail
                                    )
                                )
                            },
                            enabled = !isSavingWebhookConfig,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isSavingWebhookConfig) "Saving..." else "Save Webhook")
                        }
                    }
                    OutlinedButton(
                        onClick = { onTestWebhook(webhookTestUrl.ifBlank { null }, null) },
                        enabled = !isTestingWebhook,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isTestingWebhook) "Sending..." else "Send Test")
                    }
                }
            }

                        }
                        if (activeSection == "connection") {
            if (connectionMode == io.github.mgs1994.nodevigil.data.repository.ConnectionMode.AGENT && onUpdateAgent != null && !useDemoMode && serverStatus?.readOnly != true) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Server Agent Updates",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Running v${serverStatus?.agentVersion ?: "?"} — pull the latest signed server_agent.py anytime.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onUpdateAgent,
                    enabled = !isUpdatingAgent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isUpdatingAgent) "Updating Agent..." else "Update Server Agent Now")
                }
            }
                        }
                        if (activeSection == "security") {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "Wake-on-LAN & Security",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = wolMac,
                    onValueChange = { wolMac = it },
                    label = { Text("WoL MAC (optional)") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = wolBroadcast,
                    onValueChange = { wolBroadcast = it },
                    label = { Text("Broadcast") },
                    placeholder = { Text("255.255.255.255") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            Surface(
                color = io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedCardBg,
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    io.github.mgs1994.nodevigil.ui.theme.StatusColors.frostedBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Lock for Safe Mode", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Require fingerprint/PIN before Remove, Restore, or Cleanup",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = biometricSafeMode,
                            onCheckedChange = { biometricSafeMode = it }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dynamic Colors (Material You)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Adapt theme accents to your Android wallpaper",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = dynamicColorsEnabled,
                            onCheckedChange = { dynamicColorsEnabled = it }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        backupPassphrase = ""
                        showExportDialog = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export Backup")
                }
                OutlinedButton(
                    onClick = {
                        backupPassphrase = ""
                        importText = clipboard.getText()?.text.orEmpty()
                        showImportDialog = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import Backup")
                }
            }

            if (showExportDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showExportDialog = false },
                    title = { Text("Export Encrypted Backup") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Set a passphrase to AES-encrypt your server profiles, Bearer tokens, and SSH settings (leave blank for plain JSON).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = backupPassphrase,
                                onValueChange = { backupPassphrase = it },
                                label = { Text("Passphrase (recommended)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            val exported = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.exportEncrypted(
                                currentConfig.copy(
                                    baseUrl = normalizedUrl,
                                    fallbackUrl = fallbackUrl.trim(),
                                    authToken = authToken.trim(),
                                    profiles = profiles,
                                    wolMac = wolMac.trim(),
                                    wolBroadcast = wolBroadcast.trim(),
                                    biometricSafeMode = biometricSafeMode
                                ),
                                backupPassphrase
                            )
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(exported))
                            qrStatus = if (backupPassphrase.isNotBlank()) {
                                "Encrypted backup copied (NV1)"
                            } else {
                                "Profiles & settings copied as JSON"
                            }
                            showExportDialog = false
                        }) {
                            Text("Copy Backup")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExportDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            if (showImportDialog) {
                val needsPassphrase = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.isEncryptedPayload(importText)
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showImportDialog = false },
                    title = { Text("Import Profiles Backup") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = importText,
                                onValueChange = { importText = it },
                                label = { Text("Paste NV1 encrypted backup or JSON") },
                                minLines = 3,
                                maxLines = 7,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (needsPassphrase) {
                                OutlinedTextField(
                                    value = backupPassphrase,
                                    onValueChange = { backupPassphrase = it },
                                    label = { Text("Decryption passphrase") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            runCatching {
                                val imported = io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec.importAny(
                                    importText,
                                    backupPassphrase,
                                    currentConfig
                                )
                                baseUrl = imported.baseUrl
                                fallbackUrl = imported.fallbackUrl
                                authToken = imported.authToken
                                useDemoMode = imported.useDemoMode
                                profiles = imported.profiles
                                activeProfileId = imported.activeProfileId
                                connectionMode = imported.connectionMode
                                sshHost = imported.sshHost
                                sshPort = imported.sshPort.toString()
                                sshUser = imported.sshUser
                                wolMac = imported.wolMac
                                wolBroadcast = imported.wolBroadcast
                                biometricSafeMode = imported.biometricSafeMode
                                qrStatus = "Imported ${imported.profiles.size} profile(s)"
                            }.onFailure { err ->
                                qrStatus = "Import failed: ${err.message}"
                            }
                            showImportDialog = false
                        }) {
                            Text("Import")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showImportDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

                        }
                        if (activeSection == "about") {
            if (io.github.mgs1994.nodevigil.BuildConfig.ENABLE_SELF_UPDATE) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "App Updates",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Installed: v$currentAppVersion",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    enabled = !isCheckingUpdate && !isDownloadingUpdate,
                    onClick = {
                        isCheckingUpdate = true
                        updateStatusText = null
                        scope.launch {
                            AppUpdater.checkForUpdate(context)
                                .onSuccess { info ->
                                    releaseInfo = info
                                    updateStatusText = if (info.isNewer) {
                                        "v${info.latestVersion} is available!"
                                    } else {
                                        "You are on the latest version."
                                    }
                                }
                                .onFailure { err ->
                                    updateStatusText = err.message ?: "Update check failed"
                                }
                            isCheckingUpdate = false
                        }
                    }
                ) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(modifier = Modifier.height(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Check for Update")
                    }
                }
            }

            updateStatusText?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = msg, style = MaterialTheme.typography.bodySmall)
                        val info = releaseInfo
                        if (info != null && info.isNewer) {
                            if (info.releaseNotes.isNotBlank()) {
                                Text(
                                    text = info.releaseNotes.take(300),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                enabled = !isDownloadingUpdate,
                                onClick = {
                                    isDownloadingUpdate = true
                                    scope.launch {
                                        AppUpdater.downloadAndInstall(context, info.downloadUrl)
                                            .onFailure { err ->
                                                updateStatusText = err.message ?: "Download failed"
                                            }
                                        isDownloadingUpdate = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (isDownloadingUpdate) "Downloading APK..."
                                    else "Download & Install v${info.latestVersion}"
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
    }
}
