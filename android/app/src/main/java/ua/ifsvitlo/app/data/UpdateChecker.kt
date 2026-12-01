package ua.ifsvitlo.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ua.ifsvitlo.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val version: String,
    val releaseNotes: String,
    val downloadUrl: String
)

object UpdateChecker {
    private const val RELEASES_URL =
        "https://api.github.com/repos/Lixer666/if-svitlo/releases/latest"

    suspend fun checkForUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "if-svitlo-android")
            }
            if (conn.responseCode != 200) return@withContext null

            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            val tag = json.optString("tag_name", "").removePrefix("v").trim()
            if (tag.isEmpty() || !isNewerVersion(tag, BuildConfig.VERSION_NAME)) {
                return@withContext null
            }

            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").ifEmpty { null }
                        break
                    }
                }
            }

            val finalUrl = apkUrl ?: json.optString("html_url", "")
            if (finalUrl.isEmpty()) return@withContext null

            AppUpdateInfo(
                version = tag,
                releaseNotes = json.optString("body", "").ifBlank { "Доступна нова версія застосунку." },
                downloadUrl = finalUrl
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val rParts = remote.split(".").mapNotNull { it.toIntOrNull() }
        val lParts = local.split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
