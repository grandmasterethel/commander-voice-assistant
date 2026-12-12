package app.errand.command

import java.time.LocalDate
import java.time.LocalDateTime

/** The non-basic command rules: calendar, reminders, notes, info, phone controls, comms, maps, web, apps. */
internal class Rules(private val now: () -> LocalDateTime) {
    private val ic = RegexOption.IGNORE_CASE
    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    // ---------- Calendar ----------

    fun calendar(clean: String, lower: String, n: String): Command? {
        Regex("^(?:when|what)(?:'s| is| are)? (?:my )?next (?:meeting|event|appointment|calendar event)").find(lower)?.let { return Command.NextEvent(false) }
        Regex("^where(?:'s| is) (?:my )?next (?:meeting|event|appointment)").find(lower)?.let { return Command.NextEvent(true) }
        if (Regex("^(?:what's|what is|whats|what do i have|do i have anything|what have i got|anything)(?: on)?(?: my)?(?: calendar| schedule| agenda| planned)?").containsMatchIn(lower) &&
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
        val f = DateTimes.find(n, now())
        val rest = if (f != null) DateTimes.strip(n, f.ranges) else n
        val title = rest
            .replace(Regex("^(?:create|add|schedule|make|set up|put|book|new)\\b\\s*"), "")
            .replace(Regex("\\b(?:a new|a|an|new)\\s+(?:calendar\\s+)?(?:event|appointment|meeting)\\b"), "")
            .replace(Regex("^(?:calendar\\s+)?(?:event|appointment|meeting)\\b"), "")
            .replace(Regex("\\b(?:to|in|on) (?:my|the) calendar\\b"), "")
            .replace(Regex("^\\s*(?:called|titled|named|for|to|about)\\s+"), "")
            .replace(Regex("\\s+(?:at|on|for)\\s*$"), "")
            .replace(Regex("\\s+"), " ").trim()
        val noun = Regex("\\b(meeting|appointment)\\b").find(n)?.value
        val full = if (noun != null && Regex("^(with|at|about|for)\\b").containsMatchIn(title)) "$noun $title" else title
        return Command.CreateEvent(full.ifEmpty { null }?.let { cap(originalCase(it, clean)) }, f?.dateTime, f?.hasTime ?: false)
    }

    /** Recover capitalisation ("Sarah") from the un-lowercased text where the words match. */
    private fun originalCase(lowered: String, clean: String): String =
        lowered.split(' ').joinToString(" ") { w ->
            Regex("\\b${Regex.escape(w)}\\b", ic).find(clean)?.value ?: w
        }

    // ---------- Reminders & notes ----------

    fun reminder(n: String): Command? {
        val m = Regex("^(?:remind me|set a reminder|create a reminder|add a reminder|make a reminder|reminder)\\b\\s*(.*)$").find(n) ?: return null
        val body = m.groupValues[1]
        val f = DateTimes.find(body, now())
        val rest = (if (f != null) DateTimes.strip(body, f.ranges) else body)
            .replace(Regex("^(?:for|to|that|about|me to|me that)\\s+"), "")
            .replace(Regex("^(?:to|that|about)\\s+"), "")
            .replace(Regex("\\s+(?:at|on|for|by)$"), "").trim()
        if (rest.isEmpty()) return null
        return Command.Reminder(cap(rest.replace(Regex("\\bmy\\b"), "your")), f?.dateTime)
    }

    fun note(clean: String): Command? {
        Regex("^(?:note to self|take a note|make a note|add a note|new note|write (?:this )?down|jot down|note)(?: that| to self)?[:\\s]+(.+)$", ic).find(clean)?.let {
            return Command.Note(cap(it.groupValues[1]))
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

    fun info(lower: String): Command? = when {
        Regex("^(?:what )?time is it|^what(?:'s| is) the time|^(?:the )?time$|^tell me the time|^current time|^what time is it").containsMatchIn(lower) -> Command.TellTime
        Regex("^what(?:'s| is)(?: the| today's)? date|^what day is (?:it|today)|^what(?:'s| is) today(?:'s date)?$|^(?:today's )?date$").containsMatchIn(lower) -> Command.TellDate
        Regex("\\bbattery\\b").containsMatchIn(lower) && !Regex("\\bsaver\\b").containsMatchIn(lower) -> Command.Battery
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
        val place = Regex("\\b(?:in|for|at)\\s+([a-z][a-z .'-]+?)(?:\\s+(?:today|tomorrow|tonight|this week(?:end)?|on \\w+day|next \\w+day|\\w+day))?$").find(lower)
            ?.groupValues?.get(1)?.trim()
            ?.takeUnless { Regex("^(the )?(morning|afternoon|evening|week|weekend|next|this|today|tomorrow|tonight|\\w+day)\\b").containsMatchIn(it) }
        return Command.Weather(place, DateTimes.dayOffset(n, now().toLocalDate()), q)
    }

    fun define(lower: String): Command? {
        Regex("^(?:synonyms?|other words|another word|a word|thesaurus)(?: for| of)\\s+(.+)$").find(lower)?.let { return Command.Define(it.groupValues[1].trim(), synonyms = true) }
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
        Regex("^(?:put |set |switch |turn )?(?:my |the )?phone (?:on|to|in(?:to)?) silent(?: mode)?$|^silence (?:my |the )?(?:phone|ringer)$|^silent mode(?: on)?$|^(?:turn|switch) (?:off|on) silent mode$".let { it }).containsMatchIn(lower) ->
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
        if (Regex("^(?:it a day|me\\b|back$)", ic).containsMatchIn(who)) return null
        return Command.Call(who)
    }

    fun text(clean: String): Command? {
        var app: String? = null
        var s = clean
        Regex("\\s+(?:on|via|using|with|through|in)\\s+(whatsapp|signal|telegram|sms|messages|text)$", ic).find(s)?.let {
            app = it.groupValues[1].lowercase().takeUnless { a -> a in setOf("sms", "messages", "text") } ?: "sms"; s = s.substring(0, it.range.first)
        }
        val split = Regex("\\s+(?:saying|that says|to say|and say|telling (?:him|her|them)|that)\\s+", ic)
        Regex("^send (.+?) an? (?:text|message|text message|whatsapp|signal message)\\b\\s*(.*)$", ic).find(s)?.let { m ->
            val body = m.groupValues[2].replace(Regex("^(?:saying|that says|that)\\s+", ic), "").trim()
            return Command.Text(m.groupValues[1].trim(), body.ifEmpty { null }, app = app)
        }
        val m = Regex("^(?:send (?:an? )?(?:text|message|text message|sms|whatsapp|signal message)(?: message)? to|text|message|sms|whatsapp)\\s+(.+)$", ic).find(s) ?: return null
        val rest = m.groupValues[1].trim()
        val parts = split.split(rest, 2)
        return if (parts.size == 2) Command.Text(parts[0].trim(), parts[1].trim().ifEmpty { null }, app = app)
        else Command.Text(null, null, combined = rest, app = app)
    }

    fun email(clean: String): Command? {
        val m = Regex("^(?:send (?:an? )?(?:e-?mail|email message|mail) to|e-?mail|send an? e-?mail|write an? e-?mail(?: to)?|compose an? e-?mail(?: to)?)\\b\\s*(.*)$", ic).find(clean) ?: return null
        var rest = m.groupValues[1].trim()
        var subject: String? = null
        var body: String? = null
        Regex("\\s*\\b(?:message|body|saying|that says)\\b\\s+(.+)$", ic).find(rest)?.let { body = it.groupValues[1].trim(); rest = rest.substring(0, it.range.first) }
        Regex("\\s*\\b(?:subject|about|regarding|re)\\b\\s+(.+)$", ic).find(rest)?.let { subject = it.groupValues[1].trim(); rest = rest.substring(0, it.range.first) }
        rest = rest.replace(Regex("^to\\s+", ic), "").trim()
        return Command.Email(rest.ifEmpty { null }, subject?.let(::cap), body?.let(::cap))
    }

    // ---------- Maps ----------

    fun maps(clean: String, lower: String): Command? {
        Regex("^(?:what(?:'s| is) )?(?:the )?traffic(?: like)?(?: (?:on the way|on my way|getting))?(?: to| for)?\\s*(.*)$", ic).find(clean)?.let {
            val d = it.groupValues[1].trim().replace(Regex("^(?:to|the)\\s+", ic), "")
            return Command.RouteOverview(d.ifEmpty { "work" })
        }
        Regex("^how far(?: away)? is (?:it to )?(.+?)(?: from here)?$|^how long (?:does it take|will it take) to get to (.+)$|^distance to (.+)$", ic).find(clean)?.let {
            return Command.RouteOverview(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim())
        }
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
