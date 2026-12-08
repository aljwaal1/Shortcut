package com.explapp.shortcut.tools

import java.util.Locale

internal data class ReaderVoiceChoice(
    val name: String,
    val locale: Locale,
    val networkRequired: Boolean,
    val installed: Boolean,
    val quality: Int,
    val latency: Int,
)

private fun Locale.readerLanguage(): String = when (language.lowercase(Locale.ROOT)) {
    "ara", "arb" -> "ar"
    "eng" -> "en"
    else -> language.lowercase(Locale.ROOT)
}

internal fun ReaderVoiceChoice.isOfflineFor(locale: Locale): Boolean =
    installed && !networkRequired && this.locale.readerLanguage() == locale.readerLanguage()

internal fun ReaderVoiceChoice.matchesActiveVoice(active: ReaderVoiceChoice?): Boolean =
    active?.name == name && active.isOfflineFor(locale)

internal fun ReaderVoiceChoice.activateExactVoice(
    load: () -> Boolean,
    activeVoice: () -> ReaderVoiceChoice?,
): Boolean = load() && matchesActiveVoice(activeVoice())

internal fun rankReaderVoices(
    locale: Locale,
    voices: Iterable<ReaderVoiceChoice>,
): List<ReaderVoiceChoice> {
    fun localePriority(voice: Locale): Int {
        if (voice.toLanguageTag().equals(locale.toLanguageTag(), ignoreCase = true)) return 0
        if (locale.readerLanguage() != "ar") return 1
        // Prefer language-wide Arabic (including platform ar-XA) before
        // another Arabic region. Never tie the policy to an engine/voice ID.
        return when (voice.country.uppercase(Locale.ROOT)) {
            "" -> 1
            "XA" -> 2
            "SA" -> 3
            "JO" -> 4
            "EG" -> 5
            else -> 6
        }
    }
    return voices.filter { it.isOfflineFor(locale) }.sortedWith(
        compareBy<ReaderVoiceChoice> { localePriority(it.locale) }
            .thenByDescending { it.quality }
            .thenBy { it.latency }
            .thenBy { it.name },
    )
}

internal interface ReaderSpeechPort {
    fun voices(): List<ReaderVoiceChoice>
    fun select(choice: ReaderVoiceChoice): Boolean
    fun enqueue(text: String, id: String): Boolean
    fun stop()
}

internal enum class ReaderSpeechResult { STARTED, EMPTY, NOT_READY, NO_OFFLINE_VOICE, FAILED }

/**
 * Confined to the activity's UI thread. One in-flight chunk per reading;
 * late callbacks from a stopped or superseded request cannot advance it.
 */
internal class ReaderSpeechSession(
    private val port: ReaderSpeechPort,
    private val onFailure: (Locale) -> Unit = {},
) {
    private data class Reading(
        val request: Long,
        val locale: Locale,
        val chunks: List<String>,
        var index: Int = 0,
    ) {
        val utteranceId: String get() = "shortcut_reader_${request}_$index"
    }

    private var foreground = false
    private var engineReady = false
    private var serial = 0L
    private var reading: Reading? = null

    fun resume() { foreground = true }
    fun ready() { engineReady = true }

    fun pause() {
        foreground = false
        stop()
    }

    fun stop() {
        val hadReading = reading != null
        reading = null
        if (hadReading) port.stop()
    }

    fun start(locale: Locale, chunks: List<String>): ReaderSpeechResult {
        if (chunks.isEmpty()) return ReaderSpeechResult.EMPTY
        if (!foreground || !engineReady) return ReaderSpeechResult.NOT_READY
        stop()
        val voice = rankReaderVoices(locale, port.voices()).firstOrNull { port.select(it) }
        if (voice == null) return ReaderSpeechResult.NO_OFFLINE_VOICE
        val next = Reading(++serial, locale, chunks.toList())
        reading = next
        if (send(next)) return ReaderSpeechResult.STARTED
        stop()
        return ReaderSpeechResult.FAILED
    }

    fun done(id: String) {
        val current = reading?.takeIf { foreground && it.utteranceId == id } ?: return
        current.index++
        if (current.index == current.chunks.size) {
            reading = null
        } else if (!send(current)) {
            stop()
            onFailure(current.locale)
        }
    }

    fun failed(id: String) {
        val current = reading?.takeIf { foreground && it.utteranceId == id } ?: return
        stop()
        onFailure(current.locale)
    }

    fun interrupted(id: String) {
        if (reading?.utteranceId == id) reading = null
    }

    private fun send(current: Reading): Boolean =
        port.enqueue(current.chunks[current.index], current.utteranceId)
}
