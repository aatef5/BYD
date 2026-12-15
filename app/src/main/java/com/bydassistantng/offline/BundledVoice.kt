package com.bydassistantng.offline

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.AudioManager
import android.media.AudioFocusRequest
import com.bydassistantng.util.AppLogger
import kotlinx.coroutines.*
import java.io.File
import kotlin.coroutines.resume

/** Fixed, bilingual local recordings. No installed TTS engine, network, or generated success claim. */
@androidx.annotation.Keep
class BundledVoice(private val context: Context) {
    enum class Cue { READY, SENT, NOT_APPLIED, HELP, NOT_HEARD, MIC_BUSY, VOICE_TEST }
    private var player: MediaPlayer? = null

    fun stop() { runCatching { player?.release() }; player = null }

    suspend fun play(cue: Cue, arabic: Boolean, onStarted: () -> Unit = {}): Boolean = withContext(Dispatchers.Main.immediate) {
        stop()
        val asset = "voice/${if (arabic) "ar" else "en"}/${cue.name.lowercase()}.wav"
        val file = File(context.cacheDir, "${com.bydassistantng.BuildConfig.VERSION_CODE}_" + asset.replace('/', '_'))
        if (!file.exists() || file.length() < 44) context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
        val media = MediaPlayer()
        player = media
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).setOnAudioFocusChangeListener {}.build()
        try {
            audio.requestAudioFocus(focus)
            media.setAudioAttributes(attributes)
            media.setDataSource(file.absolutePath)
            withTimeoutOrNull(12000) {
                suspendCancellableCoroutine<Boolean> { continuation ->
                    media.setOnPreparedListener {
                        if (!continuation.isActive) return@setOnPreparedListener
                        try { it.start(); onStarted(); AppLogger.log("BundledVoice", "Playing $asset: mediaVolume=${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}, outputType=${it.routedDevice?.type}") }
                        catch (e: Exception) { if (continuation.isActive) continuation.resume(false) }
                    }
                    media.setOnCompletionListener { if (continuation.isActive) continuation.resume(true) }
                    media.setOnErrorListener { _, what, extra ->
                        AppLogger.logError("BundledVoice", "Playback failed: $what/$extra ($asset)")
                        if (continuation.isActive) continuation.resume(false)
                        true
                    }
                    continuation.invokeOnCancellation { runCatching { media.release() } }
                    media.prepareAsync()
                }
            } ?: false
        } finally {
            runCatching { media.release() }
            runCatching { audio.abandonAudioFocusRequest(focus) }
            if (player === media) player = null
        }
    }
}
