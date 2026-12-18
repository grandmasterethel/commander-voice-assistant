package app.errand

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Things the user asked Commander to remember ("remember that my locker is 42"), kept on the phone only, and found
 * again by the words a question shares with them ("what's my locker number?").
 */
object Memories {
    private const val KEY = "memories"

    class Memory(val text: String, val time: Long)

    private fun sp(c: Context) = PreferenceManager.getDefaultSharedPreferences(c)

    @Synchronized fun all(c: Context): List<Memory> = runCatching {
        JSONArray(sp(c).getString(KEY, "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Memory(it.getString("text"), it.optLong("time")) } }
    }.getOrDefault(emptyList())

    @Synchronized private fun save(c: Context, list: List<Memory>) =
        sp(c).edit { putString(KEY, JSONArray(list.map { JSONObject().put("text", it.text).put("time", it.time) }).toString()) }

    /** Adds [fact]; one about the same thing ("my locker is 12" after "my locker is 42") replaces it. */
    fun add(c: Context, fact: String) {
        val keep = all(c).filterNot { sameSubject(it.text, fact) }
        save(c, keep + Memory(fact, System.currentTimeMillis()))
    }

    fun remove(c: Context, m: Memory) = save(c, all(c).filterNot { it.text == m.text && it.time == m.time })
    fun clear(c: Context) = save(c, emptyList())

    // ---------- Matching (pure, for tests) ----------

    private val stop = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "my", "our", "i", "me", "we", "you", "your", "it", "its", "of", "to",
        "in", "on", "at", "for", "what", "whats", "where", "wheres", "when", "whens", "who", "whos", "which", "how", "did", "do",
        "does", "put", "leave", "left", "that", "this", "these", "those", "there", "s", "and", "or", "has", "have", "had", "remember",
        "tell", "about", "again", "now", "please", "number", "much", "many", "kept", "keep", "store", "stored", "with", "from",
        // The same small words in Commander's other languages.
        "ich", "mein", "meine", "meinen", "meiner", "mir", "mich", "ist", "sind", "war", "der", "die", "das", "den", "dem", "ein", "eine",
        "wo", "was", "wann", "wer", "habe", "hab", "hat", "unter", "im", "auf", "dass", "nummer",
        "je", "mon", "ma", "mes", "moi", "est", "sont", "le", "la", "les", "un", "une", "où", "ou", "quel", "quelle", "quand", "qui", "ai",
        "mis", "sous", "dans", "que", "numéro", "de", "du", "des",
        "io", "mio", "mia", "miei", "mie", "il", "lo", "gli", "le", "è", "sono", "dove", "cosa", "che", "quando", "chi", "ho", "messo", "sotto",
        "nel", "nella", "numero", "di",
        "yo", "mi", "mis", "el", "los", "las", "es", "son", "dónde", "donde", "qué", "cuál", "cuándo", "quién", "puse", "debajo", "en", "número",
        "eu", "meu", "minha", "meus", "minhas", "o", "os", "as", "é", "são", "onde", "quê", "quando", "quem", "pus", "embaixo", "no", "na",
        "ik", "mijn", "het", "een", "waar", "wat", "wanneer", "wie", "heb", "onder", "op", "nummer",
        "jag", "min", "mitt", "mina", "är", "var", "vad", "när", "vem", "har", "la", "lade", "under", "på", "att", "nummer",
    )

    /** The words that carry the meaning, folded ("keys" → "key"). */
    internal fun words(s: String): Set<String> = s.lowercase().replace("'", "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        .split(' ').filter { it.isNotEmpty() && it !in stop }
        .map { if (it.length > 3 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }.toSet()

    /** The subject of a fact: its meaningful words before "is/are/was" ("my locker is 42" → {locker}). */
    private fun subject(s: String): Set<String> {
        val m = Regex("^(.+?)\\s+(?:is|are|was|were|'s)\\s", RegexOption.IGNORE_CASE).find(s.lowercase().replace("’", "'")) ?: return emptySet()
        return words(m.groupValues[1])
    }

    internal fun sameSubject(a: String, b: String): Boolean {
        val x = subject(a); val y = subject(b)
        return x.isNotEmpty() && x == y
    }

    /** The memory that best answers [question], or null when none shares enough of its words. */
    fun <T> best(question: String, items: List<T>, text: (T) -> String): T? {
        val q = words(question)
        if (q.isEmpty()) return null
        // Words match when one starts the other ("nycklar"/"nycklarna", "key"/"keys"), for languages with endings.
        fun same(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a)))
        return items.map { item -> item to q.count { w -> words(text(item)).any { same(it, w) } } }
            .filter { (_, n) -> n > 0 && n * 2 >= q.size }
            .maxByOrNull { it.second }?.first
    }

    /** [fact] as Commander says it back: "my locker is 42" → "your locker is 42", "I was born in May" → "you were born in May". */
    fun toYou(fact: String): String {
        val map = mapOf("i" to "you", "me" to "you", "my" to "your", "mine" to "yours", "myself" to "yourself", "we" to "you",
            "us" to "you", "our" to "your", "ours" to "yours", "i'm" to "you're", "i've" to "you've", "i'll" to "you'll",
            "i'd" to "you'd", "am" to "are")
        var previous = ""
        return Regex("[\\p{L}']+|[^\\p{L}']+").findAll(fact.replace("\u2019", "'")).joinToString("") { m ->
            val w = m.value
            if (w.isBlank() || !w[0].isLetter()) return@joinToString w
            val lower = w.lowercase()
            val out = when {
                lower == "was" && previous == "i" -> "were"
                lower in map -> map.getValue(lower)
                else -> w
            }
            previous = lower
            out
        }
    }
}
