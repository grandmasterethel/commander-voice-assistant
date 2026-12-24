package app.errand.command

import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Rule-based English command parser. [musicApps] are spoken app names ("spotify", "youtube music")
 * that may end a play request ("play Abbey Road on Spotify").
 */
class CommandParser(
    musicApps: Collection<String> = DEFAULT_MUSIC_APPS,
    wakePhrase: String? = null,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    /** Routine name -> the commands it runs, e.g. "good morning" -> ["what's the weather", "what's on today"]. */
    routines: Map<String, List<String>> = emptyMap(),
    /** The language commands are said in; null for English. */
    val language: app.errand.command.lang.Language? = null,
) {
    private val routines = routines.mapKeys { routineKey(it.key) }.filterKeys { it.isNotEmpty() }
    private val now: () -> LocalTime = { clock().toLocalTime() }
    private val rules = Rules(clock)
    private val extras = Extras(clock)
    private val apps = musicApps.map { it.lowercase().trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }

    private val fillers = listOfNotNull(
        wakePhrase?.trim()?.takeIf { it.isNotEmpty() }?.let { Regex.escape(it) },
        "hey", "ok(?:ay)?", "please", "um+", "uh+", "so", "and",
        "(?:can|could|would|will) you(?: please)?",
        "i(?: want| would like|'d like| need)(?: you)? to", "go ahead and", "let's",
    ).map { Regex("^(?:$it)\\b[\\s,]*", RegexOption.IGNORE_CASE) }

    /** One command, said in [language]. */
    fun parse(input: String): Command {
        val lang = language ?: return parseEnglish(input)
        val en = lang.toEnglish(input) ?: return Command.Unknown(input)
        return lang.fix(parseEnglish(en), input)
    }

    private fun parseEnglish(input: String): Command {
        val clean = clean(input)
        if (clean.isEmpty()) return Command.Unknown(input)
        val lower = clean.lowercase()
        val num = Numbers.normalize(lower.replace('-', ' ').replace(Regex("\\s+"), " "))
        return dismiss(lower)
            ?: identifySong(lower)
            ?: extras.stopwatch(lower)
            ?: extras.parking(lower, clean)
            ?: extras.remember(lower, clean)
            ?: extras.tasksDue(lower)
            ?: extras.lists(lower)
            ?: extras.addWithDue(clean)
            ?: extras.daysUntil(lower)
            ?: extras.sun(lower)
            ?: extras.spell(lower)
            ?: extras.ride(lower, clean)
            ?: rules.volume(num)
            ?: timer(num)
            ?: alarm(clean, num)
            ?: rules.reminderFollowUp(num)
            ?: rules.reminder(num)
            ?: rules.calendar(clean, lower, num)
            ?: transport(lower)
            ?: rules.ringer(lower)
            ?: rules.brightness(num)
            ?: rules.flashlight(lower)
            ?: rules.toggle(lower)
            ?: rules.camera(lower)
            ?: rules.info(lower, num)
            ?: rules.chance(num)
            ?: rules.convert(Calc.spokenNumbers(num))
            ?: rules.calc(num, clean)
            ?: rules.weather(lower, num)
            ?: extras.translate(lower, clean)
            ?: rules.define(lower)
            ?: rules.notifications(lower)
            ?: rules.call(clean)
            ?: rules.text(clean)
            ?: rules.email(clean)
            ?: rules.note(clean)
            ?: rules.website(clean)
            ?: extras.recall(lower)?.let { r ->
                // Only questions nothing else answers ("where are my keys") are checked against remembered things.
                val rest = tail(clean)
                if (rest is Command.Unknown || rest is Command.WebSearch || rest is Command.ShowMap) Command.Recall(lower, rest) else rest
            }
            ?: tail(clean)
    }

    /** The last rules, for requests that are none of the above; also what a question nothing remembered answers becomes. */
    private fun tail(clean: String): Command {
        val lower = clean.lowercase()
        return navigate(clean)
            ?: rules.maps(clean, lower)
            ?: rules.video(clean, lower)
            ?: rules.photos(clean, lower)
            ?: media(clean)
            ?: rules.openApp(clean)
            ?: rules.search(clean)
            ?: Command.Unknown(clean)
    }

    /**
     * Everything said, as one or more commands: a routine's steps, or "turn on the flashlight and set a timer
     * for 5 minutes" split at "and"/"then". A split is used only when every part is understood, and never
     * inside free text ("remind me to call mum and dad", "text Sam see you and bye").
     */
    fun parseAll(input: String): List<Command> {
        routines[routineKey(clean(input))]?.let { steps ->
            return steps.flatMap { all(it) }.ifEmpty { listOf(Command.Unknown(input)) }
        }
        return all(input)
    }

    private fun all(text: String): List<Command> {
        val lang = language ?: return split(clean(text))
        lang.splitEnglish(text)?.let { parts ->
            val cmds = parts.map { parseEnglish(clean(it)) }
            if (cmds.none { it is Command.Unknown || it is Command.Dismiss } && cmds.dropLast(1).none { isFreeText(it) })
                return cmds.map { lang.fix(it, text) }
        }
        val en = lang.toEnglish(text) ?: return listOf(Command.Unknown(text))
        return split(clean(en)).map { lang.fix(it, text) }
    }

    private val connector = Regex("\\s+(?:and then|and also|and after that|then|after that|and)\\s+", RegexOption.IGNORE_CASE)

    private fun split(text: String): List<Command> {
        if (text.isEmpty()) return listOf(Command.Unknown(text))
        // Right to left, so "play salt and pepper and set a timer" keeps "salt and pepper" together.
        for (m in connector.findAll(text).toList().asReversed()) {
            val right = parseEnglish(text.substring(m.range.last + 1))
            if (right is Command.Unknown || right is Command.Dismiss) continue
            val left = split(text.substring(0, m.range.first))
            if (left.any { it is Command.Unknown || it is Command.Dismiss } || isFreeText(left.last())) continue
            // "turn on bluetooth and wifi": the second toggle shares the first's on/off.
            val r = if (right is Command.Toggle && right.on == null && left.last() is Command.Toggle) right.copy(on = (left.last() as Command.Toggle).on) else right
            return left + r
        }
        return listOf(parseEnglish(text))
    }

    /** Commands whose last part is free text, which may itself contain "and". */
    private fun isFreeText(c: Command) = c is Command.Reminder || c is Command.PlaceReminder || c is Command.Note ||
        c is Command.Text || c is Command.Email || c is Command.CreateEvent || c is Command.WebSearch ||
        c is Command.ImageSearch || c is Command.StoreSearch || c is Command.Define

    private fun routineKey(s: String) = s.lowercase().replace(Regex("[^a-z0-9' ]"), " ")
        .replace(Regex("^(?:run|start|do|begin|activate|trigger)(?: my| the)?\\s+"), "")
        .replace(Regex("\\s+routine$"), "")
        .replace(Regex("\\s+"), " ").trim()

    /**
     * "Add" misheard as "and" ("and pay rent to my to-do list"), or its start cut off ("call the plumber to my to-do
     * list"). Only when the rest can't be anything else, so "and" between commands still works.
     */
    private val misheardAdd = Regex("^(?:and|ad|ads|had|at|app|edit|as|an|i'd|hand)\\s+(?!(?:add|put|go|take me|remind|navigate|send|move|switch)\\b)(?=.+ (?:to|onto|on to) (?:my|the|our) .*list\\b)", RegexOption.IGNORE_CASE)
    private val missingAdd = Regex("^(?!(?:add|put|go|going|take|remind|navigate|directions|send|move|switch|open|show|read|text|sms|message|whatsapp|tell|email|write|what|whats|what's|how|when|where|who|why|is|are|do|does|did|can|cross|tick|check|mark|remove|delete|play|listen|set|turn|start|stop|create|make|note|take|search|look|find|translate|define|remember|forget|hey|ok|okay|please|so|and|um+|uh+)\\b)(?=\\S.* (?:to|onto|on to) (?:my|our) .*list\\b)", RegexOption.IGNORE_CASE)
    private val misheardTodo = Regex("\\b(?:two|too|2)[ -]?do list\\b", RegexOption.IGNORE_CASE)

    internal fun clean(input: String): String {
        var s = input.replace('’', '\'').replace('‘', '\'')
            .replace(Regex("\\b([ap])\\.\\s?m\\.?", RegexOption.IGNORE_CASE)) { it.groupValues[1].lowercase() + "m" }
            .replace(Regex("(?<=\\d),(?=\\d{3})"), "")
            .replace(Regex("[,!?;\"“”]"), " ")
            .replace(Regex("\\.(?=\\s|$)"), " ")
            .replace(Regex("\\s+"), " ").trim()
        do {
            val before = s
            if (language == null) s = misheardAdd.replaceFirst(misheardTodo.replace(s, "to-do list"), "add ")
            fillers.forEach { s = it.replaceFirst(s, "") }
            s = s.replace(Regex("\\s+(?:please|thanks|thank you)$", RegexOption.IGNORE_CASE), "").trim()
        } while (s != before)
        return if (language == null) missingAdd.replaceFirst(s, "add ") else s
    }

    private fun dismiss(lower: String) =
        if (Regex("^(never ?mind|cancel|forget it|nothing|stop listening|go away|no thanks?|that's all|dismiss|exit|close)$").matches(lower))
            Command.Dismiss else null

    // ---- Timers ----

    private val cancelWords = Regex("\\b(cancel|stop|delete|remove|dismiss|turn off|clear|end|kill|reset|silence)\\b")
    private val showWords = Regex("\\b(show|list|check|see|open|view|how much time|how long|what(?:'s| is| are)?|any|do i have)\\b")
    private val timerFillers = setOf(
        "set", "start", "create", "make", "new", "a", "an", "the", "timer", "for", "and", "me", "up", "countdown",
        "count", "down", "of", "on", "my", "put", "give", "in", "called", "named", "labeled", "labelled", "to", "remind",
    )

    private fun timer(n: String): Command? {
        val remind = Regex("^remind me in (.+)$").find(n)
        if (!Regex("\\btimers?\\b").containsMatchIn(n) && remind == null) return null
        if (remind == null && cancelWords.containsMatchIn(n)) return Command.CancelTimer
        // "set a timer until 3 pm"
        Regex("\\b(?:until|till|til|'til) (.+)$").find(n)?.let { m ->
            TimeOfDay.find(m.groupValues[1])?.let { t ->
                val (h, mi) = TimeOfDay.resolve(t, now())
                val secs = ((h * 3600 + mi * 60) - now().toSecondOfDay() + 86400) % 86400
                if (secs > 0) return Command.SetTimer(secs)
            }
        }
        val d = Durations.find(n)
            ?: Regex("\\bfor (\\d+)\\b").find(n)?.let { Durations.Found(it.groupValues[1].toInt() * 60, listOf(it.range)) }
        if (d == null) return if (showWords.containsMatchIn(n)) Command.ShowTimers else Command.SetTimer(0)

        val stripped = StringBuilder(n).also { sb -> d.ranges.sortedByDescending { it.first }.forEach { sb.replace(it.first, it.last + 1, " ") } }
            .toString().replace(Regex("\\s+"), " ").trim()
        val explicit = Regex("\\b(?:called|named|labell?ed|for the|for my|to)\\s+(.+)$").find(stripped)?.groupValues?.get(1)
        val label = (explicit ?: stripped.split(' ').filter { it !in timerFillers && !it.all(Char::isDigit) }.joinToString(" "))
            .trim().removePrefix("the ").ifBlank { null }
        return Command.SetTimer(d.seconds.coerceAtMost(24 * 3600), label)
    }

    // ---- Song recognition ----

    private val songQuestion = Regex(
        "^(?:hey )?(?:what|which) (?:song|track|tune|music) is (?:this|that|playing|on)(?: called)?|" +
            "^what(?:'s| is) (?:this|that) (?:song|track|tune|music)(?: called)?|^what(?:'s| is) the name of (?:this|that) (?:song|track|tune)|" +
            "^(?:name|identify|recognize|recognise|find) (?:this|that|the) (?:song|track|tune)(?: (?:that's |that is )?playing)?|" +
            "^who sings (?:this|that)(?: song)?|^(?:shazam|soundhound) (?:this|that|it)(?: song)?$|" +
            "^what(?:'s| is)(?: currently| now)? playing(?: now| right now| at the moment)?$|^what(?:'s| is) (?:this|that) playing$")
    private fun identifySong(lower: String): Command? =
        if (songQuestion.containsMatchIn(lower.trimEnd('?', ' '))) Command.IdentifySong else null

    // ---- Alarms ----

    private fun alarm(clean: String, n: String): Command? {
        if (!Regex("\\b(alarms?|wake me(?: up)?|get me up)\\b").containsMatchIn(n)) return null
        if (Regex("\\bsnooze\\b").containsMatchIn(n)) return Command.SnoozeAlarm
        if (cancelWords.containsMatchIn(n)) {
            val all = Regex("\\b(all|every)\\b|\\balarms\\b").containsMatchIn(n)
            val t = if (all) null else TimeOfDay.find(n)
            // Which of a.m. or p.m., when not said: the alarm that's due next.
            val hm = t?.let { TimeOfDay.resolve(it, now()) }
            return Command.CancelAlarm(all, hm?.first, hm?.second)
        }

        val label = Regex("\\b(?:called|named|labell?ed|that says|saying)\\s+(.+)$", RegexOption.IGNORE_CASE).find(clean)?.groupValues?.get(1)
        val timeText = label?.let { n.substringBefore(" ${Regex("\\b(called|named|labell?ed|that says|saying)\\b").find(n)?.value}") } ?: n

        Regex("\\b(?:in|for)\\s+(.+?)(?:\\s+from now)?$").find(timeText)?.let { m ->
            Durations.find(m.groupValues[1])?.let { d ->
                val t = now().plusSeconds(d.seconds.toLong())
                return Command.SetAlarm(t.hour, t.minute, label)
            }
        }
        val days = TimeOfDay.days(timeText)
        val spoken = TimeOfDay.find(timeText)
        if (spoken == null) {
            return if (Regex("\\b(set|new|create|add|make)\\b").containsMatchIn(n) && !showWords.containsMatchIn(n))
                Command.SetAlarm(null, null, label, days) else Command.ShowAlarms
        }
        // "tomorrow", "on Saturday": a one-off day. Without a.m./p.m., an alarm for another day means the morning.
        val day = if (days.isNotEmpty()) null else DateTimes.find(timeText, clock())?.takeIf { it.hasDate }?.dateTime?.toLocalDate()
            ?.takeIf { it != clock().toLocalDate() }
        val later = Regex("\\b(?:afternoon|evening|tonight|night|pm)\\b").containsMatchIn(timeText)
        val (h, m) = when {
            day != null && spoken.meridiem == null && spoken.hour in 1..11 -> (if (later) spoken.hour + 12 else spoken.hour) to spoken.minute
            else -> TimeOfDay.resolve(spoken, now())
        }
        return Command.SetAlarm(h, m, label, days, day)
    }

    // ---- Playback ----

    private val pause = Regex("^(pause|stop|be quiet|quiet|shut up|silence)(?: (?:it|the|this|my|playback|playing|music|song|track|audio|podcast)){0,2}$")
    private val resume = Regex("^(play|resume|continue|unpause|keep playing|continue playing|start it again)(?: (?:it|the|my|playback|playing|music|song|track|audio|podcast)){0,2}$")
    private val next = Regex("^(?:next|skip)(?: (?:it|this|the|song|track|one|next song|next track))*$|^play the next (?:song|track)$")
    private val previous = Regex("^(?:previous|back|go back|last)(?: (?:song|track|one))?$|^(?:play|go back to) (?:the )?(?:previous|last) (?:song|track)$|^(?:play (?:that|this|the) (?:song |track )?again|play that again|replay|restart (?:this |the )?(?:song|track))$")

    private fun transport(lower: String): Command? = when {
        Regex("^(play|resume) (some )?music$|^play something$|^play some(thing| songs)$").matches(lower) -> null // handled by media()
        podcastResume.matches(lower) -> Command.PlayMedia("", MediaFocus.PODCAST)
        pause.matches(lower) -> Command.Transport(TransportAction.PAUSE)
        resume.matches(lower) -> Command.Transport(TransportAction.PLAY)
        next.matches(lower) -> Command.Transport(TransportAction.NEXT)
        previous.matches(lower) -> Command.Transport(TransportAction.PREVIOUS)
        else -> null
    }

    /** "Resume my podcast": the podcast app, not whatever played last. */
    private val podcastResume = Regex("^(?:resume|continue|unpause|keep playing|continue playing|play) (?:my |the |a )?podcasts?$")

    private val playVerb = Regex("^(?:play|listen to|put on|start playing|shuffle|i want to hear|let me hear|play me)\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val anything = Regex("^(?:some |my )?(?:music|songs|something|anything|tunes|some tunes)$", RegexOption.IGNORE_CASE)

    private fun media(clean: String): Command? {
        var rest = playVerb.find(clean)?.groupValues?.get(1)?.trim() ?: return null
        var app: String? = null
        for (a in apps) {
            val m = Regex("\\s+(?:on|in|using|with|from|via)\\s+${Regex.escape(a)}$", RegexOption.IGNORE_CASE).find(rest)
                ?: Regex("^${Regex.escape(a)}$", RegexOption.IGNORE_CASE).find(rest)
            if (m != null) { app = a; rest = rest.substring(0, m.range.first).trim(); break }
        }
        if (app == "youtube" && rest.isNotEmpty()) return Command.PlayVideo(rest)
        rest = rest.replace(Regex("^(?:some|me)\\s+", RegexOption.IGNORE_CASE), "")
        if (rest.isEmpty() || anything.matches(rest)) return Command.PlayMedia("", app = app)

        fun g(r: Regex) = r.find(rest)?.groupValues
        val ic = RegexOption.IGNORE_CASE
        // Podcasts: "the latest episode of Radiolab", "the podcast Radiolab", "the Radiolab podcast", "my podcast".
        if (Regex("^(?:my |a |the |some )?podcasts?$", ic).matches(rest)) return Command.PlayMedia("", MediaFocus.PODCAST, app)
        (g(Regex("^(?:the |my )?(?:(?:latest|newest|new|last|most recent|next) )?episodes? of (?:the )?(?:podcast )?(.+?)(?: podcast)?$", ic))
            ?: g(Regex("^(?:the |my )?podcast (?:called |named )?(.+)$", ic)) ?: g(Regex("^(?:the |my )?(.+?) podcast$", ic)))?.let { (_, p) ->
            return Command.PlayMedia(p, MediaFocus.PODCAST, app)
        }
        g(Regex("^(?:the )?(?:song|track|tune) (.+?)(?: by (.+))?$", ic))?.let { (_, t, a) ->
            return Command.PlayMedia(listOf(t, a).filter { it.isNotEmpty() }.joinToString(" "), MediaFocus.SONG, app, artist = a.ifEmpty { null }, title = t)
        }
        g(Regex("^(?:the )?album (.+?)(?: by (.+))?$", ic))?.let { (_, al, a) ->
            return Command.PlayMedia(listOf(al, a).filter { it.isNotEmpty() }.joinToString(" "), MediaFocus.ALBUM, app, artist = a.ifEmpty { null }, album = al)
        }
        (g(Regex("^(?:the |my )?playlist (?:called |named )?(.+)$", ic)) ?: g(Regex("^(?:the |my )?(.+?) playlist$", ic)))?.let { (_, p) ->
            return Command.PlayMedia(p, MediaFocus.PLAYLIST, app, playlist = p)
        }
        (g(Regex("^(?:the )?(?:artist|band) (.+)$", ic)) ?: g(Regex("^(?:songs|music|something|anything|stuff|tracks) by (.+)$", ic)))?.let { (_, a) ->
            return Command.PlayMedia(a, MediaFocus.ARTIST, app, artist = a)
        }
        g(Regex("^(.+?) by (.+)$", ic))?.let { (_, t, a) ->
            return Command.PlayMedia("$t $a", MediaFocus.SONG, app, artist = a, title = t)
        }
        return Command.PlayMedia(rest, MediaFocus.ANY, app)
    }

    // ---- Navigation ----

    private val navVerb = Regex(
        "^(?:navigate(?: me)?|(?:get |give me |show me )?(?:the )?(?:driving |walking )?(?:directions|route)|" +
            "take me|drive me|drive|route me|how do i get|how can i get|get me|bring me)\\b\\s*(.*)$",
        RegexOption.IGNORE_CASE,
    )
    private val travelMode = Regex(
        "\\s+(?:by|on|via|using)\\s+(car|driving|foot|walking|bike|bicycle|cycling|bus|train|transit|subway|public transport(?:ation)?)$" +
            "|\\s+(walking|cycling|biking)$",
        RegexOption.IGNORE_CASE,
    )

    private fun navigate(clean: String): Command? {
        var dest = navVerb.find(clean)?.groupValues?.get(1) ?: return null
        dest = dest.replace(Regex("^(?:to|towards)\\s+", RegexOption.IGNORE_CASE), "").trim()
        var mode = if (Regex("\\bwalking directions\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)) TravelMode.WALK else TravelMode.DRIVE
        // "avoiding motorways", "no tolls"
        var avoid: String? = null
        Regex("\\s+(?:avoiding|avoid|without|with no|no)\\s+(?:the )?(motorways?|highways?|freeways?|tolls?|toll roads?|ferries|ferry)(?:\\s+(?:and|or)\\s+(?:the )?(motorways?|highways?|freeways?|tolls?|toll roads?|ferries|ferry))?", RegexOption.IGNORE_CASE).find(dest)?.let { m ->
            avoid = m.groupValues.drop(1).filter { it.isNotEmpty() }.map { w ->
                when { w.startsWith("toll", true) -> "t"; w.startsWith("ferr", true) -> "f"; else -> "h" }
            }.distinct().joinToString("")
            dest = dest.removeRange(m.range).trim()
        }
        travelMode.find(dest)?.let { m ->
            val w = m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase()
            mode = when {
                w == "foot" || w == "walking" -> TravelMode.WALK
                w.startsWith("bi") || w == "cycling" -> TravelMode.BIKE
                w == "car" || w == "driving" -> TravelMode.DRIVE
                else -> TravelMode.TRANSIT
            }
            dest = dest.substring(0, m.range.first).trim()
        }
        // "to London via Oxford"
        var via: String? = null
        Regex("\\s+(?:via|through|by way of)\\s+(.+)$", RegexOption.IGNORE_CASE).find(dest)?.let { m -> via = m.groupValues[1].trim(); dest = dest.substring(0, m.range.first).trim() }
        return if (dest.isEmpty()) null else Command.Navigate(dest, mode, avoid, via)
    }

    companion object {
        val DEFAULT_MUSIC_APPS = listOf(
            "spotify", "youtube music", "yt music", "youtube", "pandora", "deezer", "tidal", "amazon music",
            "soundcloud", "apple music", "iheartradio", "iheart", "tunein", "plex", "plexamp", "poweramp", "pocket casts",
            "antennapod", "antenna pod", "podcast addict", "castbox", "newpipe", "new pipe",
        )
    }
}
