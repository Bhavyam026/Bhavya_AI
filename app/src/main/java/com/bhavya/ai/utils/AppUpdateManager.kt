package com.bhavya.ai.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

data class AvailableAppUpdate(val versionCode: Long, val versionName: String, val apkUrl: String, val sha256: String)

object AppUpdateManager {
    private const val RELEASE_API = "https://api.github.com/repos/Bhavyam026/Bhavya_AI/releases/latest"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    interface Callback {
        fun onStatus(message: String)
        fun onUpdateAvailable(update: AvailableAppUpdate)
        fun onUpToDate()
        fun onDownloaded(file: File)
        fun onError(message: String)
    }

    fun check(context: Context, callback: Callback) {
        executor.execute {
            try {
                callbackStatus(callback, "Checking for updates…")
                val release = getJson(RELEASE_API)
                val assets = release.optJSONArray("assets") ?: error("Release assets were not found.")
                var manifestUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name") == "latest.json") {
                        manifestUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                val manifest = getJson(manifestUrl ?: error("Update information is missing from the latest release."))
                val update = AvailableAppUpdate(
                    manifest.getLong("versionCode"),
                    manifest.optString("versionName", "New version"),
                    manifest.getString("apkUrl"),
                    manifest.getString("sha256").lowercase()
                )
                val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
                if (update.versionCode <= installed) mainHandler.post { callback.onUpToDate() }
                else mainHandler.post { callback.onUpdateAvailable(update) }
            } catch (e: Exception) {
                mainHandler.post { callback.onError(e.message ?: "Could not check for updates.") }
            }
        }
    }

    fun download(update: AvailableAppUpdate, context: Context, callback: Callback) {
        executor.execute {
            try {
                callbackStatus(callback, "Downloading Bhavya AI ${update.versionName}…")
                val connection = (URL(update.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "BhavyaAI-Android")
                }
                try {
                    if (connection.responseCode !in 200..299) error("APK download failed (HTTP ${connection.responseCode}).")
                    val target = File(context.cacheDir, "bhavya-ai-update.apk")
                    connection.inputStream.use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
                    if (!sha256(target).equals(update.sha256, ignoreCase = true)) {
                        target.delete()
                        throw SecurityException("Downloaded APK integrity check failed.")
                    }
                    mainHandler.post { callback.onDownloaded(target) }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                mainHandler.post { callback.onError(e.message ?: "APK download failed.") }
            }
        }
    }

    private fun getJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "BhavyaAI-Android")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            if (connection.responseCode !in 200..299) error("Update server returned HTTP ${connection.responseCode}.")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun callbackStatus(callback: Callback, message: String) {
        mainHandler.post { callback.onStatus(message) }
    }
}
