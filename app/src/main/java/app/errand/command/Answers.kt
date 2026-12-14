package app.errand.command

/** Short spoken answers to the assistant's own questions. */
object Answers {
    private val no = Regex(
        "^(?:no|nope|nah|naw|don't|do not|dont|cancel|never ?mind|stop|not now|no thanks?|negative|forget it|" +
            "leave it|skip it|i'm good|don't send(?: it)?|do not send(?: it)?)\\b",
    )
    private val yes = Regex(
        "^(?:yes|yeah|yea|yep|yup|ya|sure|ok|okay|alright|all right|please|yes please|do it|go ahead|go on|send(?: it)?|" +
            "reply|correct|that's right|right|affirmative|definitely|of course|absolutely|why not|i do|i would|sounds good)\\b",
    )

    /** true for yes, false for no, null if it's neither. */
    fun yesNo(spoken: String): Boolean? {
        val s = spoken.lowercase().replace('’', '\'').replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^(?:hey commander|um+|uh+|er+|erm|well|oh)\\s+"), "")
        return when {
            no.containsMatchIn(s) -> false
            yes.containsMatchIn(s) -> true
            else -> null
        }
    }

    private val ordinals = listOf(
        Regex("^(?:the )?(?:first|1st|number one|one)(?: one)?$"),
        Regex("^(?:the )?(?:second|2nd|number two|two)(?: one)?$"),
        Regex("^(?:the )?(?:third|3rd|number three|three)(?: one)?$"),
    )
    private val filler = setOf("the", "one", "please", "i", "mean", "its", "it", "is", "to", "a", "an", "that", "him", "her", "them")

    /**
     * Which of [options] (contact names) was picked: "the second one", "Smith", "Bob Smith". Null if it's unclear,
     * e.g. a word every option shares.
     */
    fun pick(spoken: String, options: List<String>): Int? {
        val s = norm(spoken).replace(Regex("^(?:hey commander|um+|uh+|er+|erm|well|oh)\\s+"), "")
        if (s.isEmpty() || options.isEmpty()) return null
        ordinals.forEachIndexed { i, r -> if (r.matches(s) && i < options.size) return i }
        if (Regex("^(?:the )?last(?: one)?$").matches(s)) return options.size - 1
        val heard = s.split(' ').filter { it !in filler }
        if (heard.isEmpty()) return null
        val scores = options.map { o ->
            val words = norm(o).split(' ')
            heard.count { h -> words.any { w -> w == h || (h.length >= 4 && ratio(h, w) >= 0.8) } }
        }
        val best = scores.maxOrNull() ?: 0
        return if (best > 0 && scores.count { it == best } == 1) scores.indexOf(best) else null
    }

    private fun norm(s: String) = s.lowercase().replace('’', '\'').replace("'", "").replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun ratio(a: String, b: String): Double {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return 1.0 - d[a.length][b.length].toDouble() / maxOf(a.length, b.length)
    }
}
