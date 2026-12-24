package app.errand.command.lang

/** Dutch commands, rewritten into the English Commander's parser understands. */
object Dutch : Language("nl") {
    private val numberValues = mapOf(
        "nul" to 0, "één" to 1, "eén" to 1, "twee" to 2, "drie" to 3, "vier" to 4, "vijf" to 5, "zes" to 6, "zeven" to 7, "acht" to 8,
        "negen" to 9, "tien" to 10, "elf" to 11, "twaalf" to 12, "dertien" to 13, "veertien" to 14, "vijftien" to 15, "zestien" to 16,
        "zeventien" to 17, "achttien" to 18, "negentien" to 19, "twintig" to 20, "dertig" to 30, "veertig" to 40, "vijftig" to 50,
        "zestig" to 60, "zeventig" to 70, "tachtig" to 80, "negentig" to 90,
    )
    private val units = "een|één|twee|drie|vier|vijf|zes|zeven|acht|negen"
    private val tens = "twintig|dertig|veertig|vijftig|zestig|zeventig|tachtig|negentig"
    private val numberParts = (numberValues.keys + listOf("een", "ën", "en", "honderd", "duizend")).sortedByDescending { it.length }

    private fun splitRaw(w: String): List<String>? {
        if (w.isEmpty()) return emptyList()
        for (p in numberParts) if (w.startsWith(p)) splitRaw(w.removePrefix(p))?.let { return listOf(p) + it }
        return null
    }

    /** "drieëntwintig" → twintig, drie; "tweeduizenddriehonderdveertig" → twee, duizend, drie, honderd, veertig. */
    private fun splitNumber(w: String): List<String>? {
        val raw = splitRaw(w) ?: return null
        val and = setOf("en", "ën")
        if (raw.first() in and || raw.last() in and) return null
        val out = ArrayList<String>()
        var i = 0
        while (i < raw.size) {
            if (i + 2 < raw.size && raw[i + 1] in and) { out += raw[i + 2]; out += raw[i]; i += 3; continue }
            if (raw[i] in and) return null
            out += raw[i]; i++
        }
        return out.map { if (it == "een") "één" else it }
    }

    private val num = NumberWords(
        values = numberValues, hundred = setOf("honderd"), thousand = setOf("duizend"), joins = emptySet(),
        split = { w -> splitNumber(w)?.takeIf { it.size > 1 } },
    )

    private fun cardinal(w: String): Int? = if (w == "een" || w == "één") 1 else num.convert(w).toIntOrNull()

    /** "vijfde" → 5, "eerste" → 1, "derde" → 3, "twintigste" → 20. */
    private fun ordinalWord(w: String): Int? = when (w) {
        "eerste" -> 1; "derde" -> 3; "achtste" -> 8
        else -> Regex("^(\\p{L}+?)(?:ste|de)$").find(w)?.let { cardinal(it.groupValues[1]) }
    }

    override fun numbers(text: String): String {
        var t = " $text "
        t = Regex("(?<= )anderhalf(?= )").replace(t, "1.5")
        t = Regex("(?<= )(\\p{L}+?)(?:ën|en)(?:een)?(?:half|halve)(?= )").replace(t) { m -> cardinal(m.groupValues[1])?.let { "$it.5" } ?: m.value }
        t = Regex("(?<= )($units) (?:en|ën) ($tens)(?= )").replace(t) { m -> m.groupValues[2] + " " + (if (m.groupValues[1] == "een") "één" else m.groupValues[1]) }
        t = Regex("(?<= )(\\p{L}+) (?=(?:$monthRx) )").replace(t) { m -> ordinalWord(m.groupValues[1])?.let { "$it " } ?: m.value }
        // "een" is "a": a number only before a length of time, an hour or a count of things.
        t = Regex("(?<= )een(?= (?:uur|uren|minuut|minuten|seconde|seconden|dag|dagen|week|weken|maand|maanden|jaar|half|halve|kwartier|dobbelsteen|kopje|liter|kilo|mijl|kilometer|pond|getal) )").replace(t, "1")
        return num.convert(t.trim())
    }

    override val remindMe = "herinner me"
    override val remindConnector = "eraan |om |dat |aan |te "
    override val joinWord = "en"
    override val joiners = " (?:en dan|en daarna|en ook|daarna|dan|en) "
    override val fillers = listOf(
        "alsjeblieft", "alstublieft", "aub", "dank je", "dankjewel", "bedankt", "eh+", "uhm", "ehm", "nou", "oké", "ok", "okay", "hé", "hey",
        "hallo", "hoi", "commander", "even", "eens", "kun je me vertellen", "kun je me zeggen", "kun je me", "kan je me", "zou je me", "wil je me",
        "kun je", "kan je", "kunt u", "zou je", "wil je", "wil jij", "ik wil graag", "ik zou graag", "ik wil", "weet je", "zeg me", "vertel me",
    )

    override val yes = Regex("^(?:doe maar|stuur maar|verstuur maar|is goed|jazeker|natuurlijk|tuurlijk|akkoord|precies|zeker|jawel|graag|prima|klopt|goed|oké|okay|yes|ok|ja)(?: |$)")
    override val no = Regex("^(?:niet versturen|niet sturen|nee dank je|nee bedankt|laat maar|vergeet het|annuleer|niet nu|nooit|nope|neen|nee|stop)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:de |het )?(?:eerste|nummer een|nummer één|een|één)$"),
        Regex("^(?:de |het )?(?:tweede|nummer twee|twee)$"),
        Regex("^(?:de |het )?(?:derde|nummer drie|drie)$"),
    )
    override val last = Regex("^(?:de |het )?laatste$")

    private val months = mapOf(
        "januari" to "january", "februari" to "february", "maart" to "march", "april" to "april", "mei" to "may", "juni" to "june",
        "juli" to "july", "augustus" to "august", "september" to "september", "oktober" to "october", "november" to "november", "december" to "december",
    )
    private val days = mapOf(
        "maandag" to "monday", "dinsdag" to "tuesday", "woensdag" to "wednesday", "donderdag" to "thursday", "vrijdag" to "friday",
        "zaterdag" to "saturday", "zondag" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: Int, m: Int) = "$h:${m.toString().padStart(2, '0')}"
    private fun before(h: String) = (h.toInt() + 23) % 24
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")
    private fun hours(n: String) = if (n == "1") "1 hour" else "$n hours"

    private const val AT = "(?:om |rond |tegen )"

    override val words by lazy { listOf(
        // Clock times: "om 7 uur", "om half acht", "om kwart over zeven", "om tien voor half acht".
        w("$AT?(\\d{1,2}) uur (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT?(\\d{1,2}) (?:minuten )?voor half (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 - m.groupValues[1].toInt()) },
        w("$AT?(\\d{1,2}) (?:minuten )?over half (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 + m.groupValues[1].toInt()) },
        w("$AT?half (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]).let { if (it == 0) 12 else it }, 30) },
        w("$AT?kwart over (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), 15) },
        w("$AT?kwart voor (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]), 45) },
        w("$AT(\\d{1,2}) (?:minuten )?over (\\d{1,2})") { m -> "at " + hm(m.groupValues[2].toInt(), m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (?:minuten )?voor (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 60 - m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) (\\d{2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT?(\\d{1,2}) uur|$AT(\\d{1,2})") { m -> "at " + hm(m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt(), 0) },
        w("(?:om |rond )?middernacht") { "at midnight" }, w("(?:om |rond )?12 uur 's middags|(?:om |rond )middag") { "at noon" },
        w("(\\d+:\\d+) (?:'s ochtends|'s morgens|s ochtends|s morgens|in de ochtend|'s ochtend)", "$1 am"),
        w("(\\d+:\\d+) (?:'s middags|'s avonds|'s nachts|s middags|s avonds|s nachts|in de middag|in de avond)", "$1 pm"),
        // Lengths of time.
        w("(?:1 )?half uur|(?:1 )?halfuur") { "30 minutes" }, w("(?:1 )?kwartier") { "15 minutes" }, w("(?:3 )?drie kwartier|3 kwartier") { "45 minutes" },
        w("(\\d+) uur en (\\d+) minuten?") { m -> "${m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()} minutes" },
        w("(\\d+\\.5) uur") { m -> "${(m.groupValues[1].toDouble() * 60).toInt()} minutes" },
        w("(?:over|binnen) (\\d+)", "in $1"),
        w("(?:voor|gedurende) (\\d+) uur") { m -> "for " + hours(m.groupValues[1]) }, w("(?:voor|gedurende) (\\d+) minuten?", "for $1 minutes"),
        // Days.
        w("overmorgen") { "in 2 days" }, w("vanmiddag") { "this afternoon" }, w("vanavond|vannacht") { "tonight" },
        w("vanochtend|vanmorgen") { "this morning" }, w("vandaag") { "today" },
        w("morgenochtend|morgenvroeg|morgen vroeg|morgen in de ochtend") { "tomorrow morning" }, w("morgenavond|morgen in de avond") { "tomorrow evening" },
        w("morgenmiddag") { "tomorrow afternoon" }, w("morgen") { "tomorrow" }, w("gisteren") { "yesterday" },
        w("'s ochtends|'s morgens|s ochtends|s morgens|in de ochtend") { "morning" }, w("'s avonds|s avonds|in de avond") { "evening" },
        w("'s middags|s middags|in de middag") { "afternoon" },
        w("(?:op )?werkdagen|doordeweeks|elke werkdag|iedere werkdag|maandag tot en met vrijdag") { "every weekday" },
        w("elke dag|iedere dag|dagelijks") { "every day" },
        w("(?:elke|iedere) ($dayRx)") { m -> "every " + days.getValue(m.groupValues[1]) },
        w("volgende week|komende week") { "next week" }, w("deze week") { "this week" },
        w("(?:dit |in het |het )?weekend") { "this weekend" }, w("volgende maand") { "next month" },
        w("(?:volgende|aanstaande|komende) ($dayRx)") { m -> "next " + days.getValue(m.groupValues[1]) },
        w("(?:op )?($dayRx)(avond|ochtend|middag)?") { m ->
            "on " + days.getValue(m.groupValues[1]) + when (m.groupValues[2]) { "avond" -> " evening"; "ochtend" -> " morning"; "middag" -> " afternoon"; else -> "" } },
        w("(?:op )?(\\d{1,2}) ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("op de (\\d{1,2})(?:e|de|ste)?") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("uren|uur", "hours"), w("minuten|minuut", "minutes"), w("seconden|seconde", "seconds"), w("dagen|dag", "days"), w("weken|week", "weeks"),
        // Places for place reminders.
        w("(?:als|wanneer) ik (?:thuiskom|thuis kom|thuis ben|thuis aankom|naar huis ga)") { "when i get home" },
        w("(?:als|wanneer) ik (?:van huis vertrek|het huis verlaat|de deur uitga|de deur uit ga|van huis ga)") { "when i leave home" },
        w("(?:als|wanneer) ik (?:op (?:het )?werk (?:aankom|ben|kom)|op kantoor (?:aankom|ben|kom)|bij het werk aankom|op mijn werk (?:aankom|ben|kom))") { "when i get to work" },
        w("(?:als|wanneer) ik (?:van (?:het |mijn )?werk vertrek|het werk verlaat|van kantoor vertrek|het kantoor verlaat)") { "when i leave work" },
        w("(?:als|wanneer) ik (?:naar|bij|langs|in) (?:de |het |een )?($kindRx)(?: ga| ben| kom| loop| rijd)?") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+(?:\\.\\d+)?) ?(?:%|procent)", "$1%"), w("op (\\d+(?:\\.\\d+)?%)", "to $1"),
        w("(?:op )?(?:maximaal|het maximum|maximum|vol)") { "max" }, w("(?:op )?(?:minimaal|het minimum|minimum)") { "min" },
    ) }

    override val places = mapOf(
        "londen" to "london", "parijs" to "paris", "berlijn" to "berlin", "moskou" to "moscow", "peking" to "beijing", "new york" to "new york",
        "lissabon" to "lisbon", "warschau" to "warsaw", "brussel" to "brussels", "genève" to "geneva", "wenen" to "vienna", "caïro" to "cairo",
        "kairo" to "cairo", "athene" to "athens", "kopenhagen" to "copenhagen", "edinburgh" to "edinburgh", "münchen" to "munich", "keulen" to "cologne",
        "aken" to "aachen", "zürich" to "zurich", "rome" to "rome", "milaan" to "milan", "venetië" to "venice", "florence" to "florence",
        "napels" to "naples", "turijn" to "turin", "genua" to "genoa", "sevilla" to "seville", "praag" to "prague", "tokio" to "tokyo",
        "tokyo" to "tokyo", "kaapstad" to "cape town", "mexico stad" to "mexico city", "jeruzalem" to "jerusalem", "den haag" to "the hague",
        "verenigde staten" to "united states", "amerika" to "united states", "verenigd koninkrijk" to "united kingdom", "engeland" to "england",
        "schotland" to "scotland", "ierland" to "ireland", "duitsland" to "germany", "spanje" to "spain", "frankrijk" to "france", "italië" to "italy",
        "zwitserland" to "switzerland", "oostenrijk" to "austria", "nederland" to "netherlands", "holland" to "netherlands", "belgië" to "belgium",
        "portugal" to "portugal", "griekenland" to "greece", "china" to "china", "japan" to "japan", "india" to "india", "australië" to "australia",
        "nieuw zeeland" to "new zealand", "canada" to "canada", "brazilië" to "brazil", "mexico" to "mexico", "rusland" to "russia",
        "egypte" to "egypt", "marokko" to "morocco", "turkije" to "turkey", "polen" to "poland", "zweden" to "sweden", "noorwegen" to "norway",
        "denemarken" to "denmark", "finland" to "finland", "californië" to "california", "sicilië" to "sicily", "sardinië" to "sardinia",
    )

    override val placeKinds = mapOf(
        "apotheek" to "pharmacy", "bakker" to "bakery", "bakkerij" to "bakery", "tankstation" to "petrol station", "benzinestation" to "petrol station",
        "pomp" to "petrol station", "supermarkt" to "supermarket", "avondwinkel" to "convenience store", "café" to "cafe", "koffiezaak" to "cafe",
        "restaurant" to "restaurant", "ziekenhuis" to "hospital", "bank" to "bank", "geldautomaat" to "atm", "pinautomaat" to "atm",
        "station" to "train station", "treinstation" to "train station", "parkeerplaats" to "car park", "parkeergarage" to "car park",
        "postkantoor" to "post office", "postpunt" to "post office", "hotel" to "hotel", "kroeg" to "pub", "bar" to "pub", "pub" to "pub",
        "boekhandel" to "bookshop", "boekwinkel" to "bookshop", "bibliotheek" to "library", "bieb" to "library", "bioscoop" to "cinema",
        "museum" to "museum", "park" to "park", "strand" to "beach", "school" to "school", "kerk" to "church", "pizzeria" to "pizzeria",
        "wc" to "toilets", "toilet" to "toilets", "openbaar toilet" to "toilets", "sportschool" to "gym", "slager" to "butcher", "slagerij" to "butcher",
        "bloemist" to "florist", "bloemenwinkel" to "florist", "bouwmarkt" to "hardware store", "ijzerwinkel" to "hardware store",
        "winkelcentrum" to "shopping mall", "vliegveld" to "airport", "luchthaven" to "airport", "wasserette" to "laundry", "huisarts" to "doctors",
        "dokter" to "doctors", "tandarts" to "dentist", "dierenarts" to "vet", "politie" to "police", "politiebureau" to "police",
        "gemeentehuis" to "town hall", "stadhuis" to "town hall", "markt" to "marketplace", "winkel" to "shop", "drogist" to "chemist",
    )

    private fun kind(s: String) = placeKind(s.trim().replace(Regex("^(?:(?:de|het|een|dichtstbijzijnde|dichtsbijzijnde|eerstvolgende) )+"), ""))

    private val settings = linkedMapOf(
        "(?:de |het )?wifi|(?:de |het )?wi fi|(?:de |het )?wlan" to "wifi", "(?:de )?bluetooth" to "bluetooth",
        "(?:de )?zaklamp|(?:de )?zaklantaarn|(?:de )?flitser|(?:het )?lampje(?: van de telefoon)?" to "flashlight",
        "(?:de )?vliegtuigmodus|(?:de )?vliegmodus|(?:de )?vliegtuigstand" to "airplane mode",
        "(?:de )?mobiele data|(?:het )?mobiel internet|(?:de )?mobiele gegevens|(?:de )?data" to "mobile data",
        "(?:de )?locatie|(?:de )?gps|(?:de )?locatievoorzieningen|(?:de )?locatiebepaling" to "location",
        "(?:de )?hotspot|(?:de )?tethering|(?:de )?mobiele hotspot" to "hotspot",
        "(?:de )?donkere modus|(?:het )?donkere thema|(?:de )?dark mode|(?:de )?nachtmodus" to "dark mode",
        "(?:de )?batterijbesparing|(?:de )?energiebesparing|(?:de )?batterijbespaarder|(?:de )?spaarstand|(?:de )?energiespaarstand" to "battery saver",
        "(?:het )?automatisch draaien|(?:de )?automatische rotatie|(?:de )?schermrotatie|(?:het )?draaien" to "auto rotate",
        "(?:de )?nfc" to "nfc", "(?:de )?automatische helderheid|(?:de )?aanpasbare helderheid" to "adaptive brightness",
        "(?:de )?niet storen(?: modus| stand)?|(?:de )?niet storen" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})(?:in de|in het|in mijn) (?:woonkamer|slaapkamer|kinderkamer|werkkamer|eetkamer|badkamer|keuken|gang|hal|kelder|zolder|garage|kantoor|koelkast|vriezer|tuin|huis|kamer)(?!\\p{L})|(?<!\\p{L})binnen(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest.replace(Regex("(?<!\\p{L})(?:buiten|er|eigenlijk|zo)(?!\\p{L})"), " ")) + " "
        var place = ""
        Regex(" (?:in|voor|bij|op) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the |\\d)((?:de |het )?[^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim().replace(Regex("^(?:de|het) "), "")
            place = when (p) { "huis", "thuis" -> "home"; "werk", "kantoor" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " lopend| te voet| wandelend" to " walking", " met de fiets| op de fiets| fietsend" to " by bike", " met de auto" to " by car",
            " met het ov| met het openbaar vervoer| met de (?:trein|bus|tram|metro)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String {
        val t = d.trim().replace(Regex("^(?:naar|tot|bij) "), "").replace(Regex("^(?:de|het) "), "")
        return when (t) {
            "huis", "thuis", "mijn huis", "naar huis" -> "home"
            "werk", "het werk", "mijn werk", "kantoor", "het kantoor" -> "work"
            else -> asSaid(t)
        }
    }

    private fun message(rest: String): String {
        var who = rest; var app = ""; var body = ""
        Regex(" (?:en zeg(?: dat)?|met de tekst|met het bericht|dat) (.+)$").find(who)?.let { m -> body = m.groupValues[1]; who = who.substring(0, m.range.first) }
        Regex(" (?:op|via|met|in) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        who = who.replace(Regex("^(?:naar |aan )"), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "procent van|% van" to "percent of", "procent" to "percent", "plus" to "plus", "min" to "minus", "keer|maal|x" to "times",
        "gedeeld door|delen door" to "divided by", "in het kwadraat|kwadraat|tot de tweede" to "squared", "tot de derde" to "cubed",
        "de vierkantswortel (?:uit|van)|vierkantswortel (?:uit|van)|de wortel (?:uit|van)|wortel (?:uit|van)" to "square root of", "tot de macht" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s), "komma|punt", "en een half|en een halve", "en een kwart").replace(Regex("^(?:de|het) "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val unitNames = mapOf(
        "kilometers|kilometer|km" to "kilometres", "meters|meter" to "metres", "centimeters|centimeter|cm" to "centimetres",
        "millimeters|millimeter|mm" to "millimetres", "mijlen|mijl" to "miles", "voet" to "feet", "inches|inch|duim" to "inches", "yards|yard" to "yards",
        "kilo's|kilos|kilo|kilogram|kg" to "kilograms", "grammen|gram" to "grams", "pond" to "pounds", "liters|liter" to "litres",
        "milliliters|milliliter|ml" to "millilitres", "centiliters|centiliter|cl" to "centilitres", "kopjes|kopje|koppen|kop" to "cups",
        "eetlepels|eetlepel" to "tablespoons", "theelepels|theelepel" to "teaspoons", "gallons|gallon" to "gallons",
        "graden celsius|celsius|graden" to "celsius", "graden fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin",
        "euro's|euros|euro" to "euros", "dollars|dollar" to "dollars", "britse pond|pond sterling" to "pounds", "yen" to "yen",
        "zwitserse franken|zwitserse frank|franken|frank" to "swiss francs",
        "uren|uur" to "hours", "minuten|minuut" to "minutes", "seconden|seconde" to "seconds", "dagen|dag" to "days", "weken|week" to "weeks",
        "kilometer per uur|km per uur" to "kilometres per hour", "mijl per uur" to "miles per hour", "hectare" to "hectares",
        "vierkante meters|vierkante meter" to "square metres",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s), "komma|punt", "en een half|en een halve", "en een kwart") + " "
        t = t.replace(Regex(" (?:een|één) "), " 1 ")
        unitNames.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    /** "zeven uur" → "om zeven uur": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:op|voor|tegen) "), "om ")
        return slot(if (Regex("^(?:om |rond |morgen|vandaag|vanavond|overmorgen|over |binnen |op |elke |iedere |doordeweeks|dagelijks|volgende|aanstaande|half|kwart|$dayRx)").containsMatchIn(t)) t else "om $t")
    }

    /** Infinitives a request can end with, as the command that starts with them (and the particle that ends it). */
    private val infinitives = mapOf(
        "zetten" to ("zet" to ""), "instellen" to ("stel" to " in"), "starten" to ("start" to ""), "aanzetten" to ("zet" to " aan"),
        "uitzetten" to ("zet" to " uit"), "inschakelen" to ("schakel" to " in"), "uitschakelen" to ("schakel" to " uit"), "aandoen" to ("doe" to " aan"),
        "uitdoen" to ("doe" to " uit"), "spelen" to ("speel" to ""), "afspelen" to ("speel" to ""), "openen" to ("open" to ""), "bellen" to ("bel" to ""),
        "opbellen" to ("bel" to " op"), "sturen" to ("stuur" to ""), "versturen" to ("stuur" to ""), "sms'en" to ("sms" to ""), "appen" to ("app" to ""),
        "schrijven" to ("schrijf" to ""), "tonen" to ("toon" to ""), "voorlezen" to ("lees" to " voor"), "lezen" to ("lees" to ""),
        "verwijderen" to ("verwijder" to ""), "wissen" to ("wis" to ""), "zoeken" to ("zoek" to ""), "opzoeken" to ("zoek" to " op"),
        "wekken" to ("wek" to ""), "herinneren" to ("herinner" to ""), "toevoegen" to ("voeg" to " toe"), "noteren" to ("noteer" to ""),
        "maken" to ("maak" to ""), "opnemen" to ("neem" to " op"), "vergrendelen" to ("vergrendel" to ""), "gooien" to ("gooi" to ""),
        "navigeren" to ("navigeer" to ""), "brengen" to ("breng" to ""), "pauzeren" to ("pauzeer" to ""), "overslaan" to ("sla" to " over"),
        "omrekenen" to ("reken" to " om"), "berekenen" to ("bereken" to ""), "uitrekenen" to ("reken" to " uit"), "vinden" to ("vind" to ""),
        "noemen" to ("noem" to ""), "zeggen" to ("zeg" to ""), "dempen" to ("demp" to ""), "hervatten" to ("hervat" to ""),
        "annuleren" to ("annuleer" to ""), "aanmaken" to ("maak" to " aan"), "plannen" to ("plan" to ""), "activeren" to ("activeer" to ""),
        "deactiveren" to ("deactiveer" to ""), "kiezen" to ("kies" to ""), "geven" to ("geef" to ""),
    )

    /** "een timer van vijf minuten zetten" → "zet een timer van vijf minuten"; "laat me … zien" → "toon …". */
    override fun reorder(clause: String): String {
        var t = (" $clause ").replace(Regex(" (?:even|eens|effe|alsjeblieft|alstublieft)(?= )"), "").trim()
        Regex("^laat (?:me |mij )?(.+) zien$").find(t)?.let { return "toon " + it.groupValues[1] }
        val m = Regex("^(.+) (\\p{L}+(?:'\\p{L}+)?)$").find(t) ?: return t
        val (imp, particle) = infinitives[m.groupValues[2]] ?: return t
        return "$imp ${m.groupValues[1]}$particle"
    }

    private const val ME = "(?: me| mij| ons)?"

    override val holidayNames = mapOf(
        "kerstavond" to "christmas eve",
        "kerst|kerstmis|eerste kerstdag" to "christmas",
        "tweede kerstdag" to "boxing day",
        "oudejaarsavond|oudjaar" to "new year's eve",
        "nieuwjaar|nieuwjaarsdag" to "new year's day",
        "halloween" to "halloween",
        "valentijnsdag|valentijn" to "valentine's day",
        "pasen|paaszondag|eerste paasdag" to "easter",
        "goede vrijdag" to "good friday",
        "tweede paasdag|paasmaandag" to "easter monday",
        "moederdag" to "mother's day",
        "vaderdag" to "father's day",
        "thanksgiving" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("engels" to "english", "nederlands" to "dutch", "duits" to "german", "frans" to "french", "spaans" to "spanish", "italiaans" to "italian", "portugees" to "portuguese", "zweeds" to "swedish", "noors" to "norwegian", "deens" to "danish", "fins" to "finnish", "pools" to "polish", "russisch" to "russian", "oekraïens" to "ukrainian", "japans" to "japanese", "chinees" to "chinese", "koreaans" to "korean", "arabisch" to "arabic", "grieks" to "greek", "turks" to "turkish", "latijn" to "latin")

    private val HOMES = setOf("huis", "thuis", "mijn huis")

    override val rules by lazy { listOf(
        r("laat maar(?: zitten)?|annuleer|annuleren|niks|niets|maakt niet uit|vergeet het|nee dank je|nee bedankt|houd je mond|hou je mond|doei|tot ziens|dat was het|dat is alles|laat maar gaan", "never mind"),
        r("stop|stoppen|hou op|houd op|ophouden", "stop"),

        // Taxis and ride apps.
        r("(?:bel|bestel|regel|boek|haal|zoek)(?: me| mij| ons| voor mij| voor ons)? (?:een )?(taxi|uber|lyft|waymo|bolt|rit)(?: voor (?:me|mij|ons))?(?: (?:naar|tot) (.+?))?(?: voor (?:me|mij|ons))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:ik|wij|we) (?:heb|hebben|wil|willen|wil graag|zou graag) (?:een )?(taxi|uber|lyft|waymo|bolt|rit|lift)(?: nodig)?(?: (?:naar|tot) (.+?))?(?: nodig| hebben)?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:zet|stel|start|maak)$ME(?: een| de)? (?:timer|kookwekker|wekkertje)(?: in)?(?: (?:op|voor|van|in) | )(.+?)(?: voor (?:de|het|mijn) (.+?))?(?: in| aan)?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("timer(?: (?:op|voor|van) | )(.+?)(?: voor (?:de|het|mijn) (.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(.+?) timer(?: voor (?:de|het) (.+))?") { m -> if (!startsWithAmount(m.g(1))) null else "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:zet|stel|start|maak)$ME(?: een)? timer(?: in)?", "set a timer"),
        r("(?:stop|verwijder|annuleer|wis|zet|schakel)(?: de| alle| mijn)? timers?(?: uit| af| stop)?|timers? (?:stoppen|annuleren|uit|verwijderen)") { m ->
            if (m.value.contains("alle")) "cancel all timers" else "cancel the timer" },
        r("toon$ME(?: mijn| de| alle)? timers?|mijn timers|hoe lang (?:nog|duurt de timer nog)|hoeveel tijd (?:is er )?nog(?: over)?", "show my timers"),

        // Alarms.
        r("(?:wek(?: me| mij| ons)?|maak (?:me|mij|ons) wakker) (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("maak (?:me|mij|ons) (.+) wakker") { m -> "wake me up " + at(m.g(1)) },
        r("(?:zet|stel)$ME(?: een| de| mijn)? wekker (.+?)(?: in)?") { m -> "set an alarm " + at(m.g(1)) },
        r("wekker (?!uit|af|verwijderen|stoppen)(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:zet|stel)$ME(?: een)? wekker(?: in)?", "set an alarm"),
        r("(?:verwijder|annuleer|wis|zet|schakel)(?: de| alle| mijn)? (wekkers?)(?: (?:van|om|voor) (.+?))?(?: uit| af)?") { m ->
            when {
                m.value.contains("alle") || m.g(1) == "wekkers" -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("toon$ME(?: mijn| de| alle)? wekkers|mijn wekkers|welke wekkers (?:heb ik|staan er)(?: aan)?", "show my alarms"),
        r("snooze|sluimer|sluimeren|nog (?:5|10|vijf|tien) minuten(?: slapen)?", "snooze"),

        // Reminders.
        r("(?:wat zijn|toon|lees)$ME(?: mijn| de)? herinneringen(.*)|mijn herinneringen(.*)|heb ik (?:nog )?herinneringen(.*)", "what are my reminders"),
        r("herinner (?:me|mij|ons)(?: eraan)? (.+)") { m -> remind(m.g(1)) },
        r("(?:maak|zet|stel)$ME(?: een)? herinnering(?: in)?(?: (?:om|voor|dat|aan) | )(.+)") { m -> remind(m.g(1)) },
        r("(?:maak|zet|stel|nieuwe)(?: een)? herinnering(?: in)?", "set a reminder"),

        // Calendar.
        r("(?:wanneer|wat) is (?:mijn|de) volgende (?:afspraak|vergadering|meeting|bespreking|activiteit)(.*?)(?: met (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("waar is (?:mijn|de) volgende (?:afspraak|vergadering|meeting|bespreking)(.*)", "where is my next meeting $1"),
        r("wat (?:staat er|heb ik|is er)(.*?)(?: (?:in|op) (?:mijn |de )?(?:agenda|kalender|planning)| op het programma| gepland| te doen)(.*)|wat heb ik (.+)|(?:mijn agenda|mijn afspraken|mijn kalender)(?: (?:voor|van))?(.*)") { m ->
            val r = slot((m.g(1) + " " + m.g(2) + " " + m.g(3) + " " + m.g(4)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("heb ik(.*?) (?:iets|afspraken|een afspraak|vergaderingen|meetings|wat)(.*?)(?: gepland| op de agenda)?") { m -> "do i have anything ${slot(m.g(1) + " " + m.g(2))}".trim() },
        r("(?:zet|voeg|plaats|schrijf)(?: een)? (.+?) (?:in|aan|op|toe aan) (?:mijn |de )?(?:agenda|kalender)(?: toe)?(.*)", "add $1 to my calendar $2"),
        r("(?:maak|plan|plan een|nieuwe)(?: een)? (afspraak|vergadering|meeting|bespreking)(.*?)(?: aan)?") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:open|toon)$ME(?: mijn| de)? (?:agenda|kalender)(.*)", "show my calendar $1"),

        // Music.
        r("pauze|pauzeer(?: de muziek)?|zet (?:de muziek )?op pauze|muziek (?:pauzeren|stoppen|uit)|stop de muziek|zet de muziek uit", "pause"),
        r("verder(?: spelen| afspelen)?|ga verder|hervat(?: de muziek| het afspelen)?|speel verder|play", "resume"),
        r("volgende(?: nummer| liedje| track| song)?|volgend (?:nummer|liedje)|sla (?:dit|het|dit nummer|dit liedje) over|overslaan|skip", "next song"),
        r("vorige(?: nummer| liedje| track| song)?|vorig (?:nummer|liedje)|terug|een nummer terug", "previous song"),
        // "What song is this?": the song recognition app.
        r("(?:welk|wat voor) (?:nummer|liedje|lied) (?:is dit|is dat|is dit nou|speelt er)|wat is dit voor (?:nummer|liedje|muziek)|hoe heet (?:dit nummer|dit liedje)|wie zingt (?:dit|dit nummer)|herken (?:dit nummer|dit liedje)", "what song is this"),
        r("speel (?:dit nummer|het nummer|dit liedje|het liedje) (?:opnieuw|nog een keer|nog eens|vanaf het begin)|opnieuw afspelen|nog een keer|herhaal (?:dit|het) nummer", "play this song again"),
        // Podcasts go to the podcast app: "speel mijn podcast", "speel de nieuwste aflevering van Radiolab", "speel de Radiolab podcast".
        r("(?:speel|zet|hervat)$ME(?: mijn| een| de)? podcasts?(?: (?:op|via|met) ($apps))?(?: op| aan| verder)?") { m -> "play my podcast" + on(m.g(1)) },
        r("speel$ME(?: de| mijn| een)?(?: nieuwste| laatste| nieuwe)? (?:aflevering|podcast) (?:van )?(?:de )?(?:podcast )?(.+?)(?: (?:op|via|met) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("speel$ME(?: de| mijn)? (.+?) podcast(?: (?:op|via|met) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:speel|zet)$ME(?: wat| een beetje| een paar| wat leuke)? (?:muziek|liedjes|nummers)(?: (?:op|via|met) ($apps))?(?: op| aan)?") { m -> "play music" + on(m.g(1)) },
        r("speel$ME(?: mijn| de)? (?:playlist|afspeellijst) (.+?)(?: (?:op|via|met) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("speel$ME(?: mijn| de)? (.+?) (?:playlist|afspeellijst)(?: (?:op|via|met) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("speel$ME(?: het)? album (.+?)(?: van (?:de )?(.+?))?(?: (?:op|via|met) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("speel$ME (?:het nummer|het liedje|de song|het lied) (.+?)(?: van (?:de )?(.+?))?(?: (?:op|via|met) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("speel$ME(?: iets van| wat van| muziek van| nummers van)? (.+?) (?:op|via|met) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("speel$ME (?:iets|wat|muziek|nummers|liedjes) van (?:de )?(.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("speel$ME (.+?) van (?:de )?(.+)") { m -> "play ${asSaid(m.g(1))} by ${asSaid(m.g(2))}" },
        r("(?:speel|luister naar)$ME (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("zet (?:de )?radio(?:zender)? (.+?) aan|speel (?:de )?radiozender (.+)") { m -> "play ${asSaid(m.g(1) + m.g(2))} radio" },

        // Volume.
        r("(?:zet (?:het |de muziek |het geluid |het volume )?)?harder(.*)|verhoog (?:het )?volume(.*)|volume (?:omhoog|hoger|harder)(.*)", "turn up the volume $1$2$3"),
        r("(?:zet (?:het |de muziek |het geluid |het volume )?)?zachter(.*)|verlaag (?:het )?volume(.*)|volume (?:omlaag|lager|zachter)(.*)", "turn down the volume $1$2$3"),
        r("(?:zet|stel) (?:het )?volume(?: in)? op (.+)|volume (?:op )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("dempen|demp(?: het geluid| de telefoon)?|geluid uit|zet het geluid uit|mute", "mute"),
        r("geluid aan|zet het geluid (?:weer )?aan|dempen opheffen|unmute", "unmute"),

        // Silent mode.
        r("zet (?:de |mijn )?telefoon op stil|stille modus(?: aan)?|(?:de |mijn )?telefoon op stil|stil zetten", "put the phone on silent"),
        r("zet (?:de |mijn )?telefoon op (?:trillen|trilstand)|trilstand(?: aan)?|(?:de |mijn )?telefoon op trillen|trillen", "put the phone on vibrate"),
        r("zet (?:het |de )?(?:belgeluid|beltoon) (?:weer )?aan|(?:belgeluid|beltoon) (?:weer )?aan|stille modus uit|normale modus", "turn the ringer on"),

        // Brightness.
        r("(?:zet het scherm )?(?:helderder|feller|lichter)(.*)|verhoog (?:de )?helderheid(.*)|helderheid (?:omhoog|hoger)(.*)", "turn up the brightness $1$2$3"),
        r("(?:zet het scherm )?(?:donkerder|minder fel)(.*)|verlaag (?:de )?helderheid(.*)|helderheid (?:omlaag|lager)(.*)", "turn down the brightness $1$2$3"),
        r("(?:zet|stel) (?:de )?helderheid(?: in)? op (.+)|helderheid (?:op )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:zet|doe|schakel)$ME ($settingRx) (?:aan|in)|(?:activeer|open) ($settingRx)|($settingRx) (?:aan|inschakelen|aanzetten|activeren)") { m ->
            "turn on " + setting(m.g(1) + m.g(2) + m.g(3)) },
        r("(?:zet|doe|schakel)$ME ($settingRx) uit|(?:deactiveer) ($settingRx)|($settingRx) (?:uit|uitschakelen|uitzetten|deactiveren)") { m ->
            "turn off " + setting(m.g(1) + m.g(2) + m.g(3)) },

        // Camera and screen.
        r("maak$ME(?: een)? selfie(.*)", "take a selfie $1"),
        r("maak$ME(?: een)? (?:foto|fotootje|plaatje)(.*)", "take a photo $1"),
        r("(?:neem|maak)(?: een)? video(?: op)?(.*)|(?:start )?filmen(.*)", "record a video $1$2"),
        r("open (?:de )?camera|camera (?:openen|starten)|start (?:de )?camera", "open the camera"),
        r("maak(?: een)? (?:screenshot|schermafbeelding|schermopname|schermafdruk)|screenshot", "take a screenshot"),
        r("vergrendel(?: de telefoon| het scherm| mijn telefoon)?|(?:scherm|telefoon) vergrendelen", "lock the screen"),
        r("waar is mijn telefoon|vind mijn telefoon|ik kan mijn telefoon niet vinden|laat mijn telefoon (?:overgaan|rinkelen|afgaan)", "find my phone"),

        // Time and date.
        r("(?:hoe laat is het|hoe laat|wat is de tijd|hoe laat het is|tijd)(?: nu)?(?: in (.+?))?(?: nu)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1).replace(Regex("^(?:de|het) "), "")) else "" },
        r("(?:welke dag is het|de hoeveelste is het|welke datum is het|wat is de datum|welke dag was het|wat voor dag is het)(?: (?:vandaag|morgen|gisteren|overmorgen))?(?: in (.+?))?(?: (vandaag|morgen|gisteren|overmorgen))?|(?:de )?datum(?: van vandaag)?") { m ->
            val v = m.value
            when {
                m.g(1).isNotEmpty() -> "what day is it in " + place(m.g(1))
                v.contains("gisteren") -> "what day was yesterday"
                Regex("(?<!over)morgen").containsMatchIn(v) -> "what's the date tomorrow"
                v.contains("overmorgen") -> "what's the date in 2 days"
                else -> "what's the date"
            } },

        // Chance.
        r("kop of munt|gooi (?:een |de )?munt(?: op)?|munt opgooien|tos een munt", "flip a coin"),
        r("(?:gooi|werp|rol)(?: een| de| (\\d+|twee|drie|vier|vijf|zes))? dobbelstenen?(?: met (\\d+) (?:zijden|kanten))?|dobbelen") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:noem|geef|kies|zeg)$ME(?: een)? (?:willekeurig )?(?:getal|nummer) (?:tussen|van) (.+?) (?:en|tot) (.+)") { m ->
            fun n(s: String) = numbers(s.replace(Regex("^een$"), "één"))
            "pick a number between ${n(m.g(1))} and ${n(m.g(2))}" },

        // Conversions and sums.
        r("(?:reken|zet) (.+?) om (?:naar|in) (.+)|(?:converteer|omrekenen) (.+?) (?:naar|in) (.+)") { m ->
            "convert ${unitEn(m.g(1) + m.g(3))} to ${unitEn(m.g(2) + m.g(4))}" },
        r("hoeveel (.+?) (?:zitten|gaan|zijn) er in (?:een |één )?(.+)|hoeveel (.+?) (?:zit|gaat) er in (?:een |één )?(.+)") { m ->
            "how many ${unitEn(m.g(1) + m.g(3))} in ${unitEn(m.g(2) + m.g(4))}" },
        r("hoeveel (.+?) (?:is|zijn) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("(?:hoeveel|wat) (?:is|zijn) (.+?) in (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:hoeveel is|wat is|wat zijn|reken uit|bereken) (.+)") { m -> if (!startsWithAmount(m.g(1)) && !m.g(1).contains("wortel")) null else "what is ${calcEn(m.g(1))}" },
        r("(.+?) (?:in|naar) (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },

        // Weather.
        r("(?:regent het|komt er regen|gaat het regenen|regen)(.*)|gaat het(.*?) regenen") { m -> weather("will it rain", m.g(1) + " " + m.g(2)) },
        r("(?:sneeuwt het|komt er sneeuw|gaat het sneeuwen|sneeuw)(.*)|gaat het(.*?) sneeuwen") { m -> weather("will it snow", m.g(1) + " " + m.g(2)) },
        r("(?:wordt|is) het(.*?) (?:warm|heet)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:wordt|is) het(.*?) koud") { m -> weather("will it be cold", m.g(1)) },
        r("(?:hoe warm|hoe koud|hoeveel graden|welke temperatuur|wat is de temperatuur|temperatuur)(?: (?:is het|wordt het|is|wordt))?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("hoe (?:is|wordt|was) het weer(.*)|wat voor weer (?:is het|wordt het)(.*)|(?:het )?(?:weer|weerbericht|weersverwachting|weersvoorspelling)(.*)") { m ->
            weather("what's the weather", listOf(m.g(1), m.g(2), m.g(3)).joinToString(" ")) },

        // Messages, calls, notifications.
        r("lees$ME(?: mijn| de)? (?:nieuwe |laatste |ongelezen )?(berichten|meldingen|notificaties|e mails|emails|mails|sms'jes|smsjes|sms)(?: van (.+?))?(?: (?:op|in) (.+?))?(?: voor)?") { m ->
            val kind = when (m.g(1)) { "berichten", "sms'jes", "smsjes", "sms" -> "messages"; "meldingen", "notificaties" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:heb ik|zijn er)(?: nog)? (?:nieuwe )?(berichten|meldingen|notificaties|e mails|mails)(?: van (.+))?") { m ->
            "read my " + (if (m.g(1) == "berichten") "messages" else if (m.g(1) == "meldingen" || m.g(1) == "notificaties") "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:stuur|schrijf|mail)(?: een)? (?:e mail|email|mail) (?:naar |aan )?(.+?)(?: (?:met als onderwerp|met onderwerp|onderwerp|over) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:stuur|zend|schrijf)(?: een)? (?:bericht|berichtje|sms|sms'je|smsje|appje|whatsapp) (?:naar|aan) (.+)") { m -> message(m.g(1)) },
        r("(?:stuur|zend|app|sms) (.+?) (?:een )?(whatsapp|signal|telegram|sms|bericht|berichtje|appje|sms'je)(?: (?:dat|met de tekst|en zeg(?: dat)?) (.+)| (.+))?") { m ->
            val app = m.g(2).takeIf { it in setOf("whatsapp", "signal", "telegram", "sms") }?.let { "$it " } ?: (if (m.g(2) == "appje") "whatsapp " else "")
            val body = m.g(3) + m.g(4)
            "send a ${app}message to ${asSaid(m.g(1))}" + if (body.isNotEmpty()) " saying ${asSaid(body)}" else "" },
        r("(?:app|sms) (.+?) dat (.+)") { m -> "send a ${if (m.value.startsWith("app")) "whatsapp " else ""}message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:laat|zeg tegen) (.+?) (?:weten )?dat (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("bel (.+?)(?: op)?(?: (?:op|via) (?:de )?luidspreker)?|(?:telefoneer|bellen met|bel naar) (.+?)(?: (?:op|via) (?:de )?luidspreker)?") { m ->
            val who = (m.g(1) + m.g(2)).replace(Regex(" (?:op (?:zijn|haar|de) (?:mobiel|vaste telefoon|werk))$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("luidspreker")) " on speaker" else "" },

        r("hoeveel (?:dingen|items|artikelen|punten) (?:staan er|zijn er|staan) (?:op|in) (?:de |mijn |onze )?((?:\\p{L}+ )*?\\p{L}*lijst(?: .+)?)") { m -> "how many items on my ${listEn(m.g(1))}" },
        // Tasks in Tasks.org: what's due.
        r("(?:wat|welke taken) (?:moet|moeten)(?: er)? vandaag(?: nog)? (?:af|klaar)(?: zijn)?|(?:wat zijn mijn|welke) taken(?: heb ik)?(?: voor)? vandaag", "what's due today"),
        r("(?:wat|welke taken) (?:moet|moeten)(?: er)? morgen (?:af|klaar)(?: zijn)?|(?:wat zijn mijn|welke) taken(?: heb ik)?(?: voor)? morgen", "what's due tomorrow"),
        r("(?:wat|welke taken) (?:moet|moeten)(?: er)? deze week (?:af|klaar)(?: zijn)?|(?:wat zijn mijn|welke) taken(?: heb ik)?(?: voor)? deze week", "what's due this week"),
        r("(?:wat is er|wat is|welke taken zijn) (?:te laat|over tijd|achterstallig)", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("wat staat er (?:op|in) (?:de |mijn |onze )?((?:\\p{L}+ )*?\\p{L}*lijst(?: .+)?)|lees$ME (?:de |mijn |onze )?((?:\\p{L}+ )*?\\p{L}*lijst(?: .+)?)(?: voor)?") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("wat (?:moet ik|moeten we|heb ik nodig|hebben we nodig)(?: nog)?(?: kopen| halen| uit de winkel)?", "what do i need"),
        r("(?:haal|verwijder|schrap) (.+?) (?:van|uit) (?:de |mijn |onze )?((?:\\p{L}+ )*?\\p{L}*lijst(?: .+)?)(?: af| weg)?") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:vink|streep|kruis) (.+?)(?: (?:op|van) (?:de |mijn |onze )?((?:\\p{L}+ )*?\\p{L}*lijst(?: .+)?))? af|vink af (.+)|markeer (.+?) als (?:gedaan|gekocht)") { m ->
            val item = m.g(1) + m.g(3) + m.g(4); if (pronoun(item)) null else "cross ${asSaid(item)} off my ${listEn(m.g(2))}" },
        // Stopwatch.
        r("(?:stop|zet)(?: de)? stopwatch(?: uit| stop)?|stopwatch (?:stoppen|uit)", "stop the stopwatch"),
        r("hoe lang loopt de stopwatch(?: al)?|wat (?:staat|zegt) de stopwatch(?: op)?|hoeveel staat de stopwatch", "what's the stopwatch at"),
        r("(?:start|begin|zet)(?: een| de)? stopwatch(?: aan)?|stopwatch(?: starten| aan)?", "start a stopwatch"),
        // Where I parked.
        r("(?:onthoud|bewaar|sla op|noteer) waar ik (?:geparkeerd (?:heb|ben|sta)|parkeer|de auto (?:heb )?(?:geparkeerd|neergezet)(?: heb)?)|ik (?:heb|sta) (?:de auto )?(?:hier )?geparkeerd|ik parkeer hier", "i parked here"),
        r("ik (?:heb|sta) (?:de auto )?(.+) geparkeerd") { m -> "i parked ${asSaid(m.g(1))}" },
        r("waar (?:heb ik (?:geparkeerd|de auto (?:geparkeerd|gelaten|neergezet))|sta ik geparkeerd|staat (?:mijn|de) auto)|vind mijn auto", "where did i park"),
        r("(?:breng|leid|navigeer) me (?:terug )?naar (?:mijn|de) auto", "take me to my car"),
        // Days until.
        r("hoeveel (dagen|weken|nachtjes|nachten) (?:is het |zijn het )?(?:nog )?(?:tot|voor) (.+)") { m ->
            "how many ${if (m.g(1) == "weken") "weeks" else if (m.g(1).startsWith("nacht")) "sleeps" else "days"} until ${dayOrHoliday(m.g(2))}" },
        r("hoe lang (?:is het |duurt het )?(?:nog )?tot (.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("hoeveel (dagen|weken) (?:is het |zijn het )?(?:geleden )?sinds (.+)|hoe lang (?:is|was) (.+) geleden|hoe lang geleden (?:is|was) (.+)") { m ->
            "how many ${if (m.g(1) == "weken") "weeks" else "days"} since ${dayOrHoliday(m.g(2) + m.g(3) + m.g(4))}" },
        r("(?:wanneer is|wanneer valt|op welke dag valt|welke dag is) (.+?)(?: dit jaar| volgend jaar)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (m.value.endsWith("volgend jaar")) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:wanneer|hoe laat) (?:komt|gaat) de zon (.*?)op(.*)|(?:wanneer|hoe laat) is (?:de )?zonsopkomst(.*)|wanneer wordt het licht(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4))}" },
        r("(?:wanneer|hoe laat) gaat de zon (.*?)onder(.*)|(?:wanneer|hoe laat) is (?:de )?zonsondergang(.*)|wanneer wordt het donker(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4))}" },
        // Spelling.
        r("hoe (?:spel|schrijf) je (?:het woord )?(.+)|hoe wordt (?:het woord )?(.+) (?:gespeld|geschreven)|spel (?:het woord )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        // Things to remember.
        r("wat (?:weet|onthoud) je(?: nog)?|wat heb ik je verteld(?: te onthouden)?", "what do you remember"),
        r("wat weet je (?:over|van) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("onthoud (?:goed )?dat (.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("vergeet alles(?: wat je weet| wat ik je verteld heb)?", "forget everything"),
        r("vergeet (?:dat |het van )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("hoe zeg je (.+) in het (\\p{L}+)|wat is (.+) in het (\\p{L}+)|vertaal (.+) (?:naar|in) het (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("wat (?:speelt|draait) er(?: nu| op dit moment)?|wat wordt er (?:nu )?(?:gespeeld|afgespeeld)", "what's playing"),
        // Notes and lists.
        r("(?:zet|voeg|schrijf) (.+?) (?:op|aan|toe aan|bij) (?:de |mijn )?(\\p{L}*lijst(?: .+)?)(?: toe)?") { m -> "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2))} list" },
        r("(?:maak|begin|start)(?: een)?(?: nieuwe)? lijst(?: (?:voor|genaamd|met de naam))? (.+?)(?: aan)?|(?:maak|begin|start)(?: een)?(?: nieuwe)? (\\p{L}+lijst)(?: aan)?|nieuwe (\\p{L}+lijst)") { m ->
            "start a list called ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:maak|schrijf)$ME(?: een)? notitie(?: dat| :)? ?(.*)|noteer(?: dat)? (.+)|notitie (.+)|onthoud(?: dat)? (.+)") { m ->
            val t = m.g(1) + m.g(2) + m.g(3) + m.g(4); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:ga|open)(?: naar)?(?: de (?:site|website))? ([a-z0-9-]+(?: punt | ?\\. ?| )(?:com|nl|be|org|net|eu|io|co uk))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:punt|\\.) ?| (?=com|nl|be|org|net|eu|io|co uk)"), ".").replace(" ", "") },
        r("hoe lang (?:doe ik er over|doe ik erover|duurt het|ben ik onderweg|rijd ik|fiets ik|loop ik)(?: (?:naar|tot))?(.*)|hoe lang naar (.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1) + m.g(2)); val dest = destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:navigeer|navigatie|breng (?:me|mij|ons)|rijd (?:me|mij|ons)|route|routebeschrijving)(?: (?:naar|tot))? (.+)|hoe kom ik( lopend| te voet| met de fiets| op de fiets| met de auto| met het ov| met de trein| met de bus)? (?:naar|bij) (.+)|(?:ik wil|laten we) naar (.+?)(?: gaan| rijden)?") { m ->
            var (d, mode) = travelMode(" " + m.g(1) + m.g(3) + m.g(4) + m.g(2))
            var avoid = ""
            Regex(" (?:zonder (snelwegen?|tol|tolwegen|veerboten|veerponten|ponten)|(?:en )?(snelwegen|tolwegen|tol|veerboten|ponten) vermijden)").find(" $d")?.let { a ->
                val w = a.groupValues[1] + a.groupValues[2]
                avoid = " avoiding " + when { w.startsWith("tol") -> "tolls"; w.startsWith("veer") || w.startsWith("pont") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" via (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            if (d.isBlank()) null else "navigate to ${destination(d)}$mode$avoid$via" },
        r("waar is (?:de |het )?(?:dichtstbijzijnde|dichtsbijzijnde|eerstvolgende) (.+)|(?:zoek|vind)$ME (?:een |de |het )?(.+?) in de buurt|(?:is er )?(?:een )?(.+?) in de buurt") { m -> "where is the nearest ${kind(m.g(1) + m.g(2) + m.g(3))}" },
        r("toon$ME (.+?) op de kaart") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:batterij|accu|batterijniveau|batterijpercentage|accuniveau|batterijstatus)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(koptelefoon|oordopjes|oortjes|earbuds|horloge|smartwatch|tablet|computer|laptop|auto|speaker|luidspreker|controller|muis|toetsenbord|pen|kindle|step|fiets|e bike)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + mapOf("koptelefoon" to "headphones", "oordopjes" to "earbuds", "oortjes" to "earbuds", "earbuds" to "earbuds",
                "horloge" to "watch", "smartwatch" to "watch", "tablet" to "tablet", "computer" to "computer", "laptop" to "laptop", "auto" to "car",
                "speaker" to "speaker", "luidspreker" to "speaker", "controller" to "controller", "muis" to "mouse", "toetsenbord" to "keyboard", "pen" to "pen",
                "kindle" to "kindle", "step" to "scooter", "fiets" to "bike", "e bike" to "bike").getValue(other.value)
            else if (!Regex("besparing|bespaarder|spaar").containsMatchIn(m.value)) "battery" else null },
        r("hoe vol is (?:mijn |de )?telefoon", "battery"),

        // Videos and photos.
        r("(?:toon|zoek|speel)$ME (?:video's|videos|filmpjes|video) (?:van|over|met) (.+?)(?: op youtube)?") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:toon|open)$ME(?: mijn| de)? (?:foto's|fotos)(?: (?:van|uit) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:open|start)(?: de app| app)?(?: de| het| mijn)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:zoek|google)(?: (?:op internet|op google|online))?(?: naar| op)? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:waar|wat|wanneer|wie|welke?|hoe) .*(?<!\\p{L})(?:mijn|ik|we|wij|ons|onze|me|mij)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
