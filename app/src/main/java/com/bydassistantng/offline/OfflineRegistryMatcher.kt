package com.bydassistantng.offline

import com.bydassistantng.vehicle.*

/** Match explicit commands against the original complete vehicle registry, without guessed values. */
object OfflineRegistryMatcher {
    private fun normalized(text: String) = OfflineCommands.normalize(text).replace("a/c", "ac")
    private val numberWords: Map<String, String> = buildMap {
        val en = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
        en.forEachIndexed { number, word -> put(word, number.toString()) }
        for ((tens, word) in listOf(20 to "twenty", 30 to "thirty")) {
            put(word, tens.toString())
            for (unit in 1..9) put("$word ${en[unit]}", (tens + unit).toString())
        }
        val ar = listOf("صفر", "واحد", "اتنين", "تلاتة", "اربعة", "خمسة", "ستة", "سبعة", "تمانية", "تسعة", "عشرة",
            "حداشر", "اتناشر", "تلتاشر", "اربعتاشر", "خمستاشر", "ستاشر", "سبعتاشر", "تمنتاشر", "تسعتاشر")
        ar.forEachIndexed { number, word -> put(normalized(word), number.toString()) }
        for ((tens, word) in listOf(20 to "عشرين", 30 to "تلاتين")) {
            put(word, tens.toString())
            for (unit in 1..9) {
                put(normalized("${ar[unit]} و$word"), (tens + unit).toString())
                put(normalized("${ar[unit]} و $word"), (tens + unit).toString())
            }
        }
        put("اثنين", "2"); put("ثلاثة", "3"); put("ثمانية", "8"); put("ثلاثين", "30")
    }

    fun match(input: String, commands: List<VehicleCommand> = VehicleCommandRegistry.known): OfflineCommands.Action.Vehicle? {
        val text = normalized(input).removePrefix("please ").removePrefix("لو سمحت ")
        val matches = mutableListOf<OfflineCommands.Action.Vehicle>()
        for (command in commands) {
            val labels = listOfNotNull(command.label, command.labelAr, command.displayName).flatMap { label ->
                listOf(label, label.replace("المكيف", "التكييف").replace("السائق", "السواق")
                    .replace("مقعد", "كرسي").replace("نافذة", "شباك"))
            }.map(::normalized).distinct()
            for (label in labels) {
                val escaped = Regex.escape(label)
                val request = Regex("(?:set|ظبط|اضبط|خلي) $escaped (?:to |علي )?(.+)").matchEntire(text)
                val rawValue = request?.groupValues?.get(1)
                val imperative = Regex("(turn on|turn off|open|close|شغل|اطفي|طفي|افتح|اقفل) $escaped").matchEntire(text)
                val option = imperative?.groupValues?.get(1)?.let {
                    when (it) {
                        "turn on", "شغل" -> "on"
                        "turn off", "اطفي", "طفي" -> "off"
                        "open", "افتح" -> "open"
                        else -> "close"
                    }
                }
                val value = when (val parameter = command.parameter) {
                    is VehicleParameter.Range -> rawValue?.let { numberWords[it] ?: it }?.toIntOrNull()
                        ?.takeIf { it in parameter.min..parameter.max }?.toString()
                    is VehicleParameter.FixedEnum -> {
                        val wanted = rawValue ?: option
                        parameter.options.keys.firstOrNull { it.equals(wanted, true) }
                    }
                }
                if (value != null) matches += OfflineCommands.Action.Vehicle(command.id, value)
            }
        }
        // If two controls share a name, require a clearer request instead of choosing one.
        return matches.distinct().singleOrNull()
    }
}
