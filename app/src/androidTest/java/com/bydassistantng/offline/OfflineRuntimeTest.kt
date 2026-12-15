package com.bydassistantng.offline

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.vosk.Model
import org.vosk.Recognizer

/** Exercises native bindings in the minified release, where the original JNA crash occurred. */
@RunWith(AndroidJUnit4::class)
class OfflineRuntimeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun session() = EntryPointAccessors.fromApplication(context, OfflineSessionAccess::class.java).offlineSession()

    @Test fun jnaPointerNativeFieldIsRetainedInRelease() {
        assertNotNull(com.sun.jna.Pointer::class.java.getDeclaredField("peer"))
        assertTrue(com.sun.jna.Native.VERSION.isNotBlank())
        // Force native initialization; VERSION alone is a constant and does not initialize JNA.
        assertEquals(8, com.sun.jna.Native.POINTER_SIZE)
    }

    @Test fun offlineVolumeCommandUsesLocalDispatcher(): Unit = runBlocking {
        val audio = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val target = (audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) - 2).coerceAtLeast(0)
        val answer = session().handleRecognizedText("volume down")
        assertTrue(answer.isNotBlank())
        val actual = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        // Automotive images can refuse stream-volume writes. Verify the app reports the real
        // read-back, rather than requiring an unsupported emulator operation or inventing success.
        if (actual == target) {
            assertTrue("Expected confirmed volume $target, got: $answer", answer.contains("confirmed", true))
        } else {
            assertTrue("Expected an honest refusal for requested $target / actual $actual, got: $answer",
                answer.contains("did not apply", true) && answer.contains("asked for $target") &&
                    answer.contains("volume is $actual"))
        }
        android.util.Log.i("OfflineRuntimeTest", "Volume request=$target actual=$actual fixed=${audio.isVolumeFixed}: $answer")
        Unit
    }

    @Test fun bundledEnglishAndArabicSpeechModelsInitialize() {
        val backend = session()
        val unpack = OfflineSession::class.java.getDeclaredMethod("unpack", String::class.java)
        unpack.isAccessible = true
        for (name in listOf("model-en", "model-ar")) {
            val directory = unpack.invoke(backend, name) as java.io.File
            Model(directory.absolutePath).use { model ->
                Recognizer(model, 16000f).use { recognizer ->
                    recognizer.acceptWaveForm(ByteArray(3200), 3200)
                    assertTrue(recognizer.finalResult.contains("text"))
                }
            }
        }
    }

    @Test fun unknownRequestDoesNotStartConversation(): Unit = runBlocking {
        val answer = session().handleRecognizedText("Tell me a story about space.")
        assertTrue(answer.contains("Car commands only"))
        assertTrue(context.assets.list("chat").isNullOrEmpty())
        assertFalse(java.io.File(context.filesDir, "offline-models/chat").exists())
    }

    private fun pcm(bytes: ByteArray, expectedRate: Int = 16000): ByteArray {
        require(String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF")
        val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = buffer.getInt(offset + 4)
            require(size >= 0 && offset + 8L + size <= bytes.size)
            if (id == "fmt ") {
                assertEquals(1, buffer.getShort(offset + 8).toInt())
                assertEquals(1, buffer.getShort(offset + 10).toInt())
                assertEquals(expectedRate, buffer.getInt(offset + 12))
                assertEquals(16, buffer.getShort(offset + 22).toInt())
            }
            if (id == "data") return bytes.copyOfRange(offset + 8, offset + 8 + size)
            offset += 8 + size + size % 2
        }
        error("No PCM audio in fixture")
    }

    @Test fun actualSpokenEnglishCommandsResolveToTheRequestedControls() {
        val backend = session()
        val unpack = OfflineSession::class.java.getDeclaredMethod("unpack", String::class.java).apply { isAccessible = true }
        val directory = unpack.invoke(backend, "model-en") as java.io.File
        val fixtures = linkedMapOf(
            "ac_on" to OfflineCommands.Action.Vehicle("ac.power", "on"),
            "ac_on_48k" to OfflineCommands.Action.Vehicle("ac.power", "on"),
            "ac_off" to OfflineCommands.Action.Vehicle("ac.power", "off"),
            "driver_open" to OfflineCommands.Action.Vehicle("window.driver", "open"),
            "driver_close" to OfflineCommands.Action.Vehicle("window.driver", "close"),
            "volume_down" to OfflineCommands.Action.Volume(-2),
            "natural_ac" to OfflineCommands.Action.Vehicle("ac.power", "on"),
            "natural_window" to OfflineCommands.Action.Vehicle("window.driver", "open"),
            "natural_volume" to OfflineCommands.Action.Volume(-2),
        )
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        Model(directory.absolutePath).use { model ->
            for ((name, expected) in fixtures) {
                val rate = if (name.endsWith("48k")) 48000 else 16000
                val audio = assets.open("spoken/$name.wav").use { CommandSpeech.to16k(pcm(it.readBytes(), rate), rate) }
                val heard = CommandSpeech.recognize(model, com.bydassistantng.data.AssistantLanguage.ENGLISH, audio)
                android.util.Log.i("OfflineRuntimeTest", "Spoken $name: $heard")
                assertTrue("$name was rejected: $heard", heard.accepted)
                assertEquals("Wrong spoken intent for $name: $heard", expected, OfflineCommands.parse(heard.text))
            }
            for (name in listOf("negated_ac", "negated_window", "unrelated")) {
                val audio = assets.open("spoken/$name.wav").use { pcm(it.readBytes()) }
                val heard = CommandSpeech.recognize(model, com.bydassistantng.data.AssistantLanguage.ENGLISH, audio)
                android.util.Log.i("OfflineRuntimeTest", "Rejection $name: $heard")
                val action = if (heard.accepted) OfflineCommands.parse(heard.text) else null
                assertTrue("Unsafe action for $name: $heard -> $action", action == null || action == OfflineCommands.Action.Unclear)
            }
            assertFalse(CommandSpeech.recognize(model, com.bydassistantng.data.AssistantLanguage.ENGLISH, ByteArray(32000)).accepted)
        }
    }

    @Test fun spokenArabicVolumeAndAmbiguousWindowAreHandledConservatively() {
        val unpack = OfflineSession::class.java.getDeclaredMethod("unpack", String::class.java).apply { isAccessible = true }
        val directory = unpack.invoke(session(), "model-ar") as java.io.File
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        Model(directory.absolutePath).use { model ->
            for (name in listOf("ar_window", "ar_volume")) {
                val heard = CommandSpeech.recognize(model, com.bydassistantng.data.AssistantLanguage.ARABIC,
                    assets.open("spoken/$name.wav").use { pcm(it.readBytes()) })
                android.util.Log.i("OfflineRuntimeTest", "Arabic $name: $heard")
                assertTrue("$name: $heard", heard.accepted)
                if (name == "ar_volume") assertEquals(OfflineCommands.Action.Volume(-2), OfflineCommands.parse(heard.text))
                else {
                    // Native Vosk can hear this Jordanian synthetic imperative as the statement
                    // "he opens". Retain the known failure and verify it cannot become a guessed action.
                    // This is not evidence of reliable Arabic window-command recognition.
                    val expected = if (OfflineCommands.normalize(heard.text).startsWith("افتح "))
                        OfflineCommands.Action.Vehicle("window.driver", "open") else OfflineCommands.Action.Unclear
                    assertEquals(expected, OfflineCommands.parse(heard.text))
                }
            }
        }
    }

    @Test fun readinessIsAShortChimeAndNotASpokenPhrase() {
        val en = context.assets.open("voice/en/ready.wav").use { pcm(it.readBytes()) }
        val ar = context.assets.open("voice/ar/ready.wav").use { pcm(it.readBytes()) }
        assertArrayEquals(en, ar)
        assertEquals(9600, en.size) // 300 ms, 16 kHz mono PCM16
        assertTrue(CommandSpeech.rms(en) > 100)
    }

    @Test fun builtInVoicePlaysWithoutAnyAndroidTtsEngine(): Unit = runBlocking {
        val voice = BundledVoice(context)
        for (language in listOf("en", "ar")) {
            val data = context.assets.open("voice/$language/voice_test.wav").use { pcm(it.readBytes()) }
            assertTrue("Bundled $language voice is silent", CommandSpeech.rms(data) > 100)
            assertTrue("Bundled $language voice playback failed", voice.play(BundledVoice.Cue.VOICE_TEST, language == "ar"))
        }
    }
}
