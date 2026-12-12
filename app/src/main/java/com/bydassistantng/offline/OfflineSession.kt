package com.bydassistantng.offline

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import com.bydassistantng.apps.AppLauncherTool
import com.bydassistantng.data.AssistantLanguage
import com.bydassistantng.data.PreferencesRepository
import com.bydassistantng.gemini.GeminiFunctionCall
import com.bydassistantng.gemini.TurnStatus
import com.bydassistantng.media.MediaControlTool
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.vehicle.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Shared local backend for the original Home screen and steering-wheel service. */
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
    private var task: Job? = null
    @Volatile private var recording = false
    private var voice: TextToSpeech? = null
    private var voiceReady = false
    private var language = AssistantLanguage.ENGLISH
    private val history = ArrayDeque<Pair<String, String>>()
    val active: Boolean get() = task?.isActive == true

    fun toggle() {
        if (active) {
            if (recording) recording = false
            else { task?.cancel(); runCatching { voice?.stop() }; _status.value = TurnStatus.Done }
            return
        }
        task = scope.launch {
            try {
                language = preferences.assistantLanguage.first().let {
                    if (it == AssistantLanguage.AUTO) {
                        if (AppLanguage.locale(context).language == "ar") AssistantLanguage.ARABIC else AssistantLanguage.ENGLISH
                    } else it
                }
                require(language == AssistantLanguage.ARABIC || language == AssistantLanguage.ENGLISH) {
                    "Offline recognition supports Arabic and English. Choose one in Settings."
                }
                _status.value = TurnStatus.Thinking
                val transcript = capture()
                if (transcript.isBlank()) {
                    _status.value = TurnStatus.Failed(words("I did not hear a clear command. Please try again.", "مسمعتش أمر واضح. جرب تاني."))
                } else {
                    AppLogger.log("OfflineSession", "Recognized: $transcript")
                    _status.value = TurnStatus.Thinking
                    respond(process(transcript))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLogger.logError("OfflineSession", "Offline turn failed", error)
                _status.value = TurnStatus.Failed(error.message ?: "Offline turn failed")
            } catch (error: LinkageError) {
                AppLogger.logError("OfflineSession", "Native engine unavailable", error)
                _status.value = TurnStatus.Failed("The offline native engine could not load: ${error.message}")
            } finally { recording = false }
        }
    }

    private fun words(english: String, arabic: String) = if (language == AssistantLanguage.ARABIC) arabic else english

    /** In-process entry point for instrumentation; not an exported Android component. */
    suspend fun handleRecognizedText(text: String): String {
        check(!active) { "A microphone turn is already running" }
        language = AssistantLanguage.ENGLISH
        return process(text)
    }

    private suspend fun capture(): String = withContext(Dispatchers.IO) {
        val directory = unpack(if (language == AssistantLanguage.ARABIC) "model-ar" else "model-en")
        Model(directory.absolutePath).use { model ->
            Recognizer(model, 16000f).use { recognizer ->
                val minimum = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                require(minimum > 0) { "The microphone cannot record at 16 kHz." }
                val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 8192))
                try {
                    check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed." }
                    recorder.startRecording()
                    recording = true
                    _status.value = TurnStatus.Listening
                    val deadline = android.os.SystemClock.elapsedRealtime() + 15000
                    val buffer = ByteArray(3200)
                    val segments = mutableListOf<String>()
                    while (recording && isActive && android.os.SystemClock.elapsedRealtime() < deadline) {
                        val count = recorder.read(buffer, 0, buffer.size)
                        check(count > 0) { "Microphone read failed: $count" }
                        if (recognizer.acceptWaveForm(buffer, count)) {
                            val segment = Json.parseToJsonElement(recognizer.result).jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                            if (segment.isNotBlank()) { segments += segment; break }
                        }
                    }
                    val final = Json.parseToJsonElement(recognizer.finalResult).jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                    if (final.isNotBlank()) segments += final
                    segments.joinToString(" ")
                } finally { recording = false; runCatching { recorder.stop() }; recorder.release() }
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
    private fun describe(result: JsonObject): String = listOf("detail", "note", "error", "status")
        .firstNotNullOfOrNull { key -> result[key]?.jsonPrimitive?.content } ?: result.toString()

    private suspend fun process(text: String): String {
        val parsed = OfflineCommands.parse(text)
        val resolved = if (parsed == null || parsed == OfflineCommands.Action.Unclear) {
            OfflineRegistryMatcher.match(text) ?: parsed
        } else parsed
        return when (val command = resolved) {
        is OfflineCommands.Action.Vehicle -> {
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
        null -> withContext(Dispatchers.Default) {
            val model = File(unpack("chat"), "model.gguf")
            val dialect = preferences.arabicDialect.first().promptName ?: "Egyptian colloquial Arabic"
            fun clean(value: String) = value.replace(Regex("<\\|[^>]*\\|>"), "").take(700)
            val prompt = buildString {
                append("<|im_start|>system\nYou are BYD COMMAND ASSIST, an offline assistant. Never claim you changed the car: this conversation cannot execute commands. ")
                append(words("Reply briefly in English.", "Reply briefly in $dialect. Use natural colloquial Arabic when appropriate."))
                append("<|im_end|>\n")
                history.forEach { (user, assistant) ->
                    append("<|im_start|>user\n${clean(user)}<|im_end|>\n<|im_start|>assistant\n${clean(assistant)}<|im_end|>\n")
                }
                append("<|im_start|>user\n${clean(text)}<|im_end|>\n<|im_start|>assistant\n")
            }
            LocalLlm.complete(model.absolutePath, prompt).trim().also { answer ->
                currentCoroutineContext().ensureActive()
                history.addLast(text to answer)
                while (history.size > 2) history.removeFirst()
            }
        }
        }
    }

    private fun describe(result: VehicleDispatchResult): String = when (result) {
        is VehicleDispatchResult.Success -> result.note ?: words("Command sent; the result was not confirmed.", "الأمر اتبعت، والنتيجة مش مؤكدة.")
        is VehicleDispatchResult.Blocked -> result.reason
        is VehicleDispatchResult.Failure -> result.detail ?: result.error.name
    }

    private fun respond(text: String) {
        _status.value = TurnStatus.Speaking(text, language)
        // A missing/broken vendor TTS engine must never crash command handling or error reporting.
        try {
            if (voice == null) {
                voice = TextToSpeech(context) { status -> voiceReady = status == TextToSpeech.SUCCESS }
            }
            val engine = voice ?: return
            if (!voiceReady) return
            val selected = engine.voices?.firstOrNull {
                it.locale.language == language.bcp47 && !it.isNetworkConnectionRequired
            } ?: return
            engine.voice = selected
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "offline-reply")
        } catch (error: Exception) {
            AppLogger.logError("OfflineSession", "Offline speech output unavailable; text response retained", error)
        }
    }
}
