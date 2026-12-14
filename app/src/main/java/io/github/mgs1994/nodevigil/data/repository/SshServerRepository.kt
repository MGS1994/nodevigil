package io.github.mgs1994.nodevigil.data.repository

import io.github.mgs1994.nodevigil.data.model.ContainerEnvVar
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.ContainerMount
import io.github.mgs1994.nodevigil.data.model.ContainerNetwork
import io.github.mgs1994.nodevigil.data.model.DiskInfo
import io.github.mgs1994.nodevigil.data.model.DockerImageInfo
import io.github.mgs1994.nodevigil.data.model.DockerNetworkInfo
import io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo
import io.github.mgs1994.nodevigil.data.model.DockerVolumeInfo
import io.github.mgs1994.nodevigil.data.model.ExecResult
import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.MetricsSample
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * Agentless SSH repository that talks directly to the Docker host over SSH (no server_agent.py needed).
 * Reuses a persistent pooled SSH Session per host/user to avoid repeated key-exchange CPU spikes.
 */
class SshServerRepository(
    private val config: ServerConfig,
    private val appContext: android.content.Context? = null
) : ServerRepository {

    companion object {
        private val sessionPool = ConcurrentHashMap<String, Session>()
        private val sessionLocks = ConcurrentHashMap<String, Any>()

        private fun lockFor(key: String): Any = sessionLocks.computeIfAbsent(key) { Any() }

        fun closeAllSessions() {
            sessionPool.values.forEach { runCatching { it.disconnect() } }
            sessionPool.clear()
        }
    }

    private fun poolKey(): String =
        "${config.sshUser.trim()}@${config.sshHost.trim()}:${config.sshPort}:${config.sshPrivateKey.hashCode()}:${config.sshPassword.hashCode()}"

    private fun getOrConnectSession(): Session {
        val key = poolKey()
        val existing = sessionPool[key]
        if (existing != null && existing.isConnected) {
            return existing
        }
        runCatching { existing?.disconnect() }
        val jsch = JSch()
        val privKey = config.sshPrivateKey.trim()
        if (privKey.isNotEmpty()) {
            val passphraseBytes = config.sshPassphrase.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
            jsch.addIdentity("homelab_key", privKey.toByteArray(Charsets.UTF_8), null, passphraseBytes)
        }
        val session = jsch.getSession(config.sshUser.trim(), config.sshHost.trim(), config.sshPort)
        if (config.sshPassword.isNotEmpty()) {
            session.setPassword(config.sshPassword)
        }
        session.setConfig(Properties().apply {
            put("StrictHostKeyChecking", "no")
            put(
                "PreferredAuthentications",
                if (privKey.isNotEmpty()) "publickey,password,keyboard-interactive" else "password,keyboard-interactive"
            )
        })
        session.serverAliveInterval = 30_000
        session.serverAliveCountMax = 2
        session.connect(10_000)
        val hostKey = session.hostKey
        if (appContext != null && hostKey != null) {
            try {
                SshHostKeyStore(appContext).verifyOrTrust(
                    "${config.sshHost.trim()}:${config.sshPort}",
                    hostKey.key.toByteArray(Charsets.UTF_8)
                )
            } catch (e: SshHostKeyMismatchException) {
                runCatching { session.disconnect() }
                throw e
            }
        }
        sessionPool[key] = session
        return session
    }

    private fun runSsh(command: String, timeoutMs: Int = 15_000): Pair<Int, String> {
        val key = poolKey()
        synchronized(lockFor(key)) {
            var session = getOrConnectSession()
            val channel = try {
                (session.openChannel("exec") as ChannelExec)
            } catch (_: Exception) {
                runCatching { session.disconnect() }
                sessionPool.remove(key)
                session = getOrConnectSession()
                (session.openChannel("exec") as ChannelExec)
            }
            channel.setCommand(command)
            channel.inputStream = null
            val out = ByteArrayOutputStream()
            val err = ByteArrayOutputStream()
            val stdout = channel.inputStream
            val stderr = channel.errStream
            channel.connect(timeoutMs)

            try {
                val buf = ByteArray(4096)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    while (stdout.available() > 0) {
                        val n = stdout.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    while (stderr.available() > 0) {
                        val n = stderr.read(buf)
                        if (n < 0) break
                        err.write(buf, 0, n)
                    }
                    if (channel.isClosed) break
                    Thread.sleep(40)
                }
                val code = channel.exitStatus
                val combined = (out.toString("UTF-8") + err.toString("UTF-8")).trim()
                return code to combined
            } finally {
                runCatching { channel.disconnect() }
            }
        }
    }

    override suspend fun fetchSnapshot(): Result<ServerSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val script = """
                echo "===HOST==="; hostname; uname -sr; nproc; uname -m
                echo "===UPTIME==="; cat /proc/uptime
                echo "===MEM==="; grep -E '^(MemTotal|MemAvailable|MemFree):' /proc/meminfo
                echo "===CPU==="; top -bn1 | grep -i 'Cpu(s)' | head -n1
                echo "===DF==="; df -B1 -x tmpfs -x devtmpfs -x overlay -x squashfs -x efivarfs
                echo "===PS==="; docker ps -a --format '{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'
                echo "===STATS==="; docker stats --no-stream --format '{{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.NetIO}}'
            """.trimIndent()
            val (code, output) = runSsh(script, timeoutMs = 20_000)
            if (code != 0 && output.isBlank()) {
                throw IllegalStateException("SSH command failed ($code)")
            }
            parseSshSnapshot(output)
        }
    }

    /**
     * Lightweight background health check that skips heavy `docker stats --no-stream` and `top -bn1`.
     * Uses `/proc/loadavg` + `nproc` for CPU load estimate, `/proc/meminfo`, `df`, and `docker ps -a`.
     */
    suspend fun fetchLightweightHealthSnapshot(): Result<ServerSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val script = """
                echo "===HOST==="; hostname; uname -sr; nproc; uname -m
                echo "===UPTIME==="; cat /proc/uptime
                echo "===MEM==="; grep -E '^(MemTotal|MemAvailable|MemFree):' /proc/meminfo
                echo "===LOAD==="; cat /proc/loadavg
                echo "===DF==="; df -B1 -x tmpfs -x devtmpfs -x overlay -x squashfs -x efivarfs
                echo "===PS==="; docker ps -a --format '{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'
            """.trimIndent()
            val (code, output) = runSsh(script, timeoutMs = 15_000)
            if (code != 0 && output.isBlank()) {
                throw IllegalStateException("SSH lightweight check failed ($code)")
            }
            val snap = parseSshSnapshot(output)
            val load1m = output.lineSequence()
                .dropWhile { it.trim() != "===LOAD===" }
                .drop(1)
                .firstOrNull()
                ?.trim()
                ?.split(" ")
                ?.firstOrNull()
                ?.toFloatOrNull() ?: 0f
            val cores = snap.server.cpuCores.coerceAtLeast(1)
            val estCpuPct = ((load1m / cores) * 100f).coerceIn(0f, 100f)
            snap.copy(server = snap.server.copy(cpuUsagePercent = estCpuPct))
        }
    }

    private fun parseSshSnapshot(raw: String): ServerSnapshot {
        val sections = mutableMapOf<String, MutableList<String>>()
        var current = ""
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
                current = trimmed.removeSurrounding("===")
                sections.putIfAbsent(current, mutableListOf())
            } else if (current.isNotEmpty() && trimmed.isNotEmpty()) {
                sections[current]?.add(line)
            }
        }

        val hostLines = sections["HOST"].orEmpty()
        val hostName = hostLines.getOrNull(0)?.trim().orEmpty().ifBlank { config.sshHost }
        val osInfo = hostLines.getOrNull(1)?.trim().orEmpty().ifBlank { "Linux" }
        val cpuCores = hostLines.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
        val cpuArch = hostLines.getOrNull(3)?.trim().orEmpty()

        val uptimeSecs = sections["UPTIME"]?.firstOrNull()?.trim()?.split(" ")?.firstOrNull()?.toDoubleOrNull()?.toInt() ?: 0
        val days = uptimeSecs / 86400
        val hours = (uptimeSecs % 86400) / 3600
        val mins = (uptimeSecs % 3600) / 60
        val uptimeStr = "${days}d ${hours.toString().padStart(2, '0')}h ${mins.toString().padStart(2, '0')}m"

        var memTotalKb = 1L
        var memAvailKb = 0L
        sections["MEM"].orEmpty().forEach { line ->
            val parts = line.split(":")
            if (parts.size == 2) {
                val kb = parts[1].trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
                when (parts[0].trim()) {
                    "MemTotal" -> memTotalKb = kb.coerceAtLeast(1L)
                    "MemAvailable" -> memAvailKb = kb
                    "MemFree" -> if (memAvailKb == 0L) memAvailKb = kb
                }
            }
        }
        val memTotalGb = (memTotalKb / (1024f * 1024f))
        val memUsedGb = ((memTotalKb - memAvailKb).coerceAtLeast(0L) / (1024f * 1024f))

        val cpuLine = sections["CPU"]?.firstOrNull().orEmpty()
        val idleMatch = Regex("([0-9.]+)\\s*id").find(cpuLine)
        val cpuPct = idleMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { (100f - it).coerceIn(0f, 100f) } ?: 0f

        val disks = buildList {
            sections["DF"].orEmpty().drop(1).forEach { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 6 && !cols[5].startsWith("/boot")) {
                    val totalGb = (cols[1].toLongOrNull() ?: 0L) / (1024f * 1024f * 1024f)
                    val usedGb = (cols[2].toLongOrNull() ?: 0L) / (1024f * 1024f * 1024f)
                    val freeGb = (cols[3].toLongOrNull() ?: 0L) / (1024f * 1024f * 1024f)
                    add(DiskInfo(cols[5], cols[0], usedGb, totalGb, freeGb, cols[0].startsWith("/dev/")))
                }
            }
        }
        val localDisks = disks.filter { it.isLocal }
        val diskUsed = (if (localDisks.isNotEmpty()) localDisks else disks).sumOf { it.usedGb.toDouble() }.toFloat()
        val diskTotal = (if (localDisks.isNotEmpty()) localDisks else disks).sumOf { it.totalGb.toDouble() }.toFloat().coerceAtLeast(1f)
        val diskFree = (if (localDisks.isNotEmpty()) localDisks else disks).sumOf { it.freeGb.toDouble() }.toFloat()

        val statsMap = mutableMapOf<String, Triple<Float, Int, String>>()
        sections["STATS"].orEmpty().forEach { line ->
            val p = line.split("\t")
            if (p.size >= 4) {
                val name = p[0].trim()
                val cpu = p[1].replace("%", "").trim().toFloatOrNull() ?: 0f
                val memMb = parseMemMb(p[2])
                val net = p[3].trim()
                statsMap[name] = Triple(cpu, memMb, net)
            }
        }

        val services = sections["PS"].orEmpty().mapNotNull { line ->
            val p = line.split("\t")
            if (p.size < 3) return@mapNotNull null
            val name = p[0].trim()
            val image = p[1].trim()
            val rawStatus = p[2].trim()
            val ports = p.getOrNull(3)?.trim().orEmpty()
            val tag = if (":" in image) image.substringAfterLast(":") else "latest"
            val st = statsMap[name]
            ServiceInfo(
                id = name,
                name = name,
                description = image,
                image = image,
                portsSummary = ports,
                status = parseStatus(rawStatus),
                currentVersion = tag,
                port = extractWebPort(ports),
                pid = null,
                cpuPercent = st?.first ?: 0f,
                memoryMb = st?.second ?: 0,
                netSummary = st?.third ?: "",
                uptime = rawStatus
            )
        }

        val serverStatus = ServerStatus(
            name = hostName,
            host = config.sshHost,
            osInfo = osInfo,
            uptime = uptimeStr,
            health = ServerHealth.ONLINE,
            cpuUsagePercent = cpuPct,
            cpuCores = cpuCores,
            cpuArch = cpuArch,
            memoryUsedGb = memUsedGb,
            memoryTotalGb = memTotalGb,
            diskUsedGb = diskUsed,
            diskTotalGb = diskTotal,
            diskFreeGb = diskFree,
            disks = disks,
            networkInMbps = 0f,
            networkOutMbps = 0f,
            lastUpdatedEpochMs = System.currentTimeMillis()
        )
        return ServerSnapshot(server = serverStatus, services = services)
    }

    private fun parseStatus(raw: String): ServiceStatus {
        val s = raw.lowercase()
        return when {
            "paused" in s -> ServiceStatus.PAUSED
            s.startsWith("up") -> ServiceStatus.RUNNING
            "restarting" in s -> ServiceStatus.UPDATING
            "exited" in s || "created" in s -> ServiceStatus.STOPPED
            else -> ServiceStatus.ERROR
        }
    }

    private fun parseMemMb(memStr: String): Int {
        val part = memStr.split("/").firstOrNull()?.trim().orEmpty()
        val m = Regex("([0-9.]+)\\s*([KMG]i?B)", RegexOption.IGNORE_CASE).find(part) ?: return 0
        val v = m.groupValues[1].toFloatOrNull() ?: return 0
        return when (m.groupValues[2].lowercase().firstOrNull()) {
            'g' -> (v * 1024).toInt()
            'k' -> (v / 1024).toInt()
            else -> v.toInt()
        }
    }

    private fun extractWebPort(portsStr: String): Int? {
        val tcpMatches = Regex(":(\\d+)->(\\d+)/tcp").findAll(portsStr).toList()
        val preferred = setOf("80", "8080", "8096", "8989", "9696", "3001", "8190")
        tcpMatches.firstOrNull { it.groupValues[2] in preferred }?.let { return it.groupValues[1].toIntOrNull() }
        tcpMatches.firstOrNull { it.groupValues[1] !in setOf("53", "67", "123") }?.let { return it.groupValues[1].toIntOrNull() }
        return Regex(":(\\d+)->").find(portsStr)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    override suspend fun fetchHistory(range: HistoryRange): Result<List<MetricsSample>> =
        Result.success(emptyList())

    private suspend fun serviceActionAndRefresh(cmd: String, serviceId: String): Result<ServiceInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, out) = runSsh(cmd, timeoutMs = 45_000)
                if (code != 0) throw IllegalStateException(out.ifBlank { "SSH command failed ($code)" })
                fetchSnapshot().getOrThrow().services.first { it.id == serviceId }
            }
        }

    override suspend fun startService(serviceId: String): Result<ServiceInfo> =
        serviceActionAndRefresh("docker start ${shellQuote(serviceId)}", serviceId)

    override suspend fun pauseService(serviceId: String): Result<ServiceInfo> =
        serviceActionAndRefresh("docker pause ${shellQuote(serviceId)}", serviceId)

    override suspend fun stopService(serviceId: String): Result<ServiceInfo> =
        serviceActionAndRefresh("docker stop ${shellQuote(serviceId)}", serviceId)

    override suspend fun restartService(serviceId: String): Result<ServiceInfo> =
        serviceActionAndRefresh("docker restart ${shellQuote(serviceId)}", serviceId)

    override suspend fun updateService(serviceId: String, createBackup: Boolean): Result<ServiceInfo> =
        serviceActionAndRefresh(
            "docker run --rm -v /var/run/docker.sock:/var/run/docker.sock containrrr/watchtower --run-once --cleanup ${shellQuote(serviceId)}",
            serviceId
        )

    override suspend fun fetchServiceLogs(serviceId: String, tail: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, out) = runSsh("docker logs --tail $tail ${shellQuote(serviceId)} 2>&1")
            out.lines()
        }
    }

    override suspend fun pruneDockerImages(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker image prune -a -f", timeoutMs = 60_000)
            if (code != 0) throw IllegalStateException(out)
            out.ifBlank { "Unused images pruned" }
        }
    }

    override suspend fun fetchDiskCleanupPreview(): Result<io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val script = """
                    echo "===USED==="; docker ps -a --format '{{.Image}}'
                    echo "===IMGS==="; docker images --format '{{.ID}}\t{{.Repository}}:{{.Tag}}\t{{.Size}}'
                    echo "===STOPPED==="; docker ps -a --filter status=exited --filter status=created --format '{{.Names}}\t{{.Status}}'
                    echo "===VOLS==="; docker volume ls -q -f dangling=true
                    echo "===DF==="; docker system df --format '{{.Type}}\t{{.Size}}\t{{.Reclaimable}}'
                """.trimIndent()
                val (_, out) = runSsh(script, timeoutMs = 20_000)
                val sections = mutableMapOf<String, MutableList<String>>()
                var cur = ""
                for (l in out.lines()) {
                    val t = l.trim()
                    if (t.startsWith("===") && t.endsWith("===")) {
                        cur = t.removeSurrounding("===")
                        sections.putIfAbsent(cur, mutableListOf())
                    } else if (cur.isNotEmpty() && t.isNotEmpty()) {
                        sections[cur]?.add(l)
                    }
                }
                val used = sections["USED"].orEmpty().map { it.trim() }.toSet()
                val dangling = mutableListOf<String>()
                val unused = mutableListOf<String>()
                val active = mutableListOf<String>()
                for (row in sections["IMGS"].orEmpty()) {
                    val p = row.split("\t")
                    if (p.size < 3) continue
                    val id = p[0].trim()
                    val tag = p[1].trim()
                    val sz = p[2].trim()
                    when {
                        tag == "<none>:<none>" -> dangling.add("• ${id.take(12)} ($sz)")
                        tag in used || tag.removeSuffix(":latest") in used -> active.add("• $tag ($sz)")
                        else -> unused.add("• $tag ($sz)")
                    }
                }
                val items = buildList {
                    if (dangling.isNotEmpty()) add(
                        io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                            id = "dangling_images",
                            category = "docker_images",
                            title = "Dangling Images (${dangling.size})",
                            detail = dangling.joinToString("\n"),
                            sizeBytes = 0L,
                            sizeFormatted = "${dangling.size} image(s)",
                            inUse = false,
                            canClean = true,
                            selectedByDefault = true
                        )
                    )
                    if (unused.isNotEmpty()) add(
                        io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                            id = "unused_images",
                            category = "docker_images",
                            title = "Unused Tagged Images (${unused.size})",
                            detail = unused.joinToString("\n"),
                            sizeBytes = 0L,
                            sizeFormatted = "${unused.size} image(s)",
                            inUse = false,
                            canClean = true,
                            selectedByDefault = false
                        )
                    )
                    if (active.isNotEmpty()) add(
                        io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                            id = "active_images_info",
                            category = "docker_images",
                            title = "Active Images (${active.size})",
                            detail = active.joinToString("\n"),
                            sizeBytes = 0L,
                            sizeFormatted = "In Use",
                            inUse = true,
                            canClean = false,
                            selectedByDefault = false
                        )
                    )
                    val stopped = sections["STOPPED"].orEmpty().map { "• ${it.replace("\t", " — ")}" }
                    if (stopped.isNotEmpty()) add(
                        io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                            id = "stopped_containers",
                            category = "docker_containers",
                            title = "Stopped Containers (${stopped.size})",
                            detail = stopped.joinToString("\n"),
                            sizeBytes = 0L,
                            sizeFormatted = "${stopped.size} container(s)",
                            inUse = false,
                            canClean = true,
                            selectedByDefault = false
                        )
                    )
                    val vols = sections["VOLS"].orEmpty().map { "• ${it.trim()}" }
                    if (vols.isNotEmpty()) add(
                        io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                            id = "unused_volumes",
                            category = "docker_volumes",
                            title = "Unused Volumes (${vols.size})",
                            detail = vols.joinToString("\n"),
                            sizeBytes = 0L,
                            sizeFormatted = "${vols.size} volume(s)",
                            inUse = false,
                            canClean = true,
                            selectedByDefault = false
                        )
                    )
                }
                io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview(
                    items = items,
                    totalReclaimableBytes = 0L,
                    totalReclaimableFormatted = "${items.count { it.canClean }} cleanable group(s)"
                )
            }
        }

    override suspend fun executeDiskCleanup(itemIds: List<String>): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val results = mutableListOf<String>()
                for (id in itemIds) {
                    val cmd = when (id) {
                        "dangling_images" -> "docker image prune -f"
                        "unused_images" -> "docker image prune -a -f"
                        "stopped_containers" -> "docker container prune -f"
                        "unused_volumes" -> "docker volume prune -f"
                        "build_cache" -> "docker builder prune -f"
                        "journal_logs" -> "journalctl --vacuum-time=7d"
                        else -> null
                    }
                    if (cmd != null) {
                        val (_, out) = runSsh(cmd, timeoutMs = 60_000)
                        results.add("$id: ${out.ifBlank { "OK" }}")
                    }
                }
                results.joinToString("\n").ifBlank { "Cleanup complete" }
            }
        }

    override suspend fun runHostQuickCommand(command: String): Result<ExecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh(command, timeoutMs = 30_000)
            ExecResult(exitCode = code, output = out.ifBlank { "(no output)" })
        }
    }

    override suspend fun fetchSystemdUnits(): Result<List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val units = listOf("docker", "tailscaled", "ssh", "smbd", "nfs-server", "cloudflared", "casaos")
            val script = units.joinToString("\n") { u ->
                "echo \"$u|||\$(systemctl is-active $u 2>/dev/null || echo inactive)|||\$(systemctl show $u --property=Description --value 2>/dev/null)\""
            }
            val (_, out) = runSsh(script, timeoutMs = 15_000)
            out.lines().mapNotNull { line ->
                val p = line.split("|||")
                if (p.size < 2) null
                else io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo(
                    unit = p[0].trim(),
                    activeState = p[1].trim(),
                    subState = "",
                    description = p.getOrNull(2)?.trim().orEmpty().ifBlank { p[0].trim() }
                )
            }
        }
    }

    override suspend fun controlSystemdUnit(unit: String, action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("sudo -n systemctl $action $unit || systemctl $action $unit", timeoutMs = 20_000)
            if (code != 0) throw IllegalStateException(out)
            "$unit: $action OK"
        }
    }

    override suspend fun fetchSystemdLogs(unit: String, tail: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, out) = runSsh("journalctl -u $unit -n $tail --no-pager", timeoutMs = 15_000)
            out.lines().filter { it.isNotBlank() }
        }
    }

    override suspend fun fetchSmartDrives(): Result<List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, out) = runSsh("lsblk -dn -J -o NAME,TYPE,MODEL,SIZE", timeoutMs = 10_000)
            val arr = org.json.JSONObject(out).optJSONArray("blockdevices") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (o.optString("type") != "disk") continue
                    val name = o.optString("name", "").trim()
                    if (name.isEmpty() || name.startsWith("zram") || name.startsWith("loop") || name.startsWith("ram") || name.contains("boot")) continue
                    val model = o.optString("model", "").trim().takeIf { it.isNotEmpty() && it != "null" } ?: name
                    val size = o.optString("size", "").trim()
                    add(
                        io.github.mgs1994.nodevigil.data.model.SmartDriveInfo(
                            device = "/dev/$name",
                            model = model,
                            size = size,
                            health = "NO SMARTCTL"
                        )
                    )
                }
            }
        }
    }

    override suspend fun fetchHostProcesses(): Result<List<HostProcess>> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, out) = runSsh("ps -eo pid,comm,%cpu,%mem --sort=-%cpu | sed -n '2,16p'")
            out.lines().mapNotNull { line ->
                val cols = line.trim().split(Regex("\\s+"), limit = 4)
                if (cols.size == 4) {
                    HostProcess(
                        pid = cols[0].toIntOrNull() ?: return@mapNotNull null,
                        command = cols[1],
                        cpuPercent = cols[2].toFloatOrNull() ?: 0f,
                        memoryPercent = cols[3].toFloatOrNull() ?: 0f
                    )
                } else null
            }
        }
    }

    override suspend fun fetchHostTools(): Result<HostToolsInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, df) = runSsh("df -h --output=source,size,used,avail,pcent,target")
            val (_, free) = runSsh("free -h")
            val (tsCode, tsOut) = runSsh("tailscale status 2>&1")
            HostToolsInfo(
                diskDf = df,
                memoryFree = free,
                tailscaleStatus = tsOut,
                tailscaleOnline = tsCode == 0
            )
        }
    }

    override suspend fun inspectService(serviceId: String): Result<ContainerInspectInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker inspect ${shellQuote(serviceId)}")
            if (code != 0 || out.isBlank()) throw IllegalStateException(out.ifBlank { "docker inspect failed" })
            val c = JSONArray(out).getJSONObject(0)
            val mountsArr = c.optJSONArray("Mounts") ?: JSONArray()
            val mounts = buildList {
                for (i in 0 until mountsArr.length()) {
                    val m = mountsArr.getJSONObject(i)
                    add(ContainerMount(m.optString("Source"), m.optString("Destination"), m.optBoolean("RW", true)))
                }
            }
            val netsObj = c.optJSONObject("NetworkSettings")?.optJSONObject("Networks")
            val networks = buildList {
                if (netsObj != null) {
                    netsObj.keys().forEach { k ->
                        val ip = netsObj.optJSONObject(k)?.optString("IPAddress").orEmpty()
                        add(ContainerNetwork(k, ip))
                    }
                }
            }
            val envArr = c.optJSONObject("Config")?.optJSONArray("Env") ?: JSONArray()
            val env = buildList {
                for (i in 0 until envArr.length()) {
                    val entry = envArr.optString(i)
                    val k = entry.substringBefore("=")
                    val v = if ("=" in entry) entry.substringAfter("=") else ""
                    val masked = if (Regex("(PASS|PWD|TOKEN|SECRET|KEY|AUTH|CREDENTIAL)", RegexOption.IGNORE_CASE).containsMatchIn(k)) "••••••" else v
                    add(ContainerEnvVar(k, masked))
                }
            }
            ContainerInspectInfo(mounts, networks, env)
        }
    }

    override suspend fun fetchDockerResources(): Result<DockerResourcesInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, imgOut) = runSsh("docker images --format '{{.ID}}\t{{.Repository}}:{{.Tag}}\t{{.Size}}'")
            val (_, usedOut) = runSsh("docker ps -a --format '{{.Image}}'")
            val usedSet = usedOut.lines().map { it.trim() }.toSet()
            val images = imgOut.lines().mapNotNull { l ->
                val p = l.split("\t")
                if (p.size >= 3) DockerImageInfo(p[0], p[1], p[2], p[1] in usedSet) else null
            }
            val (_, volOut) = runSsh("docker volume ls --format '{{.Name}}\t{{.Driver}}'")
            val volumes = volOut.lines().mapNotNull { l ->
                val p = l.split("\t")
                if (p.size >= 2) DockerVolumeInfo(p[0], p[1], false) else null
            }
            val (_, netOut) = runSsh("docker network ls --format '{{.ID}}\t{{.Name}}\t{{.Driver}}\t{{.Scope}}'")
            val networks = netOut.lines().mapNotNull { l ->
                val p = l.split("\t")
                if (p.size >= 4) DockerNetworkInfo(p[0], p[1], p[2], p[3], p[1] in setOf("bridge", "host", "none")) else null
            }
            DockerResourcesInfo(images, volumes, networks)
        }
    }

    override suspend fun deleteDockerImage(imageId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker rmi ${shellQuote(imageId)}")
            if (code != 0) throw IllegalStateException(out)
            out.ifBlank { "Removed image $imageId" }
        }
    }

    override suspend fun deleteDockerVolume(volumeName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker volume rm ${shellQuote(volumeName)}")
            if (code != 0) throw IllegalStateException(out)
            out.ifBlank { "Removed volume $volumeName" }
        }
    }

    override suspend fun deleteDockerNetwork(networkId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker network rm ${shellQuote(networkId)}")
            if (code != 0) throw IllegalStateException(out)
            out.ifBlank { "Removed network $networkId" }
        }
    }

    override suspend fun removeService(serviceId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker rm -f ${shellQuote(serviceId)}")
            if (code != 0) throw IllegalStateException(out)
            "Removed $serviceId"
        }
    }

    override suspend fun execInService(serviceId: String, command: String): Result<ExecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, out) = runSsh("docker exec ${shellQuote(serviceId)} sh -c ${shellQuote(command)}", timeoutMs = 15_000)
            ExecResult(code, out.ifBlank { "(no output)" })
        }
    }
}
