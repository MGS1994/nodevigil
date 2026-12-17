package io.github.mgs1994.nodevigil.data.repository

import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotJsonParserTest {
    @Test
    fun parseSnapshot_parsesServerDisksPortsAndServices() {
        val root = JSONObject().apply {
            put("server", JSONObject().apply {
                put("name", "homelab")
                put("host", "192.168.1.7")
                put("osInfo", "Debian 12")
                put("uptime", "5d 2h")
                put("health", "DEGRADED")
                put("cpuUsagePercent", 42.5)
                put("cpuCores", 4)
                put("memoryUsedGb", 4.0)
                put("memoryTotalGb", 16.0)
                put("diskUsedGb", 100.0)
                put("diskTotalGb", 250.0)
                put("diskFreeGb", 150.0)
                put("agentVersion", "4.2.0")
                put("stackDeployEnabled", true)
                put("usedHostPorts", JSONArray(listOf(8085, 8096, 99999)))
                put("disks", JSONArray().put(JSONObject().apply {
                    put("mountPoint", "/")
                    put("filesystem", "/dev/nvme0n1p1")
                    put("usedGb", 100.0)
                    put("totalGb", 250.0)
                    put("freeGb", 150.0)
                    put("isLocal", true)
                }))
            })
            put("services", JSONArray().put(JSONObject().apply {
                put("id", "jellyfin")
                put("name", "Jellyfin")
                put("image", "linuxserver/jellyfin:latest")
                put("status", "RUNNING")
                put("currentVersion", "10.9.11")
                put("availableUpdateVersion", "new-image")
                put("oomKilled", false)
                put("exitCode", 0)
                put("composeProject", "media")
                put("dependsOn", JSONArray(listOf("mariadb", "")))
            }))
        }

        val snap = SnapshotJsonParser.parseSnapshot(
            root = root,
            baseUrl = "http://192.168.1.7:8085",
            activeBaseUrl = "https://192.168.1.7:8085"
        )

        assertEquals("homelab", snap.server.name)
        assertEquals(ServerHealth.DEGRADED, snap.server.health)
        assertEquals("4.2.0", snap.server.agentVersion)
        assertTrue(snap.server.stackDeployEnabled)
        assertTrue(snap.server.tlsEnabled)
        assertEquals(listOf(8085, 8096), snap.server.usedHostPorts)
        assertEquals(1, snap.server.disks.size)

        assertEquals(1, snap.services.size)
        val svc = snap.services[0]
        assertEquals("jellyfin", svc.id)
        assertEquals(ServiceStatus.RUNNING, svc.status)
        assertEquals("new-image", svc.availableUpdateVersion)
        assertEquals("media", svc.composeProject)
        assertEquals(listOf("mariadb"), svc.dependsOn)
    }

    @Test
    fun parseService_handlesStoppedOomAndNullStrings() {
        val obj = JSONObject().apply {
            put("id", "worker")
            put("name", "Worker")
            put("status", "DEAD")
            put("oomKilled", true)
            put("exitCode", 137)
            put("availableUpdateVersion", "null")
            put("majorUpdateTag", "")
        }

        val svc = SnapshotJsonParser.parseService(obj)
        assertEquals(ServiceStatus.STOPPED, svc.status)
        assertTrue(svc.oomKilled)
        assertEquals(137, svc.exitCode)
        assertNull(svc.availableUpdateVersion)
        assertNull(svc.majorUpdateTag)
    }
}
