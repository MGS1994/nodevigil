package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mgs1994.nodevigil.ui.theme.StatusColors

data class StackPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val image: String,
    val port: String,
    val volume: String,
    val env: String = "",
    val category: String = "Utilities"
)

internal val HOMELAB_PRESETS = listOf(
    StackPreset("uptime-kuma", "Uptime Kuma", "Self-hosted status & uptime monitor", "louislam/uptime-kuma:2", "3001:3001", "./data:/app/data", category = "Monitoring"),
    StackPreset("homepage", "Homepage", "Modern self-hosted service dashboard", "ghcr.io/gethomepage/homepage:latest", "3000:3000", "./config:/app/config", "TZ=UTC", category = "Monitoring"),
    StackPreset("homarr", "Homarr", "Sleek customizable homelab dashboard", "ghcr.io/ajnart/homarr:latest", "7575:7575", "./configs:/app/data/configs\n./data:/data", "TZ=UTC", category = "Monitoring"),
    StackPreset("dozzle", "Dozzle", "Real-time Docker container log viewer", "amir20/dozzle:latest", "8082:8080", "", category = "Monitoring"),
    StackPreset("portainer", "Portainer CE", "Web UI for Docker containers & stacks", "portainer/portainer-ce:latest", "9443:9443", "./data:/data", category = "Monitoring"),
    StackPreset("grafana", "Grafana", "Metrics visualization & alerting", "grafana/grafana-oss:latest", "3005:3000", "./data:/var/lib/grafana", category = "Monitoring"),
    StackPreset("pihole", "Pi-hole", "Network-wide DNS ad-blocker", "pihole/pihole:latest", "8081:80", "./etc-pihole:/etc/pihole", "TZ=UTC", category = "Network"),
    StackPreset("adguardhome", "AdGuard Home", "Network-wide ad & tracker blocking DNS", "adguard/adguardhome:latest", "3002:3000\n8083:80", "./work:/opt/adguardhome/work\n./conf:/opt/adguardhome/conf", category = "Network"),
    StackPreset("nginx", "Nginx", "Lightweight web server / static site", "nginx:alpine", "8088:80", "./html:/usr/share/nginx/html:ro", category = "Network"),
    StackPreset("nginx-proxy-manager", "Nginx Proxy Manager", "Reverse proxy with Let's Encrypt SSL", "jc21/nginx-proxy-manager:latest", "81:81\n80:80\n443:443", "./data:/data\n./letsencrypt:/etc/letsencrypt", category = "Network"),
    StackPreset("wg-easy", "WireGuard Easy", "VPN server with clean web admin UI", "ghcr.io/wg-easy/wg-easy:latest", "51821:51821", "./etc_wireguard:/etc/wireguard", "LANG=en", category = "Network"),
    StackPreset("jellyfin", "Jellyfin", "Open-source media server", "lscr.io/linuxserver/jellyfin:latest", "8096:8096", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("sonarr", "Sonarr", "Automated TV series organizer", "lscr.io/linuxserver/sonarr:latest", "8989:8989", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("radarr", "Radarr", "Automated movie collection manager", "lscr.io/linuxserver/radarr:latest", "7878:7878", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("prowlarr", "Prowlarr", "Indexer manager for Sonarr & Radarr", "lscr.io/linuxserver/prowlarr:latest", "9696:9696", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("bazarr", "Bazarr", "Automated subtitle downloader", "lscr.io/linuxserver/bazarr:latest", "6767:6767", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("overseerr", "Overseerr", "Media request & discovery portal", "sctx/overseerr:latest", "5055:5055", "./config:/app/config", "TZ=UTC", category = "Media"),
    StackPreset("qbittorrent", "qBittorrent", "Torrent client with Web UI", "lscr.io/linuxserver/qbittorrent:latest", "8085:8080", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Media"),
    StackPreset("audiobookshelf", "Audiobookshelf", "Self-hosted audiobooks & podcasts", "ghcr.io/advplyr/audiobookshelf:latest", "13378:80", "./config:/config\n./metadata:/metadata", "TZ=UTC", category = "Media"),
    StackPreset("navidrome", "Navidrome", "Modern music streaming server", "deluan/navidrome:latest", "4533:4533", "./data:/data", category = "Media"),
    StackPreset("vaultwarden", "Vaultwarden", "Lightweight Bitwarden-compatible server", "vaultwarden/server:latest", "8080:80", "./vw-data:/data", category = "Productivity"),
    StackPreset("filebrowser", "FileBrowser", "Web file manager for server folders", "filebrowser/filebrowser:latest", "8084:80", "./srv:/srv\n./database:/database", category = "Productivity"),
    StackPreset("stirling-pdf", "Stirling-PDF", "All-in-one local PDF toolkit", "frooodle/s-pdf:latest", "8086:8080", "./trainingData:/usr/share/tessdata", category = "Productivity"),
    StackPreset("it-tools", "IT-Tools", "Handy developer & sysadmin utilities", "corentinth/it-tools:latest", "8087:80", "", category = "Productivity"),
    StackPreset("freshrss", "FreshRSS", "Fast self-hosted RSS feed aggregator", "lscr.io/linuxserver/freshrss:latest", "8089:80", "./config:/config", "PUID=1000\nPGID=1000\nTZ=UTC", category = "Productivity")
)

internal fun buildComposeYamlFromForm(
    serviceName: String,
    image: String,
    portMapping: String,
    volumeMapping: String,
    envLines: String,
    restartPolicy: String
): String {
    val safeService = serviceName.trim().ifBlank { "app" }
    val safeImage = image.trim().ifBlank { "nginx:alpine" }
    val sb = StringBuilder()
    sb.appendLine("services:")
    sb.appendLine("  $safeService:")
    sb.appendLine("    image: $safeImage")
    sb.appendLine("    container_name: $safeService")
    sb.appendLine("    restart: ${restartPolicy.ifBlank { "unless-stopped" }}")

    val ports = portMapping.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (ports.isNotEmpty()) {
        sb.appendLine("    ports:")
        ports.forEach { p -> sb.appendLine("      - \"$p\"") }
    }

    val volumes = volumeMapping.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (volumes.isNotEmpty()) {
        sb.appendLine("    volumes:")
        volumes.forEach { v -> sb.appendLine("      - \"$v\"") }
    }

    val envs = envLines.lines().map { it.trim() }.filter { it.contains("=") }
    if (envs.isNotEmpty()) {
        sb.appendLine("    environment:")
        envs.forEach { e -> sb.appendLine("      - \"$e\"") }
    }
    return sb.toString()
}

internal fun extractHostPortsFromMappings(portMapping: String): List<Int> {
    return portMapping.lines()
        .map { it.trim().trim('"', '\'') }
        .filter { it.isNotEmpty() && ":" in it }
        .mapNotNull { line ->
            // Supports "8080:80", "127.0.0.1:8080:80/tcp"
            val parts = line.substringBefore("/").split(":")
            val hostStr = if (parts.size >= 3) parts[parts.size - 2] else parts[0]
            hostStr.toIntOrNull()?.takeIf { it in 1..65535 }
        }
        .distinct()
}

internal fun extractHostPortsFromYaml(yaml: String): List<Int> {
    val ports = mutableListOf<Int>()
    val regex = Regex("""["']?(?:\d{1,3}(?:\.\d{1,3}){3}:)?(\d{1,5}):\d{1,5}(?:/(?:tcp|udp))?["']?""")
    regex.findAll(yaml).forEach { m ->
        m.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let { ports.add(it) }
    }
    return ports.distinct()
}

internal fun findNextFreePort(preferred: Int, usedPorts: Set<Int>): Int {
    var candidate = preferred.coerceIn(1024, 65000)
    while (candidate in usedPorts && candidate < 65535) {
        candidate++
    }
    return candidate
}

internal fun parseDockerRunToCompose(command: String): Pair<String, String> {
    val tokens = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    val cleaned = command.replace("\\\n", " ").replace("\r", " ").replace("\n", " ").trim()
    var i = 0
    while (i < cleaned.length) {
        val ch = cleaned[i]
        if (quote != null) {
            if (ch == quote) {
                quote = null
            } else {
                cur.append(ch)
            }
        } else {
            when {
                ch == '"' || ch == '\'' -> quote = ch
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        i++
    }
    if (cur.isNotEmpty()) tokens.add(cur.toString())

    var idx = 0
    if (tokens.getOrNull(idx) == "sudo") idx++
    if (tokens.getOrNull(idx) == "docker") idx++
    if (tokens.getOrNull(idx) == "run") idx++

    var name = ""
    var restart = "unless-stopped"
    val ports = mutableListOf<String>()
    val volumes = mutableListOf<String>()
    val envs = mutableListOf<String>()
    var network = ""
    var image = ""

    while (idx < tokens.size) {
        val tok = tokens[idx]
        when {
            tok == "-d" || tok == "--detach" || tok == "--rm" || tok == "-it" || tok == "-i" || tok == "-t" -> idx++
            tok == "--name" && idx + 1 < tokens.size -> { name = tokens[idx + 1]; idx += 2 }
            tok.startsWith("--name=") -> { name = tok.substringAfter("="); idx++ }
            (tok == "-p" || tok == "--publish") && idx + 1 < tokens.size -> { ports.add(tokens[idx + 1]); idx += 2 }
            tok.startsWith("-p=") || tok.startsWith("--publish=") -> { ports.add(tok.substringAfter("=")); idx++ }
            (tok == "-v" || tok == "--volume") && idx + 1 < tokens.size -> { volumes.add(tokens[idx + 1]); idx += 2 }
            tok.startsWith("-v=") || tok.startsWith("--volume=") -> { volumes.add(tok.substringAfter("=")); idx++ }
            (tok == "-e" || tok == "--env") && idx + 1 < tokens.size -> { envs.add(tokens[idx + 1]); idx += 2 }
            tok.startsWith("-e=") || tok.startsWith("--env=") -> { envs.add(tok.substringAfter("=")); idx++ }
            tok == "--restart" && idx + 1 < tokens.size -> { restart = tokens[idx + 1]; idx += 2 }
            tok.startsWith("--restart=") -> { restart = tok.substringAfter("="); idx++ }
            (tok == "--network" || tok == "--net") && idx + 1 < tokens.size -> { network = tokens[idx + 1]; idx += 2 }
            tok.startsWith("--network=") -> { network = tok.substringAfter("="); idx++ }
            tok.startsWith("-") -> {
                // Skip unknown flag with value if next token doesn't start with '-' and isn't the last image token
                idx += if (idx + 2 < tokens.size && !tokens[idx + 1].startsWith("-") && !tok.contains("=")) 2 else 1
            }
            else -> {
                image = tok
                break
            }
        }
    }

    val safeService = name.ifBlank {
        image.substringAfterLast("/").substringBefore(":").replace(Regex("[^a-zA-Z0-9._-]"), "-")
    }.ifBlank { "app" }
    val yaml = buildString {
        appendLine(
            buildComposeYamlFromForm(
                serviceName = safeService,
                image = image.ifBlank { "nginx:alpine" },
                portMapping = ports.joinToString("\n"),
                volumeMapping = volumes.joinToString("\n"),
                envLines = envs.joinToString("\n"),
                restartPolicy = restart
            ).trimEnd()
        )
        if (network.isNotBlank() && network != "host") {
            appendLine("    network_mode: $network")
        }
    }
    return safeService to yaml
}

internal fun isPresetInstalled(
    preset: StackPreset,
    installedServices: List<io.github.mgs1994.nodevigil.data.model.ServiceInfo>
): Boolean {
    val presetImageRepo = preset.image.substringBefore(":").substringAfterLast("/").lowercase()
    return installedServices.any { svc ->
        val n = svc.name.lowercase()
        val img = svc.image.lowercase()
        preset.id in n || presetImageRepo in img
    }
}

@Composable
private fun BentoFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    helperText: String? = null,
    singleLine: Boolean = true,
    monospace: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = StatusColors.textMuted
        )
        Surface(
            color = StatusColors.innerCardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, StatusColors.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                        color = StatusColors.textMuted.copy(alpha = 0.7f),
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        color = StatusColors.textPrimary,
                        fontSize = 13.sp,
                        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
                    ),
                    cursorBrush = SolidColor(StatusColors.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (helperText != null) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.labelSmall,
                color = StatusColors.textMuted,
                fontSize = 10.5.sp
            )
        }
    }
}

@Composable
fun DeployStackDialog(
    isDeploying: Boolean,
    usedHostPorts: Set<Int> = emptySet(),
    installedServices: List<io.github.mgs1994.nodevigil.data.model.ServiceInfo> = emptyList(),
    stackDeployEnabled: Boolean = true,
    initialProject: String = "",
    initialYaml: String? = null,
    onDeploy: (project: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copiedEnableCmd by remember { mutableStateOf(false) }
    var hideInstalledPresets by remember { mutableStateOf(true) }
    var presetSearch by remember { mutableStateOf("") }
    var presetCategory by remember { mutableStateOf("All") }
    var showYamlPreview by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(if (initialYaml != null) 2 else 0) } // 0 = Quick Form, 1 = Presets, 2 = YAML
    var stackName by remember { mutableStateOf(initialProject) }
    var imageName by remember { mutableStateOf("") }
    var portMapping by remember { mutableStateOf("") }
    var volumeMapping by remember { mutableStateOf("") }
    var envVars by remember { mutableStateOf("") }
    var restartPolicy by remember { mutableStateOf("unless-stopped") }
    var yamlContent by remember {
        mutableStateOf(
            initialYaml
                ?: "services:\n  app:\n    image: nginx:alpine\n    restart: unless-stopped\n    ports:\n      - \"8088:80\"\n"
        )
    }
    var showConfirm by remember { mutableStateOf(false) }

    val effectiveYaml = if (selectedTab == 2) {
        yamlContent
    } else {
        buildComposeYamlFromForm(
            serviceName = stackName,
            image = imageName,
            portMapping = portMapping,
            volumeMapping = volumeMapping,
            envLines = envVars,
            restartPolicy = restartPolicy
        )
    }

    val canDeploy = stackName.trim().matches(Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$")) &&
        (selectedTab == 2 && yamlContent.isNotBlank() || selectedTab == 0 && imageName.isNotBlank()) &&
        !isDeploying

    Dialog(
        onDismissRequest = { if (!isDeploying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = StatusColors.sheetBg,
            border = BorderStroke(1.dp, StatusColors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Deploy New Stack",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusColors.textPrimary
                        )
                        Text(
                            text = "Validated with docker compose config -q",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = StatusColors.textMuted
                        )
                    }
                    Surface(
                        color = StatusColors.pillBg,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, StatusColors.border),
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isDeploying, onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close",
                                tint = StatusColors.textSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                if (!stackDeployEnabled) {
                    Surface(
                        color = StatusColors.paused.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StatusColors.paused.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "⚠ Stack deployment is disabled on this agent",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusColors.paused
                            )
                            Text(
                                text = "Add ALLOW_STACK_DEPLOY=true to your agent.env and restart the agent.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusColors.textMuted
                            )
                            Text(
                                text = if (copiedEnableCmd) "✓ Copied Enable Command" else "Copy Enable Command",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = StatusColors.accent,
                                modifier = Modifier
                                    .clickable {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(
                                                "ENV_F=/etc/nodevigil/agent.env; SVC=nodevigil-agent; [ -f /etc/server-monitor/agent.env ] && ENV_F=/etc/server-monitor/agent.env && SVC=server-monitor-agent; printf '\\nALLOW_STACK_DEPLOY=true\\n' | sudo tee -a \"\$ENV_F\" && sudo systemctl restart \"\$SVC\""
                                            )
                                        )
                                        copiedEnableCmd = true
                                    }
                                    .padding(top = 2.dp)
                            )
                        }
                    }
                }

                // Full-width segmented tab bar
                Surface(
                    color = StatusColors.cardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf("Quick Form", "Presets", "YAML").forEachIndexed { idx, label ->
                            val active = selectedTab == idx
                            Surface(
                                color = if (active) StatusColors.accent.copy(alpha = 0.16f) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                                border = if (active) BorderStroke(1.dp, StatusColors.accent.copy(alpha = 0.45f)) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        if (idx == 2 && selectedTab == 0 && imageName.isNotBlank()) {
                                            yamlContent = buildComposeYamlFromForm(
                                                stackName, imageName, portMapping, volumeMapping, envVars, restartPolicy
                                            )
                                        }
                                        selectedTab = idx
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) StatusColors.accent else StatusColors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Grouped Bento form card
                            Surface(
                                color = StatusColors.cardBg,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, StatusColors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    BentoFieldRow(
                                        label = "Stack Name",
                                        value = stackName,
                                        onValueChange = { stackName = it },
                                        placeholder = "uptime-kuma"
                                    )
                                    BentoFieldRow(
                                        label = "Docker Image",
                                        value = imageName,
                                        onValueChange = { imageName = it },
                                        placeholder = "louislam/uptime-kuma:2"
                                    )
                                    BentoFieldRow(
                                        label = "Ports",
                                        value = portMapping,
                                        onValueChange = { portMapping = it },
                                        placeholder = "3001:3001",
                                        helperText = "ServerPort:AppPort",
                                        singleLine = false
                                    )
                                    val enteredPorts = remember(portMapping) { extractHostPortsFromMappings(portMapping) }
                                    val conflictingPorts = remember(enteredPorts, usedHostPorts) {
                                        enteredPorts.filter { it in usedHostPorts }
                                    }
                                    if (enteredPorts.isNotEmpty() && usedHostPorts.isNotEmpty()) {
                                        if (conflictingPorts.isNotEmpty()) {
                                            val firstConflict = conflictingPorts.first()
                                            val suggested = findNextFreePort(firstConflict + 1, usedHostPorts)
                                            Surface(
                                                color = StatusColors.paused.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "⚠ Port $firstConflict already in use",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = StatusColors.paused,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = "Use $suggested",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = StatusColors.accent,
                                                        modifier = Modifier
                                                            .clickable {
                                                                portMapping = portMapping.replaceFirst("$firstConflict:", "$suggested:")
                                                            }
                                                            .padding(start = 8.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "✓ Port ${enteredPorts.joinToString(", ")} available",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusColors.running
                                            )
                                        }
                                    }
                                    BentoFieldRow(
                                        label = "Volumes",
                                        value = volumeMapping,
                                        onValueChange = { volumeMapping = it },
                                        placeholder = "./data:/app/data",
                                        singleLine = false
                                    )
                                    BentoFieldRow(
                                        label = "Environment",
                                        value = envVars,
                                        onValueChange = { envVars = it },
                                        placeholder = "KEY=VALUE per line",
                                        singleLine = false
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            "+ TZ=UTC" to {
                                                if (!envVars.contains("TZ=")) {
                                                    envVars = if (envVars.isBlank()) "TZ=UTC" else "$envVars\nTZ=UTC"
                                                }
                                            },
                                            "+ PUID/PGID" to {
                                                if (!envVars.contains("PUID=")) {
                                                    envVars = if (envVars.isBlank()) "PUID=1000\nPGID=1000" else "$envVars\nPUID=1000\nPGID=1000"
                                                }
                                            },
                                            (if (showYamlPreview) "Hide YAML" else "Preview YAML") to {
                                                showYamlPreview = !showYamlPreview
                                            }
                                        ).forEach { (chipLabel, action) ->
                                            Surface(
                                                color = StatusColors.pillBg,
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, StatusColors.border),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable(onClick = action)
                                            ) {
                                                Text(
                                                    text = chipLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = StatusColors.textSecondary,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (showYamlPreview) {
                                        Surface(
                                            color = StatusColors.terminalBg,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, StatusColors.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = effectiveYaml,
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                                fontFamily = FontFamily.Monospace,
                                                color = Color(0xFFE2E8F0),
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Restart policy segmented row
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    text = "Restart Policy",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.textMuted
                                )
                                Surface(
                                    color = StatusColors.cardBg,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, StatusColors.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        listOf("unless-stopped", "always", "on-failure").forEach { policy ->
                                            val active = restartPolicy == policy
                                            Surface(
                                                color = if (active) StatusColors.pillBg else Color.Transparent,
                                                shape = RoundedCornerShape(9.dp),
                                                border = if (active) BorderStroke(1.dp, StatusColors.border) else null,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .clickable { restartPolicy = policy }
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(vertical = 7.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = policy,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (active) StatusColors.textPrimary else StatusColors.textMuted,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = StatusColors.cardBg,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, StatusColors.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        tint = StatusColors.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (presetSearch.isEmpty()) {
                                            Text(
                                                "Search ${HOMELAB_PRESETS.size} presets...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = StatusColors.textMuted
                                            )
                                        }
                                        BasicTextField(
                                            value = presetSearch,
                                            onValueChange = { presetSearch = it },
                                            singleLine = true,
                                            textStyle = TextStyle(color = StatusColors.textPrimary, fontSize = 13.sp),
                                            cursorBrush = SolidColor(StatusColors.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("All", "Monitoring", "Network", "Media", "Productivity").forEach { cat ->
                                    val active = presetCategory == cat
                                    Surface(
                                        color = if (active) StatusColors.accent.copy(alpha = 0.16f) else StatusColors.cardBg,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, if (active) StatusColors.accent.copy(alpha = 0.45f) else StatusColors.border),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { presetCategory = cat }
                                    ) {
                                        Text(
                                            text = cat,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) StatusColors.accent else StatusColors.textMuted,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            val installedCount = remember(installedServices) {
                                HOMELAB_PRESETS.count { isPresetInstalled(it, installedServices) }
                            }
                            if (installedCount > 0) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$installedCount preset(s) already running",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusColors.textMuted
                                    )
                                    Text(
                                        text = if (hideInstalledPresets) "Show installed" else "Hide installed",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = StatusColors.accent,
                                        modifier = Modifier.clickable { hideInstalledPresets = !hideInstalledPresets }
                                    )
                                }
                            }
                            val query = presetSearch.trim().lowercase()
                            val visiblePresets = HOMELAB_PRESETS.filter { preset ->
                                (!hideInstalledPresets || !isPresetInstalled(preset, installedServices)) &&
                                    (presetCategory == "All" || preset.category == presetCategory) &&
                                    (query.isEmpty() || preset.title.lowercase().contains(query) || preset.subtitle.lowercase().contains(query))
                            }
                            if (visiblePresets.isEmpty()) {
                                Text(
                                    text = "All built-in presets are already installed! Tap \"Show installed\" or use Quick Form / YAML.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusColors.textMuted
                                )
                            } else {
                                Surface(
                                    color = StatusColors.cardBg,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, StatusColors.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        visiblePresets.forEachIndexed { idx, preset ->
                                            if (idx > 0) HorizontalDivider(color = StatusColors.hairline)
                                            val alreadyInstalled = isPresetInstalled(preset, installedServices)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            preset.title,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = StatusColors.textPrimary
                                                        )
                                                        if (alreadyInstalled) {
                                                            Text(
                                                                text = "✓ Installed",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = StatusColors.running
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        preset.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = StatusColors.textMuted
                                                    )
                                                    Text(
                                                        "${preset.image} • ${preset.port}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = StatusColors.accent,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Surface(
                                                    color = StatusColors.pillBg,
                                                    shape = RoundedCornerShape(50),
                                                    border = BorderStroke(1.dp, StatusColors.border),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .clickable {
                                                            stackName = preset.id
                                                            imageName = preset.image
                                                            portMapping = preset.port
                                                            volumeMapping = preset.volume
                                                            envVars = preset.env
                                                            restartPolicy = "unless-stopped"
                                                            yamlContent = buildComposeYamlFromForm(
                                                                preset.id,
                                                                preset.image,
                                                                preset.port,
                                                                preset.volume,
                                                                preset.env,
                                                                "unless-stopped"
                                                            )
                                                            selectedTab = 0
                                                        }
                                                ) {
                                                    Text(
                                                        text = "Use",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = StatusColors.accent,
                                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        var showDockerRunBox by remember { mutableStateOf(false) }
                        var dockerRunInput by remember { mutableStateOf("") }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BentoFieldRow(
                                label = "Stack Name",
                                value = stackName,
                                onValueChange = { stackName = it },
                                placeholder = "uptime-kuma"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "compose.yaml",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = StatusColors.textMuted
                                )
                                Text(
                                    text = if (showDockerRunBox) "Hide Converter" else "From docker run",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusColors.accent,
                                    modifier = Modifier.clickable { showDockerRunBox = !showDockerRunBox }
                                )
                            }
                            if (showDockerRunBox) {
                                BentoFieldRow(
                                    label = "docker run command",
                                    value = dockerRunInput,
                                    onValueChange = { dockerRunInput = it },
                                    placeholder = "docker run -d --name app -p 8088:80 nginx:alpine",
                                    singleLine = false
                                )
                                OutlinedButton(
                                    onClick = {
                                        val (parsedName, parsedYaml) = parseDockerRunToCompose(dockerRunInput)
                                        if (stackName.isBlank()) stackName = parsedName
                                        yamlContent = parsedYaml
                                        showDockerRunBox = false
                                    },
                                    enabled = dockerRunInput.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Convert to compose.yaml")
                                }
                            }
                            Surface(
                                color = StatusColors.terminalBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, StatusColors.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                BasicTextField(
                                    value = yamlContent,
                                    onValueChange = { yamlContent = it },
                                    textStyle = TextStyle(
                                        color = Color(0xFFE2E8F0),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    ),
                                    cursorBrush = SolidColor(StatusColors.accent),
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                )
                            }
                        }
                    }
                }

                // Primary CTA button
                Surface(
                    color = if (canDeploy) StatusColors.accent else StatusColors.pillBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = canDeploy) { showConfirm = true }
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isDeploying) "Deploying..." else "Validate & Deploy Stack",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (canDeploy) Color(0xFF002438) else StatusColors.textMuted
                        )
                    }
                }
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Deploy Stack \"${stackName.trim()}\"?") },
            text = {
                Text(
                    "The agent will check security policy, validate syntax with `docker compose config -q`, save `compose.yaml` under its stacks directory, and run `docker compose up -d`.\n\nRequires `ALLOW_STACK_DEPLOY=true` on the server agent."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    onDeploy(stackName.trim(), effectiveYaml)
                }) {
                    Text("Deploy")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
