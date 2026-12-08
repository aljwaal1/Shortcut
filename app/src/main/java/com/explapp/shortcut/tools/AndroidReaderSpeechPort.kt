package com.explapp.shortcut.tools

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice

/**
 * Android's installed system engine only. A voice that needs a network
 * connection or further voice data is never sent any document text.
 */
internal class AndroidReaderSpeechPort(
    private val engine: () -> TextToSpeech?,
) : ReaderSpeechPort {
    private var byName: Map<String, Voice> = emptyMap()
    private var selectedVoice: ReaderVoiceChoice? = null

    override fun voices(): List<ReaderVoiceChoice> {
        val tts = engine() ?: return emptyList()
        val available = runCatching {
            tts.voices.orEmpty() + listOfNotNull(tts.voice)
        }.getOrDefault(emptySet())
        byName = available.associateBy { it.name }
        return byName.values.map { it.choice() }
    }

    override fun select(choice: ReaderVoiceChoice): Boolean {
        selectedVoice = null
        val tts = engine() ?: return false
        val voice = byName[choice.name] ?: return false
        val selected = runCatching {
            val available = tts.isLanguageAvailable(voice.locale)
            val supported = available == TextToSpeech.LANG_AVAILABLE ||
                available == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                available == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
            supported && tts.setVoice(voice) == TextToSpeech.SUCCESS &&
                tts.voice?.let { it.name == voice.name && it.choice().isOfflineFor(choice.locale) } == true
        }.getOrDefault(false)
        if (selected) selectedVoice = choice
        return selected
    }

    override fun enqueue(text: String, id: String): Boolean = runCatching {
        val tts = engine() ?: return false
        val expected = selectedVoice ?: return false
        val actual = tts.voice?.choice() ?: return false
        // Reconfirm the local voice before each chunk in case the engine
        // changed its active voice while the activity was open.
        actual.name == expected.name && actual.isOfflineFor(expected.locale) &&
            tts.speak(text, TextToSpeech.QUEUE_ADD, null, id) == TextToSpeech.SUCCESS
    }.getOrDefault(false)

    override fun stop() {
        selectedVoice = null
        runCatching { engine()?.stop() }
    }

    private fun Voice.choice() = ReaderVoiceChoice(
        name = name,
        locale = locale,
        networkRequired = isNetworkConnectionRequired,
        installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features.orEmpty(),
        quality = quality,
        latency = latency,
    )
}
