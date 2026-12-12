package app.errand.command

/**
 * Turns spoken number words into digits ("twenty five minutes" -> "25 minutes",
 * "seven thirty" -> "7 30", "ten oh five" -> "10 05"). Only used on the copy of the
 * text that's parsed for times and amounts, never on song or contact names.
 */
object Numbers {
    private val units = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ).withIndex().associate { it.value to it.index }
    private val tens = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )

    private val ordinals = listOf(
        "zeroth", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
        "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth",
    ).withIndex().associate { it.value to it.index } + mapOf("twentieth" to 20, "thirtieth" to 30)

    private fun suffix(n: Int) = when {
        n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th"
    }

    private fun digit(s: String?) = s?.let { units[it] }?.takeIf { it in 1..9 }

    fun normalize(text: String): String {
        val prepped = text.replace(Regex("\\b(?:a )?couple(?: of)?\\b"), "2")
        val toks = prepped.split(' ').filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            when {
                t in tens -> {
                    var v = tens.getValue(t)
                    val n = toks.getOrNull(i + 1)
                    val ord = n?.takeIf { it != "second" }?.let { ordinals[it] }?.takeIf { it in 1..9 }
                    if (ord != null) { v += ord; i++; out += "$v${suffix(v)}" }
                    else { digit(n)?.let { v += it; i++ }; out += v.toString() }
                }
                t in ordinals && t != "second" -> { val v = ordinals.getValue(t); out += "$v${suffix(v)}" }
                t in units -> {
                    var v = units.getValue(t)
                    if (toks.getOrNull(i + 1) == "hundred") {
                        v *= 100; i++
                        if (toks.getOrNull(i + 1) == "and" && toks.getOrNull(i + 2).let { it in units || it in tens }) i++
                        val n = toks.getOrNull(i + 1)
                        if (n in tens) {
                            v += tens.getValue(n!!); i++
                            digit(toks.getOrNull(i + 1))?.let { v += it; i++ }
                        } else if (n in units) {
                            v += units.getValue(n!!); i++
                        }
                    }
                    out += v.toString()
                }
                t == "oh" && out.lastOrNull()?.all(Char::isDigit) == true && digit(toks.getOrNull(i + 1)) != null -> {
                    out += "0" + digit(toks[i + 1]); i++
                }
                else -> out += t
            }
            i++
        }
        return out.joinToString(" ")
    }
}
