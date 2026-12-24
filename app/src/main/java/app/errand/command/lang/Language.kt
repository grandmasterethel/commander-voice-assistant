package app.errand.command.lang

import app.errand.command.Command

/**
 * A language Commander understands besides English. Each one rewrites the *frame* of a command into the English
 * [app.errand.command.CommandParser] already understands ("mets un minuteur de cinq minutes" → "set a timer for
 * 5 minutes"), keeping free text as it was said (a message, a reminder's wording, a search). What no rule
 * recognises is left alone, so it reaches Home Assistant or a web search in the language it was said in.
 */
abstract class Language(val code: String) {
    /** One command: [rx] must match the whole clause; [en] gives the English, or null to leave the clause alone. */
    protected class Rule(val rx: Regex, val en: (MatchResult) -> String?)

    /** A rule from an English template: `$1` is a slot (dates, times and numbers translated), `{1}` is kept as said. */
    protected fun r(pattern: String, en: String) = Rule(Regex("^(?:$pattern)$"), { m -> fill(en, m) })
    protected fun r(pattern: String, en: (MatchResult) -> String?) = Rule(Regex("^(?:$pattern)$"), en)

    protected abstract val rules: List<Rule>

    /** Said before or after a command and dropped: "s'il te plaît", "per favore", "por favor". */
    protected abstract val fillers: List<String>

    /** Between two commands: " et ", " e poi ", " y luego ". */
    protected abstract val joiners: String

    /** Words for times, dates, numbers and units, applied to slots in order. */
    protected abstract val words: List<Pair<Regex, (MatchResult) -> String>>

    /** A slot word: [pattern] is matched between spaces; `$1` in [en] is its first group. */
    protected fun w(pattern: String, en: String): Pair<Regex, (MatchResult) -> String> =
        Regex("(?<= )(?:$pattern)(?= )") to { m -> Regex("\\$(\\d)").replace(en) { x -> m.groupValues[x.groupValues[1].toInt()] } }
    protected fun w(pattern: String, en: (MatchResult) -> String): Pair<Regex, (MatchResult) -> String> =
        Regex("(?<= )(?:$pattern)(?= )") to en

    /** Country and city names whose English name differs ("londres" → "london"). */
    protected abstract val places: Map<String, String>

    /** Kinds of place ("pharmacie" → "pharmacy") for "the nearest …" and place reminders. */
    protected abstract val placeKinds: Map<String, String>

    /** Spoken numbers → digits ("vingt et un" → "21"). */
    abstract fun numbers(text: String): String

    /** Words between "remind me" and what to do: "de", "di", "que". */
    protected abstract val remindConnector: String

    /**
     * A reminder's wording and time, with the time first if it was said first:
     * "demain à 17h d'appeler maman" → "remind me tomorrow at 17:00 to appeler maman".
     */
    protected fun remind(said: String): String {
        val c = remindConnector
        val t = slot(said)
        Regex("^(in \\d+ \\w+)(?: (?:$c)?(.+))?$").find(t)?.let { m ->
            return if (m.groupValues[2].isEmpty()) "remind me ${m.groupValues[1]}" else "remind me ${m.groupValues[1]} to ${m.groupValues[2]}" }
        Regex("^(when i (?:get home|leave home|get to work|leave work|go to the (?:${placeKinds.values.distinct().joinToString("|")}))) ?(?:$c)?(.+)$").find(t)?.let { m ->
            return "remind me ${m.groupValues[1]} to ${m.groupValues[2]}" }
        Regex("^((?:(?:tomorrow|today|tonight|this \\w+|next \\w+|on (?:the )?\\w+(?: \\d+)?|at \\d+:\\d+(?: am| pm)?|at noon|at midnight|in \\d+ \\w+|morning|evening|afternoon) ?)+) ?(?:$c)?(.+)$").find(t)?.let { m ->
            return "remind me ${m.groupValues[1].trim()} to ${m.groupValues[2]}" }
        return "remind me to " + t.replace(Regex("^(?:$c)"), "")
    }

    /** "Remind me" in this language, to rebuild a reminder from a follow-up answer. */
    abstract val remindMe: String

    abstract val yes: Regex
    abstract val no: Regex

    /** "The first one", "the second one", "the third one". */
    abstract val ordinals: List<Regex>
    abstract val last: Regex

    // ---------- Shared machinery ----------

    /** Lowercased, apostrophes straightened, hyphens and punctuation turned to spaces. */
    fun normalize(text: String): String {
        var t = text.lowercase().replace('’', '\'').replace('`', '\'')
            .replace(Regex("[!?¿¡.,;:«»\"“”]"), " ").replace(Regex("(?<=\\p{L})-(?=\\p{L})"), " ")
            .replace(Regex("\\s+"), " ").trim()
        var changed = true
        while (changed) {
            changed = false
            for (f in fillers) {
                val start = Regex("^(?:$f)(?:\\s+|$)"); val end = Regex("(?:^|\\s+)(?:$f)$")
                val t2 = t.replace(start, "").replace(end, "").trim()
                if (t2 != t && t2.isNotEmpty()) { t = t2; changed = true }
            }
        }
        return t
    }

    /** Dates, times, numbers and units in [s] into English; anything else is left as it is. */
    fun slot(s: String): String {
        var t = " " + numbers(s) + " "
        for ((rx, en) in words) t = rx.replace(t) { " " + en(it) + " " }.replace(Regex("\\s+"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** A place name: its English name if it has one ("londres" → "london"), else as said. */
    fun place(s: String): String {
        val p = s.trim().removePrefix("l'").trim()
        return places[p] ?: places[p.replace(Regex("^(?:le|la|les|il|lo|gli|el|los|las) "), "")] ?: s.trim()
    }

    /** A kind of place ("pharmacie" → "pharmacy"), or the words as said. */
    fun placeKind(s: String): String {
        val p = s.trim().replace(Regex("^(?:un |une |le |la |les |l'|des |du |de la |uno |una |il |lo |gli |el |los |las |unos |unas )"), "")
        return placeKinds[p] ?: placeKinds[p.removeSuffix("s")] ?: p
    }

    private val slotRef = Regex("\\$(\\d)|\\{(\\d)\\}")
    private var original = ""

    private fun fill(en: String, m: MatchResult): String = slotRef.replace(en) { x ->
        val slot = x.groupValues[1]
        if (slot.isNotEmpty()) Regex.escapeReplacement(slot(m.groupValues[slot.toInt()]))
        else Regex.escapeReplacement(asSaid(m.groupValues[x.groupValues[2].toInt()]))
    }.replace(Regex("\\s+"), " ").trim()

    /** Free text with the capitals it was said (typed) with. */
    protected fun asSaid(s: String): String {
        if (s.isEmpty()) return s
        val i = original.indexOf(s, ignoreCase = true)
        return if (i >= 0) original.substring(i, i + s.length) else s
    }

    protected fun MatchResult.g(i: Int): String = groupValues.getOrElse(i) { "" }

    /**
     * Spoken decimals and halves in a sum, once number words are digits: "17 virgule 5" / "17 et demi" -> "17.5".
     * [point] and [half], [quarter] are this language's words, as regex alternatives.
     */
    protected fun spokenDecimals(text: String, point: String, half: String, quarter: String): String {
        var t = Regex("(?<=^| )(\\d+) (?:$point) (\\d+)(?= |$)").replace(text) { m -> m.groupValues[1] + "." + m.groupValues[2] }
        fun add(words: String, frac: Double) {
            t = Regex("(?<=^| )(\\d+(?:\\.\\d+)?) (?:$words)(?= |$)").replace(t) { m ->
                val v = m.groupValues[1].toDouble() + frac
                if (v == Math.floor(v)) v.toLong().toString() else v.toString()
            }
        }
        add(half, 0.5); add(quarter, 0.25)
        // "deux litres et demi": the half comes after the unit.
        t = Regex("(?<=^| )(\\d+) (\\p{L}+) (?:$half)(?= |$)").replace(t) { m -> m.groupValues[1] + ".5 " + m.groupValues[2] }
        return t
    }

    /** Whether [s] starts with an amount, in digits or words ("5 miles", "cinq miles"). */
    protected fun startsWithAmount(s: String): Boolean = numbers(s).trimStart().firstOrNull()?.isDigit() == true

    /**
     * [text] in the English the parser understands, or null if nothing in it is a command this language knows.
     * Several commands ("allume le wifi et mets un minuteur de 5 minutes") are joined with "and", but only where the
     * part after the joiner is itself a command; otherwise it stays part of the free text before it.
     */
    fun toEnglish(text: String): String? {
        val t = normalize(text)
        if (t.isEmpty()) return null
        original = text.replace('’', '\'').replace(Regex("(?<=\\p{L})-(?=\\p{L})"), " ").replace(Regex("\\s+"), " ")
        whole(t)?.let { return it }
        val parts = t.split(Regex(joiners))
        if (parts.size == 1) return null
        val merged = mutableListOf<String>()
        for (p in parts) {
            if (merged.isEmpty() || whole(p) != null) merged += p else merged[merged.size - 1] = merged.last() + " " + joinWord + " " + p
        }
        val out = merged.map { whole(it) ?: return null }
        return out.joinToString(" and ")
    }

    /**
     * [text] split at "et"/"e"/"y" into two or more commands, each in English, when every part is one on its own;
     * else null. The parser prefers this to a reading of the whole sentence, unless a part before the last is free
     * text ("rappelle-moi d'acheter du pain et du lait").
     */
    fun splitEnglish(text: String): List<String>? {
        val t = normalize(text)
        if (t.isEmpty()) return null
        original = text.replace('’', '\'').replace(Regex("(?<=\\p{L})-(?=\\p{L})"), " ").replace(Regex("\\s+"), " ")
        val parts = t.split(Regex(joiners))
        if (parts.size < 2) return null
        val merged = mutableListOf<String>()
        for (p in parts) {
            if (merged.isEmpty() || whole(p) != null) merged += p else merged[merged.size - 1] = merged.last() + " " + joinWord + " " + p
        }
        if (merged.size < 2) return null
        return merged.map { whole(it) ?: return null }
    }

    /** The plain "and" of this language, used when putting free text back together. */
    protected abstract val joinWord: String

    /**
     * A clause in the order the rules expect, tried when the clause as said isn't understood. German and Dutch put
     * the verb last after "kannst du"/"kun je" ("einen Timer auf fünf Minuten stellen"): they move it to the front.
     */
    protected open fun reorder(clause: String): String = clause

    private fun whole(clause: String): String? {
        match(clause)?.let { return it }
        val t = reorder(clause)
        return if (t != clause) match(t) else null
    }

    private fun match(t: String): String? {
        for (rule in rules) {
            val m = rule.rx.find(t) ?: continue
            return rule.en(m) ?: continue
        }
        return null
    }

    /** Corrections after parsing: free text that was meant to stay as said. */
    /** This language's names for holidays → the English the parser knows ("noël" → "christmas"). */
    protected open val holidayNames: Map<String, String> = emptyMap()
    /** This language's names for languages → English ("espagnol" → "spanish"), for translating. */
    protected open val languageNames: Map<String, String> = emptyMap()

    /** A holiday's English name, or null if [s] isn't one this language knows. */
    protected fun holiday(s: String): String? {
        val t = s.trim().removeSuffix("?").trim()
        return holidayNames[t] ?: holidayNames.entries.firstOrNull { (k, _) -> Regex("^(?:\\p{L}+ )?(?:$k)$").matches(t) }?.value
    }
    /** A date ("le 3 mars") or holiday, in English. */
    protected fun dayOrHoliday(s: String): String = holiday(s) ?: slot(s)
    protected fun language(s: String): String? = languageNames[s.trim()]

    private val bareListWord = Regex("^(?:lists?|listan|listen|listor|liste|lista|lijst)$")
    private val shoppingAlone = Regex("^(?:spesa|compra|compras|courses|boodschappen|einkauf|einkäufe)$")
    /** A list as said, in the English the parser takes: "inköpslistan" → "inköpslistan list"; "listan" → "list" (the shopping list). */
    protected fun listEn(name: String): String {
        val n = name.trim()
        return when {
            n.isEmpty() || bareListWord.matches(n) -> "list"
            shoppingAlone.matches(n) -> "shopping list"
            else -> asSaid(n) + " list"
        }
    }
    /**
     * A ride request in the English the parser takes: [word] the ride word said ("taxi", "uber"; an app's name keeps
     * it), [dest] the place or "" for none, home when it is one of [homes].
     */
    protected fun rideEn(word: String, dest: String, homes: Set<String> = emptySet()): String {
        val app = word.trim().lowercase().takeIf { it in setOf("uber", "lyft", "waymo", "bolt", "curb", "cabify") }
        val d = dest.trim().removeSuffix(".").let { if (it.lowercase() in homes) "home" else it }
        return "get me ${if (app == "uber") "an uber" else "a ${app ?: "taxi"}"}" + if (d.isNotEmpty()) " to ${if (d == "home") d else asSaid(d)}" else ""
    }

    /** Words before a date it's due by: "für Freitag", "pour le 3", "entro domani". */
    private val dueBefore = Regex("^(?:(?:voor|tegen|op|om|pour|d'ici|avant|le|für|bis|zum|am|um|per|entro|il|para|antes de|até|el|al|till|til|senast|på|för|den) )+")

    /**
     * "Add [item] to my [name] list" in English. A date at the end of [name] ("Aufgabenliste für Freitag") is when it's
     * due. [list] gives the name to use, from the one said.
     */
    protected fun addEn(item: String, name: String, list: (String) -> String = { it }): String {
        val (bare, due) = dateAfter(name)
        return "add ${asSaid(item)} to my ${list(asSaid(bare))} list" + if (due != null) " due $due" else ""
    }

    /** "What's on my [name] list?" in English, with the day it's asked for, if one was said after the name. */
    protected fun readEn(name: String): String {
        val (bare, due) = dateAfter(name)
        return "what's on my ${listEn(bare)}" + if (due != null) " for $due" else ""
    }

    /** "aufgabenliste für freitag" → "aufgabenliste" and "friday"; the whole name and null without a date at its end. */
    private fun dateAfter(name: String): Pair<String, String?> {
        val words = name.replace(Regex(" (?:hinzu|drauf|toe)$"), "").split(" ")
        val now = java.time.LocalDateTime.now()
        for (i in 1 until words.size) {
            val tail = words.drop(i).joinToString(" ")
            val en = listOf(tail, tail.replace(dueBefore, "")).map(::slot)
                .firstOrNull { it == "this week" || app.errand.command.DateTimes.whole(it, now) != null } ?: continue
            return words.take(i).joinToString(" ") to en
        }
        return words.joinToString(" ") to null
    }

    /** "It", "that": a reminder that just went off, not a list item. */
    protected fun pronoun(s: String) = s.trim() in setOf("det", "den", "dem", "detta", "es", "das", "sie", "het", "dat", "ze", "le", "la", "les", "ça", "ca",
        "lo", "li", "questo", "quello", "eso", "esto", "o", "a", "isso", "isto")

    open fun fix(c: Command, said: String): Command = when (c) {
        is Command.Unknown -> Command.Unknown(said)
        is Command.Recall -> c.copy(otherwise = Command.Unknown(said))
        is Command.ReadList -> c.copy(title = c.title.removeSuffix(" list").replaceFirstChar { it.uppercase() })
        is Command.ListItemDone -> c.copy(title = c.title.removeSuffix(" list").replaceFirstChar { it.uppercase() })
        is Command.TasksDue -> c.copy(list = c.list?.removeSuffix(" list")?.replaceFirstChar { it.uppercase() })
        is Command.Note -> c.copy(title = c.title?.removeSuffix(" list")?.replaceFirstChar { it.uppercase() })
        else -> c
    }

    fun yesNo(spoken: String): Boolean? {
        val s = normalize(spoken)
        return when { no.containsMatchIn(s) -> false; yes.containsMatchIn(s) -> true; else -> null }
    }

    fun pick(spoken: String, count: Int): Int? {
        val s = normalize(spoken)
        ordinals.forEachIndexed { i, r -> if (r.matches(s) && i < count) return i }
        return if (last.matches(s)) count - 1 else null
    }

    companion object {
        fun forCode(code: String): Language? = when (code) {
            "fr" -> French
            "it" -> Italian
            "es" -> Spanish
            "de" -> German
            "nl" -> Dutch
            "pt" -> Portuguese
            "sv" -> Swedish
            else -> null
        }
    }
}
