package app.errand.command

import java.time.LocalDate
import java.time.LocalDateTime

/** The non-basic command rules: calendar, reminders, notes, info, phone controls, comms, maps, web, apps. */
internal class Rules(private val now: () -> LocalDateTime) {
    private val ic = RegexOption.IGNORE_CASE
    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    // ---------- Calendar ----------

    fun calendar(clean: String, lower: String, n: String): Command? {
        val with = Regex("\\bwith (.+)$").find(lower)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        Regex("^(?:when|what)(?:'s| is| are)? (?:my |the )?next (?:meeting|event|appointment|calendar event)").find(lower)?.let {
            // "my next appointment tomorrow": that day's events.
            DateTimes.find(n, now())?.takeIf { it.hasDate }?.let { f -> return Command.Agenda(f.dateTime.toLocalDate()) }
            return Command.NextEvent(false, with)
        }
        Regex("^where(?:'s| is) (?:my )?next (?:meeting|event|appointment)").find(lower)?.let { return Command.NextEvent(true, with) }
        // "what's on tomorrow", "what do I have on Friday", "what's on my calendar" (not "what's the UV index tomorrow").
        if (Regex("^(?:what's on|what is on|whats on|what do i have|do i have anything|what have i got|anything on)\\b|^(?:what's|what is|whats)(?: on)? (?:my |the )?(?:\\w+ )?(?:calendar|schedule|agenda)\\b").containsMatchIn(lower) &&
            Regex("\\b(calendar|schedule|agenda|planned|today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b").containsMatchIn(lower) &&
            !Regex("\\b(weather|time|date|day is)\\b").containsMatchIn(lower)) {
            val f = DateTimes.find(n, now())
            return Command.Agenda(f?.takeIf { it.hasDate }?.dateTime?.toLocalDate() ?: now().toLocalDate())
        }
        if (Regex("^(?:show|open|check|see|view|bring up)(?: me)? (?:my |the )?(?:calendar|schedule|agenda)").containsMatchIn(lower)) {
            return Command.ShowCalendar(DateTimes.find(n, now())?.takeIf { it.hasDate }?.dateTime?.toLocalDate())
        }
        val create = Regex("^(?:create|add|schedule|make|set up|put|book|new)\\b").containsMatchIn(n) &&
            Regex("\\b(appointment|event|meeting|calendar)\\b").containsMatchIn(n)
        val scheduleX = Regex("^schedule\\s+").containsMatchIn(n)
        if (!create && !scheduleX) return null
        // "for 2 hours": the event's length, not part of its title.
        val length = Regex("\\bfor (?:an? |one |half an? |\\d+(?:\\.\\d+)? )(?:and a half )?(?:hours?|hrs?|minutes?|mins?)(?: and (?:a half|\\d+ minutes?))?\\b").find(n)
        val minutes = length?.let { Durations.find(it.value.removePrefix("for "))?.seconds?.div(60) }
        val n2 = if (length != null && minutes != null) n.removeRange(length.range).replace(Regex("\\s+"), " ").trim() else n
        val f = DateTimes.find(n2, now())
        val rest = if (f != null) DateTimes.strip(n2, f.ranges) else n2
        val title = rest
            .replace(Regex("^(?:create|add|schedule|make|set up|put|book|new)\\b\\s*"), "")
            .replace(Regex("\\b(?:a new|a|an|new)\\s+(?:calendar\\s+)?(?:event|appointment|meeting)\\b"), "")
            .replace(Regex("^(?:calendar\\s+)?(?:event|appointment|meeting)\\b"), "")
            .replace(Regex("\\b(?:to|in|on) (?:my|the) calendar\\b"), "")
            .replace(Regex("^\\s*(?:called|titled|named|for|to|about)\\s+"), "")
            .replace(Regex("\\s+(?:at|on|for)\\s*$"), "")
            .replace(Regex("\\s+"), " ").trim()
        val noun = Regex("\\b(meeting|appointment)\\b").find(n)?.value
        val full = if (noun != null && Regex("^(with|at|about|for)\\b").containsMatchIn(title)) "$noun $title" else title.ifEmpty { noun.orEmpty() }
        return Command.CreateEvent(full.ifEmpty { null }?.let { cap(originalCase(it, clean)) }, f?.dateTime, f?.hasTime ?: false, minutes)
    }

    /** Recover capitalisation ("Sarah") from the un-lowercased text where the words match. */
    private fun originalCase(lowered: String, clean: String): String =
        lowered.split(' ').joinToString(" ") { w ->
            Regex("\\b${Regex.escape(w)}\\b", ic).find(clean)?.value ?: w
        }

    // ---------- Reminders & notes ----------

    /** Answers to a reminder that just went off: "done", "remind me later", "snooze it for an hour". */
    fun reminderFollowUp(n: String): Command? {
        if (Regex("^(?:(?:what are|what're|show|list|read|tell me|check)(?: me)?(?: all)? my reminders(?: for .+)?|(?:do i have )?any reminders(?: for .+)?|my reminders|reminders)$").matches(n))
            return Command.ListReminders
        val it = "(?:it|that|this|the reminder|that reminder|this reminder|my reminder)"
        if (Regex("^(?:(?:i'm|i am|it's|that's|all) )?(?:done|did it|finished|complete|completed)" +
                "|(?:mark|set) $it(?: as)? (?:done|complete|completed|finished)" +
                "|(?:dismiss|clear) (?:the|that|this|my) reminder|reminder done|done with $it$").matches(n)) return Command.ReminderDone
        val m = Regex("^(?:snooze(?: $it)?(?: for (.+))?|later|remind me(?: about $it)?(?: again)? later" +
                "|remind me(?: about)? $it(?: again)?(?: in (.+))?|remind me again(?: in (.+))?)$").find(n) ?: return null
        val span = m.groupValues.drop(1).firstOrNull { g -> g.isNotEmpty() } ?: return Command.SnoozeReminder(null)
        val secs = Durations.find(span)?.seconds?.takeIf { s -> s >= 60 } ?: return null
        return Command.SnoozeReminder(secs)
    }

    fun reminder(n: String): Command? {
        // "if I go near a CVS, remind me to get my prescription" → body "to get my prescription if I go near a CVS".
        val said = Regex("^((?:when|whenever|if|once|as soon as|(?:the )?next time|every time|each time) i\\b.+?),? (?:remind me|set a reminder)\\b\\s*(.*)$").find(n)
            ?.let { "${it.groupValues[2]} ${it.groupValues[1]}".trim() }
            ?: Regex("^(?:remind me|set a reminder|set me a reminder|set up a reminder|create a reminder|add a reminder|make a reminder|new reminder|reminder)\\b\\s*(.*)$").find(n)?.groupValues?.get(1)
            ?: return null
        approachReminder(said)?.let { return it }
        placeReminder(said)?.let { return it }
        addressReminder(said)?.let { return it }
        nearReminder(said)?.let { return it }
        val every = Regex("\\b(?:every|each) (?:other )?(?:day|morning|evening|night|week|weekday|weekend|month|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday)s?\\b").find(said)
        val body = if (every != null) said.replaceRange(every.range, every.value.replace(Regex("^(?:every|each) (?:other )?"), "").let {
            when (it.removeSuffix("s")) { "day", "week", "month", "year", "weekday", "weekend" -> "tomorrow"; "morning" -> "tomorrow morning"; "evening" -> "this evening"; "night" -> "tonight"; else -> it.removeSuffix("s") }
        }) else said
        // "every tuesday at 7 pm": Commander can't repeat reminders yet, so the first one is set and the executor says so.
        // An address's house number isn't a time: "meet Sam at 12 High Street at 5 pm".
        val timeText = Addresses.mask(body)
        val f0 = DateTimes.find(timeText, now())
        // "next week" (no day given): a week today, at 9.
        val nextWeek = if (f0?.hasDate == true) null else Regex("\\b(?:next week|in a week(?:'s time)?)\\b").find(timeText)
        val f = if (nextWeek != null) DateTimes.Found(now().toLocalDate().plusDays(7).atTime(f0?.takeIf { it.hasTime }?.dateTime?.toLocalTime() ?: java.time.LocalTime.of(9, 0)), true, true,
            listOf(nextWeek.range) + (f0?.ranges ?: emptyList())) else f0
        val rest = (if (f != null) DateTimes.strip(body, f.ranges) else body)
            .replace(Regex("^(?:for|to|that|about|me to|me that)\\s+"), "")
            .replace(Regex("^(?:to|that|about)\\s+"), "")
            .replace(Regex("\\s+(?:at|on|for|by)$"), "").trim()
        // "set a reminder" on its own: the executor asks what for.
        if (rest.isEmpty()) return if (body.isBlank()) Command.Reminder("", null) else null
        return Command.Reminder(cap(rest.replace(Regex("\\bmy\\b"), "your")), f?.dateTime, every?.value)
    }

    fun note(clean: String): Command? {
        Regex("^(?:note to self|take a note|make a note|add a note|new note|write (?:this )?down|jot down|note)(?: that| to self)?[:\\s]+(.+)$", ic).find(clean)?.let {
            return Command.Note(cap(it.groupValues[1]))
        }
        Regex("^(?:add|put) (.+?) (?:to|on) (?:my |the )?(.+?) list$", ic).find(clean)?.let {
            return Command.Note(cap(it.groupValues[1]), title = cap(it.groupValues[2]) + " list")
        }
        Regex("^(?:start|create|make|begin|new)(?: a)?(?: new)? list(?: for| called| named| of)?\\s+(.+)$", ic).find(clean)?.let {
            return Command.Note("", title = cap(it.groupValues[1]))
        }
        Regex("^(?:start|create|make|begin|new)(?: a)?(?: new)? (.+?) list$", ic).find(clean)?.let {
            return Command.Note("", title = cap(it.groupValues[1]) + " list")
        }
        return null
    }

    // ---------- Information ----------

    private val arrive = Regex("\\b(?:when|once|as soon as|after|(?:the )?next time) i(?: get| arrive| am|'m| reach| come| return| go)?(?: back)?(?: to| at| in)? (home|work|the office|here|the house)\\b")
    private val leave = Regex("\\b(?:when|once|as soon as|before) i(?: leave| get out of| am leaving|'m leaving| head out of| go out of)(?: from)? (home|work|the office|here|the house)\\b")

    private val trigger = "(?:when|whenever|if|once|as soon as|(?:the )?next time|every time|each time) i"
    private fun reminderText(s: String) = s.replace(Regex("\\s+"), " ").trim().trim(',')
        .replace(Regex("^(?:for|to|that|about|me to|me that)\\s+"), "").replace(Regex("^(?:to|that|about)\\s+"), "").trim()

    /** "remind me to start dinner when I'm an hour away from home" / "when I'm 20 minutes from work". */
    private fun approachReminder(body: String): Command? {
        val m = Regex("\\b$trigger(?:'m| am| get| come| are)?(?: within| about| around)? (.+?) (?:away )?(?:from|of) (home|work|the office|the house|[a-z0-9' ]+?)(?=$| to | that | about |,)").find(body) ?: return null
        val seconds = Durations.find(m.groupValues[1])?.seconds?.takeIf { it >= 60 } ?: return null
        val place = when (m.groupValues[2]) { "the office" -> "work"; "the house" -> "home"; else -> m.groupValues[2].trim() }
        val text = reminderText(body.removeRange(m.range))
        if (text.isEmpty()) return null
        return Command.ApproachReminder(cap(text.replace(Regex("\\bmy\\b"), "your")), place, seconds)
    }

    /** Being at or going to a place: "am at", "go to", "get to", "pass", "drive past", "stop at". */
    private val nearVerb = "(?:(?:'m|am) (?:passing(?: by)?|near|at|close to|next to|by|in)" +
        "|(?:go|get|arrive|head|come|drive|walk|stop|swing|pop)(?: (?:by|past|near|close to|next to|over|down|in|into|to|at))+" +
        "|pass(?: by)?|visit|reach)"
    private val notPlaces = setOf("home", "work", "here", "there", "it", "back", "the office", "the house", "bed", "sleep",
        "lunch", "dinner", "breakfast", "the bathroom", "the toilet", "town")

    /**
     * "remind me to buy eggs when I go to the supermarket", "remind me when I'm near a CVS to get my prescription",
     * "whenever I pass a pharmacy". Home, work and here are handled by [placeReminder]; anything else is a place,
     * a chain or a kind of shop, and repeats until dismissed.
     */
    private fun nearReminder(body: String): Command? {
        val stop = "(?= to | that | about | so | and remind|,|$)"
        val m = Regex("\\b$trigger ?$nearVerb (?:(?:a|an|any|the|some) )?([a-z0-9'&. ]+?)$stop").find(body) ?: return null
        val place = m.groupValues[1].trim()
        if (place.isEmpty() || place in notPlaces || "the $place" in notPlaces) return null
        val text = reminderText(body.removeRange(m.range))
        if (text.isEmpty()) return null
        return Command.NearReminder(cap(text.replace(Regex("\\bmy\\b"), "your")), place)
    }

    private val leaveVerb = "(?:leave|get out of|am leaving|'m leaving|head out of|go out of)(?: from)?"
    private val whose = Regex("^(?:my )?(.+?(?:'s|s'|s)) (house|home|place|flat|apartment|office|work)$")

    /**
     * "remind me to drop off the keys when I get to 123 Fake Street" / "when I leave Sam's house" / "at 123 Fake Street".
     * Anything that isn't clearly an address or somebody's place is left to [nearReminder].
     */
    private fun addressReminder(body: String): Command? {
        fun command(place: String, said: MatchResult, leaving: Boolean): Command? {
            val text = reminderText(body.removeRange(said.range)).replace(Regex("\\bmy\\b"), "your")
            if (text.isEmpty()) return null
            val every = Regex("^(?:whenever|every time|each time)").containsMatchIn(said.value) && !leaving
            Addresses.parse(place)?.let { return Command.AddressReminder(cap(text), it, leaving, every = every) }
            val m = whose.find(place) ?: return null
            // "sams house" keeps its s: only the contacts can say whether that's Sam or James.
            val who = m.groupValues[1].let { if (it.endsWith("'s")) it.dropLast(2) else it.removeSuffix("'") }
            return Command.AddressReminder(cap(text), place, leaving, who, every)
        }
        val stop = "(?= to | that | about | so | and remind|,|$)"
        Regex("\\b(?:$trigger|(?:before|after) i) ?$leaveVerb (.+?)$stop").find(body)?.let { m -> command(m.groupValues[1].trim(), m, true)?.let { return it } }
        Regex("\\b$trigger ?$nearVerb (.+?)$stop").find(body)?.let { m -> return command(m.groupValues[1].trim(), m, false) }
        // "remind me to drop off the keys at 123 Fake Street", with no time or day given.
        val at = Addresses.find(body) ?: return null
        if (DateTimes.find(Addresses.mask(body), now()) != null || Regex("\\b(?:every|each|next week|when|whenever|if|once)\\b").containsMatchIn(body)) return null
        return command(at.groupValues[1], at, false)
    }

    /** "remind me to call mum when I get home" / "when I leave work". */
    private fun placeReminder(body: String): Command? {
        val (match, leaving) = (leave.find(body)?.let { it to true } ?: arrive.find(body)?.let { it to false }) ?: return null
        val place = when (match.groupValues[1]) { "the office" -> "work"; "the house" -> "home"; else -> match.groupValues[1] }
        val rest = body.removeRange(match.range).replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^(?:for|to|that|about|me to|me that)\\s+"), "")
            .replace(Regex("^(?:to|that|about)\\s+"), "").trim()
        if (rest.isEmpty()) return null
        return Command.PlaceReminder(cap(rest.replace(Regex("\\bmy\\b"), "your")), place, leaving)
    }

    // ---------- Conversions ----------

    private val num = "(\\d+(?:\\.\\d+)?|an?|one|half an?|half)"
    private val convertForms = listOf(
        Regex("^(?:convert |change |what(?:'s| is) |how much is |what does |how much does )?$num (.+?) (?:in|to|into|as|equal in|make in|in to) (.+?)(?: equal| make)?$"),
        Regex("^how (?:many|much) (.+?) (?:are |is )?(?:there )?(?:in|to|make|makes|per|for) (?:$num )?(.+?)$"),
        Regex("^how (?:many|much) (.+?) (?:is|are|for) $num (.+?)$"),
    )

    fun convert(n: String): Command? {
        val t = n.replace(Regex("([\$€£¥])\\s?(\\d+(?:\\.\\d+)?)")) { m ->
            m.groupValues[2] + " " + when (m.groupValues[1]) { "€" -> "eur"; "£" -> "gbp"; "¥" -> "jpy"; else -> "dollars" }
        }.replace(Regex("(\\d)\\s*%"), "$1 percent")
        fun amount(s: String?) = when {
            s.isNullOrEmpty() || s == "a" || s == "an" || s == "one" -> 1.0
            s.startsWith("half") -> 0.5
            else -> s.toDoubleOrNull()
        }
        for ((i, r) in convertForms.withIndex()) {
            val g = r.find(t)?.groupValues ?: continue
            val (amt, fromText, toText) = when (i) {
                0 -> Triple(amount(g[1]), g[2], g[3])
                1 -> Triple(amount(g[2]), g[3], g[1])
                else -> Triple(amount(g[2]), g[3], g[1])
            }
            if (amt == null) continue
            units(amt, fromText, toText)?.let { return it }
            val a = Units.currency(fromText); val b = Units.currency(toText)
            if (a != null && b != null && a != b) return Command.ConvertCurrency(amt, a, b)
        }
        return null
    }

    private fun units(amount: Double, fromText: String, toText: String): Command? {
        val degrees = Regex("^(?:a |one )?degrees?$")
        var from = Units.find(fromText); var to = Units.find(toText)
        if (from == null && degrees.matches(fromText.trim()) && to?.kind == Units.Kind.TEMPERATURE)
            from = Units.unit(if (to.key == "fahrenheit") "celsius" else "fahrenheit")
        if (to == null && degrees.matches(toText.trim()) && from?.kind == Units.Kind.TEMPERATURE)
            to = Units.unit(if (from.key == "fahrenheit") "celsius" else "fahrenheit")
        if (from == null || to == null || from.kind != to.kind || from.key == to.key) return null
        return Command.Convert(amount, from.key, to.key)
    }

    // ---------- Chance ----------

    fun chance(n: String): Command? {
        if (Regex("^(?:flip|toss)(?: me)?(?: a| the)? coin$|^heads or tails$|^coin (?:flip|toss)$").matches(n)) return Command.FlipCoin
        Regex("^(?:roll|throw)(?: me)?(?: (a|an|the|\\d+))?(?: (\\d+)[ -]?sided)? (?:dice|die|d(\\d+))$").find(n)?.let { m ->
            val count = m.groupValues[1].toIntOrNull() ?: 1
            val sides = m.groupValues[2].toIntOrNull() ?: m.groupValues[3].toIntOrNull() ?: 6
            return Command.RollDice(count.coerceIn(1, 10), sides.coerceIn(2, 1000))
        }
        Regex("^(?:(?:pick|choose|give me|generate|think of|tell me)(?: me)? an?(?: random)?|(?:an? )?random) number(?: (?:between|from) (-?\\d+) (?:and|to) (-?\\d+))?$").find(n)?.let { m ->
            val a = m.groupValues[1].toIntOrNull() ?: 1; val b = m.groupValues[2].toIntOrNull() ?: 100
            return Command.RandomNumber(minOf(a, b), maxOf(a, b))
        }
        return null
    }

    // ---------- Notifications ----------

    private val notifNoun = "(notifications?|text messages|messages?|texts?|e-?mails?|mail)"
    private val notifForms = listOf(
        Regex("^(?:read|check|play|go through|tell me)(?: me)?(?: out)?(?: my| the| any| all(?: my)?)?(.*?) $notifNoun(?: (from|on|in) (.+))?$"),
        Regex("^(?:do i have|have i got|did i get|are there|is there|any)(?: any)?(.*?) $notifNoun(?: (from|on|in) (.+))?$"),
        Regex("^what(?:'s| are| is)(?: my| the)?(.*?) $notifNoun(?: (from|on|in) (.+))?$"),
    )

    fun notifications(lower: String): Command? {
        if (Regex("^(?:who|has anyone|did anyone|has anybody|did anybody) (?:messaged|texted|message|text|emailed|email|written to)(?: me)?$").matches(lower))
            return Command.ReadNotifications(if ("email" in lower) NotificationKind.EMAILS else NotificationKind.MESSAGES)
        for (r in notifForms) {
            val g = r.find(lower)?.groupValues ?: continue
            val mid = g[1].replace(Regex("\\b(?:new|unread|latest|recent|last|most recent|all)\\b"), " ").trim()
            val kind = when {
                g[2].startsWith("notif") -> NotificationKind.ALL
                g[2].contains("mail") -> NotificationKind.EMAILS
                else -> NotificationKind.MESSAGES
            }
            val target = g[4].trim().ifEmpty { null }
            val app = mid.ifEmpty { null } ?: target?.takeIf { g[3] != "from" }
            return Command.ReadNotifications(kind, app = app, from = target?.takeIf { g[3] == "from" })
        }
        return null
    }

    private val otherDevice = Regex("\\b(headphones?|earbuds?|ear buds|earphones?|buds|airpods|headset|watch|tablet|ipad|laptop|computer|car|speaker|controller|mouse|keyboard|pen|pencil|kindle|scooter|bike)\\b")

    fun info(lower: String, n: String = lower): Command? = when {
        Regex("^(?:what )?time is it|^what(?:'s| is) the time|^(?:the )?time$|^tell me the time|^current time|^what time is it|^(?:what(?:'s| is) )?(?:the )?(?:current |local )?time (?:in|at|on) ").containsMatchIn(lower) ->
            Command.TellTime(Regex("\\btime\\b.*?\\b(?:in|at|on) (.+?)(?: right now| now| at the moment)?$").find(lower)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotEmpty() && it !in setOf("the moment", "home", "here", "this moment") })
        Regex("^what(?:'s| is| was| will be)(?: the| today's)? date|^what day (?:is|was|will) (?:it|today|tomorrow|yesterday)|^what day (?:is|was) (?:it )?(?:yesterday|tomorrow)|^what(?:'s| is) today(?:'s date)?$|^(?:today's )?date$").containsMatchIn(lower) -> {
            val f = DateTimes.find(n, now())?.takeIf { it.hasDate }
            val date = f?.dateTime?.toLocalDate()?.takeIf { it != now().toLocalDate() }
                ?: when { Regex("\\byesterday\\b").containsMatchIn(lower) -> now().toLocalDate().minusDays(1); else -> null }
            val ahead = Regex("\\bin (\\d+) (days?|weeks?)$").find(n)?.let { m ->
                now().toLocalDate().plusDays(m.groupValues[1].toLong() * if (m.groupValues[2].startsWith("week")) 7 else 1)
            }
            val place = if (ahead != null) null else Regex("\\b(?:in|at) (\\p{L}[\\p{L} .'-]+?)$").find(lower)?.groupValues?.get(1)?.trim()
                ?.takeUnless { it in setOf("home", "here", "the moment") || DateTimes.find(it, now())?.hasDate == true }
            Command.TellDate(ahead ?: date, place)
        }
        Regex("\\bbattery\\b").containsMatchIn(lower) && !Regex("\\bsaver\\b").containsMatchIn(lower) ||
            Regex("^(?:is )?(?:my |the )?(?:phone|it) (?:charging|charged)$|^am i charging$").containsMatchIn(lower) ->
            Command.Battery(otherDevice.find(lower)?.value)
        else -> null
    }

    fun calc(n: String, clean: String): Command? = Calc.parse(n)?.let { Command.Calculate(it, clean) }

    fun weather(lower: String, n: String): Command? {
        val q = when {
            Regex("\\b(umbrella|rain(?:ing|y)?|raincoat)\\b").containsMatchIn(lower) -> WeatherQuestion.RAIN
            Regex("\\bsnow(?:ing|y)?\\b").containsMatchIn(lower) -> WeatherQuestion.SNOW
            Regex("\\b(hot|warm|sunscreen|shorts)\\b").containsMatchIn(lower) -> WeatherQuestion.HOT
            Regex("\\b(cold|jacket|coat|freezing|chilly)\\b").containsMatchIn(lower) -> WeatherQuestion.COLD
            else -> WeatherQuestion.GENERAL
        }
        val isWeather = Regex("\\b(weather|forecast|temperature)\\b").containsMatchIn(lower) ||
            (q != WeatherQuestion.GENERAL && Regex("^(?:do i need|will it|is it (?:going to|gonna)|is it|should i (?:wear|bring)|how (?:hot|cold|warm) (?:is it|will it be))").containsMatchIn(lower))
        if (!isWeather) return null
        // A room: that's a sensor's job (Home Assistant), not the forecast.
        if (Regex("\\b(?:in|of) (?:the |my )?(bedroom|kitchen|living room|lounge|bathroom|office|study|garage|hall|hallway|nursery|basement|attic|loft|dining room|conservatory|shed|greenhouse|fridge|freezer|house|flat|garden|back garden|yard|backyard|patio|porch|balcony)\\b").containsMatchIn(lower) ||
            Regex("\\b(?:inside|indoors|upstairs|downstairs)\\b").containsMatchIn(lower)) return Command.Unknown(lower)
        val past = Regex("\\b(?:yesterday|last (?:night|week|weekend|\\w+day))\\b|^(?:what|how) was\\b|\\bwas it\\b").containsMatchIn(lower)
        val week = Regex("\\b(?:next|this|the) week\\b|\\bweek ahead\\b|\\bweekly\\b|\\bnext (?:few|7|seven) days\\b").containsMatchIn(n)
        val place = Regex("\\b(?:in|for|at)\\s+(\\p{L}[\\p{L} .'-]+?)(?:\\s+(?:today|tomorrow|tonight|(?:this|next|the) week(?:end)?|on \\w+day|next \\w+day|\\w+day|(?:over|for) the weekend|next few days))?$").find(lower)
            ?.groupValues?.get(1)?.trim()
            ?.takeUnless { Regex("^(the )?(morning|afternoon|evening|week|weekend|next|this|today|tomorrow|tonight|\\w+day)\\b").containsMatchIn(it) }
        // "this weekend": Saturday (or today, if it's already the weekend).
        val weekend = !week && Regex("\\bweekend\\b").containsMatchIn(n)
        val offset = if (weekend) now().dayOfWeek.value.let { d -> if (d >= 6) 0 else 6 - d } else DateTimes.dayOffset(n, now().toLocalDate())
        return Command.Weather(place, if (past) -1 else offset, q, week = week && !past)
    }

    fun define(lower: String): Command? {
        Regex("^(?:what(?:'s| is| are) )?(?:some |an? )?(?:synonyms?|other words|another word|a word|thesaurus)(?: for| of)\\s+(.+)$").find(lower)?.let { return Command.Define(it.groupValues[1].trim(), synonyms = true) }
        Regex("^(?:define|definition of|meaning of|what(?:'s| is) the (?:definition|meaning) of|look up the word|dictionary)\\s+(?:the word\\s+)?(.+)$").find(lower)?.let { return Command.Define(it.groupValues[1].trim()) }
        Regex("^what does (?:the word\\s+)?(.+?) mean$").find(lower)?.let { return Command.Define(it.groupValues[1].trim()) }
        Regex("^(?:etymology|origin) of (?:the word )?(.+)$").find(lower)?.let { return Command.WebSearch("etymology of ${it.groupValues[1]}") }
        return null
    }

    // ---------- Phone controls ----------

    fun flashlight(lower: String): Command? {
        val m = Regex("^(?:(turn|switch|toggle)\\s+)?(on|off)?\\s*(?:the |my )?(?:flashlight|flash light|torch|flash)\\s*(on|off)?$").find(lower) ?: return null
        val word = m.groupValues[2].ifEmpty { m.groupValues[3] }
        return Command.Flashlight(word != "off")
    }

    private val settingNames = listOf(
        "wi-?fi|wireless|wifi" to PhoneSetting.WIFI, "bluetooth|blue tooth" to PhoneSetting.BLUETOOTH, "nfc" to PhoneSetting.NFC,
        "airplane mode|aeroplane mode|flight mode|airplane" to PhoneSetting.AIRPLANE, "location|gps|location services" to PhoneSetting.LOCATION,
        "mobile data|cellular data|cell data|data" to PhoneSetting.MOBILE_DATA, "hotspot|hot spot|tethering" to PhoneSetting.HOTSPOT,
        "battery saver|power saving|battery saving mode|low power mode" to PhoneSetting.BATTERY_SAVER,
        "do not disturb|dnd" to PhoneSetting.DO_NOT_DISTURB, "dark mode|dark theme|night mode" to PhoneSetting.DARK_MODE,
        "auto ?rotate|screen rotation|rotation" to PhoneSetting.AUTO_ROTATE,
    )

    fun toggle(lower: String): Command? {
        for ((names, setting) in settingNames) {
            val m = Regex("^(?:(turn|switch|toggle|put)\\s+)?(?:(on|off|enable|disable|activate|deactivate)\\s+)?(?:the |my )?(?:$names)(?:\\s+(on|off))?(?: mode)?$").find(lower)
                ?: Regex("^(enable|disable|activate|deactivate|start|stop)\\s+(?:the |my )?(?:$names)$").find(lower)?.let { null to it }?.second
                ?: continue
            val words = m.groupValues.drop(1).joinToString(" ")
            val on = when {
                Regex("\\b(off|disable|deactivate|stop)\\b").containsMatchIn(words) -> false
                Regex("\\b(on|enable|activate|start)\\b").containsMatchIn(words) -> true
                else -> null
            }
            if (on == null && m.groupValues[1].isEmpty() && setting == PhoneSetting.MOBILE_DATA) return null // bare "data"
            return Command.Toggle(setting, on)
        }
        return null
    }

    fun brightness(n: String): Command? {
        val about = Regex("\\bbrightness\\b|\\bscreen\\b.*\\b(brighter|dimmer|darker|lighter)\\b|^(?:make it |too )?(brighter|dimmer|darker)$").containsMatchIn(n)
        if (!about) return null
        return when {
            Regex("\\bauto(?:matic)?(?:-| )?brightness\\b|\\badaptive brightness\\b").containsMatchIn(n) ->
                Command.Brightness(if (Regex("\\b(off|disable)\\b").containsMatchIn(n)) LevelChange.AUTO_OFF else LevelChange.AUTO_ON)
            Regex("(\\d{1,3})\\s*(percent|%)?").find(n)?.takeIf { Regex("\\b(to|at|brightness)\\b").containsMatchIn(n) } != null -> {
                val m = Regex("(\\d{1,3})\\s*(percent|%)?").find(n)!!
                var v = m.groupValues[1].toInt(); if (m.groupValues[2].isEmpty() && v <= 10) v *= 10
                Command.Brightness(LevelChange.SET, v.coerceIn(0, 100))
            }
            Regex("\\b(max|maximum|full|all the way up|highest)\\b").containsMatchIn(n) -> Command.Brightness(LevelChange.MAX)
            Regex("\\b(min|minimum|lowest|all the way down)\\b").containsMatchIn(n) -> Command.Brightness(LevelChange.MIN)
            Regex("\\b(down|decrease|lower|reduce|dim|dimmer|darker|less)\\b").containsMatchIn(n) -> Command.Brightness(LevelChange.DOWN)
            else -> Command.Brightness(LevelChange.UP)
        }
    }

    fun volume(n: String): Command? {
        // "turn up the volume on the TV", "in the kitchen": not this phone's volume.
        if (Regex("\\b(?:tv|television|telly|soundbar|sound bar|chromecast|stereo|amp|amplifier)\\b|\\b(?:on|in) (?:the )?(?:speakers?|kitchen|living room|lounge|bedroom|bathroom|office|garden|car)\\b").containsMatchIn(n)) return null
        val stream = when {
            Regex("\\b(ring|ringer|ringtone)\\b").containsMatchIn(n) -> AudioStream.RING
            Regex("\\balarms? volume\\b|\\bvolume (?:of|for) (?:the )?alarms?\\b").containsMatchIn(n) -> AudioStream.ALARM
            Regex("\\bnotifications? volume\\b").containsMatchIn(n) -> AudioStream.NOTIFICATION
            Regex("\\b(call|in-call) volume\\b").containsMatchIn(n) -> AudioStream.CALL
            else -> AudioStream.MEDIA
        }
        if (Regex("^(mute|mute (?:it|the volume|volume|sound|audio|media|the music)|volume off)$").matches(n)) return Command.Volume(LevelChange.MUTE)
        if (Regex("^(unmute|unmute (?:it|the volume|volume|sound|audio|media)|volume on|sound on)$").matches(n)) return Command.Volume(LevelChange.UNMUTE)
        val mentionsVolume = Regex("\\bvolume\\b").containsMatchIn(n)
        if (mentionsVolume) {
            Regex("\\b(\\d{1,3})\\s*(percent|%)?").find(n)?.let { m ->
                var v = m.groupValues[1].toInt(); if (m.groupValues[2].isEmpty() && v <= 10) v *= 10
                return Command.Volume(LevelChange.SET, v.coerceIn(0, 100), stream)
            }
            if (Regex("\\b(max|maximum|full|all the way up|highest)\\b").containsMatchIn(n)) return Command.Volume(LevelChange.MAX, stream = stream)
            if (Regex("\\b(min|minimum|lowest|all the way down|zero)\\b").containsMatchIn(n)) return Command.Volume(LevelChange.MIN, stream = stream)
            if (Regex("\\bmute\\b").containsMatchIn(n)) return Command.Volume(if (Regex("\\bunmute\\b").containsMatchIn(n)) LevelChange.UNMUTE else LevelChange.MUTE, stream = stream)
            if (Regex("\\b(down|decrease|lower|reduce|quieter|less)\\b").containsMatchIn(n)) return Command.Volume(LevelChange.DOWN, stream = stream)
            if (Regex("\\b(up|increase|raise|louder|more)\\b").containsMatchIn(n)) return Command.Volume(LevelChange.UP, stream = stream)
            return null
        }
        if (Regex("^(?:turn (?:it|the music|this) up|turn up the music|louder|make it louder|crank it(?: up)?|pump it up)$").matches(n)) return Command.Volume(LevelChange.UP)
        if (Regex("^(?:turn (?:it|the music|this) down|turn down the music|quieter|softer|make it quieter|too loud)$").matches(n)) return Command.Volume(LevelChange.DOWN)
        return null
    }

    fun ringer(lower: String): Command? = when {
        Regex("^(?:put |set |switch |turn )?(?:my |the )?phone (?:on|to|in(?:to)?) silent(?: mode)?$|^(?:silence|mute) (?:my |the )?(?:phone|ringer)$|^silent mode(?: on)?$|^(?:turn|switch) (?:off|on) silent mode$".let { it }).containsMatchIn(lower) ->
            if (Regex("\\boff silent\\b").containsMatchIn(lower)) Command.Ringer(RingerMode.NORMAL) else Command.Ringer(RingerMode.SILENT)
        Regex("^(?:put |set |switch |turn )?(?:my |the )?phone (?:on|to|in(?:to)?) vibrate(?: mode)?$|^vibrate mode(?: on)?$|^(?:turn on|enable) vibrate(?: mode)?$|^vibrate only$").containsMatchIn(lower) -> Command.Ringer(RingerMode.VIBRATE)
        Regex("^(?:turn (?:on|up) the ringer|(?:turn |switch )?(?:the )?ringer on|sound mode|(?:turn |put )?(?:my |the )?(?:phone|sound) (?:back )?(?:on|to) (?:sound|normal|ring)|unsilence (?:my |the )?phone)$").containsMatchIn(lower) -> Command.Ringer(RingerMode.NORMAL)
        else -> null
    }

    fun camera(lower: String): Command? = when {
        Regex("^(?:take|snap|grab)(?: me)? (?:a |my |an? )?(?:screenshot|screen shot|screen capture)|^screenshot$|^capture (?:the )?screen$").containsMatchIn(lower) -> Command.Screenshot
        Regex("^lock (?:my |the )?(?:phone|screen|device)$|^lock it$").containsMatchIn(lower) -> Command.LockScreen
        Regex("^(?:take|snap|shoot|grab)(?: me)? (?:a |my |an? )?selfie|^selfie( time)?$|^(?:take|snap) (?:a )?(?:picture|photo|pic) of (?:me|myself|us)$").containsMatchIn(lower) -> Command.TakePhoto(selfie = true)
        Regex("^(?:take|record|shoot|start recording|film|capture)(?: me)? (?:a |an )?(?:video|movie|clip)$|^record video$|^start (?:a )?video$").containsMatchIn(lower) -> Command.TakePhoto(selfie = false, video = true)
        Regex("^(?:take|snap|shoot|grab|capture)(?: me)? (?:a |an )?(?:picture|photo|pic|photograph|snapshot)\\b").containsMatchIn(lower) -> Command.TakePhoto(selfie = false)
        Regex("^(?:find|where(?:'s| is)) my (?:phone|device)|^ring my phone$").containsMatchIn(lower) -> Command.FindPhone
        else -> null
    }

    // ---------- Communication (parsed only; the executor opens a prefilled screen) ----------

    fun call(clean: String): Command? {
        Regex("^give (.+?) a (?:call|ring)$", ic).find(clean)?.let { return Command.Call(it.groupValues[1].trim()) }
        val m = Regex("^(?:call|phone|dial|ring|place a call to|make a call to)(?: up)?\\s+(.+?)(?:\\s+on (?:(?:his|her|their|the) )?(?:mobile|cell|cell phone|home|work|office))?$", ic).find(clean) ?: return null
        val who = m.groupValues[1].trim()
            .replace(Regex("\\s+on (?:the )?speaker(?: ?phone)?$", ic), "")
            .replace(Regex("'s (?:mobile|cell|cell phone|home|work|office)(?: number| phone)?$", ic), "")
            .replace(Regex("\\s+(?:at (?:work|home|the office)|on (?:his|her|their) (?:mobile|cell|work|home)(?: phone)?)$", ic), "").trim()
        if (Regex("^(?:it a day|me\\b|back$)", ic).containsMatchIn(who)) return null
        return Command.Call(who)
    }

    /**
     * Texts and messages. [Command.Text.app] is "sms" for a text/SMS, a chat app key for a named app ("a Signal
     * message", "on WhatsApp"), or null for a plain "message", which goes to the chosen messenger.
     */
    fun text(clean: String): Command? {
        var app: String? = null
        var named = false
        var s = clean
        val names = MessengerNames.PATTERN
        Regex("\\s+(?:on|via|using|with|through|in)\\s+($names)$", ic).find(s)?.let {
            app = MessengerNames.keyFor(it.groupValues[1]); named = true; s = s.substring(0, it.range.first)
        }
        fun kind(k: String) { if (!named) app = MessengerNames.keyFor(k) }
        val split = Regex("\\s+(?:saying|that says|to say|and say|telling (?:him|her|them)|that)\\s+", ic)
        val kinds = "(?:$names)(?: message)?|message"
        Regex("^send (.+?) an? ($kinds)\\b\\s*(.*)$", ic).find(s)?.let { m ->
            kind(m.groupValues[2])
            val body = m.groupValues[3].replace(Regex("^(?:saying|that says|that)\\s+", ic), "").trim()
            return Command.Text(m.groupValues[1].trim(), body.ifEmpty { null }, app = app)
        }
        val m = Regex("^(?:(?:send )?(?:an? )?($kinds) to|(text|message|sms|whatsapp))\\s+(.+)$", ic).find(s) ?: return null
        kind(m.groupValues[1] + m.groupValues[2])
        val rest = m.groupValues[3].trim()
        val parts = split.split(rest, 2)
        if (parts.size == 2) return Command.Text(parts[0].trim(), parts[1].trim().ifEmpty { null }, app = app)
        // "message Ted on Signal I'll be there at 5": the app named between the person and the message.
        Regex("^(.+?)\\s+(?:on|via|using|through)\\s+($names)\\s+(.+)$", ic).find(rest)?.let { mid ->
            if (!named) app = MessengerNames.keyFor(mid.groupValues[2])
            return Command.Text(mid.groupValues[1].trim(), mid.groupValues[3].trim(), app = app)
        }
        return Command.Text(null, null, combined = rest, app = app)
    }

    fun email(clean: String): Command? {
        val m = Regex("^(?:send (?:an? )?(?:e-?mail|email message|mail) to|e-?mail|send an? e-?mail|write an? e-?mail(?: to)?|compose an? e-?mail(?: to)?)\\b\\s*(.*)$", ic).find(clean) ?: return null
        var rest = m.groupValues[1].trim()
        var subject: String? = null
        var body: String? = null
        Regex("\\s*\\b(?:message|body|saying|that says)\\b\\s+(.+)$", ic).find(rest)?.let { body = it.groupValues[1].trim(); rest = rest.substring(0, it.range.first) }
        Regex("\\s*\\b(?:(?:with )?(?:the )?subject(?: line)?|about|regarding|re)\\b\\s+(.+)$", ic).find(rest)?.let { subject = it.groupValues[1].trim(); rest = rest.substring(0, it.range.first) }
        rest = rest.replace(Regex("^to\\s+", ic), "").trim()
        return Command.Email(rest.ifEmpty { null }, subject?.let(::cap), body?.let(::cap))
    }

    // ---------- Maps ----------

    private val travelForms = listOf(
        Regex("^how long (?:will|does|would|is) it (?:take|going to take)(?: me| us)?(?: to (get|drive|walk|cycle|bike|ride|go))?(?: back)?(?: to)? (.+)$", ic),
        Regex("^how long (?:to|until i|till i|before i) (get|drive|walk|cycle|bike|go)(?: back)?(?: to)? (.+)$", ic),
        Regex("^how long (?:is|will be) (?:the|my) (drive|walk|ride|journey|trip|commute|cycle)(?: to| back to| back)? ?(.*)$", ic),
        Regex("^how far(?: away)? is (?:it )?(?:to )?(.+?)(?: from here)?$", ic),
        Regex("^how far (?:to|until|till) (.+)$|^(?:the )?distance to (.+)$", ic),
        Regex("^what(?:'s| is) (?:my |the )?(?:eta|e t a|arrival time|travel time|journey time|drive time|driving time) (?:to|for) (.+)$", ic),
    )

    /** "How long to get to work?", "how far is Leeds", "how long is my commute". */
    fun travelTime(clean: String): Command? {
        for ((i, r) in travelForms.withIndex()) {
            val g = r.find(clean)?.groupValues ?: continue
            val (verb, rawDest) = when (i) {
                0, 1, 2 -> g[1].lowercase() to g[2]
                else -> "" to g.drop(1).first { it.isNotEmpty() }
            }
            var dest = rawDest.trim()
            var mode = when (verb) {
                "walk" -> TravelMode.WALK
                "cycle", "bike" -> TravelMode.BIKE
                else -> TravelMode.DRIVE
            }
            Regex("\\s+(?:by (car|bike|bicycle|foot|walking)|on (foot|a bike)|(walking|cycling|driving))$", ic).find(dest)?.let { m ->
                val w = m.groupValues.drop(1).first { it.isNotEmpty() }.lowercase()
                mode = when { w == "foot" || w == "walking" -> TravelMode.WALK; w.contains("bike") || w == "cycling" || w == "bicycle" -> TravelMode.BIKE; else -> TravelMode.DRIVE }
                dest = dest.substring(0, m.range.first).trim()
            }
            dest = dest.replace(Regex("^(?:get |back )?(?:to )?", ic), "").replace(Regex("\\s+(?:in|with) (?:the )?traffic$|\\s+(?:right )?now$", ic), "").trim()
            if (verb == "commute" && dest.isEmpty()) dest = "work"
            if (dest.isEmpty()) dest = "home".takeIf { verb == "commute" } ?: return null
            if (dest.lowercase() in setOf("the house", "my house", "home")) dest = "home"
            return Command.TravelTime(dest, mode)
        }
        return null
    }

    fun maps(clean: String, lower: String): Command? {
        Regex("^(?:what(?:'s| is) )?(?:the )?traffic(?: like)?(?: (?:on the way|on my way|getting))?(?: to| for)?\\s*(.*)$", ic).find(clean)?.let {
            val d = it.groupValues[1].trim().replace(Regex("^(?:to|the)\\s+", ic), "")
            return Command.RouteOverview(d.ifEmpty { "work" })
        }
        travelTime(clean)?.let { return it }
        Regex("^(?:show me |find |search for |look for |find me )?(?:the |a )?(?:nearest|closest|nearby|local)\\s+(.+)$", ic).find(clean)?.let { return Command.ShowMap(it.groupValues[1].trim() + " near me") }
        Regex("^(?:where(?:'s| is| are) )(?:the |a )?(?:nearest|closest)\\s+(.+)$", ic).find(clean)?.let { return Command.ShowMap(it.groupValues[1].trim() + " near me") }
        Regex("^(?:show me |find |find me |search for |look for |are there (?:any )?)?(.+?)\\s+(?:near me|nearby|around here|close by|in the area)$", ic).find(clean)?.let {
            return Command.ShowMap(it.groupValues[1].replace(Regex("^(?:any|some|a|the)\\s+", ic), "").trim() + " near me")
        }
        Regex("^(?:show me )?(?:a )?map of (.+)$|^show (?:me )?(.+?) on (?:a |the )?map$", ic).find(clean)?.let { return Command.ShowMap(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim()) }
        Regex("^where(?:'s| is) (?!my\\b)(.+)$", ic).find(clean)?.let { return Command.ShowMap(it.groupValues[1].trim()) }
        return null
    }

    // ---------- Web, video, photos, apps ----------

    fun video(clean: String, lower: String): Command? {
        Regex("^(?:show|play|find)(?: me)? (?:the )?trailers? (?:for|of|to) (.+)$", ic).find(clean)?.let { return Command.PlayVideo(it.groupValues[1].trim() + " official trailer") }
        Regex("^(?:show|play|find|watch)(?: me)? (?:a |an |some |the )?(?:videos?|clips?|youtube videos?) (?:of|about|on|for|showing|with) (.+)$", ic).find(clean)?.let { return Command.PlayVideo(it.groupValues[1].trim()) }
        Regex("^(?:watch|play|search youtube for|youtube)\\s+(.+?)(?:\\s+(?:on|in) youtube)?$", ic).find(clean)?.takeIf {
            lower.endsWith(" on youtube") || lower.endsWith(" in youtube") || lower.startsWith("search youtube") || lower.startsWith("youtube ")
        }?.let { return Command.PlayVideo(it.groupValues[1].trim()) }
        return null
    }

    fun photos(clean: String, lower: String): Command? {
        Regex("^(?:show|open|find|bring up)(?: me)? (?:all )?my (?:pictures|photos|pics|images|gallery)(?: (?:from|of|in|at|with) (.+))?$", ic).find(clean)?.let {
            return Command.ShowPhotos(it.groupValues[1].trim().ifEmpty { null })
        }
        Regex("^(?:show me|find|search for)? ?(?:some )?(?:pictures|photos|pics|images) of (.+)$", ic).find(clean)?.let { return Command.ImageSearch(it.groupValues[1].trim()) }
        Regex("^what does (.+) look like$", ic).find(clean)?.let { return Command.ImageSearch(it.groupValues[1].trim()) }
        Regex("^(?:show me|find|search for|get me)(?: some)? (.+?) apps?$|^(?:install|download) (?:the )?(.+?)(?: app)?$|^find (?:an? |the )?(.+?) app$", ic).find(clean)?.let {
            return Command.StoreSearch(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim())
        }
        return null
    }

    fun website(clean: String): Command? {
        val s = clean.replace(Regex("\\s+dot\\s+", ic), ".").replace(Regex("\\s+slash\\s+", ic), "/")
        val m = Regex("^(?:go to|open|visit|browse to|take me to|launch|load|pull up|show me|navigate to)?\\s*(?:the )?(?:website |site |web page |page )?((?:https?://)?(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/\\S*)?)$", ic).find(s) ?: return null
        val host = m.groupValues[1]
        if (!Regex("\\.(com|org|net|edu|gov|io|co|uk|ca|de|fr|tv|me|app|dev|info|us|ly|ai|gg|fm|news|wiki|au|nz|in|jp)(/|$)", ic).containsMatchIn(host)) return null
        return Command.OpenWebsite(if (host.startsWith("http")) host else "https://${host.lowercase()}")
    }

    fun openApp(clean: String): Command? {
        val m = Regex("^(?:open|launch|start|run|go to|bring up|switch to|fire up|load)\\s+(?:the |my |up )?(.+?)(?:\\s+app(?:lication)?)?$", ic).find(clean) ?: return null
        return Command.OpenApp(m.groupValues[1].trim())
    }

    fun search(clean: String): Command? {
        Regex("^(?:search(?: the web| the internet| online| google)?(?: for)?|google|look up|search for|find out|bing|duck duck go)\\s+(.+)$", ic).find(clean)?.let { return Command.WebSearch(it.groupValues[1].trim()) }
        return null
    }
}
