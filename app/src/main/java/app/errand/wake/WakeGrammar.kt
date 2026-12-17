package app.errand.wake

import app.errand.R
import app.errand.tr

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
        "hey you", "hang on", "hey there", "okay then", "see", "is", "it", "this", "that", "be",
    )

    /**
     * Words that sound like a wake word, for noise and speech to land on instead. Vosk skips any that aren't in its
     * vocabulary, so a few extra do no harm.
     */
    private val NEAR = mapOf(
        "commander" to listOf("come on", "come", "command", "comment", "common", "computer", "calm", "hand", "her", "mind"),
        // Only words in the model's vocabulary: Vosk skips others, but leaving them out keeps the grammar clean.
        "ziggy" to listOf("piggy", "biggie", "zig", "iggy", "ziggurat", "sticky", "dizzy", "fizzy", "busy",
            "easy", "giggle", "digging", "zippy", "zigzag", "see", "zee", "big", "dig"),
    )

    /** Vosk grammar: the phrase, its words alone, sound-alikes, decoys and "[unk]". */
    fun phrases(phrase: String): List<String> {
        val words = phrase.split(' ').filter { it.isNotBlank() }
        val near = words.flatMap { NEAR[it].orEmpty() }
        return (listOf(phrase) + words + near + DECOYS).distinct() + "[unk]"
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
    /** Index in [words] of the phrase's last word (its first occurrence), or null. */
    fun endIndex(words: List<Pair<String, Double>>, phrase: String): Int? {
        val target = phrase.split(' ').filter { it.isNotBlank() }
        if (target.isEmpty() || words.size < target.size) return null
        for (start in 0..words.size - target.size)
            if (words.subList(start, start + target.size).map { it.first } == target) return start + target.size - 1
        return null
    }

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
