package com.bhavya.ai.utils

import android.content.Context
import android.content.Intent
import android.app.KeyguardManager
import android.provider.MediaStore
import android.provider.AlarmClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Routes recognized speech to supported Android intents.
 * TTS is supplied by the caller so this class stays independent of a Service or Activity.
 */
object CommandParser {

    fun parseAndExecute(
        context: Context,
        command: String,
        speak: (String) -> Unit
    ): Boolean {
        val normalized = command.trim().lowercase(Locale.ROOT)
        if (normalized.isBlank()) return false

        return when {
            normalized.matches(Regex(".*\\b(time|current time)\\b.*")) ||
                normalized.contains("what time") || normalized.contains("समय") || normalized.contains("कितने बजे") -> {
                val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                speak("The current time is $time")
                true
            }

            normalized.matches(Regex(".*\\b(date|today|day)\\b.*")) ||
                normalized.contains("what is the date") || normalized.contains("तारीख") || normalized.contains("आज कौन सा दिन") -> {
                val date = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
                speak("Today is $date")
                true
            }

            normalized.contains("set alarm") || normalized.contains("create alarm") ||\n                normalized.contains("अलार्म लगाओ") || normalized.contains("अलार्म सेट करो") -> {
                setAlarm(context, normalized, speak)
            }

            normalized == "open chrome" || normalized == "launch chrome" ||
                normalized == "open google chrome" || normalized.contains("क्रोम खोलो") -> {
                openApp(context, "com.android.chrome", "Chrome", speak)
                true
            }

            normalized == "open whatsapp" || normalized == "launch whatsapp" ||
                normalized.contains("व्हाट्सएप खोलो") || normalized.contains("ओपन व्हाट्सएप") ||
                normalized.contains("व्हाट्सएप ओपन करो") -> {
                openApp(context, "com.whatsapp", "WhatsApp", speak)
                true
            }

            normalized == "open youtube" || normalized == "launch youtube" ||
                normalized.contains("यूट्यूब खोलो") || normalized.contains("ओपन यूट्यूब") -> {
                openApp(context, "com.google.android.youtube", "YouTube", speak)
                true
            }

            normalized == "open camera" || normalized == "launch camera" ||
                normalized.contains("कैमरा खोलो") || normalized.contains("ओपन कैमरा") -> {
                if (isDeviceLocked(context)) {
                    speak("Your phone is locked. Please unlock it to open Camera.")
                } else {
                    try {
                        context.startActivity(
                            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        speak("Opening Camera")
                    } catch (_: Exception) {
                        speak("I could not open Camera.")
                    }
                }
                true
            }

            normalized == "open settings" || normalized == "go to settings" ||
                normalized == "launch settings" || normalized.contains("सेटिंग्स खोलो") -> {
                if (isDeviceLocked(context)) {
                    speak("Your phone is locked. Please unlock it to open Settings.")
                } else {
                    try {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        speak("Opening Settings")
                    } catch (_: Exception) {
                        speak("I could not open Settings.")
                    }
                }
                true
            }

            normalized.startsWith("search for ") || normalized.startsWith("search ") ||
                normalized.startsWith("google ") -> {
                val query = command.trim()
                    .replace(Regex("(?i)^(search for|search|google)\\s+"), "")
                    .trim()
                if (query.isBlank()) {
                    speak("What should I search for?")
                } else if (isDeviceLocked(context)) {
                    speak("Your phone is locked. Please unlock it to search the web.")
                } else {
                    try {
                        val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                            putExtra("query", query)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        speak("Searching for $query")
                    } catch (_: Exception) {
                        speak("I could not start web search.")
                    }
                }
                true
            }

            else -> false
        }
    }

    private fun isDeviceLocked(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return keyguard.isKeyguardLocked
    }

    private fun openApp(context: Context, packageName: String, label: String, speak: (String) -> Unit) {
        if (isDeviceLocked(context)) {
            speak("Your phone is locked. Please unlock it to open $label.")
            return
        }
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent == null) {
                speak("$label is not installed on your device.")
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                speak("Opening $label")
            }
        } catch (_: Exception) {
            speak("I could not open $label.")
        }
    }

    private fun setAlarm(context: Context, command: String, speak: (String) -> Unit): Boolean {
        val match = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b").find(command)
        if (match == null) {
            speak("Please say the alarm time, for example, set alarm for 5 PM.")
            return true
        }

        val rawHour = match.groupValues[1].toIntOrNull() ?: return false
        val minute = match.groupValues[2].ifBlank { "0" }.toIntOrNull() ?: 0
        val meridiem = match.groupValues[3]
        if (rawHour !in 1..12 || minute !in 0..59) {
            speak("That alarm time is not valid.")
            return true
        }

        var hour = rawHour % 12
        if (meridiem == "pm") hour += 12
        if (meridiem.isBlank()) {
            val now = Calendar.getInstance()
            if (hour <= now.get(Calendar.HOUR_OF_DAY)) hour += 12
        }

        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour % 24)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, "Bhavya AI alarm")
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            speak("Opening the alarm screen.")
            true
        } catch (_: Exception) {
            speak("I could not open the alarm app.")
            true
        }
    }
}
