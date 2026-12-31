package com.bhavya.ai.data.local

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {
    companion object {
        private const val PREF_NAME = "bhavya_prefs"
        private const val KEY_ASSISTANT_NAME = "assistant_name"
        private const val KEY_WAKE_PHRASE = "wake_phrase"
        const val DEFAULT_NAME = "Bhavya AI"
        const val DEFAULT_WAKE_PHRASE = "Hey Gemi"
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getAssistantName(): String =
        prefs.getString(KEY_ASSISTANT_NAME, DEFAULT_NAME) ?: DEFAULT_NAME

    fun setAssistantName(name: String) {
        prefs.edit().putString(KEY_ASSISTANT_NAME, name.trim()).apply()
    }

    fun getWakePhrase(): String =
        prefs.getString(KEY_WAKE_PHRASE, DEFAULT_WAKE_PHRASE) ?: DEFAULT_WAKE_PHRASE

    fun setWakePhrase(phrase: String) {
        prefs.edit().putString(KEY_WAKE_PHRASE, phrase.trim()).apply()
    }

    fun resetToDefaults() {
        prefs.edit()
            .putString(KEY_ASSISTANT_NAME, DEFAULT_NAME)
            .putString(KEY_WAKE_PHRASE, DEFAULT_WAKE_PHRASE)
            .apply()
    }
}
