package com.bydassistantng.offline

import android.content.Context
import android.media.*
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.bydassistantng.apps.AppLauncherTool
import com.bydassistantng.data.AssistantLanguage
import com.bydassistantng.data.PreferencesRepository
import com.bydassistantng.gemini.GeminiFunctionCall
import com.bydassistantng.gemini.TurnStatus
import com.bydassistantng.media.MediaControlTool
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.CarVoiceAssistant
import com.bydassistantng.vehicle.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.vosk.Model
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@androidx.annotation.Keep
class OfflineSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PreferencesRepository,
    private val controller: ShellHelperVehicleController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _status = MutableStateFlow<TurnStatus>(TurnStatus.Done)
    val status = _status.asStateFlow()
    private val _diagnostic = MutableStateFlow("Wait for the ready voice before speaking. Test the screen mic first. If BYD's assistant shares the wheel button, turn it off in Car settings.")
    val diagnostic = _diagnostic.asStateFlow()
    private var task: Job? = null
    @Volatile private var recording = false
    private val speaker = BundledVoice(context)
    private var cue = BundledVoice.Cue.HELP
    private var language = AssistantLanguage.ENGLISH
    val active: Boolean get() = task?.isCompleted == false

    private suspend fun chooseLanguage() {
        language = preferences.assistantLanguage.first().let {
            if (it == AssistantLanguage.AUTO) {
                if (AppLanguage.locale(context).language == "ar") AssistantLanguage.ARABIC else AssistantLanguage.ENGLISH
            } else it
        }
        require(language == AssistantLanguage.ARABIC || language == AssistantLanguage.ENGLISH) { "Choose Arabic or English in Assistant settings." }
    }
    private fun words(english: String, arabic: String) = if (language == AssistantLanguage.ARABIC) arabic else english

    fun toggle() {
        if (active) {
            if (recording) recording = false
            else { task?.cancel(); speaker.stop(); _status.value = TurnStatus.Done }
            return
        }
        task = scope.launch {
            try {
                chooseLanguage()
                _status.value = TurnStatus.Thinking
                _diagnostic.value = "Preparing ${language.name.lowercase()} recognition. Wait for the chime. For Arabic speech choose Arabic in Assistant settings."
                val heard = capture()
                if (!heard.accepted) {
                    val message = words("I did not hear a clear command. Heard: ${heard.text.ifBlank { "(silence)" }}. Try again after the ready voice.",
                        "مسمعتش أمر واضح. استنى كلمة جاهز وجرب تاني. اللي اتسمع: ${heard.text}")
                    respond(message, BundledVoice.Cue.NOT_HEARD, true)
                } else {
                    _status.value = TurnStatus.Thinking
                    val answer = process(heard.text)
                    respond(answer, cue, cue != BundledVoice.Cue.SENT)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { reportError(error) }
            catch (error: LinkageError) {
                AppLogger.logError("OfflineSession", "Native engine unavailable", error)
                _status.value = TurnStatus.Failed("The offline engine could not load: ${error.message}")
            } finally { recording = false }
        }
    }

    private suspend fun reportError(error: Exception) {
        AppLogger.logError("OfflineSession", "Offline turn failed", error)
        val message = error.message ?: "Offline turn failed"
        _diagnostic.value = message
        respond(message, if (message.contains("microphone", true)) BundledVoice.Cue.MIC_BUSY else BundledVoice.Cue.NOT_APPLIED, true)
    }

    fun runTypedCommand(text: String) {
        if (active || text.isBlank()) return
        task = scope.launch {
            try { chooseLanguage(); _diagnostic.value = "Typed command test"; val answer = process(text); respond(answer, cue, cue != BundledVoice.Cue.SENT) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { reportError(error) }
        }
    }

    fun testVoice() {
        if (active) return
        task = scope.launch {
            try {
                chooseLanguage()
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                _diagnostic.value = "Voice test: media volume $level/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}. Built-in recording; Android TTS is not used."
                respond("Offline voice test. Media volume $level.", BundledVoice.Cue.VOICE_TEST, false)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _status.value = TurnStatus.Failed(error.message ?: "Voice playback failed") }
        }
    }

    /** In-process instrumentation entry point; not an exported Android component. */
    suspend fun handleRecognizedText(text: String): String {
        check(!active) { "A microphone turn is already running" }
        language = AssistantLanguage.ENGLISH
        return process(text)
    }

    private suspend fun capture(): CommandSpeech.Heard = withContext(Dispatchers.IO) {
        val directory = unpack(if (language == AssistantLanguage.ARABIC) "model-ar" else "model-en")
        Model(directory.absolutePath).use { model ->
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val mode = context.getSharedPreferences("offline_audio", Context.MODE_PRIVATE).getString("microphone", "mic")
            val sources = when (mode) {
                "ng_live" -> listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.VOICE_RECOGNITION)
                "recognition" -> listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                else -> listOf(MediaRecorder.AudioSource.MIC)
            }
            var opened: AudioRecord? = null
            var source = sources.first()
            sourceLoop@ for (candidateSource in sources) {
            for (rate in if (mode in listOf("mic16", "ng_live")) listOf(16000, 48000) else listOf(48000, 16000)) {
                val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minimum <= 0) continue
                val candidate = runCatching { AudioRecord(candidateSource, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, rate / 2)) }.getOrNull() ?: continue
                if (candidate.state == AudioRecord.STATE_INITIALIZED) { opened = candidate; source = candidateSource; break@sourceLoop }
                candidate.release()
            }
            }
            val recorder = checkNotNull(opened) { "Microphone could not initialize. Try a different microphone input in Assistant settings." }
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener {}.build()
            var gain: AutomaticGainControl? = null
            var suppressor: NoiseSuppressor? = null
            try {
                if (mode == "builtin") audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.let { recorder.setPreferredDevice(it) }
                if (source == MediaRecorder.AudioSource.MIC) {
                    gain = runCatching { if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(recorder.audioSessionId)?.also { it.setEnabled(true) } else null }.getOrNull()
                    suppressor = runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId)?.also { it.setEnabled(true) } else null }.getOrNull()
                }
                check(speaker.play(BundledVoice.Cue.READY, language == AssistantLanguage.ARABIC)) { "Listening chime could not play. Check media audio output." }
                val focusResult = audio.requestAudioFocus(focus)
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not start. Another assistant may be using it." }
                recording = true
                _status.value = TurnStatus.Listening
                val rate = recorder.sampleRate
                val bytes = ByteArray(rate / 10 * 2)
                val output = ByteArrayOutputStream()
                val started = android.os.SystemClock.elapsedRealtime()
                var lastSpeech = started
                var speechFrames = 0
                var noise = 300.0
                var peakRms = 0.0
                _diagnostic.value = "Listening: input=$mode, source=$source, rate=$rate, focus=$focusResult. Speak one command."
                AppLogger.log("OfflineSession", "Capture input=$mode source=$source rate=$rate focus=$focusResult BYD-assistant=${CarVoiceAssistant.state(context)}")
                while (recording && isActive && android.os.SystemClock.elapsedRealtime() - started < 15000) {
                    val count = recorder.read(bytes, 0, bytes.size)
                    check(count > 0) { "Microphone read failed: $count" }
                    val pcm = bytes.copyOf(count)
                    output.write(pcm)
                    val rms = CommandSpeech.rms(pcm)
                    peakRms = maxOf(peakRms, rms)
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - started < 500) noise = minOf(noise, rms)
                    if (rms > maxOf(160.0, minOf(1200.0, noise * 2.2))) { speechFrames++; lastSpeech = now }
                    val silenced = runCatching { audio.activeRecordingConfigurations.any { it.clientAudioSessionId == recorder.audioSessionId && it.isClientSilenced } }.getOrDefault(false)
                    check(!silenced) { "Microphone is silenced by another app. Turn off BYD's voice assistant in Car settings, then test the screen microphone." }
                    if (speechFrames >= 3 && now - lastSpeech > 1200) break
                }
                _status.value = TurnStatus.Thinking
                val route = recorder.routedDevice?.type
                AppLogger.log("OfflineSession", "Capture finished: bytes=${output.size()} peakRms=${peakRms.toInt()} route=$route")
                check(peakRms >= 40) { "Microphone delivered no usable audio (RMS=${peakRms.toInt()}). Turn off the other assistant or change microphone input in Assistant settings." }
                val heard = CommandSpeech.recognize(model, language, CommandSpeech.to16k(output.toByteArray(), rate))
                _diagnostic.value = "Heard: ${heard.text.ifBlank { "(silence)" }}\nConfidence: ${"%.2f".format(heard.confidence)}; accepted=${heard.accepted}; microphone=$mode; rate=$rate; peak RMS=${peakRms.toInt()}; route=$route."
                AppLogger.log("OfflineSession", "Recognized: ${heard.text}; confidence=${heard.confidence}; accepted=${heard.accepted}")
                heard
            } finally {
                recording = false
                runCatching { recorder.stop() }; recorder.release()
                runCatching { gain?.release() }; runCatching { suppressor?.release() }
                runCatching { audio.abandonAudioFocusRequest(focus) }
            }
        }
    }

    private fun unpack(name: String): File {
        val target = File(context.filesDir, "offline-models/$name")
        if (File(target, ".ready").exists()) return target
        check(!context.assets.list(name).isNullOrEmpty()) { "Offline model $name is missing from the APK." }
        fun copy(source: String, destination: File) {
            val children = context.assets.list(source).orEmpty()
            if (children.isEmpty()) {
                destination.parentFile?.mkdirs()
                context.assets.open(source).use { input -> destination.outputStream().use { input.copyTo(it) } }
            } else {
                destination.mkdirs()
                children.forEach { copy("$source/$it", File(destination, it)) }
            }
        }
        copy(name, target)
        File(target, ".ready").writeText("1")
        return target
    }

    private fun call(name: String, key: String, value: String) = GeminiFunctionCall(name, buildJsonObject { put(key, value) })
    private fun describe(result: JsonObject): String {
        cue = if (result["status"]?.jsonPrimitive?.content in listOf("ok", "success")) BundledVoice.Cue.SENT else BundledVoice.Cue.NOT_APPLIED
        return listOf("detail", "note", "error", "status")
        .firstNotNullOfOrNull { key -> result[key]?.jsonPrimitive?.content } ?: result.toString()
    }

    private suspend fun process(text: String): String {
        cue = BundledVoice.Cue.HELP
        val parsed = OfflineCommands.parse(text)
        val resolved = if (parsed == null || parsed == OfflineCommands.Action.Unclear) {
            OfflineRegistryMatcher.match(text) ?: parsed
        } else parsed
        _diagnostic.value = _diagnostic.value.takeLast(1800) + "\nHeard / typed: $text\nMatched: ${resolved ?: "no supported command"}"
        AppLogger.log("OfflineSession", "Resolved command=$resolved")
        return when (val command = resolved) {
        is OfflineCommands.Action.Vehicle -> {
            cue = BundledVoice.Cue.NOT_APPLIED
            val entry = VehicleCommandRegistry.known.firstOrNull { it.id.equals(command.id, true) }
            if (entry == null) words("This control is unavailable on this car.", "الوظيفة دي مش متاحة في العربية دي.")
            else if (entry.needsCarLink && !preferences.vehicleControlEnabled.first()) {
                words("Enable vehicle control in Settings first.", "فعّل التحكم في العربية من الإعدادات الأول.")
            } else {
                val value = when (val parameter = entry.parameter) {
                    is VehicleParameter.FixedEnum -> parameter.options[command.value]
                    is VehicleParameter.Range -> command.value.toIntOrNull()?.takeIf { it in parameter.min..parameter.max }
                }
                if (value == null) words("That value is outside the supported range.", "القيمة دي خارج النطاق المسموح.")
                else {
                    _status.value = TurnStatus.DispatchingCommand(entry.labelFor(language.bcp47))
                    val result = withContext(Dispatchers.IO) {
                        if (entry.needsCarLink) controller.dispatch(entry, value)
                        else InAppVehicleController(context).dispatch(entry, value)
                    }
                    describe(result)
                }
            }
        }
        is OfflineCommands.Action.Volume -> {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val target = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + command.delta)
                .coerceIn(0, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            describe(StreamVolume.set(context, AudioManager.STREAM_MUSIC, target))
        }
        is OfflineCommands.Action.Media -> describe(MediaControlTool.handle(context, call("media_control", "action", command.action)))
        is OfflineCommands.Action.OpenApp -> describe(AppLauncherTool.handle(context, call("open_app", "name", command.name), {
            _status.value = TurnStatus.DispatchingCommand(it)
        }))
        OfflineCommands.Action.Unclear -> words("Please say one clear car command.", "قول أمر واحد واضح للعربية، زي شغل التكييف.")
        null -> words(
            "Car commands only. Try: turn on AC, volume down, or open driver window.",
            "النسخة دي لأوامر العربية بس. جرب: شغل التكييف، وطي الصوت، أو افتح شباك السواق."
        )
        }
    }

    private fun describe(result: VehicleDispatchResult): String {
        cue = if (result is VehicleDispatchResult.Success) BundledVoice.Cue.SENT else BundledVoice.Cue.NOT_APPLIED
        AppLogger.log("OfflineSession", "Vehicle result=$result")
        return when (result) {
        is VehicleDispatchResult.Success -> result.note ?: words("Command sent; the result was not confirmed.", "الأمر اتبعت، والنتيجة مش مؤكدة.")
        is VehicleDispatchResult.Blocked -> result.reason
        is VehicleDispatchResult.Failure -> result.detail ?: result.error.name
    }
    }

    private suspend fun respond(text: String, sound: BundledVoice.Cue, failed: Boolean) {
        _diagnostic.value += "\nResult: $text"
        val played = try {
            speaker.play(sound, language == AssistantLanguage.ARABIC) {
                _status.value = if (failed) TurnStatus.Failed(text) else TurnStatus.Speaking(text, language)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { AppLogger.logError("OfflineSession", "Voice playback failed", error); false }
        AppLogger.log("OfflineSession", "Feedback cue=$sound playbackCompleted=$played; result=$text")
        _status.value = when {
            !played -> TurnStatus.Failed("$text\nVoice playback failed. Check the media volume/output and use Test offline voice.")
            failed -> TurnStatus.Failed(text)
            else -> TurnStatus.Done
        }
    }
}
