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

    @Test fun bundledConversationModelRunsOnDevice(): Unit = runBlocking {
        val answer = session().handleRecognizedText("Say hello briefly.")
        assertTrue(answer.isNotBlank())
        assertFalse(answer.contains("Could not load", true))
        assertFalse(answer.contains("Not enough memory", true))
        assertFalse(answer.contains("could not finish", true))
    }
}
