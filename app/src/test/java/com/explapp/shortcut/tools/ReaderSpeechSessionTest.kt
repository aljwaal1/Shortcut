package com.explapp.shortcut.tools

import java.util.Locale
import java.util.MissingResourceException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ReaderSpeechSessionTest {
    private val arabic = Locale.forLanguageTag("ar")
    private val english = Locale.ENGLISH

    private fun voice(name: String, tag: String, network: Boolean = false, installed: Boolean = true,
                      quality: Int = 300, latency: Int = 300) =
        ReaderVoiceChoice(name, Locale.forLanguageTag(tag), network, installed, quality, latency)

    private class FakePort(
        var candidates: List<ReaderVoiceChoice>,
    ) : ReaderSpeechPort {
        val tried = mutableListOf<String>()
        val sent = mutableListOf<Pair<String, String>>()
        var rejected = emptySet<String>()
        var enqueueOk = true
        var stops = 0
        override fun voices() = candidates
        override fun select(choice: ReaderVoiceChoice): Boolean {
            tried += choice.name
            return choice.name !in rejected
        }
        override fun enqueue(text: String, id: String): Boolean {
            sent += text to id
            return enqueueOk
        }
        override fun stop() { stops++ }
    }

    @Test fun ranksOnlyInstalledSameLanguageOfflineVoicesWithoutDependingOnName() {
        val options = listOf(
            voice("english-high", "en-US", quality = 900),
            voice("remote", "ar", network = true, quality = 900),
            voice("missing", "ar-SA", installed = false, quality = 900),
            voice("regional-local", "ar-EG", quality = 600),
            voice("standard-local", "ar-XA", quality = 400),
            voice("second-exact", "ar", quality = 200),
            voice("first-exact", "ar", quality = 500),
        )
        assertEquals(listOf("first-exact", "second-exact", "standard-local", "regional-local"),
            rankReaderVoices(arabic, options).map { it.name })
    }

    @Test fun explicitInstalledArabicVoiceCanLoadEvenWhenLegacyLocaleLookupRejectsIt() {
        val selected = voice("local-arabic", "ar-XA")
        // The AOSP locale probe rejects regions whose ISO3 lookup throws.
        assertThrows(MissingResourceException::class.java) { selected.locale.isO3Country }
        var active = voice("previous-english", "en-GB")
        assertTrue(selected.activateExactVoice(
            load = { active = selected; true },
            activeVoice = { active },
        ))
        assertFalse(selected.activateExactVoice(
            load = { false },
            activeVoice = { error("Do not query the active voice after a load failure.") },
        ))
        assertFalse(selected.activateExactVoice(
            load = { true },
            activeVoice = { voice("previous-english", "en-GB") },
        ))
        assertFalse(selected.matchesActiveVoice(voice("local-arabic", "ar-XA", network = true)))
        assertFalse(selected.matchesActiveVoice(voice("local-arabic", "ar-XA", installed = false)))
        assertFalse(selected.matchesActiveVoice(null))
    }

    @Test fun supportsAnotherArabicRegionWhenOneVoiceIsRejected() {
        val port = FakePort(listOf(voice("one", "ar-XA"), voice("two", "ar-JO")))
        port.rejected = setOf("one")
        val reader = ReaderSpeechSession(port)
        reader.resume()
        reader.ready()
        assertEquals(ReaderSpeechResult.STARTED, reader.start(arabic, listOf("مرحبًا")))
        assertEquals(listOf("one", "two"), port.tried)
        assertEquals(listOf("مرحبًا"), port.sent.map { it.first })
    }

    @Test fun unavailableArabicNeverFallsThroughToPreviousEnglishOrOnlineSpeech() {
        val port = FakePort(listOf(voice("English", "en-GB"), voice("Online", "ar", network = true)))
        val reader = ReaderSpeechSession(port)
        reader.resume()
        assertEquals(ReaderSpeechResult.NOT_READY, reader.start(arabic, listOf("عربي")))
        reader.ready()
        assertEquals(ReaderSpeechResult.NO_OFFLINE_VOICE, reader.start(arabic, listOf("عربي")))
        assertTrue(port.tried.isEmpty())
        assertTrue(port.sent.isEmpty())
    }

    @Test fun switchingToUnavailableArabicStopsExistingEnglishAndNeverReadsWrongLanguage() {
        val port = FakePort(listOf(voice("English", "en-GB"), voice("ArabicUnavailable", "ar-JO")))
        port.rejected = setOf("ArabicUnavailable")
        val reader = ReaderSpeechSession(port)
        reader.resume()
        reader.ready()
        assertEquals(ReaderSpeechResult.STARTED, reader.start(english, listOf("Original.", "Next.")))
        val originalId = port.sent.single().second
        assertEquals(ReaderSpeechResult.NO_OFFLINE_VOICE, reader.start(arabic, listOf("الترجمة")))
        reader.done(originalId)
        reader.failed(originalId)
        assertEquals(listOf("Original."), port.sent.map { it.first })
        assertEquals(listOf("English", "ArabicUnavailable"), port.tried)
        assertEquals(1, port.stops)
    }

    @Test fun cancelPauseAndReplacementExcludeStaleCallbacksAndKeepTextInOrder() {
        val port = FakePort(listOf(voice("Arabic", "ar"), voice("English", "en-GB")))
        val reader = ReaderSpeechSession(port)
        reader.resume()
        reader.ready()
        reader.start(arabic, listOf("الأول", "الثاني"))
        val first = port.sent.single().second
        reader.done(first)
        val second = port.sent.last().second
        reader.start(english, listOf("Original.", "Next."))
        val third = port.sent.last().second
        reader.done(second)
        reader.done(first)
        assertEquals(listOf("الأول", "الثاني", "Original."), port.sent.map { it.first })
        reader.pause()
        reader.done(third)
        assertEquals(ReaderSpeechResult.NOT_READY, reader.start(english, listOf("Background.")))
        reader.resume()
        reader.done(third)
        assertEquals(3, port.sent.size)
        assertEquals(2, port.stops)
    }

    @Test fun enqueueFailureAndDuplicateCompletionCannotReadLaterChunks() {
        val port = FakePort(listOf(voice("Arabic", "ar")))
        val failures = mutableListOf<Locale>()
        val reader = ReaderSpeechSession(port) { failures += it }
        reader.resume()
        reader.ready()
        reader.start(arabic, listOf("واحد", "اثنان", "ثلاثة"))
        val first = port.sent.single().second
        port.enqueueOk = false
        reader.done(first)
        val second = port.sent.last().second
        reader.done(first)
        reader.done(second)
        assertEquals(listOf("واحد", "اثنان"), port.sent.map { it.first })
        assertEquals(listOf(arabic), failures)
        port.enqueueOk = true
        reader.start(arabic, listOf("إعادة", "بعدها"))
        val restarted = port.sent.last().second
        reader.stop()
        reader.done(restarted)
        assertEquals(listOf("واحد", "اثنان", "إعادة"), port.sent.map { it.first })
    }
}
