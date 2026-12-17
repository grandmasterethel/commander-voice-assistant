package app.errand.command.lang

/**
 * Spoken numbers to digits, for languages that build them by adding ("vingt et un", "treinta y cinco") and multiplying
 * ("deux cents", "tremila"). [split] breaks a compound word into known parts ("ventitré" → venti, tré).
 */
internal class NumberWords(
    private val values: Map<String, Int>,
    private val hundred: Set<String>,
    private val thousand: Set<String>,
    private val joins: Set<String>,
    private val split: ((String) -> List<String>?)? = null,
    /** French: "quatre vingt" is 80. Returns the new value for [current] when [v] follows it, or null. */
    private val times: ((current: Int, v: Int) -> Int?)? = null,
) {
    private fun parts(t: String): List<String>? = when {
        t in values || t in hundred || t in thousand -> listOf(t)
        else -> split?.invoke(t)?.takeIf { p -> p.size > 1 && p.all { it in values || it in hundred || it in thousand } }
    }

    fun convert(text: String): String {
        val toks = text.split(' ').filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            if (parts(toks[i]) == null) { out += toks[i]; i++; continue }
            var total = 0; var current = 0; var last = Int.MAX_VALUE; var any = false
            fun take(word: String): Boolean {
                val p = parts(word) ?: return false
                // A whole token must fit, or none of it is taken.
                var t = total; var c = current; var l = last
                for (x in p) {
                    when (x) {
                        in hundred -> { c = (if (c == 0) 1 else c) * 100; l = 100 }
                        in thousand -> { t += (if (c == 0) 1 else c) * 1000; c = 0; l = 1000 }
                        else -> {
                            val v = values.getValue(x)
                            val combined = times?.invoke(c, v)
                            when {
                                combined != null -> { c = combined; l = v }
                                v < l && !(l < 10 && v < 10) -> { c += v; l = v }
                                !any && l == Int.MAX_VALUE -> { c += v; l = v }
                                else -> return false
                            }
                        }
                    }
                }
                total = t; current = c; last = l; any = true
                return true
            }
            while (i < toks.size) {
                if (take(toks[i])) { i++; continue }
                // "vingt et un", "treinta y cinco": a joining word between two parts of one number.
                if (toks[i] in joins && i + 1 < toks.size && any) {
                    val save = Triple(total, current, last)
                    if (take(toks[i + 1])) { i += 2; continue }
                    total = save.first; current = save.second; last = save.third
                }
                break
            }
            out += (total + current).toString()
        }
        return out.joinToString(" ")
    }
}
