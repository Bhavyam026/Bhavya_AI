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
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var assistantName: EditText
    private lateinit var wakePhrase: EditText
    private lateinit var preferences: AppPreferences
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
            text = "Tap Speak to use your phone's speech recognition."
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
        status.text = "Preferences saved. The wake phrase is stored, but always-on listening is not available yet."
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
        }
    }

    @Deprecated("Retained for broad device compatibility in this starter.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestSpeech && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            status.text = if (spoken.isBlank()) "I didn't catch that." else "You said: $spoken"
            if (spoken.isNotBlank()) {
                val name = preferences.getAssistantName()
                tts.speak("Hello, I am $name. You said $spoken", TextToSpeech.QUEUE_FLUSH, null, "reply")
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudio && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
        else if (requestCode == requestAudio) status.text = "Microphone permission is required for speech input."
    }

    override fun onInit(statusCode: Int) {
        if (::status.isInitialized && statusCode != TextToSpeech.SUCCESS) status.text = "Text-to-speech is unavailable."
    }

    override fun onDestroy() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
