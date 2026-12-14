package io.github.mgs1994.nodevigil.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val KNOWN_BRAND_NAMES = mapOf(
    "sonarr" to "Sonarr",
    "radarr" to "Radarr",
    "prowlarr" to "Prowlarr",
    "lidarr" to "Lidarr",
    "bazarr" to "Bazarr",
    "readarr" to "Readarr",
    "jellyfin" to "Jellyfin",
    "plex" to "Plex",
    "emby" to "Emby",
    "qbittorrent" to "qBittorrent",
    "transmission" to "Transmission",
    "deluge" to "Deluge",
    "pihole" to "Pi-hole",
    "pi-hole" to "Pi-hole",
    "adguard" to "AdGuard",
    "adguardhome" to "AdGuard Home",
    "uptime-kuma" to "Uptime Kuma",
    "uptime_kuma" to "Uptime Kuma",
    "vaultwarden" to "Vaultwarden",
    "mariadb" to "MariaDB",
    "postgres" to "PostgreSQL",
    "postgresql" to "PostgreSQL",
    "mysql" to "MySQL",
    "redis" to "Redis",
    "nginx" to "Nginx",
    "traefik" to "Traefik",
    "caddy" to "Caddy",
    "portainer" to "Portainer",
    "homeassistant" to "Home Assistant",
    "home-assistant" to "Home Assistant",
    "immich" to "Immich",
    "nextcloud" to "Nextcloud",
    "grafana" to "Grafana",
    "prometheus" to "Prometheus",
    "tailscale" to "Tailscale",
    "wireguard" to "WireGuard",
    "syncthing" to "Syncthing",
    "overseerr" to "Overseerr",
    "jellyseerr" to "Jellyseerr",
    "tautulli" to "Tautulli",
    "sabnzbd" to "SABnzbd",
    "nzbget" to "NZBGet",
    "homepage" to "Homepage",
    "homarr" to "Homarr",
    "heimdall" to "Heimdall",
    "dozzle" to "Dozzle",
    "filebrowser" to "FileBrowser",
    "paperless" to "Paperless-ngx",
    "paperless-ngx" to "Paperless-ngx",
    "stirling-pdf" to "Stirling-PDF",
    "it-tools" to "IT-Tools",
    "audiobookshelf" to "Audiobookshelf",
    "navidrome" to "Navidrome",
    "freshrss" to "FreshRSS",
    "actual" to "Actual Budget",
    "actual-budget" to "Actual Budget",
    "authentik" to "Authentik",
    "authelia" to "Authelia",
    "watchtower" to "Watchtower",
    "wg-easy" to "WireGuard Easy",
    "nginx-proxy-manager" to "Nginx Proxy Manager"
)

fun formatServiceDisplayName(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return "Unknown"
    val lower = trimmed.lowercase()
    KNOWN_BRAND_NAMES[lower]?.let { return it }

    return trimmed
        .split('-', '_')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part ->
            val partLower = part.lowercase()
            KNOWN_BRAND_NAMES[partLower]
                ?: partLower.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
        }
        .ifBlank { trimmed }
}

fun formatVersionLabel(raw: String?): String {
    val cleaned = raw?.trim().orEmpty()
    if (cleaned.isEmpty()) return "latest"
    val lower = cleaned.lowercase()
    if (lower == "new-image" || lower == "vnew-image") return "New image"
    if (lower == "latest" || lower == "vlatest") return "latest"
    val stripped = cleaned.removePrefix("v").removePrefix("V")
    return if (stripped.firstOrNull()?.isDigit() == true) "v$stripped" else cleaned
}

private val ANSI_ESCAPE_REGEX = Regex("""\u001B\[[0-9;]*[A-Za-z]""")

fun stripAnsiCodes(text: String): String = ANSI_ESCAPE_REGEX.replace(text, "")

fun explainExitCode(exitCode: Int?, oomKilled: Boolean = false): String? {
    if (oomKilled) return "Out of Memory (137) — increase RAM limit"
    return when (exitCode) {
        null, 0 -> null
        1 -> "App startup/runtime error (1) — check Logs"
        2 -> "Misuse of shell/command (2)"
        126 -> "Permission denied / not executable (126)"
        127 -> "Command or binary not found (127)"
        130 -> "Interrupted (SIGINT / 130)"
        137 -> "Force killed / possible OOM (137)"
        139 -> "Segmentation fault (SIGSEGV / 139)"
        143 -> "Stopped gracefully (SIGTERM / 143)"
        else -> "Exited with code $exitCode"
    }
}

private enum class ServiceBrand {
    JELLYFIN, SONARR, RADARR, PROWLARR, PIHOLE, QBITTORRENT,
    NGINX, MARIADB, REDIS, UPTIME_KUMA, VAULTWARDEN, PORTAINER, GENERIC
}

@Composable
fun ServiceBrandBadge(
    serviceName: String,
    image: String,
    statusColor: Color,
    modifier: Modifier = Modifier
) {
    val (brand, accentColor, fallbackText) = remember(serviceName, image) {
        val key = "${serviceName.lowercase()} ${image.lowercase()}"
        when {
            "jellyfin" in key -> Triple(ServiceBrand.JELLYFIN, Color(0xFF8B5CF6), "JF")
            "plex" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFE5A00D), "PX")
            "emby" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF52B54B), "EM")
            "sonarr" in key -> Triple(ServiceBrand.SONARR, Color(0xFF0EA5E9), "SN")
            "radarr" in key -> Triple(ServiceBrand.RADARR, Color(0xFFF59E0B), "RD")
            "lidarr" in key -> Triple(ServiceBrand.SONARR, Color(0xFF22C55E), "LD")
            "bazarr" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFA855F7), "BZ")
            "prowlarr" in key -> Triple(ServiceBrand.PROWLARR, Color(0xFFF97316), "PR")
            "overseerr" in key || "jellyseerr" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF6366F1), "OS")
            "pihole" in key || "pi-hole" in key -> Triple(ServiceBrand.PIHOLE, Color(0xFFEF4444), "PH")
            "adguard" in key -> Triple(ServiceBrand.PIHOLE, Color(0xFF10B981), "AG")
            "qbittorrent" in key -> Triple(ServiceBrand.QBITTORRENT, Color(0xFF3B82F6), "QB")
            "transmission" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFDC2626), "TR")
            "sabnzbd" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFFBBF24), "SB")
            "nginx-proxy" in key || "npm" in key -> Triple(ServiceBrand.NGINX, Color(0xFF06B6D4), "NP")
            "nginx" in key -> Triple(ServiceBrand.NGINX, Color(0xFF10B981), "NX")
            "traefik" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF0284C7), "TF")
            "caddy" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF16A34A), "CD")
            "mariadb" in key || "mysql" in key || "postgres" in key -> Triple(ServiceBrand.MARIADB, Color(0xFFF59E0B), "DB")
            "redis" in key -> Triple(ServiceBrand.REDIS, Color(0xFFDC2626), "RD")
            "uptime" in key -> Triple(ServiceBrand.UPTIME_KUMA, Color(0xFF22C55E), "UK")
            "vaultwarden" in key -> Triple(ServiceBrand.VAULTWARDEN, Color(0xFF6366F1), "VW")
            "portainer" in key -> Triple(ServiceBrand.PORTAINER, Color(0xFF06B6D4), "PT")
            "dozzle" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF38BDF8), "DZ")
            "homepage" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF0EA5E9), "HP")
            "homarr" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFEC4899), "HM")
            "immich" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF4F46E5), "IM")
            "nextcloud" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF0082C9), "NC")
            "filebrowser" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF3B82F6), "FB")
            "paperless" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF17A34A), "PL")
            "homeassistant" in key || "home-assistant" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF03A9F4), "HA")
            "audiobookshelf" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFD97706), "AB")
            "navidrome" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF2563EB), "ND")
            "stirling" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFE11D48), "SP")
            "it-tools" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF10B981), "IT")
            "freshrss" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF0284C7), "FR")
            "actual" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF8B5CF6), "AC")
            "grafana" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFF97316), "GF")
            "prometheus" in key -> Triple(ServiceBrand.GENERIC, Color(0xFFEF4444), "PM")
            "authentik" in key || "authelia" in key -> Triple(ServiceBrand.VAULTWARDEN, Color(0xFFFB923C), "AU")
            "wireguard" in key || "wg-easy" in key -> Triple(ServiceBrand.GENERIC, Color(0xFF881337), "WG")
            "watchtower" in key -> Triple(ServiceBrand.PORTAINER, Color(0xFF38BDF8), "WT")
            else -> Triple(ServiceBrand.GENERIC, Color(0xFF64748B), serviceName.take(2).uppercase())
        }
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.16f))
            .border(2.dp, statusColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (brand == ServiceBrand.GENERIC) {
            Text(
                text = fallbackText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(9.dp)
            ) {
                val w = size.width
                val h = size.height
                val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (brand) {
                    ServiceBrand.JELLYFIN -> {
                        // Outer prism triangle + inner cut
                        val outer = Path().apply {
                            moveTo(w * 0.5f, h * 0.08f)
                            lineTo(w * 0.92f, h * 0.85f)
                            lineTo(w * 0.08f, h * 0.85f)
                            close()
                        }
                        drawPath(outer, color = accentColor, style = stroke)
                        val inner = Path().apply {
                            moveTo(w * 0.5f, h * 0.40f)
                            lineTo(w * 0.68f, h * 0.72f)
                            lineTo(w * 0.32f, h * 0.72f)
                            close()
                        }
                        drawPath(inner, color = accentColor)
                    }
                    ServiceBrand.SONARR -> {
                        // Concentric TV/radar arcs + center dot
                        drawCircle(accentColor, radius = w * 0.12f, center = Offset(w * 0.28f, h * 0.72f))
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(w * 0.0f, h * 0.34f),
                            size = Size(w * 0.66f, h * 0.66f),
                            style = stroke
                        )
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(-w * 0.18f, h * 0.12f),
                            size = Size(w * 1.05f, h * 1.05f),
                            style = stroke
                        )
                    }
                    ServiceBrand.RADARR -> {
                        drawCircle(accentColor, radius = w * 0.38f, style = stroke)
                        drawCircle(accentColor, radius = w * 0.10f, center = Offset(w * 0.5f, h * 0.32f))
                        drawCircle(accentColor, radius = w * 0.10f, center = Offset(w * 0.34f, h * 0.62f))
                        drawCircle(accentColor, radius = w * 0.10f, center = Offset(w * 0.66f, h * 0.62f))
                    }
                    ServiceBrand.PROWLARR -> {
                        val flame = Path().apply {
                            moveTo(w * 0.52f, h * 0.08f)
                            quadraticTo(w * 0.88f, h * 0.45f, w * 0.74f, h * 0.82f)
                            quadraticTo(w * 0.50f, h * 0.96f, w * 0.26f, h * 0.82f)
                            quadraticTo(w * 0.14f, h * 0.52f, w * 0.52f, h * 0.08f)
                            close()
                        }
                        drawPath(flame, color = accentColor, style = stroke)
                        drawCircle(accentColor, radius = w * 0.13f, center = Offset(w * 0.5f, h * 0.64f))
                    }
                    ServiceBrand.PIHOLE -> {
                        val shield = Path().apply {
                            moveTo(w * 0.5f, h * 0.08f)
                            lineTo(w * 0.86f, h * 0.26f)
                            lineTo(w * 0.80f, h * 0.68f)
                            lineTo(w * 0.5f, h * 0.94f)
                            lineTo(w * 0.20f, h * 0.68f)
                            lineTo(w * 0.14f, h * 0.26f)
                            close()
                        }
                        drawPath(shield, color = accentColor, style = stroke)
                        drawCircle(accentColor, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.50f))
                    }
                    ServiceBrand.QBITTORRENT -> {
                        drawCircle(accentColor, radius = w * 0.24f, center = Offset(w * 0.36f, h * 0.52f), style = stroke)
                        drawLine(accentColor, Offset(w * 0.60f, h * 0.30f), Offset(w * 0.60f, h * 0.86f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                        drawLine(accentColor, Offset(w * 0.60f, h * 0.58f), Offset(w * 0.84f, h * 0.58f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                    }
                    ServiceBrand.NGINX -> {
                        val nPath = Path().apply {
                            moveTo(w * 0.22f, h * 0.82f)
                            lineTo(w * 0.22f, h * 0.18f)
                            lineTo(w * 0.78f, h * 0.82f)
                            lineTo(w * 0.78f, h * 0.18f)
                        }
                        drawPath(nPath, color = accentColor, style = stroke)
                    }
                    ServiceBrand.MARIADB -> {
                        // Database cylinder
                        drawOval(accentColor, topLeft = Offset(w * 0.16f, h * 0.12f), size = Size(w * 0.68f, h * 0.24f), style = stroke)
                        drawLine(accentColor, Offset(w * 0.16f, h * 0.24f), Offset(w * 0.16f, h * 0.76f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                        drawLine(accentColor, Offset(w * 0.84f, h * 0.24f), Offset(w * 0.84f, h * 0.76f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                        drawArc(accentColor, 0f, 180f, false, topLeft = Offset(w * 0.16f, h * 0.64f), size = Size(w * 0.68f, h * 0.24f), style = stroke)
                    }
                    ServiceBrand.REDIS -> {
                        val d1 = Path().apply {
                            moveTo(w * 0.5f, h * 0.12f)
                            lineTo(w * 0.88f, h * 0.38f)
                            lineTo(w * 0.5f, h * 0.64f)
                            lineTo(w * 0.12f, h * 0.38f)
                            close()
                        }
                        drawPath(d1, color = accentColor, style = stroke)
                        drawLine(accentColor, Offset(w * 0.18f, h * 0.66f), Offset(w * 0.5f, h * 0.88f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                        drawLine(accentColor, Offset(w * 0.82f, h * 0.66f), Offset(w * 0.5f, h * 0.88f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                    }
                    ServiceBrand.UPTIME_KUMA -> {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(w * 0.10f, h * 0.14f),
                            size = Size(w * 0.80f, h * 0.72f),
                            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
                            style = stroke
                        )
                        val pulse = Path().apply {
                            moveTo(w * 0.22f, h * 0.55f)
                            lineTo(w * 0.38f, h * 0.55f)
                            lineTo(w * 0.48f, h * 0.32f)
                            lineTo(w * 0.58f, h * 0.68f)
                            lineTo(w * 0.66f, h * 0.50f)
                            lineTo(w * 0.78f, h * 0.50f)
                        }
                        drawPath(pulse, color = accentColor, style = stroke)
                    }
                    ServiceBrand.VAULTWARDEN -> {
                        val shield = Path().apply {
                            moveTo(w * 0.5f, h * 0.10f)
                            lineTo(w * 0.86f, h * 0.26f)
                            lineTo(w * 0.78f, h * 0.70f)
                            lineTo(w * 0.5f, h * 0.92f)
                            lineTo(w * 0.22f, h * 0.70f)
                            lineTo(w * 0.14f, h * 0.26f)
                            close()
                        }
                        drawPath(shield, color = accentColor, style = stroke)
                        drawLine(accentColor, Offset(w * 0.36f, h * 0.38f), Offset(w * 0.50f, h * 0.68f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                        drawLine(accentColor, Offset(w * 0.64f, h * 0.38f), Offset(w * 0.50f, h * 0.68f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                    }
                    ServiceBrand.PORTAINER -> {
                        drawRoundRect(accentColor, Offset(w * 0.14f, h * 0.52f), Size(w * 0.30f, h * 0.26f), CornerRadius(4f, 4f), style = stroke)
                        drawRoundRect(accentColor, Offset(w * 0.54f, h * 0.52f), Size(w * 0.30f, h * 0.26f), CornerRadius(4f, 4f), style = stroke)
                        drawRoundRect(accentColor, Offset(w * 0.34f, h * 0.20f), Size(w * 0.30f, h * 0.26f), CornerRadius(4f, 4f), style = stroke)
                    }
                    ServiceBrand.GENERIC -> Unit
                }
            }
        }
    }
}
