package io.github.mgs1994.nodevigil.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import io.github.mgs1994.nodevigil.ui.theme.StatusColors
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo
import io.github.mgs1994.nodevigil.data.model.ConnectionTestResult
import io.github.mgs1994.nodevigil.data.model.KumaStatusInfo
import io.github.mgs1994.nodevigil.data.model.NetworkDevicesStatus
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.WebhookConfigInfo
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.ServerConfig
import io.github.mgs1994.nodevigil.data.repository.ServerConfigCodec
import io.github.mgs1994.nodevigil.data.repository.ServerProfile
import io.github.mgs1994.nodevigil.data.updater.AppReleaseInfo
import io.github.mgs1994.nodevigil.data.updater.AppUpdater
import kotlinx.coroutines.launch
import java.util.Locale

private val ObsidianBg: Color @Composable get() = StatusColors.sheetBg
private val BentoCardBg: Color @Composable get() = StatusColors.cardBg
private val BentoInputBg: Color @Composable get() = StatusColors.innerCardBg
private val BentoBorder: Color @Composable get() = StatusColors.border
private val SkyAccent: Color @Composable get() = StatusColors.accent
private val IndigoAccent = Color(0xFF818CF8)
private val EmeraldAccent = Color(0xFF34D399)
private val AmberAccent = Color(0xFFF59E0B)
private val SlateMuted: Color @Composable get() = StatusColors.textMuted

@Composable
fun ServerConfigSheet(
    currentConfig: ServerConfig,
    serverStatus: ServerStatus? = null,
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit,
    onRotateToken: (() -> Unit)? = null,
    isRotatingToken: Boolean = false,
    onTestConnection: (() -> Unit)? = null,
    isTestingConnection: Boolean = false,
    connectionTestResult: ConnectionTestResult? = null,
    onTestWebhook: ((String?, String?) -> Unit)? = null,
    isTestingWebhook: Boolean = false,
    backupSchedule: BackupScheduleInfo? = null,
    onSaveBackupSchedule: ((Boolean, Int) -> Unit)? = null,
    isSavingBackupSchedule: Boolean = false,
    webhookConfig: WebhookConfigInfo? = null,
    onSaveWebhookConfig: ((WebhookConfigInfo) -> Unit)? = null,
    isSavingWebhookConfig: Boolean = false,
    onUpdateAgent: (() -> Unit)? = null,
    isUpdatingAgent: Boolean = false,
    onOpenBackupsManager: (() -> Unit)? = null,
    onSaveQuietHours: ((enabled: Boolean, startHour: Int, endHour: Int, bypassCritical: Boolean) -> Unit)? = null,
    backgroundAlertsEnabled: Boolean = true,
    backgroundIntervalMinutes: Long = 15L,
    onSetBackgroundAlerts: ((Boolean, Long) -> Unit)? = null,
    alertsMutedUntilMs: Long = 0L,
    onMuteAlertsForHours: ((Int) -> Unit)? = null,
    kumaStatus: KumaStatusInfo = KumaStatusInfo(),
    onSaveKumaConfig: ((String, String, String?) -> Unit)? = null,
    lanDevicesStatus: NetworkDevicesStatus = NetworkDevicesStatus(),
    onSaveNtopngConfig: ((String, Int, String?, String?, String?, String?, String?) -> Unit)? = null,
    onOpenMultiServerGrid: (() -> Unit)? = null,
    onExportDiagnostics: (() -> Unit)? = null
) {
    var baseUrl by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var fallbackUrl by remember(currentConfig) { mutableStateOf(currentConfig.fallbackUrl) }
    var authToken by remember(currentConfig) { mutableStateOf(currentConfig.authToken) }
    var useDemoMode by remember(currentConfig) { mutableStateOf(currentConfig.useDemoMode) }
    var alertsEnabled by remember(currentConfig) { mutableStateOf(currentConfig.alertsEnabled) }
    var refreshIntervalSec by remember(currentConfig) { mutableIntStateOf(currentConfig.refreshIntervalSec) }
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
    var showRotateConfirm by remember { mutableStateOf(false) }
    var backupPassphrase by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var qrStatus by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val qrLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = com.journeyapps.barcodescanner.ScanContract()
    ) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        val parsed = ServerConfigCodec.parseQrUri(raw)
        if (parsed != null) {
            baseUrl = parsed.first
            authToken = parsed.second
            useDemoMode = false
            connectionMode = ConnectionMode.AGENT
            qrStatus = "Imported URL & token from QR"
        } else {
            qrStatus = "Unrecognized QR format"
        }
    }
    val scope = rememberCoroutineScope()
    val currentAppVersion = remember { AppUpdater.currentVersionName(context) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var releaseInfo by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var diagCopied by remember { mutableStateOf(false) }

    val trimmedUrl = baseUrl.trim().trimEnd('/')
    val normalizedUrl = if (trimmedUrl.isNotEmpty() && !trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
        "http://$trimmedUrl"
    } else {
        trimmedUrl
    }
    val urlValid = useDemoMode ||
        (connectionMode == ConnectionMode.SSH && sshHost.isNotBlank() && sshUser.isNotBlank()) ||
        (connectionMode == ConnectionMode.AGENT && (normalizedUrl.startsWith("http://") || normalizedUrl.startsWith("https://")))

    var activeSection by remember { mutableStateOf<String?>(null) }
    val sectionTitles = mapOf(
        "profiles" to "Server Profiles",
        "connection" to "Connection & Auth",
        "integrations" to "Integrations",
        "alerts" to "Alerts & Webhooks",
        "backups" to "Backups & Recovery",
        "security" to "Security & Appearance",
        "about" to "App & Diagnostics"
    )

    fun saveAllConfig() {
        val activeName = profileName.trim().ifBlank {
            profiles.firstOrNull { it.id == activeProfileId }?.name ?: "Primary"
        }
        val currentId = activeProfileId ?: java.util.UUID.randomUUID().toString()
        val updatedList = if (connectionMode == ConnectionMode.AGENT && !useDemoMode && normalizedUrl.isNotBlank()) {
            val updatedProfile = ServerProfile(
                id = currentId,
                name = activeName,
                baseUrl = normalizedUrl,
                authToken = authToken.trim(),
                fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                wolMac = wolMac.trim(),
                wolBroadcast = wolBroadcast.trim().ifBlank { "255.255.255.255" }
            )
            if (profiles.any { it.id == currentId }) {
                profiles.map { if (it.id == currentId) updatedProfile else it }
            } else {
                profiles + updatedProfile
            }
        } else {
            profiles
        }
        onSave(
            currentConfig.copy(
                baseUrl = normalizedUrl,
                fallbackUrl = fallbackUrl.trim().trimEnd('/'),
                authToken = authToken.trim(),
                useDemoMode = useDemoMode,
                profiles = updatedList,
                activeProfileId = if (updatedList.any { it.id == currentId }) currentId else updatedList.firstOrNull()?.id,
                alertsEnabled = alertsEnabled,
                refreshIntervalSec = refreshIntervalSec,
                connectionMode = connectionMode,
                sshHost = sshHost.trim(),
                sshPort = sshPort.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                sshUser = sshUser.trim().ifBlank { "mgs" },
                sshPassword = sshPassword,
                sshPrivateKey = sshPrivateKey.trim(),
                sshPassphrase = sshPassphrase,
                wolMac = wolMac.trim(),
                wolBroadcast = wolBroadcast.trim().ifBlank { "255.255.255.255" },
                biometricSafeMode = biometricSafeMode,
                dynamicColorsEnabled = dynamicColorsEnabled,
                hasCompletedOnboarding = true
            )
        )
    }

    Dialog(
        onDismissRequest = {
            if (activeSection != null) activeSection = null else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(enabled = activeSection != null) {
            activeSection = null
        }
        Surface(
            color = ObsidianBg,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 6.dp)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (activeSection != null) {
                            Surface(
                                color = BentoCardBg,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, BentoBorder),
                                modifier = Modifier.size(36.dp)
                            ) {
                                IconButton(onClick = { activeSection = null }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = StatusColors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = activeSection?.let { sectionTitles[it] } ?: "Settings",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary
                        )
                    }
                    Surface(
                        color = BentoCardBg,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BentoBorder),
                        modifier = Modifier.size(36.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = StatusColors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (activeSection == null) {
                    // HUB
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Hero Status Card
                        Surface(
                            color = BentoCardBg,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, BentoBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .background(SkyAccent.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                    ) {
                                        Text("▤", color = SkyAccent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = serverStatus?.name?.ifBlank { "NodeVigil" } ?: "NodeVigil",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = StatusColors.textPrimary
                                            )
                                            val isBetaApp = io.github.mgs1994.nodevigil.BuildConfig.IS_BETA
                                            val chColor = if (isBetaApp) SkyAccent else EmeraldAccent
                                            Surface(
                                                color = chColor.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, chColor.copy(alpha = 0.35f))
                                            ) {
                                                Text(
                                                    text = if (isBetaApp) "BETA" else "STABLE",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = chColor,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (useDemoMode) "Demo Mode" else normalizedUrl.ifBlank { sshHost.ifBlank { "Not configured" } },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = SlateMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val pillColor = if (serverStatus != null) EmeraldAccent else AmberAccent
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
                                if (connectionMode == ConnectionMode.AGENT && !useDemoMode) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (onTestConnection != null) {
                                            Surface(
                                                color = BentoInputBg,
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, BentoBorder),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable(enabled = !isTestingConnection) { onTestConnection() }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text(
                                                        text = if (isTestingConnection) "Testing…" else "Test Connection",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = StatusColors.textPrimary
                                                    )
                                                }
                                            }
                                        }
                                        if (onUpdateAgent != null && serverStatus?.readOnly != true) {
                                            Surface(
                                                color = SkyAccent.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, SkyAccent.copy(alpha = 0.30f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable(enabled = !isUpdatingAgent) { onUpdateAgent() }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text(
                                                        text = if (isUpdatingAgent) "Updating…" else "Update Agent",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = SkyAccent,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    connectionTestResult?.let { diag ->
                                        Surface(
                                            color = BentoInputBg,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            val parts = buildList {
                                                diag.primaryLatencyMs?.let { add("Primary ${it}ms") }
                                                diag.fallbackLatencyMs?.let { add("Fallback ${it}ms") }
                                                if (diag.authValid) add("Auth Valid") else diag.primaryError?.let { add(it) }
                                            }
                                            Text(
                                                text = (if (diag.authValid) "✓ " else "⚠ ") + parts.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (diag.authValid) EmeraldAccent else AmberAccent,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        BentoGroup("CONNECTION") {
                            BentoHubRow("◈", SkyAccent, "Server Profiles", "${profiles.size.coerceAtLeast(1)} saved") {
                                activeSection = "profiles"
                            }
                            BentoRowDivider()
                            BentoHubRow(
                                "⇄", IndigoAccent, "Connection & Auth",
                                if (connectionMode == ConnectionMode.SSH) "SSH" else "Agent"
                            ) { activeSection = "connection" }
                        }

                        BentoGroup("INTEGRATIONS") {
                            val kumaLive = kumaStatus.configured && kumaStatus.error.isBlank()
                            val lanMode = lanDevicesStatus.lanSource
                            val lanLive = lanDevicesStatus.configured && lanDevicesStatus.error.isBlank()
                            val lanPill = when {
                                lanMode == "kernel" && lanLive -> "● Kernel"
                                lanMode == "kernel" -> "Kernel"
                                lanMode == "ntopng" && lanLive -> "● ntopng"
                                lanMode == "ntopng" -> "Error"
                                else -> "Off"
                            }
                            BentoHubRow(
                                "∿", EmeraldAccent, "Uptime Kuma",
                                if (kumaLive) "● Online" else if (kumaStatus.configured) "Error" else "Not set",
                                pillColor = if (kumaLive) EmeraldAccent else null
                            ) { activeSection = "integrations" }
                            BentoRowDivider()
                            BentoHubRow(
                                "◎", SkyAccent, "LAN Monitor",
                                lanPill,
                                pillColor = if (lanLive) SkyAccent else null
                            ) { activeSection = "integrations" }
                        }

                        BentoGroup("ALERTS & BACKUPS") {
                            val whSet = !webhookConfig?.webhookUrl.isNullOrBlank()
                            BentoHubRow(
                                "!", IndigoAccent, "Alerts & Webhooks",
                                if (whSet) "● Active" else "${backgroundIntervalMinutes}m BG",
                                pillColor = if (whSet) EmeraldAccent else SkyAccent
                            ) { activeSection = "alerts" }
                            BentoRowDivider()
                            BentoHubRow(
                                "⛨", EmeraldAccent, "Backups & Recovery",
                                if (backupSchedule?.enabled == true) "Every ${backupSchedule.intervalHours}h" else "Manual"
                            ) { activeSection = "backups" }
                        }

                        BentoGroup("APP & SYSTEM") {
                            BentoHubRow(
                                "◐", AmberAccent, "Security & Appearance",
                                if (dynamicColorsEnabled) "Material You" else "Obsidian"
                            ) { activeSection = "security" }
                            BentoRowDivider()
                            BentoHubRow("↑", SlateMuted, "App & Diagnostics", "v$currentAppVersion") {
                                activeSection = "about"
                            }
                        }
                    }
                } else {
                    // SUB-PAGES
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .padding(bottom = 44.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (activeSection) {
                            "profiles" -> {
                                if (onOpenMultiServerGrid != null) {
                                    Surface(
                                        color = SkyAccent.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, SkyAccent.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenMultiServerGrid() }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("All Servers Grid", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = SkyAccent)
                                                Text("View health & status across all saved servers", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                                            }
                                            Text("→", style = MaterialTheme.typography.titleLarge, color = SkyAccent)
                                        }
                                    }
                                }
                                BentoGroup("SAVED SERVERS") {
                                    if (profiles.isEmpty()) {
                                        Text(
                                            "Save your current connection as a profile below to switch between LAN and remote servers.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SlateMuted,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    } else {
                                        profiles.forEachIndexed { idx, p ->
                                            if (idx > 0) HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                            val isAct = p.id == activeProfileId
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        activeProfileId = p.id
                                                        baseUrl = p.baseUrl
                                                        authToken = p.authToken
                                                        fallbackUrl = p.fallbackUrl
                                                        wolMac = p.wolMac
                                                        wolBroadcast = p.wolBroadcast
                                                        useDemoMode = false
                                                        connectionMode = ConnectionMode.AGENT
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text((if (isAct) "● " else "○ ") + p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (isAct) SkyAccent else StatusColors.textPrimary)
                                                    Text(p.baseUrl, style = MaterialTheme.typography.labelSmall, color = SlateMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                if (profiles.size > 1) {
                                                    IconButton(onClick = { profiles = profiles.filterNot { it.id == p.id } }, modifier = Modifier.size(28.dp)) {
                                                        Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp), tint = SlateMuted)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                BentoGroup("ADD / RENAME PROFILE") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BentoField(profileName, { profileName = it }, "Profile Name", "e.g. Home Wi-Fi")
                                        Surface(
                                            color = SkyAccent.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = normalizedUrl.isNotBlank()) {
                                                    val newId = java.util.UUID.randomUUID().toString()
                                                    val nm = profileName.trim().ifBlank { "Server ${profiles.size + 1}" }
                                                    profiles = profiles + ServerProfile(id = newId, name = nm, baseUrl = normalizedUrl, authToken = authToken.trim(), fallbackUrl = fallbackUrl.trim())
                                                    activeProfileId = newId
                                                    profileName = ""
                                                    saveAllConfig()
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                                                Text("Save Current as Profile", style = MaterialTheme.typography.labelLarge, color = SkyAccent, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                                BentoGroup("ENCRYPTED BACKUP (NV1)") {
                                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BentoPillButton("Export NV1", Modifier.weight(1f)) {
                                            backupPassphrase = ""
                                            showExportDialog = true
                                        }
                                        BentoPillButton("Import NV1", Modifier.weight(1f)) {
                                            importText = ""
                                            backupPassphrase = ""
                                            showImportDialog = true
                                        }
                                    }
                                }
                            }

                            "connection" -> {
                                if (serverStatus != null && !useDemoMode && connectionMode == ConnectionMode.AGENT) {
                                    BentoGroup("NODE STATUS (V${serverStatus.agentVersion ?: "?"})") {
                                        val chips = listOf(
                                            Triple("Stack Deploy", if (serverStatus.stackDeployEnabled) "On" else "Off", if (serverStatus.stackDeployEnabled) EmeraldAccent else SlateMuted),
                                            Triple("Shell Exec", if (serverStatus.execEnabled) "On" else "Off", if (serverStatus.execEnabled) EmeraldAccent else SlateMuted),
                                            Triple("Read-Only", if (serverStatus.readOnly) "On" else "Off", if (serverStatus.readOnly) AmberAccent else EmeraldAccent),
                                            Triple("Transport", if (serverStatus.tlsEnabled) "HTTPS" else "HTTP LAN", if (serverStatus.tlsEnabled) EmeraldAccent else AmberAccent)
                                        )
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            chips.chunked(2).forEach { row ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    row.forEach { (label, state, dotColor) ->
                                                        Surface(
                                                            color = BentoInputBg,
                                                            shape = RoundedCornerShape(10.dp),
                                                            border = BorderStroke(1.dp, BentoBorder),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(7.dp)
                                                                        .background(dotColor, CircleShape)
                                                                )
                                                                Text(
                                                                    text = "$label: $state",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = StatusColors.textPrimary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                BentoGroup("MODE") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BentoSegmentedPills(
                                            options = listOf(ConnectionMode.AGENT to "Server Agent", ConnectionMode.SSH to "Agentless SSH"),
                                            selected = connectionMode,
                                            onSelect = { connectionMode = it }
                                        )
                                        if (connectionMode == ConnectionMode.AGENT) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BentoPillButton("Scan QR", Modifier.weight(1f)) {
                                                    val opts = com.journeyapps.barcodescanner.ScanOptions().apply {
                                                        setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                                                        setPrompt("Scan NodeVigil QR")
                                                        setBeepEnabled(false)
                                                    }
                                                    qrLauncher.launch(opts)
                                                }
                                                BentoPillButton("Paste QR URI", Modifier.weight(1f)) {
                                                    val clip = clipboard.getText()?.text ?: ""
                                                    val parsed = ServerConfigCodec.parseQrUri(clip)
                                                    if (parsed != null) {
                                                        baseUrl = parsed.first
                                                        authToken = parsed.second
                                                        useDemoMode = false
                                                        qrStatus = "Imported URL & token"
                                                    } else {
                                                        qrStatus = "Clipboard does not contain a NodeVigil URI"
                                                    }
                                                }
                                            }
                                            qrStatus?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = SkyAccent) }
                                        }
                                    }
                                }

                                if (connectionMode == ConnectionMode.AGENT) {
                                    BentoGroup("AGENT ENDPOINT") {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            BentoField(baseUrl, { baseUrl = it; useDemoMode = false }, "Server URL", "http://192.168.1.7:8085")
                                            if (normalizedUrl.startsWith("http://", ignoreCase = true) && !useDemoMode) {
                                                Text(
                                                    "Cleartext LAN HTTP: Bearer token is unencrypted on Wi-Fi. Prefer HTTPS or Tailscale.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberAccent
                                                )
                                            }
                                            BentoField(authToken, { authToken = it; useDemoMode = false }, "Bearer Token", "Secret token", password = true)
                                            BentoField(fallbackUrl, { fallbackUrl = it; useDemoMode = false }, "Fallback URL (Tailscale)", "http://100.x.x.x:8085")
                                            if (onRotateToken != null && !useDemoMode) {
                                                BentoPillButton(if (isRotatingToken) "Rotating Token…" else "Rotate Bearer Token", Modifier.fillMaxWidth()) {
                                                    showRotateConfirm = true
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    BentoGroup("SSH CREDENTIALS") {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            BentoField(sshHost, { sshHost = it; useDemoMode = false }, "SSH Host / IP", "192.168.1.7")
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BentoField(sshUser, { sshUser = it }, "User", "mgs", modifier = Modifier.weight(1f))
                                                BentoField(sshPort, { sshPort = it }, "Port", "22", keyboardType = KeyboardType.Number, modifier = Modifier.weight(0.6f))
                                            }
                                            BentoField(sshPassword, { sshPassword = it }, "Password (optional)", "", password = true)
                                            BentoField(sshPrivateKey, { sshPrivateKey = it }, "Private Key (optional)", "-----BEGIN OPENSSH PRIVATE KEY-----", singleLine = false)
                                            BentoField(sshPassphrase, { sshPassphrase = it }, "Key Passphrase (optional)", "", password = true)
                                        }
                                    }
                                }

                                BentoGroup("OPTIONS") {
                                    Column {
                                        BentoToggleRow("Demo Mode", "Use built-in sample server data", useDemoMode) { useDemoMode = it }
                                        HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Refresh Interval", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = StatusColors.textPrimary)
                                            BentoSegmentedPills(
                                                options = listOf(2 to "2s", 5 to "5s", 10 to "10s", 30 to "30s", 60 to "1m"),
                                                selected = refreshIntervalSec,
                                                onSelect = { refreshIntervalSec = it }
                                            )
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (onTestConnection != null && connectionMode == ConnectionMode.AGENT && !useDemoMode) {
                                        BentoPillButton(if (isTestingConnection) "Testing…" else "Test Connection", Modifier.weight(1f)) {
                                            onTestConnection()
                                        }
                                    }
                                    Surface(
                                        color = if (urlValid) SkyAccent else BentoInputBg,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable(enabled = urlValid) { saveAllConfig() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                                            Text("Save & Connect", style = MaterialTheme.typography.labelLarge, color = if (urlValid) ObsidianBg else SlateMuted, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                connectionTestResult?.let { diag ->
                                    Surface(
                                        color = BentoCardBg,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, BentoBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            diag.primaryLatencyMs?.let {
                                                Text("✓ Primary: ${it}ms", style = MaterialTheme.typography.labelSmall, color = EmeraldAccent)
                                            } ?: diag.primaryError?.let {
                                                Text("✕ Primary: $it", style = MaterialTheme.typography.labelSmall, color = AmberAccent)
                                            }
                                            if (diag.fallbackUrl.isNotBlank()) {
                                                diag.fallbackLatencyMs?.let {
                                                    Text("✓ Fallback: ${it}ms", style = MaterialTheme.typography.labelSmall, color = EmeraldAccent)
                                                } ?: diag.fallbackError?.let {
                                                    Text("✕ Fallback: $it", style = MaterialTheme.typography.labelSmall, color = AmberAccent)
                                                }
                                            }
                                            Text(
                                                "Auth: ${if (diag.authValid) "Valid" else "Invalid"} • Agent: v${diag.agentVersion ?: "?"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SlateMuted
                                            )
                                        }
                                    }
                                }
                            }

                            "integrations" -> {
                                var kUrl by remember(kumaStatus.kumaUrl) { mutableStateOf(kumaStatus.kumaUrl) }
                                var kSlug by remember(kumaStatus.kumaSlug) { mutableStateOf(kumaStatus.kumaSlug.ifBlank { "default" }) }
                                var kKey by remember { mutableStateOf("") }
                                BentoGroup("UPTIME KUMA") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BentoField(kUrl, { kUrl = it }, "Uptime Kuma URL", "http://192.168.1.7:3001")
                                        BentoField(kSlug, { kSlug = it }, "Status Page Slug", "default")
                                        BentoField(kKey, { kKey = it }, if (kumaStatus.hasApiKey) "API Key (saved — blank keeps)" else "API Key (optional)", "uk1_...", password = true)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            BentoPillButton("Clear", Modifier.weight(1f)) {
                                                onSaveKumaConfig?.invoke("", "default", "")
                                            }
                                            Surface(
                                                color = SkyAccent,
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        onSaveKumaConfig?.invoke(kUrl.trim(), kSlug.trim().ifBlank { "default" }, kKey.trim().ifBlank { null })
                                                    }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text("Save Kuma", style = MaterialTheme.typography.labelLarge, color = ObsidianBg, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }

                                var lanMode by remember(lanDevicesStatus.lanSource) {
                                    mutableStateOf(
                                        lanDevicesStatus.lanSource.ifBlank {
                                            if (lanDevicesStatus.ntopngUrl.isNotBlank()) "ntopng" else "off"
                                        }
                                    )
                                }
                                var kIface by remember(lanDevicesStatus.kernelIface, lanDevicesStatus.defaultIface) {
                                    mutableStateOf(lanDevicesStatus.kernelIface.ifBlank { lanDevicesStatus.defaultIface })
                                }
                                var nUrl by remember(lanDevicesStatus.ntopngUrl) { mutableStateOf(lanDevicesStatus.ntopngUrl) }
                                var nIfid by remember(lanDevicesStatus.ifid) { mutableStateOf(lanDevicesStatus.ifid.toString()) }
                                var nTok by remember { mutableStateOf("") }
                                var nUser by remember(lanDevicesStatus.ntopngUser) { mutableStateOf(lanDevicesStatus.ntopngUser) }
                                var nPass by remember { mutableStateOf("") }
                                val clipMgr = androidx.compose.ui.platform.LocalClipboardManager.current
                                BentoGroup("LAN MONITOR") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf("ntopng" to "ntopng", "kernel" to "Kernel", "off" to "Off").forEach { (key, label) ->
                                                val sel = lanMode == key
                                                Surface(
                                                    color = if (sel) SkyAccent else StatusColors.innerCardBg,
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable { lanMode = key }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                                        Text(
                                                            label,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = if (sel) ObsidianBg else SlateMuted,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        when (lanMode) {
                                            "ntopng" -> {
                                                BentoField(nUrl, { nUrl = it }, "ntopng URL", "http://127.0.0.1:3000")
                                                BentoField(nIfid, { nIfid = it }, "Interface ID (ifid)", "0", keyboardType = KeyboardType.Number)
                                                BentoField(nTok, { nTok = it }, if (lanDevicesStatus.hasToken) "API Token (saved — blank keeps)" else "API Token", "ntopng token", password = true)
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    BentoField(nUser, { nUser = it }, "Username (opt)", "admin", modifier = Modifier.weight(1f))
                                                    BentoField(nPass, { nPass = it }, "Password (opt)", "", password = true, modifier = Modifier.weight(1f))
                                                }
                                            }
                                            "kernel" -> {
                                                Text(
                                                    "Lightweight Linux iptables counters + Pi-hole DHCP names. Zero extra RAM.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SlateMuted
                                                )
                                                BentoField(kIface, { kIface = it }, "Network Interface (auto if blank)", lanDevicesStatus.defaultIface.ifBlank { "eno1" })
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    val fwdOk = lanDevicesStatus.kernelIpForward
                                                    val iptOk = lanDevicesStatus.kernelIptablesOk
                                                    Surface(
                                                        color = if (fwdOk) EmeraldAccent.copy(alpha = 0.16f) else Color(0x22F59E0B),
                                                        shape = RoundedCornerShape(50)
                                                    ) {
                                                        Text(
                                                            if (fwdOk) "● ip_forward OK" else "○ ip_forward OFF",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (fwdOk) EmeraldAccent else Color(0xFFF59E0B),
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                    Surface(
                                                        color = if (iptOk) EmeraldAccent.copy(alpha = 0.16f) else Color(0x22F59E0B),
                                                        shape = RoundedCornerShape(50)
                                                    ) {
                                                        Text(
                                                            if (iptOk) "● iptables OK" else "○ iptables needs admin",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (iptOk) EmeraldAccent else Color(0xFFF59E0B),
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                if (!lanDevicesStatus.kernelIptablesOk) {
                                                    BentoPillButton("Copy Setup Command", Modifier.fillMaxWidth()) {
                                                        val setupCmd = "SVC=\$(systemctl list-unit-files --type=service | awk '/^(server-monitor-agent|nodevigil-agent)\\.service/{print \$1; exit}') && sudo mkdir -p \"/etc/systemd/system/\${SVC}.d\" && printf '[Service]\\nAmbientCapabilities=CAP_NET_ADMIN CAP_NET_RAW\\nNoNewPrivileges=false\\nEnvironment=PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin\\n' | sudo tee \"/etc/systemd/system/\${SVC}.d/kernel-lan.conf\" && sudo systemctl daemon-reload && sudo systemctl restart \"\$SVC\" && sudo systemctl is-active \"\$SVC\""
                                                        clipMgr.setText(androidx.compose.ui.text.AnnotatedString(setupCmd))
                                                    }
                                                }
                                            }
                                            else -> {
                                                Text(
                                                    "LAN device tracking is turned off. Server-side Docker data usage continues normally.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SlateMuted
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            BentoPillButton("Turn Off", Modifier.weight(1f)) {
                                                lanMode = "off"
                                                onSaveNtopngConfig?.invoke("", 0, "", "", "", "off", "")
                                            }
                                            Surface(
                                                color = SkyAccent,
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        onSaveNtopngConfig?.invoke(
                                                            nUrl.trim(),
                                                            nIfid.toIntOrNull() ?: 0,
                                                            nTok.trim().ifBlank { null },
                                                            nUser.trim(),
                                                            nPass.trim().ifBlank { null },
                                                            lanMode,
                                                            kIface.trim()
                                                        )
                                                    }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text("Save Mode", style = MaterialTheme.typography.labelLarge, color = ObsidianBg, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "alerts" -> {
                                BentoGroup("BACKGROUND MONITORING") {
                                    Column {
                                        BentoToggleRow(
                                            "Health & Resource Alerts",
                                            "Notify when containers stop or disk/CPU is high",
                                            alertsEnabled
                                        ) { en ->
                                            alertsEnabled = en
                                            saveAllConfig()
                                        }
                                        HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                        BentoToggleRow(
                                            "Background Checks",
                                            "Poll server health while app is closed",
                                            backgroundAlertsEnabled
                                        ) { en -> onSetBackgroundAlerts?.invoke(en, backgroundIntervalMinutes) }
                                        HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Check Interval", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = StatusColors.textPrimary)
                                            BentoSegmentedPills(
                                                options = listOf(15L to "15m", 30L to "30m"),
                                                selected = backgroundIntervalMinutes,
                                                onSelect = { iv -> onSetBackgroundAlerts?.invoke(true, iv) }
                                            )
                                        }
                                        HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val isMuted = alertsMutedUntilMs > System.currentTimeMillis()
                                            Text(
                                                if (isMuted) "Mute Alerts (Active)" else "Mute Alerts", color = StatusColors.textPrimary,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            BentoSegmentedPills(
                                                options = listOf(0 to "Off", 1 to "1h", 4 to "4h", 24 to "24h"),
                                                selected = if (isMuted) -1 else 0,
                                                onSelect = { hrs -> onMuteAlertsForHours?.invoke(hrs) }
                                            )
                                        }
                                    }
                                }

                                if (onSaveQuietHours != null) {
                                    var qEnabled by remember(currentConfig) { mutableStateOf(currentConfig.quietHoursEnabled) }
                                    var qStart by remember(currentConfig) { mutableIntStateOf(currentConfig.quietHoursStartHour) }
                                    var qEnd by remember(currentConfig) { mutableIntStateOf(currentConfig.quietHoursEndHour) }
                                    var qBypass by remember(currentConfig) { mutableStateOf(currentConfig.quietHoursBypassCritical) }
                                    BentoGroup("QUIET HOURS") {
                                        Column {
                                            BentoToggleRow(
                                                "Quiet Hours",
                                                String.format(Locale.US, "Mute routine alerts %02d:00 – %02d:00", qStart, qEnd),
                                                qEnabled
                                            ) {
                                                qEnabled = it
                                                onSaveQuietHours(qEnabled, qStart, qEnd, qBypass)
                                            }
                                            if (qEnabled) {
                                                HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    BentoSegmentedPills(
                                                        options = listOf((22 to 6) to "22–06", (23 to 7) to "23–07", (0 to 8) to "00–08"),
                                                        selected = qStart to qEnd,
                                                        onSelect = { (s, e) ->
                                                            qStart = s; qEnd = e
                                                            onSaveQuietHours(qEnabled, s, e, qBypass)
                                                        }
                                                    )
                                                }
                                                HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                                BentoToggleRow("Allow Critical Alerts", "Bypass for OOM, offline & SMART", qBypass) {
                                                    qBypass = it
                                                    onSaveQuietHours(qEnabled, qStart, qEnd, qBypass)
                                                }
                                            }
                                        }
                                    }
                                }

                                if (connectionMode == ConnectionMode.AGENT && !useDemoMode && onSaveWebhookConfig != null) {
                                    var whUrl by remember(webhookConfig) { mutableStateOf(webhookConfig?.webhookUrl ?: "") }
                                    var whCpu by remember(webhookConfig) { mutableStateOf((webhookConfig?.cpuThreshold ?: 92).toString()) }
                                    var whMem by remember(webhookConfig) { mutableStateOf((webhookConfig?.memThreshold ?: 92).toString()) }
                                    var whDisk by remember(webhookConfig) { mutableStateOf((webhookConfig?.diskThreshold ?: 90).toString()) }
                                    var whUpd by remember(webhookConfig) { mutableStateOf(webhookConfig?.notifyUpdates ?: true) }
                                    var whBkp by remember(webhookConfig) { mutableStateOf(webhookConfig?.notifyBackupFailure ?: true) }
                                    var whNewDev by remember(webhookConfig) { mutableStateOf(webhookConfig?.notifyNewDevice ?: true) }
                                    BentoGroup("PUSH WEBHOOKS") {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            BentoField(whUrl, { whUrl = it }, "Webhook URL (Telegram / ntfy / Discord)", "https://ntfy.sh/my-homelab")
                                            Text(
                                                "Telegram: https://api.telegram.org/botYOUR_TOKEN/sendMessage?chat_id=YOUR_ID (no < > brackets).",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SlateMuted
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BentoField(whCpu, { whCpu = it }, "CPU %", "92", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                                                BentoField(whMem, { whMem = it }, "Mem %", "92", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                                                BentoField(whDisk, { whDisk = it }, "Disk %", "90", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                                            }
                                            BentoToggleRow("Notify on Container Updates", "", whUpd) { whUpd = it }
                                            BentoToggleRow("Notify on Backup Failure", "", whBkp) { whBkp = it }
                                            BentoToggleRow("New Device Joined Alert", "Webhook when a new LAN MAC appears", whNewDev) { whNewDev = it }
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                if (onTestWebhook != null) {
                                                    BentoPillButton(if (isTestingWebhook) "Sending…" else "Send Test", Modifier.weight(1f)) {
                                                        onTestWebhook(whUrl.trim().ifBlank { null }, null)
                                                    }
                                                }
                                                Surface(
                                                    color = SkyAccent,
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable(enabled = !isSavingWebhookConfig) {
                                                            onSaveWebhookConfig(
                                                                WebhookConfigInfo(
                                                                    webhookUrl = whUrl.trim(),
                                                                    cpuThreshold = (whCpu.toIntOrNull() ?: 92).coerceIn(50, 99),
                                                                    memThreshold = (whMem.toIntOrNull() ?: 92).coerceIn(50, 99),
                                                                    diskThreshold = (whDisk.toIntOrNull() ?: 90).coerceIn(50, 99),
                                                                    notifyUpdates = whUpd,
                                                                    notifyBackupFailure = whBkp,
                                                                    notifyNewDevice = whNewDev
                                                                )
                                                            )
                                                        }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                                                        Text(if (isSavingWebhookConfig) "Saving…" else "Save Webhook", style = MaterialTheme.typography.labelLarge, color = ObsidianBg, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "backups" -> {
                                if (connectionMode == ConnectionMode.AGENT && onSaveBackupSchedule != null && !useDemoMode) {
                                    var schedEnabled by remember(backupSchedule) { mutableStateOf(backupSchedule?.enabled ?: false) }
                                    var schedInterval by remember(backupSchedule) { mutableIntStateOf(backupSchedule?.intervalHours ?: 24) }
                                    BentoGroup("SCHEDULED /CONFIG BACKUPS") {
                                        Column {
                                            BentoToggleRow(
                                                "Auto-Backup Pinned Services",
                                                "Backing up ${currentConfig.pinnedServiceIds.size} pinned service(s) (keeps 5)",
                                                schedEnabled
                                            ) { en ->
                                                schedEnabled = en
                                                onSaveBackupSchedule(en, schedInterval)
                                            }
                                            HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text("Frequency", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = StatusColors.textPrimary)
                                                BentoSegmentedPills(
                                                    options = listOf(12 to "12h", 24 to "24h", 72 to "3d"),
                                                    selected = schedInterval,
                                                    onSelect = { hrs ->
                                                        schedInterval = hrs
                                                        onSaveBackupSchedule(schedEnabled, hrs)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                if (onOpenBackupsManager != null) {
                                    Surface(
                                        color = SkyAccent.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, SkyAccent.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onDismiss()
                                                onOpenBackupsManager()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 15.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("Manage All Backups", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = SkyAccent)
                                                Text("Inspect, restore, or prune .tar.gz snapshots", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                                            }
                                            Text("→", style = MaterialTheme.typography.titleLarge, color = SkyAccent)
                                        }
                                    }
                                }
                            }

                            "security" -> {
                                BentoGroup("WAKE-ON-LAN") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BentoField(wolMac, { wolMac = it }, "WoL MAC", "AA:BB:CC:DD:EE:FF")
                                        BentoField(wolBroadcast, { wolBroadcast = it }, "Broadcast", "255.255.255.255")
                                    }
                                }
                                BentoGroup("SECURITY & APPEARANCE") {
                                    Column {
                                        BentoToggleRow("Biometric Safe Mode", "Require fingerprint/PIN before Remove, Restore or Cleanup", biometricSafeMode) {
                                            biometricSafeMode = it
                                        }
                                        HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 16.dp))
                                        BentoToggleRow("Dynamic Colors (Material You)", "Adapt accents to your Android wallpaper", dynamicColorsEnabled) {
                                            dynamicColorsEnabled = it
                                        }
                                    }
                                }
                                Surface(
                                    color = SkyAccent,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { saveAllConfig() }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                                        Text("Save Changes", style = MaterialTheme.typography.labelLarge, color = ObsidianBg, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            "about" -> {
                                BentoGroup("APP UPDATES") {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text("NodeVigil Android", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = StatusColors.textPrimary)
                                                    val isBetaApp = io.github.mgs1994.nodevigil.BuildConfig.IS_BETA
                                                    val chCol = if (isBetaApp) SkyAccent else EmeraldAccent
                                                    Surface(
                                                        color = chCol.copy(alpha = 0.14f),
                                                        shape = RoundedCornerShape(50),
                                                        border = BorderStroke(1.dp, chCol.copy(alpha = 0.35f))
                                                    ) {
                                                        Text(
                                                            text = if (isBetaApp) "BETA" else "STABLE",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = chCol,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                Text("Installed v$currentAppVersion", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = SlateMuted)
                                            }
                                            BentoPillButton(if (isCheckingUpdate) "Checking…" else "Check Update") {
                                                if (!isCheckingUpdate && !isDownloadingUpdate) {
                                                    isCheckingUpdate = true
                                                    updateStatusText = null
                                                    scope.launch {
                                                        AppUpdater.checkForUpdate(context)
                                                            .onSuccess { info ->
                                                                releaseInfo = info
                                                                updateStatusText = if (info.isNewer) "v${info.latestVersion} available!" else "You're on the latest version."
                                                            }
                                                            .onFailure { updateStatusText = it.message ?: "Update check failed" }
                                                        isCheckingUpdate = false
                                                    }
                                                }
                                            }
                                        }
                                        updateStatusText?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = SkyAccent) }
                                        val info = releaseInfo
                                        if (info != null && info.isNewer) {
                                            Surface(
                                                color = SkyAccent,
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(enabled = !isDownloadingUpdate) {
                                                        isDownloadingUpdate = true
                                                        scope.launch {
                                                            AppUpdater.downloadAndInstall(context, info.downloadUrl)
                                                            isDownloadingUpdate = false
                                                        }
                                                    }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                                    Text(if (isDownloadingUpdate) "Downloading…" else "Download & Install v${info.latestVersion}", color = ObsidianBg, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (connectionMode == ConnectionMode.AGENT && onUpdateAgent != null && !useDemoMode && serverStatus?.readOnly != true) {
                                    BentoGroup("SERVER AGENT UPDATES") {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                "Running v${serverStatus?.agentVersion ?: "?"} — pull the latest signed server_agent.py anytime.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SlateMuted
                                            )
                                            BentoPillButton(
                                                if (isUpdatingAgent) "Updating Agent…" else "Update Server Agent Now",
                                                Modifier.fillMaxWidth()
                                            ) { if (!isUpdatingAgent) onUpdateAgent() }
                                        }
                                    }
                                }
                                if (onExportDiagnostics != null && connectionMode == ConnectionMode.AGENT && !useDemoMode) {
                                    BentoGroup("DIAGNOSTICS") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    onExportDiagnostics()
                                                    diagCopied = true
                                                }
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("Copy Redacted Diagnostics Log", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = StatusColors.textPrimary)
                                                Text(if (diagCopied) "Copied to clipboard (tokens masked)" else "Tokens & passwords automatically masked", style = MaterialTheme.typography.labelSmall, color = if (diagCopied) EmeraldAccent else SlateMuted)
                                            }
                                            Text("↗", style = MaterialTheme.typography.titleMedium, color = SkyAccent)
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

    if (showRotateConfirm) {
        AlertDialog(
            onDismissRequest = { showRotateConfirm = false },
            title = { Text("Rotate Bearer Token?") },
            text = { Text("Generates a new 32-character token on the server and updates this device.") },
            confirmButton = {
                Button(onClick = { showRotateConfirm = false; onRotateToken?.invoke() }) { Text("Rotate") }
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirm = false }) { Text("Cancel") }
            }
        )
    }
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Export Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Encrypts profiles & tokens into an NV1 backup.", style = MaterialTheme.typography.bodySmall)
                    BentoField(backupPassphrase, { backupPassphrase = it }, "Passphrase", "", password = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cfg = currentConfig.copy(baseUrl = normalizedUrl, authToken = authToken.trim(), profiles = profiles)
                    val out = if (backupPassphrase.isNotBlank()) ServerConfigCodec.exportEncrypted(cfg, backupPassphrase) else ServerConfigCodec.exportJson(cfg)
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(out))
                    showExportDialog = false
                }) { Text("Copy NV1") }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("Cancel") } }
        )
    }
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Profiles Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoField(importText, { importText = it }, "Paste NV1 or JSON", "", singleLine = false)
                    BentoField(backupPassphrase, { backupPassphrase = it }, "Passphrase", "", password = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    runCatching {
                        ServerConfigCodec.importAny(importText.trim(), backupPassphrase, currentConfig)
                    }.onSuccess { imp ->
                        profiles = imp.profiles
                        activeProfileId = imp.activeProfileId ?: imp.profiles.firstOrNull()?.id
                        baseUrl = imp.baseUrl
                        authToken = imp.authToken
                        useDemoMode = false
                        showImportDialog = false
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BentoGroup(eyebrow: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall,
            color = StatusColors.textMuted,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp)
        )
        Surface(
            color = BentoCardBg,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, BentoBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun BentoRowDivider() {
    HorizontalDivider(color = BentoBorder, modifier = Modifier.padding(start = 62.dp))
}

@Composable
private fun BentoHubRow(
    badgeText: String,
    badgeColor: Color,
    title: String,
    trailingText: String = "",
    pillColor: Color? = null,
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
            Text(text = badgeText, color = badgeColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = StatusColors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        if (trailingText.isNotBlank()) {
            if (pillColor != null) {
                Surface(
                    color = pillColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, pillColor.copy(alpha = 0.30f))
                ) {
                    Text(
                        text = trailingText,
                        style = MaterialTheme.typography.labelSmall,
                        color = pillColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            } else {
                Text(text = trailingText, style = MaterialTheme.typography.bodySmall, color = SlateMuted)
            }
        }
        Text(text = "›", style = MaterialTheme.typography.titleLarge, color = StatusColors.textMuted)
    }
}

@Composable
private fun BentoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    singleLine: Boolean = true,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SlateMuted)
        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = if (placeholder.isNotBlank()) ({
                Text(placeholder, color = StatusColors.textMuted, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }) else null,
            singleLine = singleLine,
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = BentoInputBg,
                unfocusedContainerColor = BentoInputBg,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = StatusColors.textPrimary,
                unfocusedTextColor = StatusColors.textPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun BentoToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = StatusColors.textPrimary)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = SlateMuted)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T> BentoSegmentedPills(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BentoInputBg, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (value, label) ->
            val isSel = value == selected
            Surface(
                color = if (isSel) SkyAccent.copy(alpha = 0.22f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(value) }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) SkyAccent else SlateMuted,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoPillButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = BentoInputBg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, BentoBorder),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp)) {
            Text(text = text, style = MaterialTheme.typography.labelLarge, color = StatusColors.textPrimary)
        }
    }
}
