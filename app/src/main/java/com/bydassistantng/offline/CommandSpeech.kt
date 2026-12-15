package com.bydassistantng.offline

import com.bydassistantng.data.AssistantLanguage
import com.bydassistantng.vehicle.*
import kotlinx.serialization.json.*
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.math.*

/** English's small model supports a dynamic command vocabulary; the static Arabic model does not. */
@androidx.annotation.Keep
object CommandSpeech {
    @androidx.annotation.Keep
    data class Heard(val text: String, val confidence: Double, val accepted: Boolean)

    private val smallNumbers = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private fun number(n: Int): String = if (n < 20) smallNumbers[n] else
        (if (n < 30) "twenty" else "thirty") + if (n % 10 == 0) "" else " ${smallNumbers[n % 10]}"

    fun englishGrammar(naturalWording: Boolean = true): String {
        val phrases = linkedSetOf("[unk]", "cancel", "stop listening", "tell me a story", "what time is it")
        for (ac in listOf("a c", "ac", "air conditioning", "air conditioner")) {
            for (on in listOf("on", "off")) {
                phrases += "turn $on $ac"; phrases += "turn $on the $ac"; phrases += "turn the $ac $on"
                phrases += "do not turn $on $ac"; phrases += "don't turn $on the $ac"
            }
        }
        for (side in listOf("driver", "drivers", "driver s", "passenger", "passengers", "passenger s")) {
            for (verb in listOf("open", "close")) {
                for (article in listOf("", "the ")) {
                    phrases += "$verb $article$side window"
                    phrases += "do not $verb $article$side window"
                    phrases += "don't $verb $article$side window"
                }
            }
        }
        phrases += listOf("volume down", "volume up", "play music", "pause music", "next track", "previous track",
            "open maps", "open navigation", "open youtube", "open spotify")
        for (command in VehicleCommandRegistry.known) {
            val labels = listOfNotNull(command.label, command.displayName).map { it.lowercase().replace("a/c", "a c") }
            for (label in labels) when (val p = command.parameter) {
                is VehicleParameter.FixedEnum -> for (key in p.options.keys) {
                    when (key.lowercase()) {
                        "on", "off" -> phrases += "turn ${key.lowercase()} $label"
                        "open", "close" -> phrases += "${key.lowercase()} $label"
                    }
                }
                is VehicleParameter.Range -> for (n in maxOf(0, p.min)..minOf(39, p.max)) phrases += "set $label to ${number(n)}"
            }
        }
        if (!naturalWording) return buildJsonArray { phrases.forEach { add(it) } }.toString()
        // Preserve the old vocabulary, while letting the decoder hear polite requests and
        // common paraphrases instead of turning their extra words into [unk].
        val natural = linkedSetOf<String>()
        for (side in listOf("driver", "drivers", "passenger", "passengers")) {
            for (verb in listOf("roll down", "roll up", "lower", "raise")) natural += "$verb the $side window"
        }
        for (ac in listOf("a c", "air conditioning")) for (state in listOf("on", "off")) {
            natural += "switch $state the $ac"; natural += "switch the $ac $state"
        }
        natural += listOf("lower the volume", "reduce the volume", "turn down the volume", "raise the volume", "increase the volume", "turn up the volume")
        phrases += natural
        val requests = phrases.filter { !it.contains("[unk]") && !it.startsWith("do not") && !it.startsWith("don't") }.toList()
        for (request in requests) {
            for (prefix in listOf("please", "can you", "could you", "could you please")) phrases += "$prefix $request"
            phrases += "$request please"; phrases += "$request for me"
        }
        return buildJsonArray { phrases.forEach { add(it) } }.toString()
    }

    fun recognize(model: Model, language: AssistantLanguage, pcm: ByteArray): Heard {
        val simple = decode(model, language, pcm, false)
        if (language != AssistantLanguage.ENGLISH) return simple
        // The smaller grammar is measurably better for short requests such as volume down.
        // Keep it for established commands; use the wider grammar only for a rejected/unclear turn.
        val action = if (simple.accepted) OfflineCommands.parse(simple.text) else null
        if (action != null && action != OfflineCommands.Action.Unclear) return simple
        return decode(model, language, pcm, true)
    }

    private fun decode(model: Model, language: AssistantLanguage, pcm: ByteArray, natural: Boolean): Heard {
        if (rms(pcm) < 40) return Heard("", 0.0, false)
        val recognizer = if (language == AssistantLanguage.ENGLISH) Recognizer(model, 16000f, englishGrammar(natural)) else Recognizer(model, 16000f)
        recognizer.use {
            it.setWords(true)
            val results = mutableListOf<JsonObject>()
            // Let the acoustic frontend settle before an utterance that starts immediately.
            // Preserve every real sample (including negation); never strip unknown words.
            val audio = ByteArray(16000 + pcm.size + 16000)
            pcm.copyInto(audio, 16000)
            var offset = 0
            while (offset < audio.size) {
                val count = minOf(3200, audio.size - offset)
                val part = audio.copyOfRange(offset, offset + count)
                if (it.acceptWaveForm(part, part.size)) results += Json.parseToJsonElement(it.result).jsonObject
                offset += count
            }
            results += Json.parseToJsonElement(it.finalResult).jsonObject
            val text = results.mapNotNull { r -> r["text"]?.jsonPrimitive?.content }.filter(String::isNotBlank).joinToString(" ")
            val words = results.flatMap { r -> r["result"]?.jsonArray?.toList().orEmpty() }.map { w -> w.jsonObject }
            val confidence = words.map { w -> w["conf"]?.jsonPrimitive?.doubleOrNull ?: 0.0 }.average().takeIf(Double::isFinite) ?: 0.0
            val duration = words.sumOf { w -> (w["end"]?.jsonPrimitive?.doubleOrNull ?: 0.0) - (w["start"]?.jsonPrimitive?.doubleOrNull ?: 0.0) }
            return Heard(text, confidence, text.isNotBlank() && !text.contains("[unk]") && confidence >= 0.72 && duration >= 0.20)
        }
    }

    fun rms(pcm: ByteArray): Double {
        if (pcm.size < 2) return 0.0
        var sum = 0.0
        for (i in 0 until pcm.size - 1 step 2) {
            val sample = ((pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
            sum += sample.toDouble() * sample
        }
        return sqrt(sum / (pcm.size / 2))
    }

    /** Mono PCM16 resampling, used when a vendor microphone only opens reliably at 48 kHz. */
    fun to16k(pcm: ByteArray, rate: Int): ByteArray {
        if (rate == 16000) return pcm
        val samples = pcm.size / 2
        val out = ByteArray((samples.toLong() * 16000 / rate).toInt() * 2)
        fun sample(i: Int): Int = ((pcm[i * 2].toInt() and 255) or (pcm[i * 2 + 1].toInt() shl 8)).toShort().toInt()
        // Suppress frequencies above the 16 kHz output's speech band before decimation.
        // Without this filter, 48 kHz microphone hiss aliases directly into recognized speech.
        val filter = if (rate > 16000) {
            val cutoff = 7200.0 / rate
            DoubleArray(33) { k ->
                val t = k - 16
                val sinc = if (t == 0) 2 * cutoff else sin(2 * PI * cutoff * t) / (PI * t)
                sinc * (0.54 - 0.46 * cos(2 * PI * k / 32))
            }.also { coefficients -> val total = coefficients.sum(); for (k in coefficients.indices) coefficients[k] /= total }
        } else null
        for (i in 0 until out.size / 2) {
            val position = i.toDouble() * rate / 16000
            val a = position.toInt().coerceAtMost(samples - 1)
            val b = minOf(a + 1, samples - 1)
            val value = (if (filter != null) filter.indices.sumOf { k -> filter[k] * sample((a + k - 16).coerceIn(0, samples - 1)) }
                else sample(a) + (sample(b) - sample(a)) * (position - a)).toInt().coerceIn(-32768, 32767)
            out[i * 2] = value.toByte(); out[i * 2 + 1] = (value shr 8).toByte()
        }
        return out
    }
}
