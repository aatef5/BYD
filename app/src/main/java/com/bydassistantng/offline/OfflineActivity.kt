package com.bydassistantng.offline

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.bydassistantng.apps.AppLauncherTool
import com.bydassistantng.gemini.GeminiFunctionCall
import com.bydassistantng.media.MediaControlTool
import com.bydassistantng.vehicle.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import javax.inject.Inject

/** The offline entry point has no API key, HTTP client, or Android cloud recognizer. */
@AndroidEntryPoint
class OfflineActivity : ComponentActivity() {
    @Inject lateinit var controller: ShellHelperVehicleController
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var input: EditText
    private lateinit var language: Spinner
    private lateinit var vehicle: CheckBox
    private lateinit var send: Button
    private lateinit var mic: Button
    private lateinit var catalog: Button
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var running: Job? = null
    @Volatile private var recording = false
    private val history = ArrayDeque<Pair<String, String>>()
    private val prefs by lazy { getSharedPreferences("offline", MODE_PRIVATE) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) record() else status.text = "Microphone permission is needed / اسمح باستخدام الميكروفون"
    }
    private val ar: Boolean get() = language.selectedItemPosition == 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 20, 28, 20)
            setBackgroundColor(0xff101b29.toInt())
        }
        val scroll = ScrollView(this).apply { addView(layout) }
        setContentView(scroll)
        fun label(text: String, size: Float = 18f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(0xffedf6ff.toInt()); layout.addView(this)
        }
        label("BYD COMMAND ASSIST", 28f)
        label("Offline • English • العامية المصرية", 18f)
        label("Spoken replies need an installed offline voice / الرد الصوتي محتاج صوت أوفلاين متثبّت", 15f)
        language = Spinner(this).apply {
            adapter = ArrayAdapter(this@OfflineActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("العربية المصرية", "English"))
            setSelection(prefs.getInt("language", 0)); layout.addView(this)
        }
        vehicle = CheckBox(this).apply {
            text = "Enable car controls / تفعيل أوامر العربية"
            setTextColor(0xffedf6ff.toInt()); isChecked = prefs.getBoolean("vehicle", false)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("vehicle", checked).apply() }
            layout.addView(this)
        }
        status = label("Ready / جاهز")
        input = EditText(this).apply {
            hint = "Type here / اكتب هنا"; setTextColor(0xffedf6ff.toInt()); setHintTextColor(0xffaabbcc.toInt())
            maxLines = 4; layout.addView(this)
        }
        fun button(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; minHeight = 64; setOnClickListener { action() }; layout.addView(this)
        }
        send = button("Send / إرسال") {
            if (running?.isActive != true) {
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) { input.setText(""); launchTurn(text) }
            }
        }
        mic = button("Speak / اتكلم") {
            if (recording) { recording = false; mic.text = "Speak / اتكلم" }
            else if (running?.isActive != true) {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        catalog = button("Car commands / أوامر العربية") { showCatalog() }
        button("Steering wheel setup / زر الدركسيون") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("Offline voice settings / إعدادات الصوت") {
            runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                .onFailure { status.text = "No speech settings installed / إعدادات النطق مش موجودة" }
        }
        button("Clear conversation / مسح المحادثة") { if (running?.isActive != true) { history.clear(); transcript.text = "" } }
        transcript = label("Commands: شغل التكييف • وطي الصوت • set ac.temperature 22\n" +
            "Windows and other controls: use Car commands.\n" +
            "أوامر الشبابيك وباقي الوظائف موجودة في قائمة أوامر العربية.")
        tts = TextToSpeech(this) { code ->
            ttsReady = code == TextToSpeech.SUCCESS
            if (!ttsReady) status.text = "Text replies ready; install an offline TTS engine for spoken replies."
        }
        if (intent.getBooleanExtra("RECORD", false)) mic.post { mic.performClick() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("RECORD", false)) mic.performClick()
    }

    private fun setBusy(busy: Boolean) {
        send.isEnabled = !busy; catalog.isEnabled = !busy
        language.isEnabled = !busy; vehicle.isEnabled = !busy
        mic.isEnabled = !busy || recording
    }

    private fun launchTurn(text: String) {
        running = lifecycleScope.launch {
            setBusy(true)
            try { process(text) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { answer("Error / حصلت مشكلة: ${e.message}") }
            catch (e: UnsatisfiedLinkError) { answer("The offline native engine is missing from this build.") }
            finally { setBusy(false); status.text = "Ready / جاهز" }
        }
    }

    private fun record() {
        tts?.stop()
        recording = true
        running = lifecycleScope.launch {
            setBusy(true); mic.text = "Stop / خلصت"; status.text = "Loading speech model / بحمل نموذج الصوت"
            val tag = if (ar) "ar" else "en"
            try {
                val text = withContext(Dispatchers.IO) {
                    val directory = unpack("model-$tag")
                    Model(directory.absolutePath).use { model ->
                        Recognizer(model, 16000f).use { recognizer ->
                            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                            require(min > 0) { "This microphone cannot record 16 kHz audio." }
                            val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192))
                            try {
                                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed." }
                                recorder.startRecording()
                                withContext(Dispatchers.Main) { status.text = "Listening — up to 12 seconds / اتكلم، لحد ١٢ ثانية" }
                                val buffer = ByteArray(3200)
                                val parts = mutableListOf<String>()
                                val deadline = System.currentTimeMillis() + 12000
                                while (recording && isActive && System.currentTimeMillis() < deadline) {
                                    val n = recorder.read(buffer, 0, buffer.size)
                                    check(n > 0) { "Microphone read failed: $n" }
                                    if (recognizer.acceptWaveForm(buffer, n)) {
                                        val segment = Json.parseToJsonElement(recognizer.result).jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                                        if (segment.isNotBlank()) { parts += segment; break }
                                    }
                                }
                                val final = Json.parseToJsonElement(recognizer.finalResult).jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                                if (final.isNotBlank()) parts += final
                                parts.joinToString(" ")
                            } finally { runCatching { recorder.stop() }; recorder.release() }
                        }
                    }
                }
                recording = false; mic.text = "Speak / اتكلم"; mic.isEnabled = false
                if (text.isBlank()) answer(if (ar) "مسمعتش كلام واضح. جرب تاني أو اكتب الأمر." else "No clear speech detected. Try again or type the command.")
                else process(text)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { answer("Speech unavailable / الصوت مش جاهز: ${e.message}") }
            finally { recording = false; mic.text = "Speak / اتكلم"; setBusy(false); status.text = "Ready / جاهز" }
        }
    }

    /** Models are packaged by prepare-offline.ps1. No device downloads, account, or network fallback. */
    private fun unpack(asset: String): File {
        val root = File(filesDir, "offline-models/$asset")
        if (File(root, ".ready").exists()) return root
        check(!assets.list(asset).isNullOrEmpty()) { "Model $asset is not packaged. Run tools/prepare-offline.ps1 before building." }
        fun copy(source: String, dest: File) {
            val children = assets.list(source).orEmpty()
            if (children.isEmpty()) {
                dest.parentFile?.mkdirs()
                assets.open(source).use { src -> dest.outputStream().use { src.copyTo(it) } }
            } else { dest.mkdirs(); children.forEach { copy("$source/$it", File(dest, it)) } }
        }
        copy(asset, root)
        File(root, ".ready").writeText("1")
        return root
    }

    private suspend fun process(text: String) {
        prefs.edit().putInt("language", language.selectedItemPosition).apply()
        transcript.append("\n\nYou / إنت: $text\n")
        when (val action = OfflineCommands.parse(text)) {
            is OfflineCommands.Action.Vehicle -> confirm(action)
            is OfflineCommands.Action.Media -> answer(MediaControlTool.handle(this, call("media_control", "action", action.action)).toString())
            is OfflineCommands.Action.OpenApp -> answer(AppLauncherTool.handle(this, call("open_app", "name", action.name), {}).toString())
            is OfflineCommands.Action.Volume -> {
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                val old = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val value = (old + action.delta).coerceIn(0, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                answer(if (ar) "الصوت بقى $value" else "Volume is $value")
            }
            OfflineCommands.Action.Unclear -> answer(if (ar) "مش متأكد من الأمر. اختار الوظيفة من قائمة أوامر العربية." else "Command unclear. Choose the control from Car commands.")
            null -> {
                status.text = "Thinking offline / بفكر من غير إنترنت"
                val arabic = ar
                val recent = history.toList()
                val reply = withContext(Dispatchers.Default) {
                    val model = File(unpack("chat"), "model.gguf")
                    fun clean(value: String) = value.replace(Regex("<\\|[^>]*\\|>"), "").take(700)
                    val prompt = buildString {
                        append("<|im_start|>system\nYou are BYD COMMAND ASSIST, an offline conversational assistant. ")
                        append("You cannot execute car commands or access current information. Never claim that you changed any car setting. ")
                        append(if (arabic) "Reply briefly in Egyptian colloquial Arabic, العامية المصرية.\n" else "Reply briefly in English.\n")
                        append("<|im_end|>\n")
                        recent.forEach { (user, assistant) ->
                            append("<|im_start|>user\n${clean(user)}<|im_end|>\n<|im_start|>assistant\n${clean(assistant)}<|im_end|>\n")
                        }
                        append("<|im_start|>user\n${clean(text)}<|im_end|>\n<|im_start|>assistant\n")
                    }
                    LocalLlm.complete(model.absolutePath, prompt).trim()
                }
                history.addLast(text to reply)
                while (history.size > 2) history.removeFirst()
                answer(reply)
            }
        }
    }

    private fun call(name: String, key: String, value: String) = GeminiFunctionCall(name, buildJsonObject { put(key, value) })

    private fun confirm(action: OfflineCommands.Action.Vehicle) {
        if (!vehicle.isChecked) { answer("Enable car controls first / فعّل أوامر العربية الأول"); return }
        val command = VehicleCommandRegistry.known.firstOrNull { it.id.equals(action.id, ignoreCase = true) }
        if (command == null) { answer("This control is unavailable / الوظيفة دي مش متاحة"); return }
        val value = when (val param = command.parameter) {
            is VehicleParameter.FixedEnum -> param.options[action.value]
            is VehicleParameter.Range -> action.value.toIntOrNull()?.takeIf { it in param.min..param.max }
        }
        if (value == null) { answer("Invalid value / القيمة مش مناسبة"); return }
        android.app.AlertDialog.Builder(this)
            .setTitle(if (ar) "تأكيد الأمر" else "Confirm command")
            .setMessage("${command.labelFor(if (ar) "ar" else "en")}: ${action.value}")
            .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
            .setPositiveButton(if (ar) "تنفيذ" else "Execute") { _, _ ->
                if (!vehicle.isChecked) { answer("Car controls are disabled / أوامر العربية مقفولة"); return@setPositiveButton }
                running = lifecycleScope.launch {
                    setBusy(true)
                    try {
                        val result = withContext(Dispatchers.IO) {
                            // Re-resolve at dispatch time because the helper can update capabilities.
                            val current = VehicleCommandRegistry.byId(command.id)
                            if (current == null) VehicleDispatchResult.Blocked("Unavailable on this car")
                            else if (!current.needsCarLink) InAppVehicleController(this@OfflineActivity).dispatch(current, value)
                            else controller.dispatch(current, value)
                        }
                        answer(when (result) {
                            is VehicleDispatchResult.Success -> result.note ?: "Command sent; result not confirmed / اتبعت الأمر، النتيجة مش مؤكدة"
                            is VehicleDispatchResult.Blocked -> "Blocked / مرفوض: ${result.reason}"
                            is VehicleDispatchResult.Failure -> "Failed / منفذتش: ${result.detail ?: result.error.name}"
                        })
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { answer("Command failed / الأمر منفذش: ${e.message}") }
                    finally { setBusy(false) }
                }
            }.show()
    }

    private fun showCatalog() {
        val commands = VehicleCommandRegistry.known.sortedBy { it.id }
        android.app.AlertDialog.Builder(this).setTitle("Car commands / أوامر العربية")
            .setItems(commands.map { "${it.labelFor(if (ar) "ar" else "en")} (${it.id})" }.toTypedArray()) { _, index ->
                val command = commands[index]
                when (val param = command.parameter) {
                    is VehicleParameter.FixedEnum -> {
                        val values = param.options.keys.toList()
                        android.app.AlertDialog.Builder(this).setTitle(command.displayName)
                            .setItems(values.toTypedArray()) { _, selected -> confirm(OfflineCommands.Action.Vehicle(command.id, values[selected])) }.show()
                    }
                    is VehicleParameter.Range -> {
                        val entry = EditText(this).apply { hint = "${param.min} – ${param.max}"; inputType = 2 }
                        android.app.AlertDialog.Builder(this).setTitle(command.displayName).setView(entry)
                            .setPositiveButton("OK") { _, _ -> confirm(OfflineCommands.Action.Vehicle(command.id, entry.text.toString())) }
                            .setNegativeButton("Cancel", null).show()
                    }
                }
            }.show()
    }

    private fun answer(text: String) {
        transcript.append("Assistant / المساعد: $text\n")
        if (transcript.length() > 16000) transcript.text = transcript.text.takeLast(12000)
        val engine = tts ?: return
        if (!ttsReady) return
        val tag = if (ar) "ar" else "en"
        val voice = engine.voices?.firstOrNull { it.locale.language == tag && !it.isNetworkConnectionRequired }
        if (voice != null) {
            engine.voice = voice
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "offline-reply")
        } else status.text = "No installed offline $tag voice. Reply shown as text / الرد مكتوب، ثبّت صوت أوفلاين"
    }

    override fun onStop() { recording = false; tts?.stop(); super.onStop() }
    override fun onDestroy() { recording = false; tts?.shutdown(); super.onDestroy() }
}
