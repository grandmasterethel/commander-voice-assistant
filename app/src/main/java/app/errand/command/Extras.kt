package app.errand.command

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Phrases for lists, the stopwatch, parking, days until, sunrise and sunset, spelling, remembering things and
 * translating. Each takes the cleaned-up English request and returns null when it isn't one of its own.
 */
class Extras(private val now: () -> LocalDateTime) {
    private val ic = RegexOption.IGNORE_CASE
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** "Shopping" / "my shopping" / "" → "Shopping list"; the shopping list when no name is given. */
    private fun listTitle(name: String): String {
        val n = name.trim().removePrefix("my ").removePrefix("the ").removePrefix("our ").trim()
        return if (n.isEmpty()) "Shopping list" else cap(n) + " list"
    }

    // ---------- Taxis and ride apps ----------

    private val rideWord = "(?:cab|taxi|taxicab|ride|car|uber|lyft|way ?mo|curb|bolt|cabify)"
    private val rideApps = setOf("uber", "lyft", "waymo", "curb", "bolt", "cabify")

    /** "Call me a cab", "get me a taxi to Times Square", "I need a ride to 123 Fake St", "order an Uber". */
    fun ride(lower0: String, clean0: String): Command? {
        // "Book a cab for me", "call a taxi for us": who it is for, not where.
        val forMe = Regex(" for (?:me|us|myself)(?= to | for |$)", ic)
        val lower = lower0.replace(forMe, ""); val clean = clean0.replace(forMe, "")
        val patterns = listOf(
            Regex("^(?:can you |could you |please )?(?:call|get|order|book|find|hail|send|grab)(?: me| us)? (?:a |an )?$rideWord(?: ride)?(?: (?:to|for) (.+))?$"),
            Regex("^(?:i|we)(?: need| want| would like|'d like| need to get) (?:a |an )?$rideWord(?: ride)?(?: (?:to|for) (.+))?$"),
            Regex("^(?:(?:can you |could you |please )?(?:call|get|order|book|find|send|grab)(?: me| us)?|(?:i|we)(?: need| want|'d like)) (?:a |an )?$rideWord(?: ride)? (home)$"),
            Regex("^(?:take|get) (?:me|us) to (.+?) (?:in|by|with|on) (?:a |an )?$rideWord$"),
            Regex("^(?:open )?(?:uber|lyft|way ?mo|curb|bolt) (?:me )?to (.+)$"),
        )
        for (p in patterns) {
            val m = p.find(lower) ?: continue
            val word = Regex("\\b(uber|lyft|way ?mo|curb|bolt|cabify)\\b").find(lower.substring(0, m.groups[1]?.range?.first ?: lower.length))?.value?.replace(" ", "")
            // "Get me a car" alone is too wide (a car on the map, a rental): only with a place or a ride word.
            if (Regex("\\bcar\\b").containsMatchIn(lower) && m.groups[1] == null && !Regex("\\b(?:cab|taxi|ride|uber|lyft|way ?mo)\\b").containsMatchIn(lower)) return null
            val dest = m.groups[1]?.let { g -> clean.substring(g.range.first.coerceAtMost(clean.length), (g.range.last + 1).coerceAtMost(clean.length)).trim().removeSuffix(".").ifBlank { null } }
            if (dest != null && dest.lowercase() in setOf("me", "us", "here")) return null
            return Command.RideHail(dest, word?.takeIf { it in rideApps })
        }
        return null
    }

    // ---------- Lists ----------

    fun lists(lower: String): Command? {
        // "Mark it done", "cross that off": a reminder that just went off, not a list item.
        if (Regex("^(?:cross|tick|check|mark|take) (?:it|that|this|them) ").containsMatchIn(lower)) return null
        Regex("^(?:what(?:'s| is| do i have| have i got) on|what(?:'s| is) in|read(?: me| out)?|tell me(?: what's on)?|go through) (?:my |the |our )?(.*?) ?list\\??$").find(lower)?.let {
            return Command.ReadList(listTitle(it.groupValues[1]))
        }
        Regex("^how many (?:items|things|entries|bits)(?: (?:are|do i have|do we have|have i got|is there|are there))?(?: (?:still |left )?(?:on|in))? (?:my |the |our )?(.*?) ?list\\??$").find(lower)?.let {
            return Command.ReadList(listTitle(it.groupValues[1]), countOnly = true)
        }
        Regex("^how (?:long|big) is (?:my |the |our )?(.*?) ?list\\??$").find(lower)?.let { return Command.ReadList(listTitle(it.groupValues[1]), countOnly = true) }
        Regex("^what do (?:i|we) need(?: to buy| to get)?(?: from the (?:shop|store|supermarket))?\\??$").find(lower)?.let { return Command.ReadList("Shopping list") }
        Regex("^(?:cross|tick|check|mark) (.+?) off(?: of)?(?: (?:my |the |our )?(.*?) ?list)?$").find(lower)?.let {
            return Command.ListItemDone(cap(it.groupValues[1].removePrefix("the ")), listTitle(it.groupValues[2]), remove = false)
        }
        Regex("^(?:cross|tick|check) off (.+?)(?: (?:on|from) (?:my |the |our )?(.*?) ?list)?$").find(lower)?.let {
            return Command.ListItemDone(cap(it.groupValues[1].removePrefix("the ")), listTitle(it.groupValues[2]), remove = false)
        }
        Regex("^mark (.+?) as (?:done|bought|got|completed?|finished)(?: (?:on|in) (?:my |the |our )?(.*?) ?list)?$").find(lower)?.let {
            return Command.ListItemDone(cap(it.groupValues[1].removePrefix("the ")), listTitle(it.groupValues[2]), remove = false)
        }
        Regex("^(?:remove|delete|take|scratch|drop) (.+?) (?:off|from|off of|out of) (?:my |the |our )?(.*?) ?list$").find(lower)?.let {
            return Command.ListItemDone(cap(it.groupValues[1].removePrefix("the ")), listTitle(it.groupValues[2]), remove = true)
        }
        return null
    }

    // ---------- Tasks ----------

    /** "Add pay rent to my to-do list for Friday", "add pay rent due Friday to my to-do list". */
    fun addWithDue(clean: String): Command? {
        fun date(s: String) = DateTimes.whole(Numbers.normalize(s.lowercase().replace('-', ' ')), now())
        fun note(item: String, list: String, f: DateTimes.Found) = Command.Note(cap(item.trim()), cap(list) + " list", f.dateTime, f.hasTime)
        Regex("^(?:add|put) (.+?) (?:to|on) (?:my |the |our )?(.+?) list,? (.+)$", RegexOption.IGNORE_CASE).find(clean)?.let { m ->
            date(m.groupValues[3])?.let { return note(m.groupValues[1], m.groupValues[2], it) }
        }
        Regex("^(?:add|put) (.+?),? ((?:due|by) .+) (?:to|on) (?:my |the |our )?(.+?) list$", RegexOption.IGNORE_CASE).find(clean)?.let { m ->
            date(m.groupValues[2])?.let { return note(m.groupValues[1], m.groupValues[3], it) }
        }
        return null
    }

    /** "Tomorrow", "for friday", "this week", as when tasks are due; null if [said] is anything else. */
    private fun dueOn(said: String, list: String?): Command? {
        val s = said.trim().removeSuffix("?").replace(Regex("^(?:that(?:'s| is| are)|which (?:is|are)) "), "")
        if (Regex("(?:for |due )*(?:this|next|the) week").matches(s)) return Command.TasksDue(TaskDay.WEEK, list)
        if (Regex("(?:that's )?over ?due").matches(s)) return Command.TasksDue(TaskDay.OVERDUE, list)
        val today = now().toLocalDate()
        val day = DateTimes.whole(Numbers.normalize(s.replace('-', ' ')), now())?.takeIf { it.hasDate && !it.hasTime }?.dateTime?.toLocalDate() ?: return null
        return when (day) {
            today -> Command.TasksDue(TaskDay.TODAY, list)
            today.plusDays(1) -> Command.TasksDue(TaskDay.TOMORROW, list)
            else -> Command.TasksDue(TaskDay.DATE, list, day)
        }
    }

    /** "What's on my to-do list for tomorrow?", "what's overdue on my work list?" Not the calendar. */
    private fun listDue(lower: String): Command? {
        val ask = "(?:what(?:'s| is| do i have| have i got|)|read(?: me| out)?|tell me(?: what's)?|show me(?: what's)?|do i have anything|is there anything|is anything)"
        Regex("^$ask (?:(?:on|in) )?(?:my |the |our )?(\\S.*?) list,? (.+)$").find(lower)?.let { m -> dueOn(m.groupValues[2], listTitle(m.groupValues[1]))?.let { return it } }
        Regex("^$ask (?:(?:on|in) )?(?:my )?(today|tomorrow)'s (.+?) list\\??$").find(lower)?.let { m -> return dueOn(m.groupValues[1], listTitle(m.groupValues[2])) }
        Regex("^$ask (.+?) (?:on|in|from) (?:my |the |our )(\\S.*?) list\\??$").find(lower)?.let { m -> return dueOn(m.groupValues[1], listTitle(m.groupValues[2])) }
        return null
    }

    fun tasksDue(lower: String): Command? {
        listDue(lower)?.let { return it }
        Regex("^(?:what(?:'s| is)|is anything|do i have anything) due (.+)$").find(lower)?.let { m -> dueOn(m.groupValues[1], null)?.let { return it } }
        val tasks = "(?:tasks?|to-?dos?|to do'?s)"
        if (Regex("^(?:what(?:'s| is| do i have)|do i have|is|show me)(?: anything| something| what's)? over ?due\\??$|^(?:what|which|do i have any|are any|show me my|what are my)(?: of my)? ?(?:over ?due $tasks|$tasks (?:are |is )?over ?due)\\??$")
                .containsMatchIn(lower)) return Command.TasksDue(TaskDay.OVERDUE)
        val m = Regex("^(?:what(?:'s| is| do i have| have i got)|do i have|is|show me)(?: anything| something| what's)? due(?: (today|tomorrow|this week))?\\??$").find(lower)
            ?: Regex("^(?:what|which|show me my|what are my|do i have any)(?: of my)? ?$tasks(?: (?:are|is|do i have|have i got))?(?: due)?(?: for| on)? (today|tomorrow|this week)\\??$").find(lower)
            ?: return null
        return Command.TasksDue(when (m.groupValues[1]) { "tomorrow" -> TaskDay.TOMORROW; "this week" -> TaskDay.WEEK; else -> TaskDay.TODAY })
    }

    // ---------- Stopwatch ----------

    fun stopwatch(lower: String): Command? {
        if (!Regex("\\bstop ?watch\\b").containsMatchIn(lower)) return null
        return Command.Stopwatch(when {
            Regex("^(?:stop|end|finish|cancel|pause|reset|turn off|halt)\\b").containsMatchIn(lower) -> StopwatchAction.STOP
            Regex("^(?:how long|what(?:'s| is| does)|check|read|tell me)\\b").containsMatchIn(lower) -> StopwatchAction.CHECK
            else -> StopwatchAction.START
        })
    }

    // ---------- Parking ----------

    private val car = "(?:my |the )?(?:car|truck|van|vehicle|bike|motorbike|motorcycle|scooter)"

    fun parking(lower: String, clean: String): Command? {
        Regex("^(?:remember|save|note|mark|record)(?: where| that)? (?:i(?:'ve| have)? parked|my parking(?: spot| space| place| location)?|where $car is|$car(?:'s)?(?: location| is here)?)(?: (here|.+))?$").find(lower)?.let {
            return Command.Parking(save = true, note = it.groupValues[1].takeIf { n -> n.isNotBlank() && n != "here" }?.let { n -> clean.takeLast(n.length) })
        }
        Regex("^i(?:'ve| have| just)? parked(?: $car)?(?: (here|.+))?$").find(lower)?.let {
            return Command.Parking(save = true, note = it.groupValues[1].takeIf { n -> n.isNotBlank() && n != "here" }?.let { n -> clean.takeLast(n.length) })
        }
        if (Regex("^(?:take me|navigate|walk me|guide me|directions|get me)(?: back)? to $car$|^(?:take me|walk me) back to (?:where i parked|the parking(?: lot| spot)?)$").containsMatchIn(lower))
            return Command.Parking(save = false, go = true)
        if (Regex("^where(?:'s| is| did i (?:park|leave)| have i parked| was i parked)(?: $car)?\\??$|^where(?:'s| is) $car(?: parked)?\\??$|^find $car$|^where(?:'s| is) my parking(?: spot| space)?\\??$").containsMatchIn(lower))
            return Command.Parking(save = false)
        return null
    }

    // ---------- Days until ----------

    fun daysUntil(lower: String): Command? {
        val today = now().toLocalDate()
        fun target(text: String, past: Boolean): Pair<String, LocalDate>? {
            val t = text.trim().removeSuffix("?").trim()
            Holidays.find(t, today, past)?.let { return it }
            val f = DateTimes.find(t, now())?.takeIf { it.hasDate } ?: return null
            var d = f.dateTime.toLocalDate()
            if (past && d > today) d = d.minusYears(1)
            return t to d
        }
        Regex("^how (?:many|much) (days|weeks|sleeps|time)(?: are there| is there| is it| are left| is left| left| to go)? (?:until|till|til|to|before) (.+)$").find(lower)?.let { m ->
            val (name, d) = target(m.groupValues[2], false) ?: return null
            return Command.DaysUntil(d, name, weeks = m.groupValues[1] == "weeks")
        }
        Regex("^how long(?: is it| is there| left| to go)? (?:until|till|til|to|before) (.+)$").find(lower)?.let { m ->
            val (name, d) = target(m.groupValues[1], false) ?: return null
            return Command.DaysUntil(d, name)
        }
        Regex("^how (?:many (days|weeks)|long)(?: has it been| is it| ago was it)? since (.+)$|^how (?:many (days|weeks)|long) ago was (.+)$").find(lower)?.let { m ->
            val unit = m.groupValues[1].ifEmpty { m.groupValues[3] }
            val (name, d) = target(m.groupValues[2].ifEmpty { m.groupValues[4] }, true) ?: return null
            return Command.DaysUntil(d, name, since = true, weeks = unit == "weeks")
        }
        // "When is Easter?", "What day is Christmas this year?": holidays only, so "when is my next meeting" isn't caught.
        Regex("^(?:when(?:'s| is| will be)|what (?:day|date)(?: of the week)? is|what (?:day|date) does (.+?) fall on)(?: it)? (.+?)(?: (?:this|next) year)?\\??$").find(lower)?.let { m ->
            val text = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val (name, d) = Holidays.find(text + if (Regex("\\bnext year\\??$").containsMatchIn(lower)) " next year" else "", today) ?: return null
            return Command.DaysUntil(d, name)
        }
        return null
    }

    // ---------- Sunrise and sunset ----------

    fun sun(lower: String): Command? {
        val rise = Regex("\\b(?:sunrise|sun ?up|dawn|first light|sun (?:rise|come up|coming up|rising))\\b").containsMatchIn(lower)
        val set = Regex("\\b(?:sunset|sundown|dusk|nightfall|sun (?:set|go down|going down|setting)|get(?:s|ting)? dark|daylight left|light left)\\b").containsMatchIn(lower)
        if (!rise && !set) return null
        if (!Regex("^(?:when|what time|what's|what is|is|how (?:long|much)|at what time|tell me)\\b").containsMatchIn(lower)) return null
        val date = DateTimes.find(lower, now())?.takeIf { it.hasDate }?.dateTime?.toLocalDate() ?: now().toLocalDate()
        return Command.Sun(rise && !set, date)
    }

    // ---------- Spelling ----------

    fun spell(lower: String): Command? {
        Regex("^(?:how (?:do you|do i|to|would you|would i|should i|does one) spell|spell(?: out)?|what(?:'s| is) the spelling (?:of|for)) (?:the word )?(.+?)\\??$").find(lower)?.let {
            return Command.Spell(it.groupValues[1].trim())
        }
        Regex("^how (?:is|do you write) (?:the word )?(.+?) (?:spelled|spelt|written)\\??$").find(lower)?.let { return Command.Spell(it.groupValues[1].trim()) }
        return null
    }

    // ---------- Remembering ----------

    fun remember(lower: String, clean: String): Command? {
        if (Regex("^(?:what do you remember|what have i told you(?: to remember)?|what (?:things )?have you remembered|list (?:my |what you )?(?:memories|remember))\\??$").containsMatchIn(lower))
            return Command.ListMemories
        if (Regex("^forget (?:everything|all of it|all that|it all)(?: you remember| i told you)?$").containsMatchIn(lower)) return Command.Forget("", all = true)
        Regex("^forget (?:that |about |what i (?:said|told you) about )?(.+)$").find(lower)?.let { m ->
            return Command.Forget(clean.takeLast(m.groupValues[1].length))
        }
        Regex("^(?:remember|please remember|keep in mind|make a note that|memorize|memorise) (?:that )?(.+)$").find(lower)?.let { m ->
            if (Regex("^to\\b").containsMatchIn(m.groupValues[1])) return null // "remember to …": a reminder, not a fact
            return Command.Remember(clean.takeLast(m.groupValues[1].length))
        }
        return null
    }

    /** A question about the user's own things, which something remembered may answer; checked last. */
    fun recall(lower: String): Command? =
        if (Regex("^(?:what|where|when|who|which|how (?:much|many|old|long))\\b").containsMatchIn(lower) &&
            Regex("\\b(?:my|our|i|me|mine|we)\\b").containsMatchIn(lower)) Command.Recall(lower) else null

    // ---------- Translating ----------

    private val languages = mapOf(
        "english" to "en", "spanish" to "es", "french" to "fr", "german" to "de", "italian" to "it", "portuguese" to "pt",
        "brazilian portuguese" to "pt-BR", "dutch" to "nl", "swedish" to "sv", "norwegian" to "no", "danish" to "da",
        "finnish" to "fi", "icelandic" to "is", "polish" to "pl", "czech" to "cs", "slovak" to "sk", "hungarian" to "hu",
        "romanian" to "ro", "bulgarian" to "bg", "greek" to "el", "turkish" to "tr", "russian" to "ru", "ukrainian" to "uk",
        "croatian" to "hr", "serbian" to "sr", "slovenian" to "sl", "irish" to "ga", "welsh" to "cy", "scottish gaelic" to "gd",
        "catalan" to "ca", "basque" to "eu", "galician" to "gl", "latin" to "la", "hebrew" to "he", "arabic" to "ar",
        "persian" to "fa", "farsi" to "fa", "hindi" to "hi", "urdu" to "ur", "bengali" to "bn", "punjabi" to "pa",
        "chinese" to "zh-CN", "mandarin" to "zh-CN", "cantonese" to "zh-TW", "japanese" to "ja", "korean" to "ko",
        "vietnamese" to "vi", "thai" to "th", "indonesian" to "id", "malay" to "ms", "filipino" to "tl", "tagalog" to "tl",
        "swahili" to "sw", "afrikaans" to "af", "esperanto" to "eo", "lithuanian" to "lt", "latvian" to "lv", "estonian" to "et",
    )
    private val languageNames = languages.keys.sortedByDescending { it.length }.joinToString("|")

    fun translate(lower: String, clean: String): Command? {
        val m = Regex("^(?:how (?:do you|do i|would you|would i|to|can i|should i) say|what(?:'s| is) the (?:word|phrase|translation) (?:for|of)|translate|say) (.+?) (?:in|into|to) ($languageNames)\\??$").find(lower)
            ?: Regex("^what(?:'s| is| are) (.+?) in ($languageNames)\\??$").find(lower)
            ?: Regex("^(?:how (?:do you|do i|would you) say|what(?:'s| is)) in ($languageNames) (.+?)\\??$").find(lower)?.let { r ->
                return Command.Translate(clean.substring(r.groups[2]!!.range).trim().trim('"', '\''), languages.getValue(r.groupValues[1]))
            }
            ?: return null
        val text = clean.substring(m.groups[1]!!.range).trim().trim('"', '\'', '“', '”')
        return Command.Translate(text, languages.getValue(m.groupValues[2]))
    }
}
