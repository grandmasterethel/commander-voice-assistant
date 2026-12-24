package app.errand.command.lang

/** German commands, rewritten into the English Commander's parser understands. */
object German : Language("de") {
    private val numberValues = mapOf(
        "null" to 0, "eins" to 1, "zwei" to 2, "zwo" to 2, "drei" to 3, "vier" to 4, "fünf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8,
        "neun" to 9, "zehn" to 10, "elf" to 11, "zwölf" to 12, "dreizehn" to 13, "vierzehn" to 14, "fünfzehn" to 15, "sechzehn" to 16,
        "siebzehn" to 17, "achtzehn" to 18, "neunzehn" to 19, "zwanzig" to 20, "dreißig" to 30, "dreissig" to 30, "vierzig" to 40,
        "fünfzig" to 50, "sechzig" to 60, "siebzig" to 70, "achtzig" to 80, "neunzig" to 90,
    )
    private val units = "ein|zwei|zwo|drei|vier|fünf|sechs|sieben|acht|neun"
    private val tens = "zwanzig|dreißig|dreissig|vierzig|fünfzig|sechzig|siebzig|achtzig|neunzig"
    private val numberParts = (numberValues.keys + listOf("ein", "und", "hundert", "tausend")).sortedByDescending { it.length }

    private fun splitRaw(w: String): List<String>? {
        if (w.isEmpty()) return emptyList()
        for (p in numberParts) if (w.startsWith(p)) splitRaw(w.removePrefix(p))?.let { return listOf(p) + it }
        return null
    }

    /** "dreiundzwanzig" → zwanzig, drei; "zweitausenddreihundertvierzig" → zwei, tausend, drei, hundert, vierzig. */
    private fun splitNumber(w: String): List<String>? {
        val raw = splitRaw(w) ?: return null
        if (raw.first() == "und" || raw.last() == "und") return null
        val out = ArrayList<String>()
        var i = 0
        while (i < raw.size) {
            if (i + 2 < raw.size && raw[i + 1] == "und") { out += raw[i + 2]; out += raw[i]; i += 3; continue }
            if (raw[i] == "und") return null
            out += raw[i]; i++
        }
        return out.map { if (it == "ein") "eins" else it }
    }

    private val num = NumberWords(
        values = numberValues, hundred = setOf("hundert"), thousand = setOf("tausend"), joins = emptySet(),
        split = { w -> splitNumber(w)?.takeIf { it.size > 1 } },
    )

    private fun cardinal(w: String): Int? = when (w) {
        "ein", "eine", "einen", "einem", "einer" -> 1
        else -> num.convert(w).toIntOrNull()
    }

    /** "fünften" → 5, "ersten" → 1, "dritte" → 3. */
    private fun ordinalWord(w: String): Int? = when (w.removeSuffix("n").removeSuffix("r").removeSuffix("s")) {
        "erste" -> 1; "dritte" -> 3; "siebte" -> 7; "achte" -> 8
        else -> Regex("^(\\p{L}+?)(?:sten|ster|stes|ste|ten|ter|tes|te)$").find(w)?.let { cardinal(it.groupValues[1]) }
    }

    override fun numbers(text: String): String {
        var t = " $text "
        // "zweieinhalb", "anderthalb": a half on the end of the number.
        t = Regex("(?<= )(?:anderthalb|eineinhalb)(?= )").replace(t, "1.5")
        t = Regex("(?<= )(\\p{L}+?)einhalb(?= )").replace(t) { m -> cardinal(m.groupValues[1])?.let { "$it.5" } ?: m.value }
        // "drei und zwanzig", said apart.
        t = Regex("(?<= )($units) und ($tens)(?= )").replace(t) { m -> m.groupValues[2] + " " + (if (m.groupValues[1] == "ein") "eins" else m.groupValues[1]) }
        // "am fünften Mai": ordinals before a month.
        t = Regex("(?<= )(\\p{L}+) (?=(?:$monthRx) )").replace(t) { m -> ordinalWord(m.groupValues[1])?.let { "$it " } ?: m.value }
        // "ein"/"eine" is "a": a number only before a length of time, an hour or a count of things.
        t = Regex("(?<= )(?:eine|einen|einem|einer|ein)(?= (?:stunden?|minuten?|sekunden?|tage?n?|wochen?|monate?n?|jahre?n?|halbe[n]?|viertel|uhr|würfel|tassen?|liter|kilo|meilen?|kilometer|pfund|zahl) )").replace(t, "1")
        return num.convert(t.trim())
    }

    override val remindMe = "erinnere mich"
    override val remindConnector = "daran |dass |zu |an "
    override val joinWord = "und"
    override val joiners = " (?:und dann|und danach|und außerdem|und auch|danach|dann|und) "
    override val fillers = listOf(
        "bitte", "bitte schön", "danke", "danke schön", "äh+m*", "ähm", "also", "ok", "okay", "hey", "hallo", "hi", "commander", "mal", "doch",
        "kannst du mir sagen", "kannst du mir", "könntest du mir", "kannst du", "könntest du", "würdest du", "kann ich", "ich möchte", "ich will",
        "ich hätte gern", "ich hätte gerne", "ich würde gern", "ich würde gerne", "sag mir", "weißt du", "für mich",
    )

    override val yes = Regex("^(?:auf jeden fall|in ordnung|einverstanden|natürlich|selbstverständlich|mach das|schick es|abschicken|jawohl|genau|richtig|stimmt|gerne|sicher|passt|klar|okay|jep|jo|ja|ok)(?: |$)")
    override val no = Regex("^(?:auf keinen fall|nicht schicken|nicht senden|nein danke|jetzt nicht|lass es|vergiss es|abbrechen|niemals|nee|nö|nein|stopp)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:der |die |das |den )?(?:erste[nrs]?|nummer eins|eins)$"),
        Regex("^(?:der |die |das |den )?(?:zweite[nrs]?|nummer zwei|zwei)$"),
        Regex("^(?:der |die |das |den )?(?:dritte[nrs]?|nummer drei|drei)$"),
    )
    override val last = Regex("^(?:der |die |das |den )?letzte[nrs]?$")

    private val months = mapOf(
        "januar" to "january", "jänner" to "january", "februar" to "february", "märz" to "march", "april" to "april", "mai" to "may",
        "juni" to "june", "juli" to "july", "august" to "august", "september" to "september", "oktober" to "october", "november" to "november",
        "dezember" to "december",
    )
    private val days = mapOf(
        "montag" to "monday", "dienstag" to "tuesday", "mittwoch" to "wednesday", "donnerstag" to "thursday", "freitag" to "friday",
        "samstag" to "saturday", "sonnabend" to "saturday", "sonntag" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: Int, m: Int) = "$h:${m.toString().padStart(2, '0')}"
    private fun before(h: String) = (h.toInt() + 23) % 24
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")
    private fun hours(n: String) = if (n == "1") "1 hour" else "$n hours"

    private const val AT = "(?:um |gegen |ab )"

    override val words by lazy { listOf(
        // Clock times: "um 7 Uhr 30", "um halb acht", "um Viertel nach sieben", "um 19 Uhr".
        w("$AT?(\\d{1,2}) uhr (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT?halb (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]).let { if (it == 0) 12 else it }, 30) },
        w("$AT?viertel nach (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), 15) },
        w("$AT?(?:viertel vor|dreiviertel) (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]), 45) },
        w("$AT(\\d{1,2}) (?:minuten )?vor halb (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 - m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (?:minuten )?nach halb (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 + m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (?:minuten )?nach (\\d{1,2})") { m -> "at " + hm(m.groupValues[2].toInt(), m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (?:minuten )?vor (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 60 - m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (\\d{2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT?(\\d{1,2}) uhr|$AT(\\d{1,2})") { m -> "at " + hm(m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt(), 0) },
        w("(?:um |gegen )?mitternacht") { "at midnight" }, w("(?:um |gegen |zu )?mittag|(?:um )?12 uhr mittags") { "at noon" },
        w("(\\d+:\\d+) (?:morgens|früh|vormittags|am morgen|am vormittag|in der früh)", "$1 am"),
        w("(\\d+:\\d+) (?:nachmittags|abends|nachts|am nachmittag|am abend|in der nacht)", "$1 pm"),
        // Lengths of time.
        w("(?:1 )?halbe[n]? stunde") { "30 minutes" }, w("(?:1 )?viertelstunde|(?:1 )?viertel stunde") { "15 minutes" },
        w("(?:1 )?dreiviertelstunde|(?:1 )?dreiviertel stunde") { "45 minutes" },
        w("(\\d+) stunden? und (\\d+) minuten?") { m -> "${m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()} minutes" },
        w("(\\d+\\.5) stunden?") { m -> "${(m.groupValues[1].toDouble() * 60).toInt()} minutes" },
        w("für (\\d+) stunden?") { m -> "for " + hours(m.groupValues[1]) }, w("für (\\d+) minuten?", "for $1 minutes"),
        // Days.
        w("übermorgen") { "in 2 days" }, w("heute nachmittag") { "this afternoon" }, w("heute abend|heute nacht") { "tonight" },
        w("heute morgen|heute früh|heute vormittag") { "this morning" }, w("heute") { "today" },
        w("morgen früh|morgen vormittag|morgen morgen") { "tomorrow morning" }, w("morgen abend") { "tomorrow evening" },
        w("morgen nachmittag") { "tomorrow afternoon" }, w("morgen") { "tomorrow" }, w("gestern") { "yesterday" },
        w("morgens|vormittags|am vormittag|früh") { "morning" }, w("abends|am abend") { "evening" }, w("nachmittags|am nachmittag") { "afternoon" },
        w("(?:an )?(?:wochentagen|werktagen)|werktags|(?:jeden|an jedem) werktag|montags bis freitags") { "every weekday" },
        w("jeden tag|täglich") { "every day" },
        w("jeden ($dayRx)") { m -> "every " + days.getValue(m.groupValues[1]) },
        w("(?:die |in der )?nächste[n]? woche|kommende woche") { "next week" }, w("diese woche") { "this week" },
        w("(?:am |dieses |übers )?wochenende") { "this weekend" }, w("(?:im )?nächsten monat") { "next month" },
        w("(?:am )?(?:nächsten|kommenden) ($dayRx)") { m -> "next " + days.getValue(m.groupValues[1]) },
        w("(?:am )?($dayRx)(?: ?(abend|morgen|früh|nachmittag))?") { m ->
            "on " + days.getValue(m.groupValues[1]) + when (m.groupValues[2]) { "abend" -> " evening"; "morgen", "früh" -> " morning"; "nachmittag" -> " afternoon"; else -> "" } },
        w("(?:am |den )?(\\d{1,2}) ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("am (\\d{1,2})") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("stunden?", "hours"), w("minuten?", "minutes"), w("sekunden?", "seconds"), w("tagen?|tage", "days"), w("wochen?", "weeks"),
        // Places for place reminders.
        w("wenn ich (?:nach hause komme|zu hause bin|zuhause bin|heimkomme|zu hause ankomme|nach hause gehe)") { "when i get home" },
        w("wenn ich (?:das haus verlasse|von zu hause losgehe|aus dem haus gehe|von zuhause losgehe)") { "when i leave home" },
        w("wenn ich (?:zur arbeit komme|bei der arbeit bin|auf der arbeit bin|im büro bin|ins büro komme|bei der arbeit ankomme)") { "when i get to work" },
        w("wenn ich (?:die arbeit verlasse|von der arbeit losgehe|feierabend mache|aus dem büro gehe|das büro verlasse)") { "when i leave work" },
        w("wenn ich (?:zur |zum |in die |in den |ins |bei der |beim |im |in der |an der |am |an die )($kindRx)(?: gehe| bin| komme| fahre| vorbeikomme| vorbeigehe)?") { m ->
            "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+(?:\\.\\d+)?) ?(?:%|prozent)", "$1%"), w("auf (\\d+(?:\\.\\d+)?%)", "to $1"),
        w("(?:auf )?(?:maximum|maximal|das maximum|volle lautstärke|ganz laut)") { "max" }, w("(?:auf )?(?:minimum|minimal|das minimum)") { "min" },
    ) }

    override val places = mapOf(
        "london" to "london", "paris" to "paris", "berlin" to "berlin", "moskau" to "moscow", "peking" to "beijing", "new york" to "new york",
        "lissabon" to "lisbon", "warschau" to "warsaw", "brüssel" to "brussels", "genf" to "geneva", "wien" to "vienna", "kairo" to "cairo",
        "athen" to "athens", "kopenhagen" to "copenhagen", "edinburgh" to "edinburgh", "münchen" to "munich", "köln" to "cologne",
        "nürnberg" to "nuremberg", "hannover" to "hanover", "zürich" to "zurich", "rom" to "rome", "mailand" to "milan", "venedig" to "venice",
        "florenz" to "florence", "neapel" to "naples", "turin" to "turin", "genua" to "genoa", "sevilla" to "seville", "prag" to "prague",
        "tokio" to "tokyo", "tokyo" to "tokyo", "kapstadt" to "cape town", "mexiko stadt" to "mexico city", "jerusalem" to "jerusalem",
        "vereinigte staaten" to "united states", "usa" to "united states", "amerika" to "united states", "großbritannien" to "united kingdom",
        "vereinigtes königreich" to "united kingdom", "england" to "england", "schottland" to "scotland", "irland" to "ireland",
        "deutschland" to "germany", "spanien" to "spain", "frankreich" to "france", "italien" to "italy", "schweiz" to "switzerland",
        "österreich" to "austria", "niederlande" to "netherlands", "holland" to "netherlands", "belgien" to "belgium", "griechenland" to "greece",
        "japan" to "japan", "indien" to "india", "australien" to "australia", "neuseeland" to "new zealand", "kanada" to "canada",
        "brasilien" to "brazil", "mexiko" to "mexico", "russland" to "russia", "ägypten" to "egypt", "marokko" to "morocco", "türkei" to "turkey",
        "polen" to "poland", "schweden" to "sweden", "norwegen" to "norway", "dänemark" to "denmark", "finnland" to "finland",
        "kalifornien" to "california", "sizilien" to "sicily", "sardinien" to "sardinia", "mallorca" to "majorca", "korsika" to "corsica",
    )

    override val placeKinds = mapOf(
        "apotheke" to "pharmacy", "bäckerei" to "bakery", "bäcker" to "bakery", "tankstelle" to "petrol station", "supermarkt" to "supermarket",
        "kiosk" to "convenience store", "späti" to "convenience store", "café" to "cafe", "cafe" to "cafe", "restaurant" to "restaurant",
        "krankenhaus" to "hospital", "klinik" to "hospital", "bank" to "bank", "geldautomat" to "atm", "bankautomat" to "atm",
        "bahnhof" to "train station", "parkplatz" to "car park", "parkhaus" to "car park", "post" to "post office", "postamt" to "post office",
        "postfiliale" to "post office", "hotel" to "hotel", "kneipe" to "pub", "bar" to "pub", "pub" to "pub", "buchhandlung" to "bookshop",
        "bibliothek" to "library", "bücherei" to "library", "kino" to "cinema", "museum" to "museum", "park" to "park", "strand" to "beach",
        "schule" to "school", "kirche" to "church", "pizzeria" to "pizzeria", "toilette" to "toilets", "öffentliche toilette" to "toilets",
        "fitnessstudio" to "gym", "metzgerei" to "butcher", "metzger" to "butcher", "blumenladen" to "florist", "baumarkt" to "hardware store",
        "einkaufszentrum" to "shopping mall", "flughafen" to "airport", "waschsalon" to "laundry", "arzt" to "doctors", "zahnarzt" to "dentist",
        "tierarzt" to "vet", "polizei" to "police", "rathaus" to "town hall", "markt" to "marketplace", "laden" to "shop", "geschäft" to "shop",
        "drogerie" to "chemist",
    )

    private val articles = "(?:der |die |das |den |dem |des |ein |eine |einen |einem |einer |meine |meinen |meinem |mein |nächste |nächsten |nächster |nächstes )*"
    private fun kind(s: String) = placeKind(s.trim().replace(Regex("^$articles"), ""))

    private val settings = linkedMapOf(
        "(?:das )?wlan|(?:das )?wi ?fi|(?:das )?wifi" to "wifi", "(?:das )?bluetooth" to "bluetooth",
        "(?:die )?taschenlampe|(?:die )?handylampe|(?:das )?handylicht|(?:das )?blitzlicht|(?:den )?blitz" to "flashlight",
        "(?:den )?flugmodus|(?:den )?flugzeugmodus" to "airplane mode",
        "(?:die )?mobilen daten|(?:die )?mobile daten|(?:die )?datenverbindung|(?:das )?mobile internet|(?:die )?daten" to "mobile data",
        "(?:den )?standort|(?:das )?gps|(?:die )?standortdienste|(?:die )?ortung" to "location",
        "(?:den )?hotspot|(?:das )?tethering|(?:den )?mobilen hotspot" to "hotspot",
        "(?:den )?dunkelmodus|(?:das )?dunkle design|(?:den )?dark mode|(?:den )?nachtmodus" to "dark mode",
        "(?:den )?energiesparmodus|(?:den )?stromsparmodus|(?:den )?akkusparmodus|(?:den )?batteriesparmodus" to "battery saver",
        "(?:die )?automatische drehung|(?:das )?automatische drehen|(?:die )?bildschirmdrehung|(?:die )?autorotation|(?:das )?drehen" to "auto rotate",
        "(?:das )?nfc" to "nfc", "(?:die )?automatische helligkeit|(?:die )?adaptive helligkeit" to "adaptive brightness",
        "(?:den )?nicht stören modus|(?:das )?nicht stören|(?:das )?bitte nicht stören" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})(?:im|in der|in dem|in meinem|in meiner) (?:wohnzimmer|schlafzimmer|kinderzimmer|arbeitszimmer|esszimmer|badezimmer|bad|küche|flur|keller|dachboden|garage|büro|kühlschrank|gefrierschrank|garten|haus|wohnung)(?!\\p{L})|(?<!\\p{L})drinnen(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest.replace(Regex("(?<!\\p{L})(?:draußen|aus|so|denn|eigentlich)(?!\\p{L})"), " ")) + " "
        var place = ""
        Regex(" (?:in|im|für|bei|nach) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the |\\d)((?:der |die |den |dem )?[^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim().replace(Regex("^(?:der|die|den|dem) "), "")
            place = when (p) { "hause", "zuhause", "zu hause" -> "home"; "arbeit", "büro" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " zu fuß" to " walking", " mit dem (?:fahrrad|rad)| per rad" to " by bike", " mit dem (?:auto|wagen)" to " by car",
            " mit (?:den )?öffis| mit (?:den )?öffentlichen(?: verkehrsmitteln)?| mit dem (?:zug|bus)| mit der (?:bahn|u bahn|s bahn|straßenbahn|tram)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String {
        val t = d.trim().replace(Regex("^(?:nach|zur|zum|zu|ins|in die|in den) "), "")
        return when (t) {
            "hause", "haus", "zuhause", "heim", "mir nach hause" -> "home"
            "arbeit", "der arbeit", "büro", "dem büro", "das büro", "job" -> "work"
            else -> asSaid(t)
        }
    }

    private fun message(rest: String): String {
        var who = rest; var app = ""; var body = ""
        Regex(" (?:und sag(?:e)?(?: ihm| ihr)?(?: dass)?|mit dem text|mit der nachricht|dass) (.+)$").find(who)?.let { m ->
            body = m.groupValues[1]; who = who.substring(0, m.range.first)
        }
        Regex(" (?:auf|über|per|mit|bei|via|in) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        who = who.replace(Regex("^(?:an |zu )"), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "prozent von|prozent aus|% von" to "percent of", "prozent" to "percent", "plus" to "plus", "minus|weniger" to "minus",
        "multipliziert mit|mal|x" to "times", "geteilt durch|dividiert durch|durch" to "divided by", "hoch 2|zum quadrat|im quadrat" to "squared",
        "hoch 3" to "cubed", "die quadratwurzel aus|die quadratwurzel von|quadratwurzel aus|quadratwurzel von|die wurzel aus|wurzel aus|wurzel von" to "square root of",
        "hoch" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s), "komma|punkt", "und ein halb|und einhalb", "und ein viertel").replace(Regex("^(?:der|die|das) "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val unitNames = mapOf(
        "kilometern|kilometer|km" to "kilometres", "metern|meter" to "metres", "zentimetern|zentimeter|cm" to "centimetres",
        "millimetern|millimeter|mm" to "millimetres", "meilen|meile" to "miles", "fuß" to "feet", "zoll" to "inches", "yards|yard" to "yards",
        "kilogramm|kilos|kilo|kg" to "kilograms", "gramm" to "grams", "pfund" to "pounds", "unzen|unze" to "ounces", "litern|liter" to "litres",
        "millilitern|milliliter|ml" to "millilitres", "zentilitern|zentiliter|cl" to "centilitres", "tassen|tasse" to "cups",
        "esslöffeln|esslöffel" to "tablespoons", "teelöffeln|teelöffel" to "teaspoons", "gallonen|gallone" to "gallons",
        "grad celsius|celsius|grad" to "celsius", "grad fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin",
        "euro" to "euros", "dollars|dollar" to "dollars", "britische pfund|pfund sterling" to "pounds", "yen" to "yen", "schweizer franken|franken" to "swiss francs",
        "stunden|stunde" to "hours", "minuten|minute" to "minutes", "sekunden|sekunde" to "seconds", "tagen|tage|tag" to "days", "wochen|woche" to "weeks",
        "kilometer pro stunde|stundenkilometer|kilometern pro stunde|km h" to "kilometres per hour", "meilen pro stunde" to "miles per hour",
        "hektar" to "hectares", "quadratmetern|quadratmeter" to "square metres",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s), "komma|punkt", "und ein halb|und einhalb", "und ein viertel") + " "
        t = t.replace(Regex(" (?:einem|einer|einen|eine|ein) "), " 1 ")
        unitNames.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    /** "sieben Uhr" → "um sieben Uhr": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:auf|für|gegen) "), "um ")
        return slot(if (Regex("^(?:um |gegen |morgen|heute|übermorgen|in |am |jeden |an |werktags|täglich|nächsten|halb|viertel|dreiviertel|$dayRx)").containsMatchIn(t)) t else "um $t")
    }

    /** Infinitives a request can end with, as the command that starts with them (and the particle that ends it). */
    private val infinitives = mapOf(
        "stellen" to ("stell" to ""), "einstellen" to ("stell" to " ein"), "setzen" to ("setz" to ""), "starten" to ("starte" to ""),
        "machen" to ("mach" to ""), "anmachen" to ("mach" to " an"), "ausmachen" to ("mach" to " aus"), "einschalten" to ("schalte" to " ein"),
        "anschalten" to ("schalte" to " an"), "ausschalten" to ("schalte" to " aus"), "abschalten" to ("schalte" to " ab"),
        "aktivieren" to ("aktiviere" to ""), "deaktivieren" to ("deaktiviere" to ""), "spielen" to ("spiel" to ""), "abspielen" to ("spiel" to ""),
        "öffnen" to ("öffne" to ""), "anrufen" to ("ruf" to " an"), "schreiben" to ("schreib" to ""), "schicken" to ("schick" to ""),
        "senden" to ("sende" to ""), "zeigen" to ("zeig" to ""), "anzeigen" to ("zeig" to ""), "vorlesen" to ("lies" to " vor"), "lesen" to ("lies" to ""),
        "löschen" to ("lösch" to ""), "suchen" to ("such" to ""), "googeln" to ("google" to ""), "wecken" to ("weck" to ""),
        "erinnern" to ("erinnere" to ""), "eintragen" to ("trag" to " ein"), "hinzufügen" to ("füg" to " hinzu"), "notieren" to ("notiere" to ""),
        "aufnehmen" to ("nimm" to " auf"), "sperren" to ("sperre" to ""), "werfen" to ("wirf" to ""), "würfeln" to ("würfle" to ""),
        "navigieren" to ("navigiere" to ""), "bringen" to ("bring" to ""), "erhöhen" to ("erhöhe" to ""), "verringern" to ("verringere" to ""),
        "pausieren" to ("pausiere" to ""), "anhalten" to ("halte" to " an"), "überspringen" to ("überspring" to ""), "umrechnen" to ("rechne" to " um"),
        "berechnen" to ("berechne" to ""), "ausrechnen" to ("rechne" to " aus"), "finden" to ("finde" to ""), "nennen" to ("nenn" to ""),
        "sagen" to ("sag" to ""), "stummschalten" to ("schalte" to " stumm"), "wiederholen" to ("wiederhole" to ""), "fortsetzen" to ("setz" to " fort"),
        "beenden" to ("beende" to ""), "abbrechen" to ("brich" to " ab"), "erstellen" to ("erstelle" to ""), "anlegen" to ("leg" to " an"),
        "planen" to ("plane" to ""), "drehen" to ("dreh" to ""), "leiser machen" to ("mach" to " leiser"), "lauter machen" to ("mach" to " lauter"),
    )

    /** "einen Timer auf fünf Minuten stellen" → "stell einen Timer auf fünf Minuten". */
    override fun reorder(clause: String): String {
        val m = Regex("^(.+) (\\p{L}+)$").find(clause) ?: return clause
        val (imp, particle) = infinitives[m.groupValues[2]] ?: return clause
        return "$imp ${m.groupValues[1]}$particle"
    }

    private const val V = "(?:e)?"
    private const val ME = "(?: mir| uns)?"

    override val holidayNames = mapOf(
        "heiligabend|heiliger abend" to "christmas eve",
        "weihnachten|erster weihnachtstag" to "christmas",
        "zweiter weihnachtstag|stephanstag" to "boxing day",
        "silvester" to "new year's eve",
        "neujahr|neujahrstag" to "new year's day",
        "halloween" to "halloween",
        "valentinstag" to "valentine's day",
        "ostern|ostersonntag" to "easter",
        "karfreitag" to "good friday",
        "ostermontag" to "easter monday",
        "muttertag" to "mother's day",
        "thanksgiving" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("englisch" to "english", "englische" to "english", "deutsch" to "german", "deutsche" to "german", "französisch" to "french", "französische" to "french", "spanisch" to "spanish", "spanische" to "spanish", "italienisch" to "italian", "italienische" to "italian", "portugiesisch" to "portuguese", "niederländisch" to "dutch", "holländisch" to "dutch", "schwedisch" to "swedish", "norwegisch" to "norwegian", "dänisch" to "danish", "finnisch" to "finnish", "polnisch" to "polish", "russisch" to "russian", "ukrainisch" to "ukrainian", "tschechisch" to "czech", "ungarisch" to "hungarian", "japanisch" to "japanese", "chinesisch" to "chinese", "koreanisch" to "korean", "arabisch" to "arabic", "griechisch" to "greek", "türkisch" to "turkish", "latein" to "latin")

    private val HOMES = setOf("hause", "haus", "heim", "zu hause", "nach hause")

    override val rules by lazy { listOf(
        r("abbrechen|vergiss es|egal|nichts|schon gut|nein danke|ruhe|sei still|tschüss|auf wiedersehen|das wars|das war's|das ist alles|nichts weiter|lass gut sein", "never mind"),
        r("stopp|stop|halt|hör auf|aufhören", "stop"),

        // Taxis and ride apps.
        r("(?:ruf$V|bestell$V|hol$V|besorg$V|buch$V|organisier$V)(?: mir| uns)? (?:ein(?:en)? )?(taxi|uber|lyft|waymo|bolt|fahrdienst)(?: (?:zu[mr]?|nach|bis zu[mr]?|zu der|zu dem) (.+?))?(?: an)?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:ich|wir) (?:brauche|brauchen|möchte|möchten|will|wollen|hätte gern|hätten gern) (?:ein(?:en)? )?(taxi|uber|lyft|waymo|bolt|fahrt|mitfahrgelegenheit)(?: (?:zu[mr]?|nach|bis zu[mr]?) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:bring$V|fahr$V) (?:mich|uns) mit (?:dem |einem )?(taxi|uber|lyft|waymo|bolt) (?:zu[mr]?|nach) (.+)") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:stell|setz|start|mach|erstell|aktivier|programmier)$V$ME(?: einen| den| ein)? (?:timer|countdown|kurzzeitwecker|eieruhr)(?: (?:auf|für|von|über|mit) | )(.+?)(?: für (?:die|den|das|meine|meinen|mein) (.+?))?(?: ein| an)?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:timer|countdown)(?: (?:auf|für|von) | )(.+?)(?: für (?:die|den|das|meine|meinen|mein) (.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(.+?) timer(?: für (?:die|den|das) (.+))?") { m -> if (!startsWithAmount(m.g(1))) null else "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:stell|setz|start|mach|erstell)$V$ME(?: einen)? (?:timer|countdown)", "set a timer"),
        r("(?:lösch|stopp|beend|entfern|stell|schalt|mach|brich)$V(?: den| die| alle| meinen| meine)? (?:timer|countdown)(?: ab| aus| weg)?") { m ->
            if (m.value.contains("alle")) "cancel all timers" else "cancel the timer" },
        r("(?:timer|countdown) (?:abbrechen|löschen|stoppen|beenden|aus)", "cancel the timer"),
        r("(?:zeig$V$ME)(?: meine| die| alle)? timer|meine timer|wie lange (?:noch|läuft der timer noch|dauert der timer noch)|wie viel zeit (?:ist|bleibt) (?:noch )?(?:übrig)?", "show my timers"),

        // Alarms.
        r("(?:weck$V|wecke) (?:mich|uns) (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("(?:stell|setz|mach|erstell|aktivier)$V$ME(?: einen| den| meinen)? wecker (.+?)(?: ein)?") { m -> "set an alarm " + at(m.g(1)) },
        r("wecker (?!aus|ab|löschen|stoppen)(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:stell|setz|mach|erstell)$V$ME(?: einen)? wecker", "set an alarm"),
        r("(?:lösch|deaktivier|entfern|stell|schalt|mach)$V(?: den| die| alle| meinen| meine)? wecker(?: (?:für|um|von) (.+?))?(?: ab| aus| weg)?") { m ->
            when {
                m.value.contains("alle") -> "cancel all alarms"
                m.g(1).isNotBlank() -> "cancel my alarm " + at(m.g(1).trim())
                else -> "cancel my next alarm"
            }
        },
        r("(?:zeig$V$ME)(?: meine| die| alle)? wecker|welche wecker (?:habe ich|sind gestellt)|meine wecker", "show my alarms"),
        r("schlummern|schlummerfunktion|snooze|noch (?:5|10|fünf|zehn) minuten(?: bitte)?", "snooze"),

        // Reminders.
        r("(?:was sind|zeig$V$ME|lies$ME|welche)(?: meine| die)? erinnerungen(?: habe ich)?(.*)|meine erinnerungen(.*)|habe ich (?:irgendwelche |noch )?erinnerungen(.*)", "what are my reminders"),
        r("(?:erinner$V|erinnere) (?:mich|uns)(?: daran)? (.+)") { m -> remind(m.g(1)) },
        r("(?:erstell|setz|mach|leg)$V$ME(?: eine)? erinnerung(?: (?:für|an|dass|daran) | )(.+?)(?: an)?") { m -> remind(m.g(1)) },
        r("(?:erstell|setz|mach|neue)$V(?: eine)? erinnerung", "set a reminder"),

        // Calendar.
        r("(?:wann|was) ist (?:mein|meine) (?:nächster|nächste|nächstes) (?:termin|besprechung|meeting|treffen|ereignis|veranstaltung)(.*?)(?: mit (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("wo (?:ist|findet) (?:mein|meine) (?:nächster|nächste|nächstes) (?:termin|besprechung|meeting|treffen)(.*?)(?: statt)?", "where is my next meeting $1"),
        r("was (?:steht|habe ich|hab ich|ist|liegt)(.*?)(?: (?:im|in meinem) kalender| an| auf dem plan| vor| los| geplant)(.*)|(?:mein kalender|meine termine|mein terminkalender)(?: (?:für|von))?(.*)") { m ->
            val r = slot((m.g(1) + " " + m.g(2) + " " + m.g(3)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("habe ich(.*?) (?:etwas|was|termine|einen termin|besprechungen|meetings|irgendwas)(.*?)(?: vor| geplant)?") { m -> "do i have anything ${slot(m.g(1) + " " + m.g(2))}".trim() },
        r("(?:trag|schreib|setz)$V$ME(?: einen| eine| ein)? (.+?) (?:in|im) (?:meinen |meinem |den |dem )?(?:kalender|terminkalender)(?: ein)?(.*)", "add $1 to my calendar $2"),
        r("(?:füg|nimm)$V(?: einen| eine| ein)? (.+?) (?:zu meinem|zum|in meinen|in den) (?:kalender|terminkalender)(?: hinzu| auf)?(.*)", "add $1 to my calendar $2"),
        r("(?:erstell|plan|vereinbar|mach|leg|neuer|neue|neues)$V(?: einen| eine| ein)? (termin|besprechung|meeting|treffen)(.*?)(?: an)?") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:zeig$V|öffne)$ME(?: meinen| den)? (?:kalender|terminkalender)(.*)", "show my calendar $1"),

        // Music.
        r("pause|pausier$V(?: die musik| die wiedergabe)?|musik (?:pausieren|anhalten|stoppen|aus)|halt$V die musik an|stopp$V die musik|mach die musik aus", "pause"),
        r("weiter(?:spielen| abspielen)?|fortsetzen|setz$V (?:die musik|die wiedergabe) fort|musik weiter|spiel$V weiter|mach weiter|play", "resume"),
        r("nächste[sr]? (?:lied|song|titel|track|stück)|nächste[rs]?|überspring$V(?: das lied| den song| den titel| das)?|überspringen|skip|weiter zum nächsten(?: lied| song)?", "next song"),
        r("vorherige[sr]? (?:lied|song|titel|track|stück)|vorherige[rs]?|zurück|das letzte lied|ein lied zurück", "previous song"),
        // "What song is this?": the song recognition app.
        r("(?:welches|was für ein) (?:lied|song|stück) (?:ist das|läuft da|läuft gerade|ist das hier)|was (?:läuft|spielt) (?:da|hier) für (?:ein lied|musik)|wie heißt (?:dieses lied|der song|das lied)|wer singt (?:das|dieses lied)|erkenne (?:dieses lied|den song)", "what song is this"),
        r("(?:spiel$V)(?: das lied| den song| den titel| das)? (?:nochmal|noch einmal|von vorne|nochmal von vorne)|wiederhol$V (?:das lied|den song)|nochmal von vorne", "play this song again"),
        // Podcasts go to the podcast app: "spiel meinen Podcast", "spiel die neueste Folge von Radiolab", "spiel den Radiolab Podcast".
        r("(?:spiel$V|mach$V|setz$V)$ME(?: meinen| meine| einen| den| die)? podcasts?(?: (?:auf|mit|über|bei) ($apps))?(?: an| fort| weiter)?") { m -> "play my podcast" + on(m.g(1)) },
        r("(?:spiel$V)$ME(?: die| den| eine| meine)?(?: neueste| letzte| neue| aktuelle)? (?:folge|episode|podcast) (?:von |vom |des )?(?:podcast )?(.+?)(?: (?:auf|mit|über|bei) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:spiel$V)$ME(?: den| meinen)? (.+?) podcast(?: (?:auf|mit|über|bei) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:spiel$V|mach$V|leg)$ME(?: etwas| ein bisschen| ein wenig| ein paar| irgendwelche)? (?:musik|lieder|songs)(?: (?:auf|mit|über|bei|von) ($apps))?(?: an| auf)?") { m -> "play music" + on(m.g(1)) },
        r("(?:spiel$V)$ME(?: meine| die)? playlist (.+?)(?: (?:auf|mit|über|bei) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:spiel$V)$ME(?: meine| die)? (.+?) playlist(?: (?:auf|mit|über|bei) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:spiel$V)$ME(?: das)? album (.+?)(?: von (?:den |der |die )?(.+?))?(?: (?:auf|mit|über|bei) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:spiel$V)$ME (?:das lied|den song|den titel|das stück) (.+?)(?: von (?:den |der |die )?(.+?))?(?: (?:auf|mit|über|bei) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:spiel$V)$ME(?: etwas von| was von| musik von| lieder von| songs von)? (.+?) (?:auf|mit|über|bei) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:spiel$V)$ME (?:etwas|was|musik|lieder|songs) von (?:den |der |die )?(.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:spiel$V)$ME (.+?) von (?:den |der |die )?(.+)") { m -> "play ${asSaid(m.g(1))} by ${asSaid(m.g(2))}" },
        r("(?:spiel$V|hör$V)$ME (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:mach|schalt)$V(?: das)? radio (.+?) an|(?:spiel$V)(?: den)? radiosender (.+)") { m -> "play ${asSaid(m.g(1) + m.g(2))} radio" },

        // Volume.
        r("(?:mach$V |dreh$V )?(?:es |die musik |den ton )?lauter(.*)|(?:erhöh$V|erhöhe) (?:die )?lautstärke(.*)|lautstärke (?:hoch|rauf|erhöhen|lauter)(.*)", "turn up the volume $1$2$3"),
        r("(?:mach$V |dreh$V )?(?:es |die musik |den ton )?leiser(.*)|(?:verringer$V|reduzier$V|senk$V) (?:die )?lautstärke(.*)|lautstärke (?:runter|niedriger|leiser|verringern)(.*)", "turn down the volume $1$2$3"),
        r("(?:stell|setz|dreh)$V (?:die )?lautstärke (?:auf|zu) (.+)|lautstärke (?:auf )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("stumm|stummschalten|(?:schalt$V|mach$V) (?:das handy |das telefon |den ton |es )?stumm|ton aus|mute|ton weg", "mute"),
        r("ton an|ton wieder an|stummschaltung aufheben|stumm aus|(?:mach$V|schalt$V) den ton wieder an", "unmute"),

        // Silent mode.
        r("(?:schalt$V|stell$V|mach$V) (?:das handy|das telefon|es) (?:auf|in den) lautlos(?:modus)?|lautlos(?:modus)?(?: an| ein| aktivieren)?|(?:das handy|das telefon) (?:auf )?lautlos", "put the phone on silent"),
        r("(?:schalt$V|stell$V|mach$V) (?:das handy|das telefon|es) (?:auf|in den) (?:vibration|vibrationsmodus|vibrieren)|vibration(?:smodus)?(?: an| ein)?|(?:das handy|das telefon) (?:auf )?vibration|vibrieren", "put the phone on vibrate"),
        r("klingelton (?:wieder )?an|(?:schalt$V|mach$V) den klingelton (?:wieder )?an|lautlos(?:modus)? aus|normaler modus|klingeln wieder an", "turn the ringer on"),

        // Brightness.
        r("(?:mach$V )?(?:den bildschirm |das display )?heller(.*)|(?:erhöh$V|erhöhe) (?:die )?helligkeit(.*)|helligkeit (?:hoch|rauf|erhöhen)(.*)", "turn up the brightness $1$2$3"),
        r("(?:mach$V )?(?:den bildschirm |das display )?dunkler(.*)|(?:verringer$V|reduzier$V|senk$V) (?:die )?helligkeit(.*)|helligkeit (?:runter|niedriger|verringern)(.*)", "turn down the brightness $1$2$3"),
        r("(?:stell|setz)$V (?:die )?helligkeit (?:auf|zu) (.+)|helligkeit (?:auf )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:schalt|mach|stell|dreh)$V$ME ($settingRx) (?:an|ein)|(?:aktivier$V|aktiviere|öffne) ($settingRx)|($settingRx) (?:an|ein|einschalten|anschalten|anmachen|aktivieren)") { m ->
            "turn on " + setting(m.g(1) + m.g(2) + m.g(3)) },
        r("(?:schalt|mach|stell|dreh)$V$ME ($settingRx) (?:aus|ab)|(?:deaktivier$V|deaktiviere) ($settingRx)|($settingRx) (?:aus|ab|ausschalten|abschalten|ausmachen|deaktivieren)") { m ->
            "turn off " + setting(m.g(1) + m.g(2) + m.g(3)) },

        // Camera and screen.
        r("(?:mach$V|nimm|schieß$V)$ME(?: ein| mal ein)? selfie(.*)", "take a selfie $1"),
        r("(?:mach$V|nimm|schieß$V)$ME(?: ein| mal ein)? (?:foto|bild)(.*)", "take a photo $1"),
        r("(?:nimm|nehm$V)(?: ein)? video auf(.*)|(?:video aufnehmen|filme|film)(.*)|(?:start$V|mach$V)(?: eine)? videoaufnahme(.*)", "record a video $1$2$3"),
        r("(?:öffne|start$V)(?: die)? kamera|kamera (?:öffnen|starten|an)", "open the camera"),
        r("(?:mach$V|erstell$V|nimm)(?: einen| ein)? (?:screenshot|bildschirmfoto)(?: auf)?|screenshot|bildschirmfoto", "take a screenshot"),
        r("sperr$V(?: das handy| das telefon| den bildschirm)?|(?:bildschirm|handy|telefon) sperren", "lock the screen"),
        r("wo ist mein (?:handy|telefon)|finde?$V? mein (?:handy|telefon)|ich finde mein (?:handy|telefon) nicht|lass mein (?:handy|telefon) klingeln|(?:handy|telefon) finden", "find my phone"),

        // Time and date.
        r("(?:wie spät ist es|wie viel uhr ist es|wie spät|wieviel uhr ist es|wie spät es ist|die uhrzeit|uhrzeit)(?: (?:gerade|jetzt))?(?: (?:in|auf) (.+?))?(?: (?:gerade|jetzt))?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1).replace(Regex("^(?:der|den|dem|die) "), "")) else "" },
        r("(?:welcher tag ist|welches datum ist|welchen tag haben wir|welches datum haben wir|der wievielte ist|den wievielten haben wir|was für ein tag ist|welcher tag war)(?: (?:es|heute|morgen|gestern|übermorgen))?(?: (?:in|auf) (.+?))?(?: (heute|morgen|gestern|übermorgen))?|(?:das )?datum(?: heute)?") { m ->
            val v = m.value
            when {
                m.g(1).isNotEmpty() -> "what day is it in " + place(m.g(1))
                v.contains("gestern") -> "what day was yesterday"
                Regex("(?<!über)morgen").containsMatchIn(v) -> "what's the date tomorrow"
                v.contains("übermorgen") -> "what's the date in 2 days"
                else -> "what's the date"
            } },

        // Chance.
        r("kopf oder zahl|(?:wirf|werf$V) (?:eine )?münze|münze werfen|münzwurf", "flip a coin"),
        r("(?:würfl$V|würfel$V|wirf|werf$V)(?: einen| den| die| (\\d+|zwei|drei|vier|fünf|sechs))?(?: würfel)?(?: mit (\\d+) seiten)?|würfeln") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:nenn|gib|sag|wähl)$V$ME (?:eine )?(?:zufällige )?(?:zufallszahl|zahl)(?: (?:zwischen|von))? (.+?) (?:und|bis) (.+)") { m -> "pick a number between ${numbers(m.g(1))} and ${numbers(m.g(2))}" },

        // Conversions and sums.
        r("(?:rechne|konvertier$V|wandl$V|wandle) (.+?) in (.+?)(?: um)?") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("wie viele? (.+?) (?:sind|gibt es|passen|hat|haben) in (?:einem |einer |einen |eine |ein )?(.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2))}" },
        r("wie viele? (.+?) (?:sind|ergeben|machen|entsprechen) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("(?:wie viel|was) (?:sind|ist|ergeben|machen) (.+?) in (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:wie viel (?:ist|sind|macht|ergibt)|was (?:ist|sind|ergibt|macht)|rechne|berechne|rechne aus) (.+)") { m -> if (!startsWithAmount(m.g(1)) && !m.g(1).contains("wurzel")) null else "what is ${calcEn(m.g(1))}" },
        r("(.+?) in (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },

        // Weather.
        r("(?:regnet es|gibt es regen|soll es regnen|kommt regen|regen)(.*)|(?:wird|soll) es(.*?) regnen") { m -> weather("will it rain", m.g(1) + " " + m.g(2)) },
        r("(?:schneit es|gibt es schnee|soll es schneien|schnee)(.*)|(?:wird|soll) es(.*?) schneien") { m -> weather("will it snow", m.g(1) + " " + m.g(2)) },
        r("(?:wird|ist) es(.*?) (?:heiß|warm)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:wird|ist) es(.*?) kalt") { m -> weather("will it be cold", m.g(1)) },
        r("(?:wie warm|wie kalt|wie viel grad|wie viele grad|welche temperatur|was ist die temperatur|temperatur)(?: (?:ist es|wird es|hat es|haben wir|ist|wird|hat))?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("wie (?:ist|wird|war)(.*?) das wetter(.*)|wie sieht das wetter(.*?)(?: aus)?|(?:das )?(?:wetter|wetterbericht|wettervorhersage)(.*)") { m ->
            weather("what's the weather", listOf(m.g(1), m.g(2), m.g(3), m.g(4)).joinToString(" ")) },

        // Messages, calls, notifications.
        r("(?:lies|les$V)$ME(?: meine| die)? (?:neuen |letzten |ungelesenen )?(nachrichten|benachrichtigungen|e mails|emails|mails|sms)(?: (?:von|aus) (.+?))?(?: (?:auf|in|bei) (.+?))?(?: vor)?") { m ->
            val kind = when (m.g(1)) { "nachrichten", "sms" -> "messages"; "benachrichtigungen" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:habe ich|hab ich|hast du|gibt es)(?: irgendwelche)? (?:neue )?(nachrichten|benachrichtigungen|e mails|mails)(?: (?:von|auf|in) (.+))?") { m ->
            "read my " + (if (m.g(1) == "nachrichten") "messages" else if (m.g(1) == "benachrichtigungen") "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:schreib|schick|send)$V(?: eine)? (?:e mail|email|mail) (?:an )?(.+?)(?: (?:mit dem betreff|betreff|wegen|über) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:schreib|schick|send)$V(?: eine| einen)? (?:nachricht|sms|whatsapp|kurznachricht|text) an (.+)") { m -> message(m.g(1)) },
        r("(?:schreib|schick|send)$V (.+?) eine? (whatsapp|signal|telegram|sms|nachricht|kurznachricht)(?: nachricht)?(?: (?:mit dem text|dass|und sag(?:e)?(?: ihm| ihr)?(?: dass)?) (.+)| (.+))?") { m ->
            val app = m.g(2).takeIf { it in setOf("whatsapp", "signal", "telegram", "sms") }?.let { "$it " } ?: ""
            val body = m.g(3) + m.g(4)
            "send a ${app}message to ${asSaid(m.g(1))}" + if (body.isNotEmpty()) " saying ${asSaid(body)}" else "" },
        r("(?:schreib|schick|send)$V (?!eine? )(.+?) (?:dass|mit dem text) (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:sag|richt)$V (.+?) (?:dass|aus dass) (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:ruf$V|klingel$V) (?:bei )?(.+?) an(?: (?:über|auf|mit) (?:den )?lautsprecher)?|(?:telefonier$V mit|wähl$V|anruf bei|anrufen bei) (.+?)(?: (?:über|auf|mit) (?:den )?lautsprecher)?|(?!.*\\b(?:erinner|wenn)\\b)(.+) anrufen") { m ->
            val who = (m.g(1) + m.g(2) + m.g(3)).replace(Regex(" (?:auf dem|am) (?:handy|festnetz|mobiltelefon|arbeitstelefon)$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("lautsprecher")) " on speaker" else "" },

        r("wie viele (?:sachen|dinge|einträge|artikel|punkte) (?:stehen|sind) (?:auf|in) (?:der |meiner |unserer )?((?:\\p{L}+ )*?\\p{L}*liste(?: .+)?)") { m -> "how many items on my ${listEn(m.g(1))}" },
        // Tasks in Tasks.org: what's due.
        r("(?:was|welche aufgaben) (?:ist|sind) heute fällig|(?:welche|was sind meine) aufgaben(?: habe ich)?(?: für)? heute", "what's due today"),
        r("(?:was|welche aufgaben) (?:ist|sind) morgen fällig|(?:welche|was sind meine) aufgaben(?: habe ich)?(?: für)? morgen", "what's due tomorrow"),
        r("(?:was|welche aufgaben) (?:ist|sind) diese woche fällig|(?:welche|was sind meine) aufgaben(?: habe ich)?(?: für)? diese woche", "what's due this week"),
        r("(?:was|welche aufgaben) (?:ist|sind) überfällig", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("was steht (?:auf|in) (?:der |meiner |unserer )?((?:\\p{L}+ )*?\\p{L}*liste(?: .+)?)|lies$V(?: mir| uns)? (?:die |meine |unsere )?((?:\\p{L}+ )*?\\p{L}*liste(?: .+)?)(?: vor)?") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("was (?:muss|brauche|soll|müssen|brauchen|sollen) (?:ich|wir) (?:noch )?(?:kaufen|einkaufen|besorgen|holen)", "what do i need"),
        r("(?:entfern$V|lösch$V|nimm|nehm$V) (.+?) (?:von|aus) (?:der |meiner |unserer )?((?:\\p{L}+ )*?\\p{L}*liste(?: .+)?)(?: raus| weg| runter)?") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:hak$V|streich$V) (.+?)(?: (?:auf|von|in) (?:der |meiner |unserer )?((?:\\p{L}+ )*?\\p{L}*liste(?: .+?)??))?(?: ab| durch)?|markier$V (.+?) als (?:erledigt|gekauft)") { m ->
            val item = m.g(1) + m.g(3); if (pronoun(item)) null else "cross ${asSaid(item)} off my ${listEn(m.g(2))}" },
        // Stopwatch.
        r("(?:stopp$V|halt$V|beend$V)(?: die)? stoppuhr(?: an)?|stoppuhr (?:stoppen|anhalten|aus)", "stop the stopwatch"),
        r("wie (?:lange|viel zeit) (?:läuft|zeigt) die stoppuhr(?: schon)?|was zeigt die stoppuhr", "what's the stopwatch at"),
        r("(?:start$V|stell$V|mach$V)(?: eine| die)? stoppuhr(?: an)?|stoppuhr(?: starten| an)?", "start a stopwatch"),
        // Where I parked.
        r("(?:merk$V dir|speicher$V|notier$V) wo ich (?:geparkt habe|parke|das auto (?:abgestellt|geparkt) habe)|ich (?:habe|hab) (?:das auto |mein auto )?(?:hier )?(?:geparkt|abgestellt)|ich parke(?: jetzt)? hier", "i parked here"),
        r("ich (?:habe|hab) (?:das auto |mein auto )?(.+) (?:geparkt|abgestellt)") { m -> "i parked ${asSaid(m.g(1))}" },
        r("wo (?:habe|hab) ich (?:geparkt|das auto (?:geparkt|abgestellt|gelassen)|mein auto (?:geparkt|abgestellt|gelassen))|wo (?:steht|ist) (?:mein|das) auto|finde? mein auto", "where did i park"),
        r("(?:bring|führ|navigier$V) mich (?:zurück )?zu(?:m| meinem) auto", "take me to my car"),
        // Days until.
        r("wie viele (tage|wochen|nächte) (?:sind es |ist es )?(?:noch )?bis (?:zu |zum |zur )?(.+)") { m ->
            "how many ${if (m.g(1) == "wochen") "weeks" else if (m.g(1) == "nächte") "sleeps" else "days"} until ${dayOrHoliday(m.g(2))}" },
        r("wie lange (?:ist es |dauert es )?(?:noch )?bis (?:zu |zum |zur )?(.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("wie viele (tage|wochen) (?:ist |sind )?(?:es )?(?:seit (.+)|(.+) her)|wie lange ist (.+) her") { m ->
            "how many ${if (m.g(1) == "wochen") "weeks" else "days"} since ${dayOrHoliday(m.g(2) + m.g(3) + m.g(4))}" },
        r("(?:wann ist|wann sind|wann fällt|auf welchen tag fällt|welcher tag ist) (.+?)(?: dieses jahr| nächstes jahr)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (m.value.endsWith("nächstes jahr")) " next year" else "" } },
        // Sunrise and sunset.
        r("wann geht die sonne (?:(.+) )?auf|wann geht (.+) die sonne auf(.*)|wann ist (?:der )?sonnenaufgang(.*)|wann wird es hell(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4) + m.g(5))}" },
        r("wann geht die sonne (?:(.+) )?unter|wann geht (.+) die sonne unter(.*)|wann ist (?:der )?sonnenuntergang(.*)|wann wird es dunkel(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4) + m.g(5))}" },
        // Spelling.
        r("wie (?:schreibt|buchstabiert) man (?:das wort )?(.+)|wie wird (?:das wort )?(.+) (?:geschrieben|buchstabiert)|buchstabier$V (?:das wort )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        // Things to remember.
        r("was (?:weißt|merkst) du dir|woran erinnerst du dich|was hast du dir gemerkt|was habe ich dir gesagt", "what do you remember"),
        r("was weißt du (?:über|von) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("merk$V dir dass (.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("vergiss alles(?: was du dir gemerkt hast| was ich dir gesagt habe)?", "forget everything"),
        r("vergiss (?:dass |das mit )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("was (?:heißt|bedeutet) (.+) auf (\\p{L}+)|wie sagt man (.+) auf (\\p{L}+)|übersetz$V (.+) (?:auf|ins|in) (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("was (?:läuft|spielt) (?:gerade|jetzt|im moment)|was wird (?:gerade )?gespielt", "what's playing"),
        // Notes and lists.
        r("(?:setz|schreib|füg|pack|tu)$V (.+?) (?:auf|zu|zur|in) (?:die |meine |der |meiner |meinen |den )?(\\p{L}*liste(?: .+)?)(?: hinzu| drauf)?") { m ->
            "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2))} list" },
        r("(?:erstell|start|mach|leg)$V(?: eine)?(?: neue)? liste(?: (?:für|namens|mit dem namen|genannt))? (.+?)(?: an)?|(?:erstell|start|leg)$V(?: eine)?(?: neue)? (\\p{L}+liste)(?: an)?|neue (\\p{L}+liste)") { m ->
            "start a list called ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:mach|schreib|erstell|nimm)$V$ME(?: eine)? notiz(?: dass| :)? ?(.*)|notier$V(?: dir| mir)?(?: dass)? (.+)|notiz (.+)|merk dir(?: dass)? (.+)") { m ->
            val t = m.g(1) + m.g(2) + m.g(3) + m.g(4); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:geh$V|öffne)(?: auf| zu)?(?: die (?:seite|website|webseite))? ([a-z0-9-]+(?: punkt | ?\\. ?| )(?:com|de|at|ch|org|net|eu|io|co uk))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:punkt|\\.) ?| (?=com|de|at|ch|org|net|eu|io|co uk)"), ".").replace(" ", "") },
        r("wie lange (?:brauche ich|brauch ich|dauert es|fahre ich|braucht man|bin ich unterwegs)(?: (?:bis|nach|zur|zum|zu|ins|in die))?(.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1)); val dest = destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:navigier$V|navigation|fahr$V mich|bring$V mich|führ$V mich|route|wegbeschreibung|zeig$V mir den weg)(?: (?:nach|zur|zum|zu(?! fuß)|bis|in die|in den|ins))? (.+)|wie komme ich( zu fuß| mit dem \\p{L}+| mit der \\p{L}+| mit (?:den )?öffis)? (?:nach|zur|zum|zu|ins|in die|in den) (.+)|(?:ich will|lass uns|wir fahren) (?:nach|zur|zum|zu|ins) (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(1) + m.g(3) + m.g(4) + m.g(2))
            var avoid = ""
            Regex(" (?:ohne (autobahnen?|maut|mautstraßen|fähren?)|(?:und )?(autobahnen|mautstraßen|maut|fähren) vermeiden)").find(" $d")?.let { a ->
                val w = a.groupValues[1] + a.groupValues[2]
                avoid = " avoiding " + when { w.startsWith("maut") -> "tolls"; w.startsWith("fähr") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" über (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            if (d.isBlank()) null else "navigate to ${destination(d)}$mode$avoid$via" },
        r("wo ist (?:der |die |das )?nächste[nrs]? (.+)|(?:finde?|such$V)$ME (?:eine?n? |die |den |das )?(?:nächste[nrs]? )?(.+?) in der nähe|(?:gibt es )?(?:eine?n? )?(.+?) in der nähe") { m -> "where is the nearest ${kind(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:zeig$V)$ME (.+?) auf der karte") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:akku|batterie|akkustand|ladestand|batteriestand|akkuladung)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(kopfhörer|ohrhörer|earbuds|uhr|smartwatch|tablet|computer|laptop|auto|lautsprecher|box|controller|maus|tastatur|stift|kindle|roller|fahrrad|e bike)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + mapOf("kopfhörer" to "headphones", "ohrhörer" to "earbuds", "earbuds" to "earbuds", "uhr" to "watch", "smartwatch" to "watch",
                "tablet" to "tablet", "computer" to "computer", "laptop" to "laptop", "auto" to "car", "lautsprecher" to "speaker", "box" to "speaker",
                "controller" to "controller", "maus" to "mouse", "tastatur" to "keyboard", "stift" to "pen", "kindle" to "kindle", "roller" to "scooter",
                "fahrrad" to "bike", "e bike" to "bike").getValue(other.value)
            else if (!Regex("spar|sparen").containsMatchIn(m.value)) "battery" else null },
        r("wie (?:voll|leer) ist (?:mein |das )?(?:handy|telefon)", "battery"),

        // Videos and photos.
        r("(?:zeig$V|such$V|spiel$V)$ME videos? (?:von|über|mit|zu) (.+?)(?: (?:auf|bei) youtube)?") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:zeig$V|öffne)$ME(?: meine| die)? (?:fotos|bilder)(?: (?:von|aus|vom) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:öffne|start$V)(?: die app| die anwendung| app)?(?: den| die| das| meine| meinen| mein)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:such$V|google|finde?)(?: (?:im internet|bei google|online|im netz))?(?: nach)? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:wo|was|wann|wer|welche[rsnm]?|wie) .*(?<!\\p{L})(?:mein|meine|meinen|meinem|meiner|ich|wir|unser|unsere|mir|mich)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
