package com.bhavya.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.bhavya.ai.data.local.AppPreferences
import com.bhavya.ai.utils.CommandParser
import com.bhavya.ai.utils.VoskModelManager
import com.bhavya.ai.utils.WakeWordMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var assistantName: EditText
    private lateinit var wakePhrase: EditText
    private lateinit var preferences: AppPreferences
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ttsReady = false
    private val requestAudio = 101
    private val requestSpeech = 102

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
            hint = "e.g. Jarvis"
            setText(preferences.getAssistantName())
        }
        val phraseLabel = TextView(this).apply { text = "Preferred wake phrase"; textSize = 16f }
        wakePhrase = EditText(this).apply {
            hint = "e.g. Hey Jarvis"
            setText(preferences.getWakePhrase())
        }
        preview = TextView(this).apply { textSize = 14f }
        val save = Button(this).apply {
            text = "Save preferences"
            setOnClickListener { savePreferences() }
        }
        val listen = Button(this).apply {
            text = "Speak"
            setOnClickListener { startListening() }
        }
        status = TextView(this).apply {
            text = "Preparing offline speech model..."
            textSize = 16f
        }

        listOf(heading, nameLabel, assistantName, phraseLabel, wakePhrase, preview, save, listen, status)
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
        prepareOfflineModel()
    }

    private fun prepareOfflineModel() {
        status.text = "Downloading offline English speech model. Keep internet connected..."
        activityScope.launch {
            val ready = VoskModelManager.ensureModelAvailable(this@MainActivity)
            if (isFinishing || isDestroyed) return@launch
            status.text = if (ready) {
                "Offline English speech model downloaded and validated. Background wake-word listening is not active yet."
            } else {
                "Offline model setup failed. Check internet/storage and reopen the app to retry."
            }
        }
    }

    private fun updatePreview() {
        val name = assistantName.text.toString().trim().ifBlank { "Bhavya" }
        val phrase = wakePhrase.text.toString().trim().ifBlank { "Hey Bhavya" }
        preview.text = "Assistant: $name\nPreferred wake phrase: $phrase\nNote: Background wake-word detection is not active yet."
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
        status.text = "Preferences saved. Always-on wake-word detection is not active yet."
        Toast.makeText(this, "Assistant preferences saved.", Toast.LENGTH_SHORT).show()
        updatePreview()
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
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "bhavya_reply")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudio && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
        else if (requestCode == requestAudio) status.text = "Microphone permission is required for speech input."
    }

    override fun onInit(statusCode: Int) {
        ttsReady = statusCode == TextToSpeech.SUCCESS
        if (ttsReady) {
            val result = tts.setLanguage(Locale.getDefault())
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        } else if (::status.isInitialized) {
            status.text = "Text-to-speech is unavailable."
        }
    }

    override fun onDestroy() {
        activityScope.cancel()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
