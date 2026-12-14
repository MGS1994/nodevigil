package io.github.mgs1994.nodevigil.data.repository

import io.github.mgs1994.nodevigil.data.model.ContainerEnvVar
import io.github.mgs1994.nodevigil.data.model.ContainerInspectInfo
import io.github.mgs1994.nodevigil.data.model.ContainerMount
import io.github.mgs1994.nodevigil.data.model.ContainerNetwork
import io.github.mgs1994.nodevigil.data.model.HistoryRange
import io.github.mgs1994.nodevigil.data.model.HostProcess
import io.github.mgs1994.nodevigil.data.model.HostToolsInfo
import io.github.mgs1994.nodevigil.data.model.MetricsSample
import io.github.mgs1994.nodevigil.data.model.ServerHealth
import io.github.mgs1994.nodevigil.data.model.ServerSnapshot
import io.github.mgs1994.nodevigil.data.model.ServerStatus
import io.github.mgs1994.nodevigil.data.model.ServiceInfo
import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

class HttpServerRepository(
    private val baseUrl: String,
    private val authToken: String = "",
    private val fallbackBaseUrl: String = "",
    private val tlsKeyStore: HttpTlsKeyStore? = null
) : ServerRepository {

    @Volatile
    private var activeBaseUrl: String = baseUrl

    private val client: OkHttpClient = buildHttpClient()

    private fun buildHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(if (fallbackBaseUrl.isNotBlank()) 1500 else 8000, TimeUnit.MILLISECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val req = chain.request()
                if (!req.isHttps && !isPrivateOrLocalCleartextAllowed(req.url.host)) {
                    throw IOException("Cleartext HTTP is restricted to LAN/Tailscale hosts (${req.url.host}). Use HTTPS for public domains.")
                }
                chain.proceed(req)
            }

        if (tlsKeyStore != null) {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as KeyStore?)
            }
            val systemTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
            val tofuTm = object : X509ExtendedTrustManager() {
                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
                    systemTm.checkClientTrusted(chain, authType)

                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket) =
                    systemTm.checkClientTrusted(chain, authType)

                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine) =
                    systemTm.checkClientTrusted(chain, authType)

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) =
                    systemTm.checkServerTrusted(chain, authType)

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket) {
                    try {
                        systemTm.checkServerTrusted(chain, authType)
                    } catch (e: CertificateException) {
                        val cert = chain.firstOrNull() ?: throw e
                        val sslSock = socket as? SSLSocket
                        val host = sslSock?.handshakeSession?.peerHost ?: socket.inetAddress?.hostAddress ?: "unknown"
                        val port = sslSock?.port ?: socket.port
                        tlsKeyStore.verifyOrTrust("$host:$port", cert)
                    }
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine) {
                    try {
                        systemTm.checkServerTrusted(chain, authType)
                    } catch (e: CertificateException) {
                        val cert = chain.firstOrNull() ?: throw e
                        val host = engine.handshakeSession?.peerHost ?: engine.peerHost ?: "unknown"
                        val port = engine.peerPort
                        tlsKeyStore.verifyOrTrust("$host:$port", cert)
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
            }
            val sslCtx = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(tofuTm), null)
            }
            val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
            builder.sslSocketFactory(sslCtx.socketFactory, tofuTm)
            builder.hostnameVerifier(HostnameVerifier { hostname, session ->
                defaultVerifier.verify(hostname, session) ||
                    tlsKeyStore.isTrusted("$hostname:${session.peerPort}")
            })
        }
        return builder.build()
    }

    companion object {
        fun isPrivateOrLocalCleartextAllowed(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]")
            if (host.isEmpty()) return false
            if (host == "localhost" || host == "::1") return true
            if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") ||
                host.endsWith(".internal") || host.endsWith(".ts.net")
            ) {
                return true
            }
            val octets = host.split(".")
            if (octets.size == 4) {
                val b0 = octets[0].toIntOrNull() ?: return false
                val b1 = octets[1].toIntOrNull() ?: return false
                val b2 = octets[2].toIntOrNull() ?: return false
                val b3 = octets[3].toIntOrNull() ?: return false
                if (b0 !in 0..255 || b1 !in 0..255 || b2 !in 0..255 || b3 !in 0..255) return false
                return when {
                    b0 == 10 -> true // RFC 1918 10.0.0.0/8
                    b0 == 172 && b1 in 16..31 -> true // RFC 1918 172.16.0.0/12
                    b0 == 192 && b1 == 168 -> true // RFC 1918 192.168.0.0/16
                    b0 == 100 && b1 in 64..127 -> true // Tailscale CGNAT 100.64.0.0/10
                    b0 == 127 -> true // Loopback 127.0.0.0/8
                    else -> false
                }
            }
            return false
        }
    }

    private val sseClient: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    override suspend fun fetchSnapshot(): Result<ServerSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/status")
            parseSnapshot(json)
        }
    }

    override fun observeSnapshots(): Flow<Result<ServerSnapshot>> = callbackFlow {
        val targetBase = activeBaseUrl.ifBlank { baseUrl }
        val reqBuilder = Request.Builder()
            .url("$targetBase/api/events")
            .header("Accept", "text/event-stream")
        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                if (data.isNotBlank()) {
                    trySend(runCatching { parseSnapshot(JSONObject(data)) })
                }
            }

            override fun onClosed(eventSource: EventSource) {
                trySend(Result.failure(IOException("SSE stream closed")))
                close()
            }

            override fun onFailure(
                eventSource: EventSource,
                t: Throwable?,
                response: Response?
            ) {
                val alt = if (targetBase == baseUrl && fallbackBaseUrl.isNotBlank()) fallbackBaseUrl
                else if (targetBase == fallbackBaseUrl && baseUrl.isNotBlank()) baseUrl
                else ""
                if (alt.isNotBlank() && probeHealth(alt)) {
                    activeBaseUrl = alt
                    close()
                    return
                }
                if (probeHealth(targetBase)) {
                    // Primary is still alive (transient SSE drop); reconnect silently
                    close()
                    return
                }
                val err = t ?: IOException("SSE HTTP ${response?.code ?: "error"}")
                trySend(Result.failure(err))
                close()
            }
        }

        val eventSource = EventSources.createFactory(sseClient)
            .newEventSource(reqBuilder.build(), listener)

        awaitClose {
            eventSource.cancel()
        }
    }

    override suspend fun fetchHistory(range: HistoryRange): Result<List<MetricsSample>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/history?range=${range.apiKey}")
            val arr = json.optJSONArray("samples") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val netIn = obj.optDouble("netIn", 0.0).toFloat()
                    val netOut = obj.optDouble("netOut", 0.0).toFloat()
                    add(
                        MetricsSample(
                            timestampMs = obj.optLong("ts", 0L),
                            cpuPercent = obj.optDouble("cpu", 0.0).toFloat(),
                            memoryPercent = obj.optDouble("mem", 0.0).toFloat(),
                            diskPercent = obj.optDouble("disk", 0.0).toFloat(),
                            networkInMbps = netIn,
                            networkOutMbps = netOut,
                            networkInPeakMbps = obj.optDouble("netInPeak", netIn.toDouble()).toFloat(),
                            networkOutPeakMbps = obj.optDouble("netOutPeak", netOut.toDouble()).toFloat()
                        )
                    )
                }
            }
        }
    }

    override suspend fun startService(serviceId: String): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/start")
            parseService(json)
        }
    }

    override suspend fun pauseService(serviceId: String): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/pause")
            parseService(json)
        }
    }

    override suspend fun stopService(serviceId: String): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/stop")
            parseService(json)
        }
    }

    override suspend fun restartService(serviceId: String): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/restart", readTimeoutSec = 45)
            parseService(json)
        }
    }

    override suspend fun updateService(serviceId: String, createBackup: Boolean): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val query = if (createBackup) "?backup=true" else ""
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/update$query", readTimeoutSec = 240)
            parseService(json)
        }
    }

    override suspend fun fetchBackupInfo(serviceId: String): Result<io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/services/$serviceId/backup-info")
            val ts = json.optString("backupTimestamp", "").takeIf { it.isNotBlank() && it != "null" }
            val verifyMsg = json.optString("verifyMessage", "").takeIf { it.isNotBlank() && it != "null" }
            val backupsArr = json.optJSONArray("backups") ?: JSONArray()
            val backups = buildList {
                for (i in 0 until backupsArr.length()) {
                    val o = backupsArr.getJSONObject(i)
                    add(
                        io.github.mgs1994.nodevigil.data.model.ServiceBackupEntry(
                            filename = o.optString("filename", ""),
                            timestamp = o.optString("timestamp", ""),
                            sizeMb = o.optDouble("sizeMb", 0.0).toFloat(),
                            verified = o.optBoolean("verified", false),
                            fileCount = o.optInt("fileCount", 0)
                        )
                    )
                }
            }
            io.github.mgs1994.nodevigil.data.model.ServiceBackupInfo(
                hasConfig = json.optBoolean("hasConfig", false),
                configPath = json.optString("configPath", ""),
                estimatedMb = json.optDouble("estimatedMb", 0.0).toFloat(),
                freeGb = json.optDouble("freeGb", 0.0).toFloat(),
                hasBackup = json.optBoolean("hasBackup", false),
                backupTimestamp = ts,
                backupSizeMb = json.optDouble("backupSizeMb", 0.0).toFloat(),
                verified = json.optBoolean("verified", false),
                backupFileCount = json.optInt("backupFileCount", 0),
                verifyMessage = verifyMsg,
                backups = backups
            )
        }
    }

    override suspend fun restoreServiceBackup(serviceId: String, backupFilename: String?): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val q = if (!backupFilename.isNullOrBlank()) {
                "?backup=${java.net.URLEncoder.encode(backupFilename, "UTF-8")}"
            } else ""
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/restore$q", readTimeoutSec = 240)
            parseService(json)
        }
    }

    override suspend fun fetchDockerResources(): Result<io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/docker/resources")
            val imgArr = json.optJSONArray("images") ?: JSONArray()
            val images = buildList {
                for (i in 0 until imgArr.length()) {
                    val o = imgArr.getJSONObject(i)
                    add(
                        io.github.mgs1994.nodevigil.data.model.DockerImageInfo(
                            id = o.optString("id", ""),
                            repoTag = o.optString("repoTag", ""),
                            size = o.optString("size", ""),
                            inUse = o.optBoolean("inUse", false)
                        )
                    )
                }
            }
            val volArr = json.optJSONArray("volumes") ?: JSONArray()
            val volumes = buildList {
                for (i in 0 until volArr.length()) {
                    val o = volArr.getJSONObject(i)
                    add(
                        io.github.mgs1994.nodevigil.data.model.DockerVolumeInfo(
                            name = o.optString("name", ""),
                            driver = o.optString("driver", ""),
                            inUse = o.optBoolean("inUse", false)
                        )
                    )
                }
            }
            val netArr = json.optJSONArray("networks") ?: JSONArray()
            val networks = buildList {
                for (i in 0 until netArr.length()) {
                    val o = netArr.getJSONObject(i)
                    add(
                        io.github.mgs1994.nodevigil.data.model.DockerNetworkInfo(
                            id = o.optString("id", ""),
                            name = o.optString("name", ""),
                            driver = o.optString("driver", ""),
                            scope = o.optString("scope", ""),
                            inUse = o.optBoolean("inUse", false)
                        )
                    )
                }
            }
            io.github.mgs1994.nodevigil.data.model.DockerResourcesInfo(images, volumes, networks)
        }
    }

    override suspend fun deleteDockerImage(imageId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(imageId, "UTF-8")
            val json = requestJson("POST", "$baseUrl/api/docker/images/delete?id=$encoded", readTimeoutSec = 30)
            json.optString("message", "Image deleted")
        }
    }

    override suspend fun deleteDockerVolume(volumeName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(volumeName, "UTF-8")
            val json = requestJson("POST", "$baseUrl/api/docker/volumes/delete?name=$encoded", readTimeoutSec = 30)
            json.optString("message", "Volume deleted")
        }
    }

    override suspend fun deleteDockerNetwork(networkId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(networkId, "UTF-8")
            val json = requestJson("POST", "$baseUrl/api/docker/networks/delete?id=$encoded", readTimeoutSec = 30)
            json.optString("message", "Network deleted")
        }
    }

    override suspend fun removeService(serviceId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/remove", readTimeoutSec = 30)
            json.optString("message", "Removed $serviceId")
        }
    }

    override suspend fun execInService(serviceId: String, command: String): Result<io.github.mgs1994.nodevigil.data.model.ExecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("cmd", command).toString()
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/exec", readTimeoutSec = 20, jsonBody = body)
            io.github.mgs1994.nodevigil.data.model.ExecResult(
                exitCode = json.optInt("exitCode", 0),
                output = json.optString("output", "")
            )
        }
    }

    override suspend fun updateServerAgent(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/agent/self-update", readTimeoutSec = 30)
            json.optString("message", "Agent updated. Restarting...")
        }
    }

    override suspend fun rotateAgentToken(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/agent/rotate-token")
            val newToken = json.optString("token", "").trim()
            if (newToken.isBlank()) throw IOException("Server returned an empty token")
            newToken
        }
    }

    override suspend fun fetchServiceLogs(serviceId: String, tail: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/services/$serviceId/logs?tail=$tail")
            val arr = json.optJSONArray("logs") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i))
                }
            }
        }
    }

    override fun streamServiceLogs(serviceId: String, tail: Int): Flow<String> = callbackFlow {
        val targetBase = activeBaseUrl.ifBlank { baseUrl }
        val reqBuilder = Request.Builder()
            .url("$targetBase/api/services/$serviceId/logs/stream?tail=$tail")
            .header("Accept", "text/event-stream")
        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
        }
        val es = EventSources.createFactory(sseClient).newEventSource(
            reqBuilder.build(),
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    if (type == "log" || type == null) {
                        val line = runCatching {
                            org.json.JSONTokener(data).nextValue()?.toString() ?: data
                        }.getOrDefault(data)
                        trySend(line)
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    close(t)
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }
            }
        )
        awaitClose { es.cancel() }
    }

    override suspend fun pruneDockerImages(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/docker/prune", readTimeoutSec = 60)
            json.optString("message", "Unused images pruned")
        }
    }

    override suspend fun fetchDiskCleanupPreview(): Result<io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = requestJson("GET", "$baseUrl/api/disk-cleanup/preview", readTimeoutSec = 30)
                val arr = json.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            io.github.mgs1994.nodevigil.data.model.DiskCleanupItem(
                                id = obj.optString("id", ""),
                                category = obj.optString("category", ""),
                                title = obj.optString("title", ""),
                                detail = obj.optString("detail", ""),
                                sizeBytes = obj.optLong("sizeBytes", 0L),
                                sizeFormatted = obj.optString("sizeFormatted", "0 B"),
                                inUse = obj.optBoolean("inUse", false),
                                canClean = obj.optBoolean("canClean", true),
                                selectedByDefault = obj.optBoolean("selectedByDefault", false)
                            )
                        )
                    }
                }
                io.github.mgs1994.nodevigil.data.model.DiskCleanupPreview(
                    items = items,
                    totalReclaimableBytes = json.optLong("totalReclaimableBytes", 0L),
                    totalReclaimableFormatted = json.optString("totalReclaimableFormatted", "0 B")
                )
            }
        }

    override suspend fun executeDiskCleanup(itemIds: List<String>): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("itemIds", JSONArray(itemIds)).toString()
                val json = requestJson("POST", "$baseUrl/api/disk-cleanup/execute", readTimeoutSec = 120, jsonBody = body)
                json.optString("message", "Cleanup complete")
            }
        }

    override suspend fun checkDockerUpdates(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("POST", "$baseUrl/api/docker/check-updates", readTimeoutSec = 45)
            json.optString("message", "Checked for updates")
        }
    }

    override suspend fun controlComposeStack(project: String, action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(project, "UTF-8")
            val json = requestJson("POST", "$baseUrl/api/stacks/$encoded/$action", readTimeoutSec = 180)
            json.optString("message", "Stack $action complete")
        }
    }

    override suspend fun fetchComposeFile(project: String): Result<io.github.mgs1994.nodevigil.data.model.ComposeFileInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(project, "UTF-8")
            val json = requestJson("GET", "$baseUrl/api/stacks/$encoded/compose")
            io.github.mgs1994.nodevigil.data.model.ComposeFileInfo(
                project = json.optString("project", project),
                path = json.optString("path", ""),
                content = json.optString("content", ""),
                writable = json.optBoolean("writable", false)
            )
        }
    }

    override suspend fun saveComposeFile(project: String, content: String, apply: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(project, "UTF-8")
            val body = JSONObject().apply {
                put("content", content)
                put("apply", apply)
            }
            val json = requestJson("POST", "$baseUrl/api/stacks/$encoded/compose", readTimeoutSec = 180, jsonBody = body.toString())
            json.optString("message", "Saved compose file")
        }
    }

    override suspend fun deployNewStack(project: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("project", project)
                put("content", content)
            }
            val json = requestJson("POST", "$baseUrl/api/stacks/deploy", readTimeoutSec = 180, jsonBody = body.toString())
            json.optString("message", "Deployed stack $project")
        }
    }

    override suspend fun startServiceUpdateJob(serviceId: String, createBackup: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val query = if (createBackup) "?backup=true" else ""
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/update/start$query", readTimeoutSec = 20)
            json.getString("jobId")
        }
    }

    override suspend fun startDeployStackJob(project: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("project", project)
                put("content", content)
            }
            val json = requestJson("POST", "$baseUrl/api/stacks/deploy/start", readTimeoutSec = 20, jsonBody = body.toString())
            json.getString("jobId")
        }
    }

    override suspend fun startRemoveServiceJob(
        serviceId: String,
        backupFirst: Boolean,
        deleteData: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("backupFirst", backupFirst)
                put("deleteData", deleteData)
            }
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/remove/start", readTimeoutSec = 20, jsonBody = body.toString())
            json.getString("jobId")
        }
    }

    override suspend fun startDiskCleanupJob(itemIds: List<String>): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("itemIds", JSONArray(itemIds))
            val json = requestJson("POST", "$baseUrl/api/disk-cleanup/execute/start", readTimeoutSec = 20, jsonBody = body.toString())
            json.getString("jobId")
        }
    }

    override fun streamJobProgress(jobId: String): Flow<io.github.mgs1994.nodevigil.data.model.AgentJobProgress> = callbackFlow {
        val targetBase = activeBaseUrl.ifBlank { baseUrl }
        val reqBuilder = Request.Builder()
            .url("$targetBase/api/jobs/$jobId/stream")
            .header("Accept", "text/event-stream")
        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
        }
        val es = EventSources.createFactory(sseClient).newEventSource(
            reqBuilder.build(),
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    runCatching {
                        val obj = JSONObject(data)
                        val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                        val stepsList = buildList {
                            for (i in 0 until stepsArr.length()) add(stepsArr.optString(i))
                        }
                        io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
                            id = obj.optString("id", jobId),
                            kind = obj.optString("kind", ""),
                            target = obj.optString("target", ""),
                            status = obj.optString("status", "running"),
                            step = obj.optInt("step", 0),
                            steps = stepsList,
                            detail = obj.optString("detail", ""),
                            error = obj.optString("error", "").takeIf { it.isNotBlank() && it != "null" },
                            message = obj.optString("message", "").takeIf { it.isNotBlank() && it != "null" }
                        )
                    }.onSuccess { progress ->
                        trySend(progress)
                        if (progress.status == "done" || progress.status == "failed") {
                            close()
                        }
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    close(t)
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }
            }
        )
        awaitClose { es.cancel() }
    }

    override suspend fun fetchJobStatus(jobId: String): Result<io.github.mgs1994.nodevigil.data.model.AgentJobProgress> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = requestJson("GET", "$baseUrl/api/jobs/$jobId", readTimeoutSec = 10)
            parseJobProgress(obj, jobId)
        }
    }

    override suspend fun fetchLatestJob(): Result<io.github.mgs1994.nodevigil.data.model.AgentJobProgress?> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/jobs/latest", readTimeoutSec = 10)
            val obj = json.optJSONObject("job") ?: return@runCatching null
            parseJobProgress(obj, obj.optString("id", ""))
        }
    }

    override suspend fun fetchComposeEnvFile(project: String): Result<io.github.mgs1994.nodevigil.data.model.ComposeEnvInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(project, "UTF-8")
            val json = requestJson("GET", "$baseUrl/api/stacks/$encoded/env")
            io.github.mgs1994.nodevigil.data.model.ComposeEnvInfo(
                project = json.optString("project", project),
                path = json.optString("path", ""),
                content = json.optString("content", ""),
                writable = json.optBoolean("writable", false),
                exists = json.optBoolean("exists", false)
            )
        }
    }

    override suspend fun saveComposeEnvFile(project: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(project, "UTF-8")
            val body = JSONObject().put("content", content)
            val json = requestJson("POST", "$baseUrl/api/stacks/$encoded/env", jsonBody = body.toString())
            json.optString("message", "Saved .env")
        }
    }

    override suspend fun testWebhook(url: String?, type: String?): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                if (!url.isNullOrBlank()) put("url", url.trim())
                if (!type.isNullOrBlank()) put("type", type.trim())
            }
            val json = requestJson("POST", "$baseUrl/api/webhooks/test", readTimeoutSec = 15, jsonBody = body.toString())
            json.optString("message", "Webhook sent")
        }
    }

    override suspend fun fetchBackupSchedule(): Result<io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/backups/schedule", readTimeoutSec = 10)
            val arr = json.optJSONArray("services") ?: JSONArray()
            val svcs = buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
            io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo(
                enabled = json.optBoolean("enabled", false),
                intervalHours = json.optInt("intervalHours", 24),
                services = svcs,
                lastStatus = json.optString("lastStatus", "")
            )
        }
    }

    override suspend fun saveBackupSchedule(
        enabled: Boolean,
        intervalHours: Int,
        services: List<String>
    ): Result<io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("enabled", enabled)
                put("intervalHours", intervalHours)
                put("services", JSONArray(services))
            }
            val json = requestJson("POST", "$baseUrl/api/backups/schedule", readTimeoutSec = 10, jsonBody = body.toString())
            val arr = json.optJSONArray("services") ?: JSONArray()
            val svcs = buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
            io.github.mgs1994.nodevigil.data.model.BackupScheduleInfo(
                enabled = json.optBoolean("enabled", false),
                intervalHours = json.optInt("intervalHours", 24),
                services = svcs,
                lastStatus = json.optString("lastStatus", "")
            )
        }
    }

    override suspend fun fetchBookmarks(): Result<List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/bookmarks", readTimeoutSec = 8)
            parseBookmarks(json.optJSONArray("bookmarks") ?: JSONArray())
        }
    }

    override suspend fun saveBookmarks(
        bookmarks: List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>
    ): Result<List<io.github.mgs1994.nodevigil.data.model.CustomBookmark>> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray().apply {
                bookmarks.forEach { b ->
                    put(
                        JSONObject().apply {
                            put("id", b.id)
                            put("title", b.title)
                            put("url", b.url)
                            put("tag", b.tag)
                        }
                    )
                }
            }
            val json = requestJson("POST", "$baseUrl/api/bookmarks", readTimeoutSec = 8, jsonBody = JSONObject().put("bookmarks", arr).toString())
            parseBookmarks(json.optJSONArray("bookmarks") ?: arr)
        }
    }

    private fun parseBookmarks(arr: JSONArray): List<io.github.mgs1994.nodevigil.data.model.CustomBookmark> = buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim()
            val url = obj.optString("url", "").trim()
            if (title.isNotEmpty() && url.isNotEmpty()) {
                add(
                    io.github.mgs1994.nodevigil.data.model.CustomBookmark(
                        id = obj.optString("id", "bm_$i"),
                        title = title,
                        url = url,
                        tag = obj.optString("tag", "")
                    )
                )
            }
        }
    }

    override suspend fun testConnectionDiagnostics(): Result<io.github.mgs1994.nodevigil.data.model.ConnectionTestResult> = withContext(Dispatchers.IO) {
        runCatching {
            var pOk = false
            var pMs: Long? = null
            var pErr: String? = null
            var authOk = false
            var agentVer: String? = null
            val t0 = System.currentTimeMillis()
            try {
                try {
                    val health = executeJsonRequest("GET", "$baseUrl/api/health", 5L, "{}")
                    pOk = true
                    pMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    agentVer = health.optString("agentVersion", "").takeIf { it.isNotBlank() }
                } catch (e: HttpStatusException) {
                    if (e.code != 404) throw e
                    // Older agent (<3.1.1) without /api/health — fall back to /api/status
                }
                try {
                    val tStatus = System.currentTimeMillis()
                    val st = executeJsonRequest("GET", "$baseUrl/api/status", 5L, "{}")
                    if (!pOk) {
                        pOk = true
                        pMs = (System.currentTimeMillis() - tStatus).coerceAtLeast(1L)
                    }
                    authOk = true
                    if (agentVer == null) {
                        agentVer = st.optJSONObject("server")?.optString("agentVersion", "")?.takeIf { it.isNotBlank() }
                    }
                } catch (e: HttpStatusException) {
                    if (!pOk && (e.code == 401 || e.code == 403)) {
                        pOk = true
                        pMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    }
                    pErr = if (e.code == 401 || e.code == 403) "Invalid Bearer Token (HTTP ${e.code})" else e.message
                }
            } catch (e: Exception) {
                pErr = e.message ?: "Unreachable"
            }

            var fOk = false
            var fMs: Long? = null
            var fErr: String? = null
            if (fallbackBaseUrl.isNotBlank()) {
                val tf = System.currentTimeMillis()
                try {
                    try {
                        executeJsonRequest("GET", "$fallbackBaseUrl/api/health", 4L, "{}")
                        fOk = true
                        fMs = (System.currentTimeMillis() - tf).coerceAtLeast(1L)
                    } catch (e: HttpStatusException) {
                        if (e.code != 404) throw e
                    }
                    if (!fOk || !authOk) {
                        try {
                            val tfs = System.currentTimeMillis()
                            executeJsonRequest("GET", "$fallbackBaseUrl/api/status", 4L, "{}")
                            if (!fOk) {
                                fOk = true
                                fMs = (System.currentTimeMillis() - tfs).coerceAtLeast(1L)
                            }
                            authOk = true
                        } catch (e: HttpStatusException) {
                            if (!fOk && (e.code == 401 || e.code == 403)) {
                                fOk = true
                                fMs = (System.currentTimeMillis() - tf).coerceAtLeast(1L)
                            }
                            if (!fOk) fErr = e.message
                        }
                    }
                } catch (e: Exception) {
                    fErr = e.message ?: "Unreachable"
                }
            }

            io.github.mgs1994.nodevigil.data.model.ConnectionTestResult(
                primaryUrl = baseUrl,
                primaryReachable = pOk,
                primaryLatencyMs = pMs,
                primaryError = pErr,
                fallbackUrl = fallbackBaseUrl,
                fallbackReachable = fOk,
                fallbackLatencyMs = fMs,
                fallbackError = fErr,
                authValid = authOk,
                agentVersion = agentVer
            )
        }
    }

    private fun parseJobProgress(obj: JSONObject, fallbackId: String): io.github.mgs1994.nodevigil.data.model.AgentJobProgress {
        val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
        val stepsList = buildList {
            for (i in 0 until stepsArr.length()) add(stepsArr.optString(i))
        }
        return io.github.mgs1994.nodevigil.data.model.AgentJobProgress(
            id = obj.optString("id", fallbackId),
            kind = obj.optString("kind", ""),
            target = obj.optString("target", ""),
            status = obj.optString("status", "running"),
            step = obj.optInt("step", 0),
            steps = stepsList,
            detail = obj.optString("detail", ""),
            error = obj.optString("error", "").takeIf { it.isNotBlank() && it != "null" },
            message = obj.optString("message", "").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun probeHealth(targetBase: String): Boolean {
        if (targetBase.isBlank()) return false
        return try {
            val probeClient = client.newBuilder()
                .connectTimeout(1200, TimeUnit.MILLISECONDS)
                .readTimeout(1500, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url("$targetBase/api/health").get().build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) return true
                if (resp.code != 404) return false
            }
            val statusReq = Request.Builder().url("$targetBase/api/status").apply {
                if (authToken.isNotBlank()) header("Authorization", "Bearer $authToken")
            }.get().build()
            probeClient.newCall(statusReq).execute().use { it.isSuccessful || it.code == 401 || it.code == 403 }
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun fetchUsedHostPorts(): Result<List<Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/ports/used", readTimeoutSec = 10)
            val arr = json.optJSONArray("ports") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optInt(i, -1)
                    if (p in 1..65535) add(p)
                }
            }
        }
    }

    override suspend fun majorUpgradeService(serviceId: String, targetTag: String): Result<ServiceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("targetTag", targetTag)
            val json = requestJson("POST", "$baseUrl/api/services/$serviceId/major-upgrade", readTimeoutSec = 240, jsonBody = body.toString())
            parseService(json)
        }
    }

    override suspend fun fetchSmartDrives(): Result<List<io.github.mgs1994.nodevigil.data.model.SmartDriveInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/host/smart", readTimeoutSec = 15)
            val arr = json.optJSONArray("drives") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val temp = if (o.has("tempC") && !o.isNull("tempC")) o.optDouble("tempC").toFloat() else null
                    val poh = if (o.has("powerOnHours") && !o.isNull("powerOnHours")) o.optInt("powerOnHours") else null
                    add(
                        io.github.mgs1994.nodevigil.data.model.SmartDriveInfo(
                            device = o.optString("device", ""),
                            model = o.optString("model", ""),
                            size = o.optString("size", ""),
                            health = o.optString("health", "UNKNOWN"),
                            tempC = temp,
                            powerOnHours = poh
                        )
                    )
                }
            }
        }
    }

    override suspend fun fetchSystemdUnits(): Result<List<io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/systemd", readTimeoutSec = 15)
            val arr = json.optJSONArray("units") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        io.github.mgs1994.nodevigil.data.model.SystemdUnitInfo(
                            unit = o.optString("unit", ""),
                            activeState = o.optString("activeState", "unknown"),
                            subState = o.optString("subState", ""),
                            description = o.optString("description", "")
                        )
                    )
                }
            }
        }
    }

    override suspend fun controlSystemdUnit(unit: String, action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(unit, "UTF-8")
            val json = requestJson("POST", "$baseUrl/api/systemd/$encoded/$action", readTimeoutSec = 25)
            json.optString("message", "$unit $action OK")
        }
    }

    override suspend fun fetchSystemdLogs(unit: String, tail: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(unit, "UTF-8")
            val json = requestJson("GET", "$baseUrl/api/systemd/$encoded/logs?tail=$tail", readTimeoutSec = 15)
            val arr = json.optJSONArray("logs") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) add(arr.optString(i))
            }
        }
    }

    override suspend fun runHostQuickCommand(command: String): Result<io.github.mgs1994.nodevigil.data.model.ExecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("command", command).toString()
            val json = requestJson("POST", "$baseUrl/api/host/quick-command", readTimeoutSec = 35, jsonBody = body)
            io.github.mgs1994.nodevigil.data.model.ExecResult(
                exitCode = json.optInt("exitCode", 0),
                output = json.optString("output", "")
            )
        }
    }

    override suspend fun fetchHostProcesses(): Result<List<HostProcess>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/host/processes")
            val arr = json.optJSONArray("processes") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        HostProcess(
                            pid = obj.optInt("pid", 0),
                            command = obj.optString("command", ""),
                            cpuPercent = obj.optDouble("cpuPercent", 0.0).toFloat(),
                            memoryPercent = obj.optDouble("memoryPercent", 0.0).toFloat()
                        )
                    )
                }
            }
        }
    }

    override suspend fun fetchHostTools(): Result<HostToolsInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/host/tools")
            val peersArr = json.optJSONArray("tailscalePeers")
            val peers = buildList {
                if (peersArr != null) {
                    for (i in 0 until peersArr.length()) {
                        add(peersArr.optString(i))
                    }
                }
            }
            HostToolsInfo(
                diskDf = json.optString("diskDf", ""),
                memoryFree = json.optString("memoryFree", ""),
                tailscaleStatus = json.optString("tailscaleStatus", ""),
                memUsedMb = json.optInt("memUsedMb", 0),
                memTotalMb = json.optInt("memTotalMb", 0),
                swapUsedMb = json.optInt("swapUsedMb", 0),
                swapTotalMb = json.optInt("swapTotalMb", 0),
                tailscaleOnline = json.optBoolean("tailscaleOnline", false),
                tailscaleIp = json.optString("tailscaleIp", ""),
                tailscalePeers = peers
            )
        }
    }

    override suspend fun inspectService(serviceId: String): Result<ContainerInspectInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson("GET", "$baseUrl/api/services/$serviceId/inspect")
            val mountsArr = json.optJSONArray("mounts") ?: JSONArray()
            val mounts = buildList {
                for (i in 0 until mountsArr.length()) {
                    val m = mountsArr.getJSONObject(i)
                    add(
                        ContainerMount(
                            source = m.optString("source", ""),
                            destination = m.optString("destination", ""),
                            rw = m.optBoolean("rw", true)
                        )
                    )
                }
            }
            val netsArr = json.optJSONArray("networks") ?: JSONArray()
            val networks = buildList {
                for (i in 0 until netsArr.length()) {
                    val n = netsArr.getJSONObject(i)
                    add(
                        ContainerNetwork(
                            name = n.optString("name", ""),
                            ip = n.optString("ip", "")
                        )
                    )
                }
            }
            val envArr = json.optJSONArray("env") ?: JSONArray()
            val env = buildList {
                for (i in 0 until envArr.length()) {
                    val e = envArr.getJSONObject(i)
                    add(
                        ContainerEnvVar(
                            key = e.optString("key", ""),
                            value = e.optString("value", "")
                        )
                    )
                }
            }
            ContainerInspectInfo(
                mounts = mounts,
                networks = networks,
                env = env,
                storageSummary = json.optString("storageSummary", "").takeIf { it.isNotBlank() }
            )
        }
    }

    private class HttpStatusException(val code: Int, message: String) : IOException(message)

    private fun requestJson(
        method: String,
        urlString: String,
        readTimeoutSec: Long = 15L,
        jsonBody: String = "{}"
    ): JSONObject {
        val resolvedUrl = if (activeBaseUrl != baseUrl && urlString.startsWith(baseUrl)) {
            activeBaseUrl + urlString.removePrefix(baseUrl)
        } else {
            urlString
        }
        return try {
            executeJsonRequest(method, resolvedUrl, readTimeoutSec, jsonBody)
        } catch (e: HttpStatusException) {
            // Do not mask 4xx/5xx server responses with fallback URL connection errors
            throw e
        } catch (e: IOException) {
            val altBase = if (activeBaseUrl == baseUrl && fallbackBaseUrl.isNotBlank()) {
                fallbackBaseUrl
            } else if (activeBaseUrl == fallbackBaseUrl && baseUrl.isNotBlank()) {
                baseUrl
            } else {
                ""
            }
            if (altBase.isNotBlank() && resolvedUrl.startsWith(activeBaseUrl)) {
                val altUrl = altBase + resolvedUrl.removePrefix(activeBaseUrl)
                try {
                    val result = executeJsonRequest(method, altUrl, readTimeoutSec, jsonBody)
                    activeBaseUrl = altBase
                    result
                } catch (_: IOException) {
                    // Do not replace primary error with unreachable fallback (e.g. Tailscale off)
                    throw e
                }
            } else {
                throw e
            }
        }
    }

    private fun executeJsonRequest(
        method: String,
        urlString: String,
        readTimeoutSec: Long,
        jsonBody: String
    ): JSONObject {
        val callClient = if (readTimeoutSec == 15L) {
            client
        } else {
            client.newBuilder().readTimeout(readTimeoutSec, TimeUnit.SECONDS).build()
        }

        val builder = Request.Builder()
            .url(urlString)
            .header("Accept", "application/json")
        if (authToken.isNotBlank()) {
            builder.header("Authorization", "Bearer $authToken")
        }
        if (method == "POST") {
            builder.post(jsonBody.toRequestBody("application/json".toMediaType()))
        } else {
            builder.get()
        }

        callClient.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, "HTTP ${response.code}: ${body.ifBlank { response.message }}")
            }
            return JSONObject(body.ifBlank { "{}" })
        }
    }

    private fun parseSnapshot(root: JSONObject): ServerSnapshot {
        val srv = root.optJSONObject("server") ?: root
        val dockerSummary = srv.optString("dockerDiskSummary", "")
            .takeIf { it.isNotBlank() && it != "null" }

        val disksArray = srv.optJSONArray("disks")
        val disks = buildList {
            if (disksArray != null) {
                for (i in 0 until disksArray.length()) {
                    val d = disksArray.optJSONObject(i) ?: continue
                    add(
                        io.github.mgs1994.nodevigil.data.model.DiskInfo(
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
            tlsEnabled = srv.optBoolean("tlsEnabled", activeBaseUrl.startsWith("https://", ignoreCase = true)),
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

    private fun parseService(obj: JSONObject): ServiceInfo {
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
