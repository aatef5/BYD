package com.bydassistantng.offline

import java.text.Normalizer
import java.util.Locale

/** Local parsing only. Conversation output is never evaluated as a command. */
object OfflineCommands {
    sealed interface Action {
        data class Vehicle(val id: String, val value: String) : Action
        data class Media(val action: String) : Action
        data class OpenApp(val name: String) : Action
        data class Volume(val delta: Int) : Action
        data object Unclear : Action
    }

    fun normalize(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي')
        .map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else c }.joinToString("")
        .replace("a.c.", "ac").replace("a/c", "ac")
        .replace(Regex("\\ba\\s+c\\b"), "ac")
        .replace(Regex("\\bair condition(?:er|ing)\\b"), "ac")
        .replace(Regex("\\b(driver|passenger)(?:['’]s| s|s)\\b"), "$1")
        .replace(Regex("[،,!?؟]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.')

    private val phrases = mapOf(
        "turn the ac on" to Action.Vehicle("ac.power", "on"),
        "turn the ac off" to Action.Vehicle("ac.power", "off"),
        "turn on ac" to Action.Vehicle("ac.power", "on"),
        "turn on the ac" to Action.Vehicle("ac.power", "on"),
        "شغل التكييف" to Action.Vehicle("ac.power", "on"),
        "شغل المكيف" to Action.Vehicle("ac.power", "on"),
        "افتح التكييف" to Action.Vehicle("ac.power", "on"),
        "turn off ac" to Action.Vehicle("ac.power", "off"),
        "turn off the ac" to Action.Vehicle("ac.power", "off"),
        "اقفل التكييف" to Action.Vehicle("ac.power", "off"),
        "اطفي التكييف" to Action.Vehicle("ac.power", "off"),
        "طفي التكييف" to Action.Vehicle("ac.power", "off"),
        "وطي الصوت" to Action.Volume(-2), "قلل الصوت" to Action.Volume(-2),
        "علي الصوت" to Action.Volume(2), "زود الصوت" to Action.Volume(2),
        "volume down" to Action.Volume(-2), "volume up" to Action.Volume(2),
        "pause music" to Action.Media("pause"), "وقف الاغنيه" to Action.Media("pause"),
        "وقف الاغنية" to Action.Media("pause"), "وقف الموسيقي" to Action.Media("pause"),
        "play music" to Action.Media("play"), "شغل الموسيقي" to Action.Media("play"),
        "next track" to Action.Media("next"), "الاغنيه اللي بعدها" to Action.Media("next"),
        "previous track" to Action.Media("previous"), "الاغنيه اللي قبلها" to Action.Media("previous"),
    ).mapKeys { normalize(it.key) }

    fun parse(input: String): Action? {
        val text = commandWording(input)
        phrases[text]?.let { return it }
        val window = Regex("(open|close|افتح|اقفل) (?:the )?(driver window|passenger window|شباك السواق|شباك الراكب|ازاز السواق|ازاز الراكب)").matchEntire(text)
        if (window != null) {
            val target = if (window.groupValues[2] in listOf("driver window", "شباك السواق", "ازاز السواق")) "driver" else "passenger"
            val value = if (window.groupValues[1] in listOf("open", "افتح")) "open" else "close"
            return Action.Vehicle("window.$target", value)
        }
        Regex("(?:set (?:ac )?temperature(?: to)?|ظبط التكييف علي|خلي التكييف علي|التكييف علي) (\\d{1,2})(?: درجه| درجة| degrees)?")
            .matchEntire(text)?.let { return Action.Vehicle("ac.temperature", it.groupValues[1]) }
        Regex("(?:set volume(?: to)?|خلي الصوت علي|ظبط الصوت علي) (\\d{1,2})")
            .matchEntire(text)?.let { return Action.Vehicle("audio.volume", it.groupValues[1]) }
        // Advanced commands still go through the registry and value validation.
        Regex("set ([a-z]+\\.[a-z0-9_.]+) ([a-z0-9_-]+)").matchEntire(text)?.let {
            return Action.Vehicle(it.groupValues[1], it.groupValues[2])
        }
        Regex("(?:open|افتح) (.+)").matchEntire(text)?.let {
            val target = it.groupValues[1]
            // Never mistake a partly understood car control for an application.
            if (Regex("شباك|شبابيك|ازاز|window|تكييف|مكيف|شنطه|شنطة|trunk|sunroof").containsMatchIn(target)) return Action.Unclear
            return Action.OpenApp(target)
        }
        // Incomplete car requests must not receive an invented success from the language model.
        if (Regex("تكييف|مكيف|شباك|شبابيك|ازاز|شنطه|شنطة|window|sunroof|trunk|temperature|volume|\\bac\\b").containsMatchIn(text)) return Action.Unclear
        return null
    }

    /** Bounded, local command language. Never remove negation or infer a target from context. */
    fun commandWording(input: String): String {
        var text = normalize(input)
        val prefixes = listOf("please ", "could you please ", "can you please ", "would you please ",
            "could you ", "can you ", "would you ", "لو سمحت ", "من فضلك ", "ممكن ")
        repeat(3) { prefixes.firstOrNull { text.startsWith(it) }?.let { text = text.removePrefix(it) } }
        for (suffix in listOf(" please", " for me", " لو سمحت", " من فضلك")) text = text.removeSuffix(suffix)
        return text
            .replace(Regex("^(تشغل|تفتح|تقفل) ")) { match -> when (match.groupValues[1]) { "تشغل" -> "شغل "; "تفتح" -> "افتح "; else -> "اقفل " } }
            .replace(Regex("\\b(switch|put) (on|off)\\b"), "turn $2")
            .replace(Regex("\\b(switch|put) the ac (on|off)\\b"), "turn the ac $2")
            .replace(Regex("\\b(lower|roll down) (?:the )?(driver|passenger) window\\b"), "open $2 window")
            .replace(Regex("\\b(raise|roll up) (?:the )?(driver|passenger) window\\b"), "close $2 window")
            .replace(Regex("^(lower|reduce|turn down) (the )?(sound|volume)$"), "volume down")
            .replace(Regex("^(raise|increase|turn up) (the )?(sound|volume)$"), "volume up")
            .replace("شباك السائق", "شباك السواق").replace("نافذة السائق", "شباك السواق")
            .replace("زجاج السائق", "شباك السواق").replace("زجاج السواق", "شباك السواق")
            .replace("شباك الراكب الامامي", "شباك الراكب").replace("نافذة الراكب", "شباك الراكب")
            .replace("شغللي ", "شغل ").replace("افتحلي ", "افتح ").replace("اقفللي ", "اقفل ")
            .replace("شغل لي ", "شغل ").replace("افتح لي ", "افتح ").replace("اقفل لي ", "اقفل ")
            .replace("التكييف ده", "التكييف")
    }
}
