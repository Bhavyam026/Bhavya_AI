package com.bhavya.ai.speech

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import com.bhavya.ai.MainActivity
import com.bhavya.ai.data.local.AppPreferences
import com.bhavya.ai.utils.CommandParser
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.Locale

/**
 * Foreground microphone service for local Vosk wake-word and offline command recognition.
 * Listening is started explicitly by the user while Bhavya AI is visible.
 */
class BhavyaWakeWordService : Service(), TextToSpeech.OnInitListener {
    @Volatile private var running = false
    @Volatile private var speaking = false
    @Volatile private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var started = false

    companion object {
        private const val TAG = "BhavyaWakeWord"
        private const val CHANNEL_ID = "bhavya_wake_word"
        private const val NOTIFICATION_ID = 5101
        private const val SAMPLE_RATE = 16_000
        private const val COMMAND_IDLE_TIMEOUT_MS = 12_000L
        const val ACTION_START = "com.bhavya.ai.speech.START_WAKE_WORD"
        const val ACTION_STOP = "com.bhavya.ai.speech.STOP_WAKE_WORD"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!started) {
            started = true
            val notification = buildNotification("Preparing offline voice recognition…")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            running = true
            worker = Thread({ runRecognitionLoop() }, "BhavyaVoskAudio").also { it.start() }
        }
        return START_STICKY
    }

    private fun runRecognitionLoop() {
        var model: Model? = null
        var recognizer: Recognizer? = null
        try {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                updateNotification("Microphone permission is required. Open Bhavya AI to allow it.")
                stopSelf()
                return
            }

            val modelDirectory = VoskModelManager.getOrInstall(this) { updateNotification(it) }
            if (!running) return

            updateNotification("Hey Gemi is active. Say your wake phrase.")
            model = Model(modelDirectory.absolutePath)
            recognizer = Recognizer(model, SAMPLE_RATE.toFloat())

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("This device does not support the required microphone format.")

            val bufferSize = maxOf(minBuffer * 2, SAMPLE_RATE)
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            audioRecord = recorder
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                audioRecord = null
                throw IllegalStateException("Microphone could not be initialized.")
            }

            acquireWakeLock()
            recorder.startRecording()
            val buffer = ByteArray(bufferSize)
            var commandMode = false
            var lastCommandAt = 0L
            val preferences = AppPreferences(this)

            while (running) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read < 0) {
                    if (running) throw IllegalStateException("Microphone read failed ($read).")
                    break
                }

                val now = android.os.SystemClock.elapsedRealtime()
                if (commandMode && now - lastCommandAt > COMMAND_IDLE_TIMEOUT_MS) {
                    commandMode = false
                    updateNotification("Hey Gemi is active. Say your wake phrase.")
                }

                // Discard TTS output from the recognizer to avoid hearing the assistant's own voice.
                if (read > 0 && !speaking && recognizer.acceptWaveForm(buffer, read)) {
                    val recognizedText = JSONObject(recognizer.result).optString("text").trim()
                    if (recognizedText.isBlank()) continue

                    if (!commandMode) {
                        val command = extractWakeCommand(
                            recognizedText,
                            preferences.getWakePhrase(),
                            preferences.getAssistantName()
                        ) ?: continue

                        commandMode = true
                        lastCommandAt = now
                        updateNotification("Listening for your command…")
                        if (command.isBlank()) {
                            speak("Haan, boliye.")
                        } else {
                            executeCommand(command)
                        }
                    } else {
                        val command = extractWakeCommand(
                            recognizedText,
                            preferences.getWakePhrase(),
                            preferences.getAssistantName()
                        ) ?: recognizedText
                        if (command.isNotBlank()) {
                            lastCommandAt = now
                            executeCommand(command)
                        }
                    }
                }
            }
        } catch (error: LinkageError) {
            Log.e(TAG, "Vosk native library could not be loaded", error)
            updateNotification("Vosk native library is incompatible with this device. Listening stopped safely.")
        } catch (error: Exception) {
            Log.e(TAG, "Offline voice service stopped", error)
            updateNotification("Voice service stopped: ${error.message ?: "initialization error"}")
            if (error is java.net.UnknownHostException || error is java.net.SocketTimeoutException) {
                speak("Internet is needed once to download the offline voice model. Connect Wi-Fi or mobile data and try again.")
            } else {
                speak("Offline voice recognition could not start. Please open Bhavya AI and try again.")
            }
        } finally {
            running = false
            try { audioRecord?.stop() } catch (_: Exception) { }
            try { audioRecord?.release() } catch (_: Exception) { }
            audioRecord = null
            try { recognizer?.close() } catch (_: Exception) { }
            try { model?.close() } catch (_: Exception) { }
            releaseWakeLock()
            if (started) stopSelf()
        }
    }

    private fun extractWakeCommand(text: String, preferredPhrase: String, assistantName: String): String? {
        val normalized = text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val aliases = listOf(
            preferredPhrase.lowercase(Locale.ROOT),
            "hey gemi", "hey jemi", "hey gemmy", "hey gemy",
            "हे गेमी", "हे जेमी", "हे जीमी"
        ).distinct().sortedByDescending { it.length }

        for (alias in aliases) {
            val normalizedAlias = alias.replace(Regex("\\s+"), " ").trim()
            if (normalized == normalizedAlias) return ""
            if (normalized.startsWith("$normalizedAlias ")) {
                return normalized.removePrefix(normalizedAlias).trim()
            }
        }
        return com.bhavya.ai.utils.WakeWordMatcher.extractCommand(text, preferredPhrase, assistantName)
    }

    private fun executeCommand(command: String) {
        val handled = CommandParser.parseAndExecute(this, command, ::speak)
        if (!handled) {
            speak("Ye offline command abhi supported nahi hai. Online AI chat abhi connect nahi hai.")
        }
        updateNotification("Hey Gemi is listening for your next command.")
    }

    private fun speak(message: String) {
        val engine = tts
        if (engine == null || !ttsReady) return
        speaking = true
        engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "bhavya-service-reply")
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        val engine = tts ?: return
        if (ttsReady) {
            var language = engine.setLanguage(Locale.forLanguageTag("hi-IN"))
            if (language == TextToSpeech.LANG_MISSING_DATA ||
                language == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                engine.setLanguage(Locale.forLanguageTag("en-IN"))
            }
            val voices = engine.voices.orEmpty()
            val female = voices.firstOrNull { voice ->
                val id = voice.name.lowercase(Locale.ROOT)
                (voice.locale.language == "hi" || voice.locale.language == "en") &&
                    (id.contains("female") || id.contains("feminine") || id.contains("hi-in-x-hia")) &&
                    !voice.isNetworkConnectionRequired
            }
            if (female != null) engine.voice = female
            engine.setPitch(if (female != null) 1.0f else 1.06f)
            engine.setSpeechRate(0.96f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { speaking = true }
                override fun onDone(utteranceId: String?) { speaking = false }
                @Deprecated("Deprecated by Android")
                override fun onError(utteranceId: String?) { speaking = false }
            })
        }
    }

    private fun acquireWakeLock() {
        val power = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BhavyaAI:WakeWord").apply {
            setReferenceCounted(false)
            acquire(10L * 60L * 60L * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) { }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bhavya AI voice assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Visible while Hey Gemi microphone listening is active." }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BhavyaWakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Bhavya AI • Hey Gemi")
            .setContentText(message)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        running = false
        try { audioRecord?.stop() } catch (_: Exception) { }
        releaseWakeLock()
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
