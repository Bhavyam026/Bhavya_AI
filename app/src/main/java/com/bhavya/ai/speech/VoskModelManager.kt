package com.bhavya.ai.speech

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads and installs the official Vosk small Hindi model once into app-private storage.
 * The downloaded model is only used locally after installation.
 */
object VoskModelManager {
    private const val MODEL_DIRECTORY = "vosk-model-small-hi-0.22"
    private const val MODEL_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip"
    private const val MAX_ARCHIVE_BYTES = 100L * 1024L * 1024L
    private const val MAX_EXPANDED_BYTES = 180L * 1024L * 1024L

    @Synchronized
    fun getOrInstall(context: Context, onStatus: (String) -> Unit = {}): File {
        val parent = File(context.filesDir, "vosk")
        val installed = File(parent, MODEL_DIRECTORY)
        if (isValidModel(installed)) return installed

        if (!parent.exists() && !parent.mkdirs()) {
            throw IllegalStateException("Could not create private model directory.")
        }

        val archive = File(parent, "$MODEL_DIRECTORY.zip.part")
        val temp = File(parent, "$MODEL_DIRECTORY.tmp")
        deleteRecursively(temp)
        archive.delete()

        onStatus("Downloading offline Hindi voice model (about 42 MB)…")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "BhavyaAI-Android")
        }

        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Model download failed (HTTP $code).")
            }
            val length = connection.contentLengthLong
            if (length > MAX_ARCHIVE_BYTES) {
                throw IllegalStateException("Model archive is larger than expected.")
            }

            connection.inputStream.use { input ->
                FileOutputStream(archive).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw IllegalStateException("Model archive exceeded the size limit.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            if (archive.length() < 1_000_000L) {
                throw IllegalStateException("Downloaded model archive is incomplete.")
            }
        } finally {
            connection.disconnect()
        }

        onStatus("Installing offline Hindi voice model…")
        if (!temp.mkdirs()) {
            throw IllegalStateException("Could not prepare model installation folder.")
        }

        try {
            unzipSafely(archive, temp)
            val extracted = File(temp, MODEL_DIRECTORY)
            if (!isValidModel(extracted)) {
                throw IllegalStateException("The downloaded archive did not contain a valid Vosk model.")
            }

            deleteRecursively(installed)
            if (!extracted.renameTo(installed)) {
                throw IllegalStateException("Could not finalize the offline model installation.")
            }
            File(installed, ".bhavya-model-ready").writeText("hi-0.22")
            onStatus("Offline Hindi voice model is ready.")
            return installed
        } catch (error: Exception) {
            deleteRecursively(temp)
            installed.deleteRecursively()
            throw error
        } finally {
            archive.delete()
            deleteRecursively(temp)
        }
    }

    private fun unzipSafely(archive: File, destination: File) {
        var expandedBytes = 0L
        var entries = 0
        ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entries > 20_000) throw IllegalStateException("Model archive has too many files.")

                val name = entry.name.replace('\\\\', '/')
                if (name.startsWith("/") || name.split('/').any { it == ".." }) {
                    throw IllegalStateException("Unsafe path found in model archive.")
                }
                val prefix = "$MODEL_DIRECTORY/"
                if (!name.startsWith(prefix)) {
                    zip.closeEntry()
                    continue
                }

                val relative = name.removePrefix(prefix)
                if (relative.isBlank()) {
                    zip.closeEntry()
                    continue
                }
                val output = File(destination, "$MODEL_DIRECTORY/$relative")
                val canonicalRoot = destination.canonicalFile
                val canonicalOutput = output.canonicalFile
                if (!canonicalOutput.path.startsWith(canonicalRoot.path + File.separator)) {
                    throw IllegalStateException("Model archive contains an invalid file path.")
                }

                if (entry.isDirectory) {
                    if (!output.exists() && !output.mkdirs()) {
                        throw IllegalStateException("Could not create model folder.")
                    }
                } else {
                    output.parentFile?.let { if (!it.exists() && !it.mkdirs()) {
                        throw IllegalStateException("Could not create model subfolder.")
                    } }
                    BufferedOutputStream(FileOutputStream(output)).use { out ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            if (expandedBytes > MAX_EXPANDED_BYTES) {
                                throw IllegalStateException("Expanded model exceeded the size limit.")
                            }
                            out.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun isValidModel(directory: File): Boolean =
        File(directory, "am/final.mdl").isFile &&
            File(directory, "conf/model.conf").isFile

    private fun deleteRecursively(file: File) {
        if (file.exists()) file.deleteRecursively()
    }
}
