package com.bhavya.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import android.app.AlertDialog
import java.io.File
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.bhavya.ai.data.local.AppPreferences
import com.bhavya.ai.utils.AppUpdateManager
import com.bhavya.ai.utils.AvailableAppUpdate
import com.bhavya.ai.utils.CommandParser
import com.bhavya.ai.utils.WakeWordMatcher
import com.bhavya.ai.speech.BhavyaWakeWordService
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var assistantName: EditText
    private lateinit var wakePhrase: EditText
    private lateinit var preferences: AppPreferences
    private var ttsReady = false
    private val requestAudio = 101
    private val requestSpeech = 102
    private val requestInstallPermission = 103
    private val requestWakePermissions = 104
    private var pendingUpdateFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = AppPreferences(this)
        tts = TextToSpeech(this, this)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 40)
        }
        val heading = TextView(this).apply { text = "Bhavya AI"; textSize = 30f }
        val nameLabel = TextView(this).apply { text = "Assistant name"; textSize = 16f }
        assistantName = EditText(this).apply {
            hint = "Bhavya AI"
            setText(preferences.getAssistantName())
        }
        val phraseLabel = TextView(this).apply { text = "Preferred wake phrase"; textSize = 16f }
        wakePhrase = EditText(this).apply {
            hint = "Hey Gemi"
            setText(preferences.getWakePhrase())
        }
        preview = TextView(this).apply { textSize = 14f }
        val save = Button(this).apply {
            text = "Save preferences"
            setOnClickListener { savePreferences() }
        }
        val startWakeWord = Button(this).apply {
            text = "Start Hey Gemi (background listening)"
            setOnClickListener { requestWakeWordPermissions() }
        }
        val stopWakeWord = Button(this).apply {
            text = "Stop background listening"
            setOnClickListener {
                stopService(Intent(this@MainActivity, BhavyaWakeWordService::class.java))
                status.text = "Background listening stopped."
            }
        }
        val listen = Button(this).apply {
            text = "Speak"
            setOnClickListener { startListening() }
        }
        val checkUpdates = Button(this).apply {
            text = "Check for app updates"
            setOnClickListener { checkForUpdates() }
        }
        status = TextView(this).apply {
            text = "Ready. Start Hey Gemi for hands-free listening, or tap Speak to use the original voice input."
            textSize = 16f
        }

        listOf(heading, nameLabel, assistantName, phraseLabel, wakePhrase, preview, save, startWakeWord, stopWakeWord, listen, checkUpdates, status)
            .forEach(layout::addView)
        setContentView(layout)

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updatePreview()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        assistantName.addTextChangedListener(watcher)
        wakePhrase.addTextChangedListener(watcher)
        updatePreview()
        checkForUpdates()
    }

    private fun checkForUpdates() {
        AppUpdateManager.check(this, object : AppUpdateManager.Callback {
            override fun onStatus(message: String) { status.text = message }
            override fun onUpToDate() { status.text = "Bhavya AI is already up to date." }
            override fun onError(message: String) { status.text = "Update check failed: $message" }
            override fun onDownloaded(file: File) {
                status.text = "Update downloaded and verified."
                pendingUpdateFile = file
                installDownloadedUpdate(file)
            }
            override fun onUpdateAvailable(update: AvailableAppUpdate) {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Update available")
                    .setMessage("Bhavya AI ${update.versionName} is available. Download and install it now?")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Download") { _, _ ->
                        AppUpdateManager.download(update, this@MainActivity, this)
                    }
                    .show()
            }
        })
    }

    private fun installDownloadedUpdate(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            status.text = "Allow Bhavya AI to install updates, then return to the app."
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(settingsIntent, requestInstallPermission)
            return
        }
        try {
            val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(installIntent)
            status.text = "Android installer opened. Confirm the update to finish."
        } catch (e: Exception) {
            status.text = "Could not open installer: ${e.message}"
        }
    }

    private fun updatePreview() {
        val name = assistantName.text.toString().trim().ifBlank { "Bhavya AI" }
        val phrase = wakePhrase.text.toString().trim().ifBlank { "Hey Gemi" }
        preview.text = "Assistant: $name\nPreferred wake phrase: $phrase\nUse Start Hey Gemi to enable offline background listening."
    }

    private fun savePreferences() {
        val name = assistantName.text.toString().trim()
        val phrase = wakePhrase.text.toString().trim()
        if (name.isBlank() || phrase.isBlank()) {
            Toast.makeText(this, "Please enter both an assistant name and a wake phrase.", Toast.LENGTH_SHORT).show()
            return
        }
        preferences.setAssistantName(name)
        preferences.setWakePhrase(phrase)
        status.text = "Preferences saved. Start Hey Gemi to use background listening."
        Toast.makeText(this, "Assistant preferences saved.", Toast.LENGTH_SHORT).show()
        updatePreview()
    }

    private fun requestWakeWordPermissions() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        ) {
            requestPermissions(permissions.toTypedArray(), requestWakePermissions)
        } else {
            startWakeWordService()
        }
    }

    private fun startWakeWordService() {
        try {
            val serviceIntent = Intent(this, BhavyaWakeWordService::class.java).apply {
                action = BhavyaWakeWordService.ACTION_START
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            status.text = "Starting Hey Gemi. The first setup downloads the offline Hindi model."
        } catch (error: Exception) {
            status.text = "Could not start Hey Gemi: ${error.message}"
        }
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudio)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ${preferences.getAssistantName()}")
        }
        try {
            startActivityForResult(intent, requestSpeech)
        } catch (_: Exception) {
            status.text = "Speech recognition is not available on this device."
            speakToUser("Speech recognition is not available.")
        }
    }

    @Deprecated("Retained for broad device compatibility in this starter.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestInstallPermission) {
            pendingUpdateFile?.let { installDownloadedUpdate(it) }
            return
        }
        if (requestCode == requestSpeech && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isBlank()) {
                status.text = "I didn't catch that."
                speakToUser("I didn't catch that. Please try again.")
                return
            }

            status.text = "You said: $spoken"

            val assistantName = preferences.getAssistantName()
            val command = WakeWordMatcher.extractCommand(
                spoken,
                preferences.getWakePhrase(),
                assistantName
            )

            if (command == null) {
                status.append("\nWake phrase not detected. Start your request with: ${preferences.getWakePhrase()}")
                speakToUser("Please start with ${preferences.getWakePhrase()}.")
                return
            }

            if (command.isBlank()) {
                status.append("\nWake phrase detected. Please tap Speak again and say your command.")
                speakToUser("I'm listening. Please say your command.")
                return
            }

            val handled = CommandParser.parseAndExecute(this, command, ::speakToUser)
            if (!handled) {
                speakToUser("I heard $command, but I don't know that command yet. $assistantName is still learning.")
                status.append("\nWake phrase detected, but the command is not supported yet.")
            }
        }
    }

    private fun speakToUser(message: String) {
        if (!ttsReady) {
            status.text = "$message (Text-to-speech is not ready yet.)"
            return
        }
        configurePreferredVoice(message)
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "bhavya_reply")
    }

    /**
     * Android does not expose a reliable gender field for TTS voices. Prefer voices
     * whose IDs/names identify them as female, prefer locally installed voices,
     * and fall back to the requested language with a modest pitch adjustment.
     */
    private fun configurePreferredVoice(message: String) {
        val containsDevanagari = message.any {
            Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI
        }
        val requestedLocale = if (containsDevanagari) {
            Locale.forLanguageTag("hi-IN")
        } else {
            Locale.forLanguageTag("en-IN")
        }

        var languageResult = tts.setLanguage(requestedLocale)
        var activeLocale = requestedLocale
        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            activeLocale = Locale.getDefault()
            languageResult = tts.setLanguage(activeLocale)
        }
        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            activeLocale = Locale.US
            tts.setLanguage(activeLocale)
        }

        val languageVoices = tts.voices.orEmpty().filter {
            it.locale.language == activeLocale.language
        }
        val femaleVoice = languageVoices
            .filter { voice ->
                val voiceId = voice.name.lowercase(Locale.ROOT)
                voiceId.contains("female") ||
                    voiceId.contains("feminine") ||
                    voiceId.contains("hi-in-x-hia")
            }
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { if (it.locale.country == activeLocale.country) 0 else 1 }
            )
            .firstOrNull()

        val fallbackVoice = languageVoices
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { if (it.locale.country == activeLocale.country) 0 else 1 }
            )
            .firstOrNull()

        val selectedVoice = femaleVoice ?: fallbackVoice
        if (selectedVoice != null) {
            tts.voice = selectedVoice
        }

        tts.setPitch(if (femaleVoice != null) 1.0f else 1.06f)
        tts.setSpeechRate(0.96f)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudio && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else if (requestCode == requestAudio) {
            status.text = "Microphone permission is required for speech input."
        } else if (requestCode == requestWakePermissions) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startWakeWordService()
            } else {
                status.text = "Microphone permission is required for Hey Gemi."
            }
        }
    }

    override fun onInit(statusCode: Int) {
        ttsReady = statusCode == TextToSpeech.SUCCESS
        if (ttsReady) {
            configurePreferredVoice("नमस्ते")
        } else if (::status.isInitialized) {
            status.text = "Text-to-speech is unavailable."
        }
    }

    override fun onDestroy() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
