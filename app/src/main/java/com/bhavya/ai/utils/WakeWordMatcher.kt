package com.bhavya.ai.utils

import java.util.Locale

/**
 * Matches the user's saved wake phrase and common spoken variants.
 *
 * This works on recognized text; it is not an always-on microphone or wake-word engine.
 */
object WakeWordMatcher {

    /**
     * Returns the text after a recognized wake phrase.
     * Returns null when no wake phrase is found, and an empty string when
     * the wake phrase was spoken without a command.
     */
    fun extractCommand(
        text: String,
        preferredWakePhrase: String,
        assistantName: String
    ): String? {
        val normalizedText = normalize(text)
        if (normalizedText.isBlank()) return null

        val name = normalize(assistantName)
        val candidates = buildList {
            add(normalize(preferredWakePhrase))
            add("hey gemi")
            add("hey jemi")
            add("hey gemmy")
            add("हे गेमी")
            add("हे जेमी")
            if (name.isNotBlank()) {
                add("hey $name")
                add("hi $name")
                add("hello $name")
                add("suno $name")
                add(name)
            }
        }.filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }

        for (wakePhrase in candidates) {
            if (normalizedText == wakePhrase) return ""
            if (normalizedText.startsWith("$wakePhrase ")) {
                return normalizedText.removePrefix(wakePhrase).trim()
            }
        }
        return null
    }

    fun hasWakeWord(
        text: String,
        preferredWakePhrase: String,
        assistantName: String
    ): Boolean = extractCommand(text, preferredWakePhrase, assistantName) != null

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
