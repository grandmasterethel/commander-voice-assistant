package app.errand.wake

/**
 * What the wake word recognizer may hear, and when a result counts as the wake phrase.
 *
 * With only "the phrase" or "unknown" to choose from, Vosk matches noise (picking up the phone, rustling) to the
 * phrase far too readily. Decoys (each word of the phrase alone, plus common short words and near-sounds) give
 * noise somewhere else to land, and a per-word confidence check rejects weak matches.
 */
object WakeGrammar {
    private val DECOYS = listOf(
        "hey", "hi", "hello", "okay", "oh", "yeah", "yes", "no", "and", "the", "a", "what", "so", "um", "huh",
        "come on", "come", "command", "comment", "common", "commander", "computer", "calm", "hand", "her", "mind",
        "hey you", "hang on", "hey there", "okay then",
    )

    /** Vosk grammar: the phrase, its words alone, decoys and "[unk]". */
    fun phrases(phrase: String): List<String> {
        val words = phrase.split(' ').filter { it.isNotBlank() }
        return (listOf(phrase) + words + DECOYS).distinct() + "[unk]"
    }

    /** Lowest confidence each sensitivity accepts for every word of the phrase. */
    fun threshold(sensitivity: String) = when (sensitivity) {
        "low" -> 0.9
        "high" -> 0.5
        else -> 0.75
    }

    /**
     * The phrase's lowest word confidence if [words] (word, confidence) contain the phrase as consecutive words,
     * else null. The caller compares it with [threshold].
     */
    fun match(words: List<Pair<String, Double>>, phrase: String): Double? {
        val target = phrase.split(' ').filter { it.isNotBlank() }
        if (target.isEmpty() || words.size < target.size) return null
        for (start in 0..words.size - target.size) {
            val run = words.subList(start, start + target.size)
            if (run.map { it.first } == target) return run.minOf { it.second }
        }
        return null
    }
}
