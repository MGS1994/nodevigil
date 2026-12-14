package io.github.mgs1994.nodevigil.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeployStackYamlTest {
    @Test
    fun buildComposeYamlFromForm_generatesValidCompose() {
        val yaml = buildComposeYamlFromForm(
            serviceName = "uptime-kuma",
            image = "louislam/uptime-kuma:2",
            portMapping = "3001:3001",
            volumeMapping = "./data:/app/data",
            envLines = "TZ=UTC",
            restartPolicy = "unless-stopped"
        )
        assertTrue(yaml.contains("services:"))
        assertTrue(yaml.contains("  uptime-kuma:"))
        assertTrue(yaml.contains("    image: louislam/uptime-kuma:2"))
        assertTrue(yaml.contains("    restart: unless-stopped"))
        assertTrue(yaml.contains("      - \"3001:3001\""))
        assertTrue(yaml.contains("      - \"./data:/app/data\""))
        assertTrue(yaml.contains("      - \"TZ=UTC\""))
    }

    @Test
    fun portConflictHelpers_extractAndSuggestFreePort() {
        val ports = extractHostPortsFromMappings("8080:80\n127.0.0.1:3001:3001/tcp")
        assertEquals(listOf(8080, 3001), ports)
        assertEquals(8082, findNextFreePort(8080, setOf(8080, 8081, 3001)))
    }

    @Test
    fun formatServiceDisplayName_capitalizesBrandsAndCustomNames() {
        assertEquals("Sonarr", formatServiceDisplayName("sonarr"))
        assertEquals("Jellyfin", formatServiceDisplayName("jellyfin"))
        assertEquals("Uptime Kuma", formatServiceDisplayName("uptime-kuma"))
        assertEquals("Pi-hole", formatServiceDisplayName("pihole"))
        assertEquals("qBittorrent", formatServiceDisplayName("qbittorrent"))
        assertEquals("My Custom App", formatServiceDisplayName("my-custom-app"))
    }

    @Test
    fun isPresetInstalled_matchesRunningServiceByNameOrImage() {
        val services = listOf(
            io.github.mgs1994.nodevigil.data.model.ServiceInfo(
                id = "jellyfin",
                name = "jellyfin",
                description = "",
                image = "lscr.io/linuxserver/jellyfin:latest",
                portsSummary = "",
                status = io.github.mgs1994.nodevigil.data.model.ServiceStatus.RUNNING,
                currentVersion = "latest",
                availableUpdateVersion = null,
                port = 8096,
                pid = 1,
                cpuPercent = 0f,
                memoryMb = 0,
                uptime = ""
            )
        )
        val jellyfinPreset = StackPreset("jellyfin", "Jellyfin", "", "lscr.io/linuxserver/jellyfin:latest", "8096:8096", "./config:/config")
        val nginxPreset = StackPreset("nginx", "Nginx", "", "nginx:alpine", "8088:80", "./html:/usr/share/nginx/html:ro")
        assertTrue(isPresetInstalled(jellyfinPreset, services))
        org.junit.Assert.assertFalse(isPresetInstalled(nginxPreset, services))
    }

    @Test
    fun parseDockerRunToCompose_extractsNamePortsVolumesAndEnv() {
        val cmd = """
            docker run -d \
              --name uptime-kuma \
              -p 3001:3001 \
              -v ./data:/app/data \
              -e TZ=UTC \
              --restart unless-stopped \
              louislam/uptime-kuma:2
        """.trimIndent()
        val (name, yaml) = parseDockerRunToCompose(cmd)
        assertEquals("uptime-kuma", name)
        assertTrue(yaml.contains("image: louislam/uptime-kuma:2"))
        assertTrue(yaml.contains("\"3001:3001\""))
        assertTrue(yaml.contains("./data:/app/data"))
        assertTrue(yaml.contains("\"TZ=UTC\""))
        assertTrue(yaml.contains("restart: unless-stopped"))
    }

    @Test
    fun formatVersionLabel_avoidsUglyVPrefixesOnNonNumericTags() {
        assertEquals("New image", formatVersionLabel("vnew-image"))
        assertEquals("New image", formatVersionLabel("new-image"))
        assertEquals("latest", formatVersionLabel("vlatest"))
        assertEquals("latest", formatVersionLabel("latest"))
        assertEquals("v12.4ubu2604", formatVersionLabel("12.4ubu2604"))
        assertEquals("v2026.05.0", formatVersionLabel("v2026.05.0"))
        assertEquals("edge", formatVersionLabel("edge"))
    }

    @Test
    fun stripAnsiCodes_removesTerminalEscapeSequences() {
        val raw = "\u001B[36m2026-12-10T22:56:40Z\u001B[0m [\u001B[32mINFO\u001B[0m] Ready"
        assertEquals("2026-12-10T22:56:40Z [INFO] Ready", stripAnsiCodes(raw))
    }

    @Test
    fun explainExitCode_and_expandedPresetsAndBrands() {
        assertTrue(explainExitCode(137, oomKilled = true)!!.contains("Out of Memory"))
        assertTrue(explainExitCode(127)!!.contains("not found"))
        assertEquals(null, explainExitCode(0))
        assertTrue(HOMELAB_PRESETS.size >= 20)
        assertEquals("Paperless-ngx", formatServiceDisplayName("paperless-ngx"))
        assertEquals("Stirling-PDF", formatServiceDisplayName("stirling-pdf"))
        assertEquals("AdGuard Home", formatServiceDisplayName("adguardhome"))
    }
}
