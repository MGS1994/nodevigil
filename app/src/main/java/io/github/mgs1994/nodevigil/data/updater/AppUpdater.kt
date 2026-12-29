package io.github.mgs1994.nodevigil.data.updater

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val latestVersion: String,
    val downloadUrl: String,
    val releaseNotes: String,
    val isNewer: Boolean
)

object AppUpdater {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/MGS1994/nodevigil/releases/latest"
    private const val RELEASES_LIST_API =
        "https://api.github.com/repos/MGS1994/nodevigil/releases?per_page=15"
    private const val PREFS_NAME = "nodevigil_updater"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_DISMISSED_VER = "dismissed_ver"
    private const val AUTO_CHECK_INTERVAL_MS = 12L * 3600L * 1000L

    fun shouldAutoCheck(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        return System.currentTimeMillis() - last >= AUTO_CHECK_INTERVAL_MS
    }

    fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()
    }

    fun isDismissed(context: Context, version: String): Boolean {
        val dismissed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_VER, null)
        return dismissed == version
    }

    fun dismissVersion(context: Context, version: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DISMISSED_VER, version).apply()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun currentVersionName(context: Context): String {
        return runCatching {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.3.0"
        }.getOrDefault("1.3.0")
    }

    suspend fun checkForUpdate(context: Context): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val isBetaBuild = io.github.mgs1994.nodevigil.BuildConfig.IS_BETA
            val apiUrl = if (isBetaBuild) RELEASES_LIST_API else LATEST_RELEASE_API
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IOException("GitHub API ${resp.code}")
                text
            }
            val json = if (isBetaBuild) {
                val arr = org.json.JSONArray(body)
                var chosen: JSONObject? = null
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (item.optBoolean("draft", false)) continue
                    val tagLower = item.optString("tag_name", "").lowercase()
                    val isPre = item.optBoolean("prerelease", false) || tagLower.contains("beta")
                    if (!isPre) continue
                    if (findApkUrl(item, wantBeta = true).isNotBlank()) {
                        chosen = item
                        break
                    }
                }
                chosen ?: throw IOException("No beta release with APK found")
            } else {
                JSONObject(body)
            }
            val tag = json.optString("tag_name", "").removePrefix("v").trim()
            val notes = json.optString("body", "")
            val apkUrl = findApkUrl(json, wantBeta = isBetaBuild)
            if (tag.isBlank() || apkUrl.isBlank()) {
                throw IOException(if (isBetaBuild) "No beta APK asset found" else "No APK asset found in latest release")
            }
            val current = currentVersionName(context).removePrefix("v").trim()
            AppReleaseInfo(
                latestVersion = tag,
                downloadUrl = apkUrl,
                releaseNotes = notes,
                isNewer = isVersionNewer(tag, current)
            )
        }
    }

    private fun findApkUrl(releaseJson: JSONObject, wantBeta: Boolean): String {
        val assets = releaseJson.optJSONArray("assets") ?: return ""
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val url = a.optString("browser_download_url", "")
            val name = a.optString("name", url).lowercase()
            if (!url.endsWith(".apk", ignoreCase = true) || name.contains("-fdroid") || name.startsWith("store-")) {
                continue
            }
            if (wantBeta && name.contains("beta")) return url
            if (!wantBeta && !name.contains("beta")) return url
        }
        return ""
    }

    suspend fun downloadAndInstall(context: Context, downloadUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "nodevigil-update.apk")
            val req = Request.Builder().url(downloadUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
                val stream = resp.body?.byteStream() ?: throw IOException("Empty download body")
                apkFile.outputStream().use { out ->
                    stream.copyTo(out)
                }
            }
            withContext(Dispatchers.Main) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !context.packageManager.canRequestPackageInstalls()
                ) {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(permIntent)
                } else {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        apkFile
                    )
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(installIntent)
                }
            }
        }
    }

    internal fun isVersionNewer(candidate: String, current: String): Boolean {
        val a = candidate.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val b = current.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }
}
