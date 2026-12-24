package com.bhavya.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var assistantName: EditText
    private lateinit var wakePhrase: EditText
    private val requestAudio = 101
    private val requestSpeech = 102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val prefs = getSharedPreferences("bhavya_ai", MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 40)
        }
        val heading = TextView(this).apply { text = "Bhavya AI"; textSize = 30f }
        assistantName = EditText(this).apply {
            hint = "Assistant name"
            setText(prefs.getString("assistant_name", "Bhavya AI"))
        }
        wakePhrase = EditText(this).apply {
            hint = "Preferred wake phrase (saved only)"
            setText(prefs.getString("wake_phrase", "Hey Bhavya"))
        }
        val save = Button(this).apply {
            text = "Save preferences"
            setOnClickListener {
                prefs.edit().putString("assistant_name", assistantName.text.toString())
                    .putString("wake_phrase", wakePhrase.text.toString()).apply()
                status.text = "Preferences saved."
            }
        }
        val listen = Button(this).apply {
            text = "Speak"
            setOnClickListener { startListening() }
        }
        status = TextView(this).apply {
            text = "Tap Speak to use your phone's speech recognition."
            textSize = 16f
        }
        listOf(heading, assistantName, wakePhrase, save, listen, status).forEach(layout::addView)
        setContentView(layout)
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudio)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Bhavya AI")
        }
        try { startActivityForResult(intent, requestSpeech) }
        catch (_: Exception) { status.text = "Speech recognition is not available on this device." }
    }

    @Deprecated("Retained for broad device compatibility in this starter.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestSpeech && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            status.text = if (spoken.isBlank()) "I didn't catch that." else "You said: $spoken"
            if (spoken.isNotBlank()) {
                val name = assistantName.text.toString().ifBlank { "Bhavya AI" }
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
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}
