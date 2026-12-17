package app.errand.command

import kotlin.math.pow
import kotlin.math.sqrt

/** Spoken arithmetic: "2.65 percent of 2045", "15 times 37", "square root of 81", "5 squared". */
object Calc {
    private val words = listOf(
        Regex("\\bsquare root of\\b") to " sqrt ",
        Regex("\\b(?:percent|%)\\s*of\\b") to " %of ",
        Regex("%\\s*of\\b") to " %of ",
        Regex("\\bpercent\\b|%(?!of)") to " % ",
        Regex("\\bto the power of\\b|\\braised to(?: the)?\\b|\\bto the\\b") to " ^ ",
        Regex("\\bsquared\\b") to " ^ 2 ",
        Regex("\\bcubed\\b") to " ^ 3 ",
        Regex("\\bmultiplied by\\b|\\btimes\\b|\\bx\\b|\\*|×") to " * ",
        Regex("\\bdivided by\\b|\\bover\\b|÷|/") to " / ",
        Regex("\\bplus\\b|\\band\\b|\\+") to " + ",
        Regex("\\bminus\\b|\\bless\\b|−") to " - ",
    )
    private val lead = Regex("^(?:what(?:'s| is)|whats|calculate|compute|how much is|solve|tell me)\\s+")
    private val allowed = Regex("^[\\d.\\s+\\-*/^()%a-z]*$")

    /** Returns an expression in tokens if [text] looks like arithmetic, else null. */
    fun parse(text: String): String? {
        var s = text.replace(lead, "").replace(Regex("[?=]"), " ").trim()
        if (!Regex("\\d").containsMatchIn(s)) return null
        s = spokenNumbers(s)
        words.forEach { (rx, rep) -> s = rx.replace(s, rep) }
        s = s.replace(Regex("\\s+"), " ").trim()
        if (!allowed.matches(s)) return null
        val stripped = s.replace("sqrt", "").replace("%of", "").replace(Regex("[\\d.\\s+\\-*/^()%]"), "")
        if (stripped.isNotEmpty()) return null
        if (!Regex("[+\\-*/^%]|sqrt").containsMatchIn(s)) return null
        return if (runCatching { eval(s) }.isSuccess) s else null
    }

    /**
     * Joins what number words leave in pieces, before "and" can become "plus":
     * "2 thousand 340" -> "2340", "17 and a half" -> "17.5", "17 point 5" -> "17.5".
     */
    internal fun spokenNumbers(text: String): String {
        var s = text.replace(Regex("\\ba (thousand|million)\\b"), "1 $1")
        for ((word, size) in listOf("thousand" to 1_000L, "million" to 1_000_000L)) {
            s = Regex("\\b(\\d+) $word\\b(?:(?: and)? (\\d+)\\b(?! (?:thousand|million)\\b))?").replace(s) { m ->
                val rest = m.groupValues[2].toLongOrNull()
                if (rest != null && rest >= size) m.value  // "5 thousand and 3 thousand" stays a sum
                else (m.groupValues[1].toLong() * size + (rest ?: 0)).toString()
            }
        }
        s = Regex("\\b(\\d+) point ((?:\\d+ )*\\d+)\\b").replace(s) { m -> m.groupValues[1] + "." + m.groupValues[2].replace(" ", "") }
        s = Regex("(?:^|(?<= ))point ((?:\\d )*\\d)\\b").replace(s) { m -> "0." + m.groupValues[1].replace(" ", "") }
        val fractions = mapOf("a half" to 0.5, "a quarter" to 0.25, "3 quarters" to 0.75)
        s = Regex("\\b(\\d+(?:\\.\\d+)?) and (a half|a quarter|3 quarters)\\b").replace(s) { m ->
            format(m.groupValues[1].toDouble() + fractions.getValue(m.groupValues[2]))
        }
        return s
    }

    fun eval(expr: String): Double = Parser(tokenize(expr)).run { val v = sum(); require(pos == toks.size); v }

    fun format(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "undefined"
        val r = Math.round(v * 1e6) / 1e6
        return if (r == Math.floor(r) && kotlin.math.abs(r) < 1e15) r.toLong().toString()
        else "%.6f".format(r).trimEnd('0').trimEnd('.')
    }

    private fun tokenize(s: String): List<String> =
        Regex("\\d+(?:\\.\\d+)?|\\.\\d+|%of|sqrt|[+\\-*/^()%]").findAll(s).map { it.value }.toList()

    private class Parser(val toks: List<String>) {
        var pos = 0
        fun peek() = toks.getOrNull(pos)
        fun sum(): Double {
            var v = product()
            while (peek() == "+" || peek() == "-") { val op = toks[pos++]; val r = product(); v = if (op == "+") v + r else v - r }
            return v
        }
        fun product(): Double {
            var v = power()
            while (peek() == "*" || peek() == "/" || peek() == "%of") {
                val op = toks[pos++]; val r = power()
                v = when (op) { "*" -> v * r; "/" -> v / r; else -> v / 100.0 * r }
            }
            return v
        }
        fun power(): Double { val b = unary(); return if (peek() == "^") { pos++; b.pow(power()) } else b }
        fun unary(): Double = when (peek()) {
            "-" -> { pos++; -unary() }
            "sqrt" -> { pos++; sqrt(unary()) }
            else -> postfix()
        }
        fun postfix(): Double { var v = atom(); while (peek() == "%") { pos++; v /= 100.0 }; return v }
        fun atom(): Double {
            val t = toks.getOrNull(pos++) ?: error("end")
            if (t == "(") { val v = sum(); require(toks.getOrNull(pos++) == ")"); return v }
            return t.toDouble()
        }
    }
}
