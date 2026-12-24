package com.bhavya.ai.utils

import android.content.Context
import android.util.Log
import com.alphacephei.vosk.Model
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads the small English Vosk model once, extracts it privately, and
 * validates it by opening it with the Vosk native engine.
 *
 * The model is downloaded at runtime (not bundled in the APK) to keep the
 * application package small. An internet connection is needed for first setup.
 */
object VoskModelManager {
    private const val TAG = "VoskModelManager"
    private const val MODEL_NAME = "vosk-model-small-en-us-0.15"
    private const val MODEL_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

    suspend fun ensureModelAvailable(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val modelDir = File(appContext.filesDir, MODEL_NAME)
        val stagingDir = File(appContext.filesDir, "$MODEL_NAME-staging")
        val zipFile = File(appContext.cacheDir, "$MODEL_NAME.zip")

        try {
            if (isValidModel(modelDir)) {
                Log.i(TAG, "Existing Vosk model validated.")
                return@withContext true
            }

            modelDir.deleteRecursively()
            stagingDir.deleteRecursively()
            zipFile.delete()

            downloadModel(zipFile)
            extractSafely(zipFile, stagingDir)

            val extractedModel = findModelRoot(stagingDir)
                ?: throw IllegalStateException("The downloaded archive does not contain a Vosk model.")

            if (!extractedModel.copyRecursively(modelDir, overwrite = true)) {
                throw IllegalStateException("Could not move extracted model into app storage.")
            }

            if (!isValidModel(modelDir)) {
                throw IllegalStateException("Vosk could not open the downloaded model.")
            }

            Log.i(TAG, "Vosk model downloaded and validated.")
            true
        } catch (error: Exception) {
            Log.e(TAG, "Model setup failed.", error)
            modelDir.deleteRecursively()
            false
        } finally {
            zipFile.delete()
            stagingDir.deleteRecursively()
        }
    }

    private fun downloadModel(destination: File) {
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            requestMethod = "GET"
            instanceFollowRedirects = true
        }

        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Model download failed: HTTP ${connection.responseCode}")
            }
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
            if (!destination.exists() || destination.length() == 0L) {
                throw IllegalStateException("Downloaded model archive is empty.")
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Rejects ZIP entries that escape the staging directory (ZIP-slip protection).
     */
    private fun extractSafely(zipFile: File, destination: File) {
        destination.mkdirs()
        val canonicalRoot = destination.canonicalFile
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val output = File(destination, entry.name).canonicalFile
                if (output != canonicalRoot && !output.path.startsWith(canonicalRoot.path + File.separator)) {
                    throw SecurityException("Unsafe path in model archive.")
                }

                if (entry.isDirectory) {
                    output.mkdirs()
                } else {
                    output.parentFile?.mkdirs()
                    FileOutputStream(output).use { fileOutput -> zip.copyTo(fileOutput) }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private fun findModelRoot(directory: File): File? {
        if (File(directory, "am").isDirectory && File(directory, "conf").isDirectory) {
            return directory
        }
        return directory.listFiles()
            ?.asSequence()
            ?.filter { it.isDirectory }
            ?.mapNotNull { findModelRoot(it) }
            ?.firstOrNull()
    }

    private fun isValidModel(directory: File): Boolean {
        if (!directory.isDirectory ||
            !File(directory, "am").isDirectory ||
            !File(directory, "conf").isDirectory
        ) return false

        return try {
            Model(directory.absolutePath).use { }
            true
        } catch (error: Exception) {
            Log.w(TAG, "Vosk model validation failed.", error)
            false
        }
    }
}
