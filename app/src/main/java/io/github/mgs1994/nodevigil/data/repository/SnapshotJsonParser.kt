package io.github.mgs1994.nodevigil.data.repository

import io.github.mgs1994.nodevigil.data.model.DiskInfo
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import org.json.JSONArray
import org.json.JSONObject

internal object SnapshotJsonParser {
    fun parseSnapshot(root: JSONObject, baseUrl: String, activeBaseUrl: String): ServerSnapshot {
        val srv = root.optJSONObject("server") ?: root
        val dockerSummary = srv.optString("dockerDiskSummary", "")
            .takeIf { it.isNotBlank() && it != "null" }

        val disksArray = srv.optJSONArray("disks")
        val disks = buildList {
            if (disksArray != null) {
                for (i in 0 until disksArray.length()) {
                    val d = disksArray.optJSONObject(i) ?: continue
                    add(
                        DiskInfo(
                            mountPoint = d.optString("mountPoint", "/"),
                            filesystem = d.optString("filesystem", ""),
                            usedGb = d.optDouble("usedGb", 0.0).toFloat(),
                            totalGb = d.optDouble("totalGb", 0.0).toFloat(),
                            freeGb = d.optDouble("freeGb", 0.0).toFloat(),
                            isLocal = d.optBoolean("isLocal", true)
                        )
                    )
                }
            }
        }

        val agentVer = srv.optString("agentVersion", "")
            .takeIf { it.isNotBlank() && it != "null" }

        val serverStatus = ServerStatus(
            name = srv.optString("name", "Server"),
            host = srv.optString("host", baseUrl),
            osInfo = srv.optString("osInfo", srv.optString("os", "Linux")),
            uptime = srv.optString("uptime", "—"),
            health = parseHealth(srv.optString("health", "ONLINE")),
            cpuUsagePercent = srv.optDouble("cpuUsagePercent", srv.optDouble("cpu", 0.0)).toFloat(),
            cpuModel = srv.optString("cpuModel", ""),
            cpuCores = srv.optInt("cpuCores", 0),
            cpuArch = srv.optString("cpuArch", ""),
            cpuTempC = if (srv.has("cpuTempC") && !srv.isNull("cpuTempC")) srv.optDouble("cpuTempC").toFloat() else null,
            memoryUsedGb = srv.optDouble("memoryUsedGb", 0.0).toFloat(),
            memoryTotalGb = srv.optDouble("memoryTotalGb", 1.0).toFloat(),
            diskUsedGb = srv.optDouble("diskUsedGb", 0.0).toFloat(),
            diskTotalGb = srv.optDouble("diskTotalGb", 1.0).toFloat(),
            diskFreeGb = srv.optDouble("diskFreeGb", 0.0).toFloat(),
            disks = disks,
            networkInMbps = srv.optDouble("networkInMbps", 0.0).toFloat(),
            networkOutMbps = srv.optDouble("networkOutMbps", 0.0).toFloat(),
            dockerDiskSummary = dockerSummary,
            agentVersion = agentVer,
            readOnly = srv.optBoolean("readOnly", false),
            execDisabled = srv.optBoolean("execDisabled", false),
            execEnabled = srv.optBoolean("execEnabled", !srv.optBoolean("execDisabled", false)),
            stackDeployEnabled = srv.optBoolean("stackDeployEnabled", false),
            powerEnabled = srv.optBoolean("powerEnabled", false),
            tlsEnabled = srv.optBoolean("tlsEnabled", activeBaseUrl.startsWith("https://", ignoreCase = true)),
            osUpdatesCount = srv.optInt("osUpdatesCount", 0),
            rebootRequired = srv.optBoolean("rebootRequired", false),
            gpu = srv.optJSONObject("gpu")?.let { g ->
                val svcList = buildList {
                    val arr = g.optJSONArray("services")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val nm = obj.optString("name", "").trim()
                            if (nm.isEmpty()) continue
                            add(
                                io.github.mgs1994.nodevigil.data.model.GpuServiceUsage(
                                    name = nm,
                                    pid = if (obj.isNull("pid")) null else obj.optInt("pid"),
                                    memoryMb = if (obj.isNull("memoryMb")) null else obj.optDouble("memoryMb").toFloat(),
                                    engine = obj.optString("engine", ""),
                                    state = obj.optString("state", "active")
                                )
                            )
                        }
                    }
                }
                io.github.mgs1994.nodevigil.data.model.GpuInfo(
                    vendor = g.optString("vendor", ""),
                    name = g.optString("name", ""),
                    utilPercent = if (g.isNull("utilPercent")) null else g.optDouble("utilPercent").toFloat(),
                    memoryUsedMb = if (g.isNull("memoryUsedMb")) null else g.optDouble("memoryUsedMb").toFloat(),
                    memoryTotalMb = if (g.isNull("memoryTotalMb")) null else g.optDouble("memoryTotalMb").toFloat(),
                    tempC = if (g.isNull("tempC")) null else g.optDouble("tempC").toFloat(),
                    powerW = if (g.isNull("powerW")) null else g.optDouble("powerW").toFloat(),
                    services = svcList
                )
            },
            usedHostPorts = buildList {
                val arr = srv.optJSONArray("usedHostPorts")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optInt(i, -1)
                        if (p in 1..65535) add(p)
                    }
                }
            },
            lastUpdatedEpochMs = System.currentTimeMillis()
        )

        val servicesArray = root.optJSONArray("services") ?: JSONArray()
        val services = buildList {
            for (i in 0 until servicesArray.length()) {
                add(parseService(servicesArray.getJSONObject(i)))
            }
        }
        return ServerSnapshot(server = serverStatus, services = services)
    }

    fun parseService(obj: JSONObject): ServiceInfo {
        val logsArray = obj.optJSONArray("recentLogs") ?: obj.optJSONArray("logs")
        val logs = buildList {
            if (logsArray != null) {
                for (i in 0 until logsArray.length()) {
                    add(logsArray.optString(i))
                }
            }
        }
        val portVal = obj.optInt("port", -1).takeIf { it > 0 }
        val pidVal = obj.optInt("pid", -1).takeIf { it > 0 }
        val updateVer = obj.optString("availableUpdateVersion", "")
            .takeIf { it.isNotBlank() && it != "null" }
        val majorTag = obj.optString("majorUpdateTag", "")
            .takeIf { it.isNotBlank() && it != "null" }
        val majorVer = obj.optString("majorUpdateVersion", "")
            .takeIf { it.isNotBlank() && it != "null" }
        val healthNote = obj.optString("healthNote", "")
            .takeIf { it.isNotBlank() && it != "null" }
        val extraSummary = obj.optString("extraSummary", "")
            .takeIf { it.isNotBlank() && it != "null" }

        return ServiceInfo(
            id = obj.optString("id", obj.optString("name")),
            name = obj.optString("name", "unknown"),
            description = obj.optString("description", obj.optString("image", "")),
            image = obj.optString("image", ""),
            portsSummary = obj.optString("portsSummary", obj.optString("ports", "")),
            healthNote = healthNote,
            extraSummary = extraSummary,
            status = parseServiceStatus(obj.optString("status", "RUNNING")),
            currentVersion = obj.optString("currentVersion", obj.optString("version", "latest")),
            availableUpdateVersion = updateVer,
            majorUpdateTag = majorTag,
            majorUpdateVersion = majorVer,
            port = portVal,
            pid = pidVal,
            cpuPercent = obj.optDouble("cpuPercent", obj.optDouble("cpu", 0.0)).toFloat(),
            memoryMb = obj.optInt("memoryMb", 0),
            memoryLimitMb = obj.optInt("memoryLimitMb", 0),
            netInMbps = obj.optDouble("netInMbps", 0.0).toFloat(),
            netOutMbps = obj.optDouble("netOutMbps", 0.0).toFloat(),
            netSummary = obj.optString("netSummary", ""),
            oomKilled = obj.optBoolean("oomKilled", false),
            exitCode = obj.optInt("exitCode", 0),
            restartCount = obj.optInt("restartCount", 0),
            crashLoop = obj.optBoolean("crashLoop", false),
            composeProject = obj.optString("composeProject", "").takeIf { it.isNotBlank() && it != "null" },
            networkParent = obj.optString("networkParent", "").takeIf { it.isNotBlank() && it != "null" },
            dependsOn = buildList {
                val depArr = obj.optJSONArray("dependsOn")
                if (depArr != null) {
                    for (i in 0 until depArr.length()) {
                        val v = depArr.optString(i).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            },
            uptime = obj.optString("uptime", "—"),
            recentLogs = logs
        )
    }

    private fun parseHealth(raw: String): ServerHealth = when (raw.uppercase()) {
        "DEGRADED" -> ServerHealth.DEGRADED
        "OFFLINE" -> ServerHealth.OFFLINE
        else -> ServerHealth.ONLINE
    }

    private fun parseServiceStatus(raw: String): ServiceStatus = when (raw.uppercase()) {
        "PAUSED" -> ServiceStatus.PAUSED
        "STOPPED", "INACTIVE", "DEAD" -> ServiceStatus.STOPPED
        "UPDATING" -> ServiceStatus.UPDATING
        "ERROR", "FAILED" -> ServiceStatus.ERROR
        else -> ServiceStatus.RUNNING
    }
}
