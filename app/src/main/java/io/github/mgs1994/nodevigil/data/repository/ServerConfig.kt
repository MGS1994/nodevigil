package io.github.mgs1994.nodevigil.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ConnectionMode(val label: String) {
    AGENT("Server Agent"),
    SSH("Agentless SSH")
}

enum class ServiceSortOrder(val label: String) {
    PINNED("Pinned"),
    NAME_ASC("Name A–Z"),
    RUNNING_FIRST("Running"),
    CPU_DESC("CPU ↓"),
    MEMORY_DESC("Memory ↓")
}

data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val authToken: String = "",
    val fallbackUrl: String = "",
    val wolMac: String = "",
    val wolBroadcast: String = "255.255.255.255"
)

data class ServerConfig(
    val baseUrl: String = "",
    val fallbackUrl: String = "",
    val authToken: String = "",
    val useDemoMode: Boolean = true,
    val profiles: List<ServerProfile> = emptyList(),
    val activeProfileId: String? = null,
    val alertsEnabled: Boolean = true,
    val refreshIntervalSec: Int = 2,
    val pinnedServiceIds: List<String> = emptyList(),
    val sortOrder: ServiceSortOrder = ServiceSortOrder.PINNED,
    val connectionMode: ConnectionMode = ConnectionMode.AGENT,
    val sshHost: String = "",
    val sshPort: Int = 22,
    val sshUser: String = "mgs",
    val sshPassword: String = "",
    val sshPrivateKey: String = "",
    val sshPassphrase: String = "",
    val wolMac: String = "",
    val wolBroadcast: String = "255.255.255.255",
    val biometricSafeMode: Boolean = false,
    val dynamicColorsEnabled: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val customServiceUrls: Map<String, String> = emptyMap(),
    val customServiceApps: Map<String, String> = emptyMap(),
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 23,
    val quietHoursEndHour: Int = 7,
    val quietHoursBypassCritical: Boolean = true,
    val overviewTileOrder: List<String> = DEFAULT_OVERVIEW_TILE_ORDER,
    val hiddenOverviewTiles: Set<String> = emptySet()
) {
    companion object {
        val DEFAULT_OVERVIEW_TILE_ORDER: List<String> = listOf(
            "storage", "quick_actions", "bookmarks", "data_usage", "kuma", "lan_devices", "gpu", "incidents"
        )
    }
    fun isInQuietHours(hourOfDay: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)): Boolean {
        if (!quietHoursEnabled) return false
        return if (quietHoursStartHour <= quietHoursEndHour) {
            hourOfDay in quietHoursStartHour until quietHoursEndHour
        } else {
            hourOfDay >= quietHoursStartHour || hourOfDay < quietHoursEndHour
        }
    }
    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    val normalizedFallbackUrl: String
        get() = fallbackUrl.trim().trimEnd('/').let {
            if (it.isNotEmpty() && !it.startsWith("http://") && !it.startsWith("https://")) "http://$it" else it
        }

    val isConfigured: Boolean
        get() = useDemoMode ||
            (connectionMode == ConnectionMode.SSH && sshHost.isNotBlank() && sshUser.isNotBlank()) ||
            (connectionMode == ConnectionMode.AGENT && (normalizedBaseUrl.startsWith("http://") || normalizedBaseUrl.startsWith("https://")))
}

interface ServerConfigStore {
    fun load(): ServerConfig
    fun save(config: ServerConfig)
}

class SharedPrefsServerConfigStore(context: Context) : ServerConfigStore {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val encrypted = EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            // One-time migration from legacy plaintext prefs if present
            val legacy = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (legacy.all.isNotEmpty() && encrypted.all.isEmpty()) {
                val cfg = readFrom(legacy)
                writeTo(encrypted, cfg)
                legacy.edit().clear().apply()
            }
            encrypted
        }.getOrElse {
            appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    override fun load(): ServerConfig = readFrom(prefs)

    override fun save(config: ServerConfig) = writeTo(prefs, config)

    private fun readFrom(source: SharedPreferences): ServerConfig {
        val profilesJson = source.getString(KEY_PROFILES, null)
        val profiles = if (!profilesJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(profilesJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            ServerProfile(
                                id = obj.optString("id", UUID.randomUUID().toString()),
                                name = obj.optString("name", "Server"),
                                baseUrl = obj.optString("baseUrl", ""),
                                authToken = obj.optString("authToken", ""),
                                fallbackUrl = obj.optString("fallbackUrl", ""),
                                wolMac = obj.optString("wolMac", ""),
                                wolBroadcast = obj.optString("wolBroadcast", "255.255.255.255")
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val pinnedJson = source.getString(KEY_PINNED_IDS, null)
        val pinnedIds = if (!pinnedJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(pinnedJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i, "").trim()
                        if (id.isNotEmpty()) add(id)
                    }
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val sortName = source.getString(KEY_SORT_ORDER, ServiceSortOrder.PINNED.name)
        val sortOrder = runCatching {
            ServiceSortOrder.valueOf(sortName ?: ServiceSortOrder.PINNED.name)
        }.getOrDefault(ServiceSortOrder.PINNED)

        val modeName = source.getString(KEY_CONNECTION_MODE, ConnectionMode.AGENT.name)
        val connectionMode = runCatching {
            ConnectionMode.valueOf(modeName ?: ConnectionMode.AGENT.name)
        }.getOrDefault(ConnectionMode.AGENT)

        val loadedBaseUrl = source.getString(KEY_BASE_URL, "") ?: ""
        val loadedSshHost = source.getString(KEY_SSH_HOST, "") ?: ""
        val alreadyConfigured = loadedBaseUrl.isNotBlank() || loadedSshHost.isNotBlank() || profiles.isNotEmpty()

        return ServerConfig(
            baseUrl = loadedBaseUrl,
            fallbackUrl = source.getString(KEY_FALLBACK_URL, "") ?: "",
            authToken = source.getString(KEY_AUTH_TOKEN, "") ?: "",
            useDemoMode = source.getBoolean(KEY_DEMO_MODE, true),
            profiles = profiles,
            activeProfileId = source.getString(KEY_ACTIVE_PROFILE_ID, null),
            alertsEnabled = source.getBoolean(KEY_ALERTS_ENABLED, true),
            refreshIntervalSec = source.getInt(KEY_REFRESH_INTERVAL_SEC, 2).coerceIn(2, 60),
            pinnedServiceIds = pinnedIds,
            sortOrder = sortOrder,
            connectionMode = connectionMode,
            sshHost = loadedSshHost,
            sshPort = source.getInt(KEY_SSH_PORT, 22).coerceIn(1, 65535),
            sshUser = source.getString(KEY_SSH_USER, "mgs") ?: "mgs",
            sshPassword = source.getString(KEY_SSH_PASSWORD, "") ?: "",
            sshPrivateKey = source.getString(KEY_SSH_PRIVATE_KEY, "") ?: "",
            sshPassphrase = source.getString(KEY_SSH_PASSPHRASE, "") ?: "",
            wolMac = source.getString(KEY_WOL_MAC, "") ?: "",
            wolBroadcast = source.getString(KEY_WOL_BROADCAST, "255.255.255.255") ?: "255.255.255.255",
            biometricSafeMode = source.getBoolean(KEY_BIOMETRIC_SAFE_MODE, false),
            dynamicColorsEnabled = source.getBoolean(KEY_DYNAMIC_COLORS, false),
            hasCompletedOnboarding = source.getBoolean(KEY_ONBOARDING_DONE, alreadyConfigured),
            customServiceUrls = runCatching {
                val obj = JSONObject(source.getString(KEY_CUSTOM_SERVICE_URLS, "{}") ?: "{}")
                buildMap {
                    obj.keys().forEach { k ->
                        val v = obj.optString(k, "").trim()
                        if (v.isNotEmpty()) put(k, v)
                    }
                }
            }.getOrDefault(emptyMap()),
            customServiceApps = runCatching {
                val obj = JSONObject(source.getString(KEY_CUSTOM_SERVICE_APPS, "{}") ?: "{}")
                buildMap {
                    obj.keys().forEach { k ->
                        val v = obj.optString(k, "").trim()
                        if (v.isNotEmpty()) put(k, v)
                    }
                }
            }.getOrDefault(emptyMap()),
            quietHoursEnabled = source.getBoolean(KEY_QUIET_HOURS_ENABLED, false),
            quietHoursStartHour = source.getInt(KEY_QUIET_HOURS_START, 23).coerceIn(0, 23),
            quietHoursEndHour = source.getInt(KEY_QUIET_HOURS_END, 7).coerceIn(0, 23),
            quietHoursBypassCritical = source.getBoolean(KEY_QUIET_HOURS_BYPASS, true),
            overviewTileOrder = runCatching {
                val raw = source.getString(KEY_OVERVIEW_TILE_ORDER, "") ?: ""
                if (raw.isBlank()) ServerConfig.DEFAULT_OVERVIEW_TILE_ORDER
                else raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { ServerConfig.DEFAULT_OVERVIEW_TILE_ORDER }
            }.getOrDefault(ServerConfig.DEFAULT_OVERVIEW_TILE_ORDER),
            hiddenOverviewTiles = runCatching {
                val raw = source.getString(KEY_HIDDEN_OVERVIEW_TILES, "") ?: ""
                raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }.getOrDefault(emptySet())
        )
    }

    private fun writeTo(target: SharedPreferences, config: ServerConfig) {
        val arr = JSONArray().apply {
            config.profiles.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("baseUrl", p.baseUrl.trim().trimEnd('/'))
                        put("authToken", p.authToken.trim())
                        put("fallbackUrl", p.fallbackUrl.trim().trimEnd('/'))
                        put("wolMac", p.wolMac.trim())
                        put("wolBroadcast", p.wolBroadcast.trim().ifBlank { "255.255.255.255" })
                    }
                )
            }
        }
        target.edit()
            .putString(KEY_BASE_URL, config.normalizedBaseUrl)
            .putString(KEY_FALLBACK_URL, config.normalizedFallbackUrl)
            .putString(KEY_AUTH_TOKEN, config.authToken.trim())
            .putBoolean(KEY_DEMO_MODE, config.useDemoMode)
            .putString(KEY_PROFILES, arr.toString())
            .putString(KEY_ACTIVE_PROFILE_ID, config.activeProfileId)
            .putBoolean(KEY_ALERTS_ENABLED, config.alertsEnabled)
            .putInt(KEY_REFRESH_INTERVAL_SEC, config.refreshIntervalSec.coerceIn(2, 60))
            .putString(KEY_PINNED_IDS, JSONArray(config.pinnedServiceIds).toString())
            .putString(KEY_SORT_ORDER, config.sortOrder.name)
            .putString(KEY_CONNECTION_MODE, config.connectionMode.name)
            .putString(KEY_SSH_HOST, config.sshHost.trim())
            .putInt(KEY_SSH_PORT, config.sshPort.coerceIn(1, 65535))
            .putString(KEY_SSH_USER, config.sshUser.trim())
            .putString(KEY_SSH_PASSWORD, config.sshPassword)
            .putString(KEY_SSH_PRIVATE_KEY, config.sshPrivateKey)
            .putString(KEY_SSH_PASSPHRASE, config.sshPassphrase)
            .putString(KEY_WOL_MAC, config.wolMac.trim())
            .putString(KEY_WOL_BROADCAST, config.wolBroadcast.trim().ifBlank { "255.255.255.255" })
            .putBoolean(KEY_BIOMETRIC_SAFE_MODE, config.biometricSafeMode)
            .putBoolean(KEY_DYNAMIC_COLORS, config.dynamicColorsEnabled)
            .putBoolean(KEY_ONBOARDING_DONE, config.hasCompletedOnboarding)
            .putString(
                KEY_CUSTOM_SERVICE_URLS,
                JSONObject().apply {
                    config.customServiceUrls.forEach { (k, v) ->
                        if (v.isNotBlank()) put(k, v.trim())
                    }
                }.toString()
            )
            .putString(
                KEY_CUSTOM_SERVICE_APPS,
                JSONObject().apply {
                    config.customServiceApps.forEach { (k, v) ->
                        if (v.isNotBlank()) put(k, v.trim())
                    }
                }.toString()
            )
            .putBoolean(KEY_QUIET_HOURS_ENABLED, config.quietHoursEnabled)
            .putInt(KEY_QUIET_HOURS_START, config.quietHoursStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_HOURS_END, config.quietHoursEndHour.coerceIn(0, 23))
            .putBoolean(KEY_QUIET_HOURS_BYPASS, config.quietHoursBypassCritical)
            .putString(KEY_OVERVIEW_TILE_ORDER, config.overviewTileOrder.joinToString(","))
            .putString(KEY_HIDDEN_OVERVIEW_TILES, config.hiddenOverviewTiles.joinToString(","))
            .apply()
    }

    private companion object {
        const val LEGACY_PREFS_NAME = "server_monitor_prefs"
        const val ENCRYPTED_PREFS_NAME = "server_monitor_prefs_enc"
        const val KEY_BASE_URL = "base_url"
        const val KEY_FALLBACK_URL = "fallback_url"
        const val KEY_AUTH_TOKEN = "auth_token"
        const val KEY_DEMO_MODE = "use_demo_mode"
        const val KEY_PROFILES = "server_profiles"
        const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
        const val KEY_ALERTS_ENABLED = "alerts_enabled"
        const val KEY_REFRESH_INTERVAL_SEC = "refresh_interval_sec"
        const val KEY_PINNED_IDS = "pinned_service_ids"
        const val KEY_SORT_ORDER = "service_sort_order"
        const val KEY_CONNECTION_MODE = "connection_mode"
        const val KEY_SSH_HOST = "ssh_host"
        const val KEY_SSH_PORT = "ssh_port"
        const val KEY_SSH_USER = "ssh_user"
        const val KEY_SSH_PASSWORD = "ssh_password"
        const val KEY_SSH_PRIVATE_KEY = "ssh_private_key"
        const val KEY_SSH_PASSPHRASE = "ssh_passphrase"
        const val KEY_WOL_MAC = "wol_mac"
        const val KEY_WOL_BROADCAST = "wol_broadcast"
        const val KEY_BIOMETRIC_SAFE_MODE = "biometric_safe_mode"
        const val KEY_DYNAMIC_COLORS = "dynamic_colors_enabled"
        const val KEY_ONBOARDING_DONE = "has_completed_onboarding"
        const val KEY_CUSTOM_SERVICE_URLS = "custom_service_urls"
        const val KEY_CUSTOM_SERVICE_APPS = "custom_service_apps"
        const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        const val KEY_QUIET_HOURS_START = "quiet_hours_start"
        const val KEY_QUIET_HOURS_END = "quiet_hours_end"
        const val KEY_QUIET_HOURS_BYPASS = "quiet_hours_bypass_critical"
        const val KEY_OVERVIEW_TILE_ORDER = "overview_tile_order"
        const val KEY_HIDDEN_OVERVIEW_TILES = "hidden_overview_tiles"
    }
}

object ServerConfigCodec {
    private const val ENCRYPTED_PREFIX = "NV1:"

    fun exportEncrypted(config: ServerConfig, passphrase: String): String {
        val rawJson = exportJson(config)
        if (passphrase.isBlank()) return rawJson
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val keySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, 100_000, 256)
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(keySpec).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val ciphertext = cipher.doFinal(rawJson.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(salt.size + iv.size + ciphertext.size)
        System.arraycopy(salt, 0, packed, 0, salt.size)
        System.arraycopy(iv, 0, packed, salt.size, iv.size)
        System.arraycopy(ciphertext, 0, packed, salt.size + iv.size, ciphertext.size)
        val b64 = java.util.Base64.getEncoder().encodeToString(packed)
        return "$ENCRYPTED_PREFIX$b64"
    }

    fun isEncryptedPayload(rawText: String): Boolean = rawText.trim().startsWith(ENCRYPTED_PREFIX)

    fun importAny(rawText: String, passphrase: String, fallback: ServerConfig): ServerConfig {
        val trimmed = rawText.trim()
        if (!trimmed.startsWith(ENCRYPTED_PREFIX)) {
            return importJson(trimmed, fallback)
        }
        require(passphrase.isNotBlank()) { "Passphrase required for encrypted NodeVigil backup" }
        val packed = java.util.Base64.getDecoder().decode(trimmed.removePrefix(ENCRYPTED_PREFIX))
        require(packed.size > 28) { "Invalid encrypted backup payload" }
        val salt = packed.copyOfRange(0, 16)
        val iv = packed.copyOfRange(16, 28)
        val ciphertext = packed.copyOfRange(28, packed.size)
        val keySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, 100_000, 256)
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(keySpec).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val plain = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        return importJson(plain, fallback)
    }

    fun exportJson(config: ServerConfig): String {
        val profilesArr = JSONArray().apply {
            config.profiles.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("baseUrl", p.baseUrl)
                        put("authToken", p.authToken)
                        put("fallbackUrl", p.fallbackUrl)
                        put("wolMac", p.wolMac)
                        put("wolBroadcast", p.wolBroadcast)
                    }
                )
            }
        }
        return JSONObject().apply {
            put("version", 1)
            put("baseUrl", config.normalizedBaseUrl)
            put("fallbackUrl", config.normalizedFallbackUrl)
            put("authToken", config.authToken)
            put("useDemoMode", config.useDemoMode)
            put("profiles", profilesArr)
            put("activeProfileId", config.activeProfileId)
            put("pinnedServiceIds", JSONArray(config.pinnedServiceIds))
            put("connectionMode", config.connectionMode.name)
            put("sshHost", config.sshHost)
            put("sshPort", config.sshPort)
            put("sshUser", config.sshUser)
            put("wolMac", config.wolMac)
            put("wolBroadcast", config.wolBroadcast)
            put("biometricSafeMode", config.biometricSafeMode)
        }.toString(2)
    }

    fun importJson(rawJson: String, fallback: ServerConfig): ServerConfig {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("profiles") ?: JSONArray()
        val profiles = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    ServerProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Server"),
                        baseUrl = obj.optString("baseUrl", ""),
                        authToken = obj.optString("authToken", ""),
                        fallbackUrl = obj.optString("fallbackUrl", ""),
                        wolMac = obj.optString("wolMac", ""),
                        wolBroadcast = obj.optString("wolBroadcast", "255.255.255.255")
                    )
                )
            }
        }
        val pinnedArr = root.optJSONArray("pinnedServiceIds") ?: JSONArray()
        val pinned = buildList {
            for (i in 0 until pinnedArr.length()) {
                val s = pinnedArr.optString(i, "").trim()
                if (s.isNotEmpty()) add(s)
            }
        }
        val mode = runCatching {
            ConnectionMode.valueOf(root.optString("connectionMode", fallback.connectionMode.name))
        }.getOrDefault(fallback.connectionMode)
        return fallback.copy(
            baseUrl = root.optString("baseUrl", fallback.baseUrl),
            fallbackUrl = root.optString("fallbackUrl", fallback.fallbackUrl),
            authToken = root.optString("authToken", fallback.authToken),
            useDemoMode = root.optBoolean("useDemoMode", false),
            profiles = profiles.ifEmpty { fallback.profiles },
            activeProfileId = root.optString("activeProfileId", "").takeIf { it.isNotBlank() } ?: profiles.firstOrNull()?.id,
            pinnedServiceIds = pinned.ifEmpty { fallback.pinnedServiceIds },
            connectionMode = mode,
            sshHost = root.optString("sshHost", fallback.sshHost),
            sshPort = root.optInt("sshPort", fallback.sshPort),
            sshUser = root.optString("sshUser", fallback.sshUser),
            wolMac = root.optString("wolMac", fallback.wolMac),
            wolBroadcast = root.optString("wolBroadcast", fallback.wolBroadcast),
            biometricSafeMode = root.optBoolean("biometricSafeMode", fallback.biometricSafeMode)
        )
    }

    fun parseQrUri(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("servermonitor://", ignoreCase = true)) {
            val uri = android.net.Uri.parse(trimmed)
            val url = uri.getQueryParameter("url")?.trim().orEmpty()
            val token = uri.getQueryParameter("token")?.trim().orEmpty()
            if (url.isNotBlank()) return url to token
        }
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            val url = obj?.optString("url", "")?.trim().orEmpty()
            val token = obj?.optString("token", "")?.trim().orEmpty()
            if (url.isNotBlank()) return url to token
        }
        return null
    }
}
