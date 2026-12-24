package app.errand.command.lang

/** Swedish commands, rewritten into the English Commander's parser understands. */
object Swedish : Language("sv") {
    private val numberValues = mapOf(
        "noll" to 0, "_en" to 1, "två" to 2, "tre" to 3, "fyra" to 4, "fem" to 5, "sex" to 6, "sju" to 7, "åtta" to 8, "nio" to 9, "tio" to 10,
        "elva" to 11, "tolv" to 12, "tretton" to 13, "fjorton" to 14, "femton" to 15, "sexton" to 16, "sjutton" to 17, "arton" to 18, "aderton" to 18,
        "nitton" to 19, "tjugo" to 20, "tjugi" to 20, "trettio" to 30, "tretti" to 30, "fyrtio" to 40, "förtio" to 40, "fyrti" to 40, "förti" to 40,
        "femtio" to 50, "femti" to 50, "sextio" to 60, "sexti" to 60, "sjuttio" to 70, "sjutti" to 70, "åttio" to 80, "åtti" to 80,
        "nittio" to 90, "nitti" to 90,
    )
    // Inside a compound, "en"/"ett" is one: "etthundra", "tjugoen", "trettioett".
    private val numberParts = (numberValues.keys - "_en" + listOf("en", "ett", "hundra", "tusen")).sortedByDescending { it.length }

    private fun splitRaw(w: String): List<String>? {
        if (w.isEmpty()) return emptyList()
        for (p in numberParts) if (w.startsWith(p)) splitRaw(w.removePrefix(p))?.let { return listOf(p) + it }
        return null
    }

    /** "tjugotre" → tjugo, tre; "tvåtusentrehundrafyrtio" → två, tusen, tre, hundra, fyrtio. */
    private fun splitNumber(w: String): List<String>? = splitRaw(w)?.map { if (it == "en" || it == "ett") "_en" else it }

    private val num = NumberWords(
        values = numberValues, hundred = setOf("hundra"), thousand = setOf("tusen"), joins = emptySet(),
        split = { w -> splitNumber(w)?.takeIf { it.size > 1 } },
    )

    private fun cardinal(w: String): Int? = if (w == "en" || w == "ett") 1 else num.convert(w).toIntOrNull()

    private val ordinalWords = mapOf(
        "första" to 1, "andra" to 2, "tredje" to 3, "fjärde" to 4, "femte" to 5, "sjätte" to 6, "sjunde" to 7, "åttonde" to 8, "nionde" to 9,
        "tionde" to 10, "elfte" to 11, "tolfte" to 12,
    )

    /** "femte" → 5, "tjugoförsta" → 21, "trettonde" → 13, "tjugonde" → 20. */
    private fun ordinalWord(w: String): Int? {
        ordinalWords[w]?.let { return it }
        Regex("^(tjugo|trettio)(\\p{L}+)$").find(w)?.let { m -> ordinalWords[m.groupValues[2]]?.let { return cardinal(m.groupValues[1])!! + it } }
        return Regex("^(\\p{L}+?)n?de$").find(w)?.let { cardinal(it.groupValues[1]) }
    }

    private const val COUNTED = "timme|timmar|minut|minuter|sekund|sekunder|dag|dagar|vecka|veckor|månad|månader|år|tärning|tärningar|kopp|koppar|liter|deciliter|kilo|mil|kilometer|meter|pund|tal|gång|grad"

    override fun numbers(text: String): String {
        var t = " $text "
        t = Regex("(?<= )(?:en|ett) och en halv(?= )").replace(t, "1.5")
        t = Regex("(?<= )(\\p{L}+) och en halv(?= )").replace(t) { m -> cardinal(m.groupValues[1])?.let { "$it.5" } ?: m.value }
        t = Regex("(?<= )(\\p{L}+) (?=(?:$monthRx) )").replace(t) { m -> ordinalWord(m.groupValues[1])?.let { "$it " } ?: m.value }
        // "en"/"ett" is "a": a number only before a length of time or a count of things.
        t = Regex("(?<= )(?:en|ett)(?= (?:$COUNTED) )").replace(t, "_en")
        return num.convert(t.trim()).replace("_en", "en")
    }

    override val remindMe = "påminn mig"
    override val remindConnector = "om att |att |om "
    override val joinWord = "och"
    override val joiners = " (?:och sedan|och sen|och så|och även|sedan|sen|och) "
    override val fillers = listOf(
        "snälla du", "snälla", "tack så mycket", "tack", "hej", "hallå", "hejsan", "eh+", "öh+", "ehm", "hm+", "okej", "ok", "commander", "alltså",
        "kan du vara snäll och", "skulle du kunna", "kan du", "kunde du", "vill du", "jag vill att du", "jag skulle vilja", "jag vill", "är du snäll",
    )

    override val yes = Regex("^(?:det stämmer|skicka det|skicka|javisst|absolut|självklart|precis|stämmer|visst|gärna|japp|okej|kör|ja|jo|ok)(?: |$)")
    override val no = Regex("^(?:skicka inte|nej tack|glöm det|inte nu|avbryt|aldrig|stopp|nej|nä|nope)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:den |det )?(?:första|nummer ett|ett|en)$"),
        Regex("^(?:den |det )?(?:andra|nummer två|två)$"),
        Regex("^(?:den |det )?(?:tredje|nummer tre|tre)$"),
    )
    override val last = Regex("^(?:den |det )?sista$")

    private val months = mapOf(
        "januari" to "january", "februari" to "february", "mars" to "march", "april" to "april", "maj" to "may", "juni" to "june",
        "juli" to "july", "augusti" to "august", "september" to "september", "oktober" to "october", "november" to "november", "december" to "december",
    )
    private val days = mapOf(
        "måndag" to "monday", "tisdag" to "tuesday", "onsdag" to "wednesday", "torsdag" to "thursday", "fredag" to "friday",
        "lördag" to "saturday", "söndag" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: Int, m: Int) = "$h:${m.toString().padStart(2, '0')}"
    private fun before(h: String) = (h.toInt() + 23) % 24
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")
    private fun hours(n: String) = if (n == "1") "1 hour" else "$n hours"

    private const val AT = "(?:klockan |kl |vid |runt |vid klockan |till klockan |till kl )"

    override val words by lazy { listOf(
        // Lengths of time ("om" is "in", "i" is "for").
        w("om (\\d+(?:\\.5)?)(?= (?:timm|minut|sekund|dag|veck|månad|år))", "in $1"),
        w("(?:i|under) (\\d+(?:\\.5)?) (timme|timmar|minut|minuter)") { m -> "for " + m.groupValues[1] + " " + m.groupValues[2] },
        // Clock times: "klockan sju", "halv åtta", "kvart i åtta", "fem i halv åtta", "tio över sju".
        w("(?:$AT)?(\\d{1,2})[:.](\\d{2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("(?:$AT)?(\\d{1,2}) (?:minuter )?i halv (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 - m.groupValues[1].toInt()) },
        w("(?:$AT)?(\\d{1,2}) (?:minuter )?över halv (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 30 + m.groupValues[1].toInt()) },
        w("(?:$AT)?halv (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]).let { if (it == 0) 12 else it }, 30) },
        w("(?:$AT)?kvart över (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), 15) },
        w("(?:$AT)?kvart i (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]), 45) },
        w("(?:$AT)?(\\d{1,2}) (?:minuter )?över (\\d{1,2})") { m -> "at " + hm(m.groupValues[2].toInt(), m.groupValues[1].toInt()) },
        w("(?:$AT)?(5|10|20|25) (?:minuter )?i (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[2]), 60 - m.groupValues[1].toInt()) },
        w("$AT(\\d{1,2}) och (\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) (\\d{2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2})") { m -> "at " + hm(m.groupValues[1].toInt(), 0) },
        w("(?:vid |vid klockan |klockan )?midnatt") { "at midnight" }, w("(?:mitt på dagen|vid lunch|klockan 12 på dagen)") { "at noon" },
        w("(\\d+:\\d+) (?:på morgonen|på förmiddagen|på natten)", "$1 am"), w("(\\d+:\\d+) (?:på eftermiddagen|på kvällen|i kväll|ikväll)", "$1 pm"),
        // Lengths of time.
        w("(?:1 |en )?halvtimme|(?:1 |en )?halv timme") { "30 minutes" }, w("(?:1 |en )?kvart") { "15 minutes" }, w("tre kvart|3 kvart") { "45 minutes" },
        w("(\\d+\\.5) (?:timme|timmar)") { m -> "${(m.groupValues[1].toDouble() * 60).toInt()} minutes" },
        w("(\\d+) (?:timme|timmar) och (\\d+) minuter?") { m -> "${m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()} minutes" },
        // Days.
        w("i övermorgon|iövermorgon|övermorgon") { "in 2 days" },
        w("(?:i morgon|imorgon) (?:bitti|förmiddag|morgon|på morgonen|på förmiddagen)") { "tomorrow morning" },
        w("(?:i morgon|imorgon) (?:kväll|på kvällen)") { "tomorrow evening" }, w("(?:i morgon|imorgon) (?:eftermiddag|på eftermiddagen)") { "tomorrow afternoon" },
        w("i eftermiddag") { "this afternoon" }, w("i kväll|ikväll|i natt|inatt") { "tonight" }, w("i förmiddag|i morse") { "this morning" },
        w("i morgon|imorgon") { "tomorrow" }, w("i dag|idag") { "today" }, w("i går|igår") { "yesterday" },
        w("på morgonen|på förmiddagen") { "morning" }, w("på kvällen") { "evening" }, w("på eftermiddagen") { "afternoon" },
        w("(?:på |alla |varje )?vardagar|varje vardag|måndag till fredag") { "every weekday" },
        w("varje dag|alla dagar|dagligen") { "every day" },
        w("(?:varje |alla )($dayRx)(?:ar)?|på ($dayRx)ar") { m -> "every " + days.getValue(m.groupValues[1].ifEmpty { m.groupValues[2] }) },
        w("nästa vecka") { "next week" }, w("(?:den här|denna) veckan?") { "this week" },
        w("(?:i |till |den här )?helgen") { "this weekend" }, w("nästa månad") { "next month" },
        w("nästa ($dayRx)|på ($dayRx) nästa vecka") { m -> "next " + days.getValue(m.groupValues[1].ifEmpty { m.groupValues[2] }) },
        w("(?:på |i )?($dayRx)(?:s?(kväll|morgon|eftermiddag))?") { m ->
            "on " + days.getValue(m.groupValues[1]) + when (m.groupValues[2]) { "kväll" -> " evening"; "morgon" -> " morning"; "eftermiddag" -> " afternoon"; else -> "" } },
        w("(?:den )?(\\d{1,2})(?: e| a)? ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("den (\\d{1,2})(?: e| a)?") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("timmar|timme|tim", "hours"), w("minuter|minut|min", "minutes"), w("sekunder|sekund", "seconds"), w("dagar|dag", "days"), w("veckor|vecka", "weeks"),
        // Places for place reminders.
        w("när jag (?:kommer hem|är hemma|kommit hem)") { "when i get home" },
        w("när jag (?:går hemifrån|lämnar hemmet|åker hemifrån|går ut)") { "when i leave home" },
        w("när jag (?:kommer (?:fram )?till|är på) (?:jobbet|kontoret|arbetet)") { "when i get to work" },
        w("när jag (?:går från|lämnar|åker från|slutar på) (?:jobbet|kontoret|arbetet)|när jag slutar jobba") { "when i leave work" },
        w("när jag (?:går till|är på|är vid|kommer till|åker till|passerar|går förbi|är i) (?:en |ett |den |det )?($kindRx)") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+(?:\\.\\d+)?) ?(?:%|procent)", "$1%"), w("(?:på|till) (\\d+(?:\\.\\d+)?%)", "to $1"),
        w("(?:på |till )?(?:max|maximum|högsta|fullt)") { "max" }, w("(?:på |till )?(?:min|minimum|lägsta)") { "min" },
    ) }

    override val places = mapOf(
        "göteborg" to "gothenburg", "köpenhamn" to "copenhagen", "moskva" to "moscow", "peking" to "beijing", "lissabon" to "lisbon",
        "warszawa" to "warsaw", "bryssel" to "brussels", "genève" to "geneva", "wien" to "vienna", "kairo" to "cairo", "aten" to "athens",
        "münchen" to "munich", "köln" to "cologne", "zürich" to "zurich", "rom" to "rome", "milano" to "milan", "venedig" to "venice",
        "florens" to "florence", "neapel" to "naples", "prag" to "prague", "kapstaden" to "cape town", "mexico city" to "mexico city",
        "haag" to "the hague", "helsingfors" to "helsinki", "åbo" to "turku", "nordkorea" to "north korea", "sydkorea" to "south korea",
        "usa" to "united states", "förenta staterna" to "united states", "storbritannien" to "united kingdom", "england" to "england",
        "skottland" to "scotland", "irland" to "ireland", "tyskland" to "germany", "spanien" to "spain", "frankrike" to "france", "italien" to "italy",
        "schweiz" to "switzerland", "österrike" to "austria", "nederländerna" to "netherlands", "holland" to "netherlands", "belgien" to "belgium",
        "grekland" to "greece", "kina" to "china", "indien" to "india", "australien" to "australia", "nya zeeland" to "new zealand",
        "kanada" to "canada", "brasilien" to "brazil", "mexiko" to "mexico", "ryssland" to "russia", "egypten" to "egypt", "marocko" to "morocco",
        "turkiet" to "turkey", "polen" to "poland", "sverige" to "sweden", "norge" to "norway", "danmark" to "denmark", "island" to "iceland",
        "kalifornien" to "california", "sicilien" to "sicily", "sardinien" to "sardinia", "thailand" to "thailand", "vietnam" to "vietnam",
    )

    override val placeKinds = mapOf(
        "apotek" to "pharmacy", "apoteket" to "pharmacy", "bageri" to "bakery", "bageriet" to "bakery", "bensinstation" to "petrol station",
        "bensinstationen" to "petrol station", "mack" to "petrol station", "macken" to "petrol station", "mataffär" to "supermarket",
        "mataffären" to "supermarket", "matbutik" to "supermarket", "matbutiken" to "supermarket", "affär" to "supermarket", "affären" to "supermarket",
        "ica" to "supermarket", "coop" to "supermarket", "närbutik" to "convenience store", "närbutiken" to "convenience store",
        "kafé" to "cafe", "kaféet" to "cafe", "café" to "cafe", "caféet" to "cafe", "fik" to "cafe", "fiket" to "cafe", "restaurang" to "restaurant",
        "restaurangen" to "restaurant", "sjukhus" to "hospital", "sjukhuset" to "hospital", "bank" to "bank", "banken" to "bank",
        "bankomat" to "atm", "bankomaten" to "atm", "uttagsautomat" to "atm", "station" to "train station", "stationen" to "train station",
        "tågstation" to "train station", "tågstationen" to "train station", "centralen" to "train station", "parkering" to "car park",
        "parkeringen" to "car park", "parkeringshus" to "car park", "post" to "post office", "posten" to "post office", "postombud" to "post office",
        "hotell" to "hotel", "hotellet" to "hotel", "pub" to "pub", "puben" to "pub", "bar" to "pub", "baren" to "pub", "bokhandel" to "bookshop",
        "bokhandeln" to "bookshop", "bibliotek" to "library", "biblioteket" to "library", "bio" to "cinema", "bion" to "cinema", "museum" to "museum",
        "museet" to "museum", "park" to "park", "parken" to "park", "strand" to "beach", "stranden" to "beach", "skola" to "school", "skolan" to "school",
        "kyrka" to "church", "kyrkan" to "church", "pizzeria" to "pizzeria", "pizzerian" to "pizzeria", "toalett" to "toilets", "toaletten" to "toilets",
        "gym" to "gym", "gymmet" to "gym", "slaktare" to "butcher", "blomsteraffär" to "florist", "blomsteraffären" to "florist",
        "järnhandel" to "hardware store", "järnhandeln" to "hardware store", "byggvaruhus" to "hardware store", "köpcentrum" to "shopping mall",
        "köpcentret" to "shopping mall", "flygplats" to "airport", "flygplatsen" to "airport", "tvättomat" to "laundry", "vårdcentral" to "doctors",
        "vårdcentralen" to "doctors", "läkare" to "doctors", "tandläkare" to "dentist", "tandläkaren" to "dentist", "veterinär" to "vet",
        "veterinären" to "vet", "polis" to "police", "polisen" to "police", "polisstation" to "police", "stadshus" to "town hall",
        "stadshuset" to "town hall", "torg" to "marketplace", "torget" to "marketplace", "systembolag" to "off licence", "systembolaget" to "off licence",
    )

    private fun kind(s: String) = placeKind(s.trim().replace(Regex("^(?:(?:närmaste|närmsta|en|ett|den|det|någon|något) )+"), ""))

    private val settings = linkedMapOf(
        "wifi(?:t)?|wi fi|wlan|trådlöst nätverk" to "wifi", "bluetooth" to "bluetooth",
        "ficklampa(?:n)?|lampan på telefonen|blixt(?:en)?|telefonens lampa" to "flashlight",
        "flygplansläge(?:t)?|flygläge(?:t)?" to "airplane mode", "mobildata(?:n)?|mobilt internet|data(?:n)?" to "mobile data",
        "plats(?:tjänster(?:na)?)?|gps(?:en)?|platsinfo|positionering(?:en)?" to "location",
        "surfzon(?:en)?|hotspot(?:en)?|internetdelning(?:en)?" to "hotspot",
        "mörkt läge|mörka läget|mörkt tema|mörka temat|nattläge(?:t)?" to "dark mode",
        "batterisparläge(?:t)?|energisparläge(?:t)?|strömsparläge(?:t)?|batterisparing(?:en)?" to "battery saver",
        "automatisk rotation|autorotation|autorotering|skärmrotation(?:en)?|rotering(?:en)?|rotation(?:en)?" to "auto rotate",
        "nfc" to "nfc", "automatisk ljusstyrka|anpassad ljusstyrka|adaptiv ljusstyrka" to "adaptive brightness",
        "stör ej(?: läge)?|stör inte(?: läge)?|stör ej läget" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})i (?:vardagsrummet|sovrummet|barnrummet|arbetsrummet|matsalen|badrummet|köket|hallen|källaren|vinden|garaget|kontoret|kylen|kylskåpet|frysen|trädgården|huset|rummet|tvättstugan)(?!\\p{L})|(?<!\\p{L})inne(?!\\p{L})|(?<!\\p{L})inomhus(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest.replace(Regex("(?<!\\p{L})(?:ute|utomhus|egentligen|då)(?!\\p{L})"), " ")) + " "
        var place = ""
        Regex(" (?:i|på|för|vid) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the |\\d)([^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim()
            place = when (p) { "jobbet", "kontoret", "arbetet" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        if (Regex("(?<!\\p{L})hemma(?!\\p{L})").containsMatchIn(r)) { place = "home"; r = r.replace(Regex("(?<!\\p{L})hemma(?!\\p{L})"), " ") }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " till fots| gående| promenerande" to " walking", " med cykel| på cykel| cyklande| med cykeln" to " by bike", " med bil| med bilen" to " by car",
            " med (?:kollektivtrafik|kollektivtrafiken|buss|bussen|tåg|tåget|tunnelbana|tunnelbanan|tuben|spårvagn|spårvagnen|pendeltåg|pendeln)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String {
        val t = d.trim().replace(Regex("^(?:till|mot) "), "")
        return when (t) {
            "", "hem", "hemmet", "mitt hem", "hemåt" -> "home"
            "jobbet", "jobb", "kontoret", "arbetet", "mitt jobb" -> "work"
            else -> asSaid(t)
        }
    }

    private fun message(rest: String, kind: String = ""): String {
        var who = rest; var app = kind; var body = ""
        Regex(" (?:och säg(?: att)?|som säger(?: att)?|med texten|att) (.+)$").find(who)?.let { m -> body = m.groupValues[1]; who = who.substring(0, m.range.first) }
        Regex(" (?:på|via|med|i) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        who = who.replace(Regex("^till "), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "procent av|% av" to "percent of", "procent" to "percent", "plus" to "plus", "minus" to "minus", "gånger|multiplicerat med|x" to "times",
        "delat med|dividerat med|delat på|delat i" to "divided by", "i kvadrat|upphöjt till 2" to "squared", "i kubik|upphöjt till 3" to "cubed",
        "kvadratroten ur|kvadratroten av|roten ur|roten av" to "square root of", "upphöjt till" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "komma", "och en halv", "och en kvart").replace(Regex("^(?:den|det) "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val unitNames = mapOf(
        "kilometer|km" to "kilometres", "meter" to "metres", "centimeter|cm" to "centimetres", "millimeter|mm" to "millimetres",
        "engelska mil|engelsk mil|miles" to "miles", "fot" to "feet", "tum" to "inches", "yard" to "yards", "kilo|kilogram|kg" to "kilograms",
        "gram|hekto" to "grams", "pund" to "pounds", "liter" to "litres", "deciliter|dl" to "decilitres", "milliliter|ml" to "millilitres",
        "centiliter|cl" to "centilitres", "koppar|kopp" to "cups", "matskedar|matsked|msk" to "tablespoons", "teskedar|tesked|tsk" to "teaspoons",
        "gallon" to "gallons", "grader celsius|celsius|grader" to "celsius", "grader fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin",
        "euro" to "euros", "dollar" to "dollars", "brittiska pund|pund sterling" to "pounds", "yen" to "yen", "schweizerfranc|franc" to "swiss francs",
        "svenska kronor|kronor|kr|krona" to "kronor", "norska kronor" to "norwegian kroner", "danska kronor" to "danish kroner",
        "timmar|timme" to "hours", "minuter|minut" to "minutes", "sekunder|sekund" to "seconds", "dagar|dag" to "days", "veckor|vecka" to "weeks",
        "kilometer i timmen|km i timmen|km h" to "kilometres per hour", "engelska mil i timmen" to "miles per hour", "hektar" to "hectares",
        "kvadratmeter" to "square metres",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "komma", "och en halv", "och en kvart") + " "
        t = t.replace(Regex(" (?:en|ett) "), " 1 ")
        unitNames.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    /** "sju" → "klockan sju": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:till|på|vid) (?=\\d|\\p{L}+$)"), "klockan ")
        return slot(if (Regex("^(?:klockan|kl |vid |runt |i morgon|imorgon|i dag|idag|i kväll|ikväll|i övermorgon|om |på |varje |alla |nästa |halv |kvart |\\d+ (?:minuter )?(?:i|över) |$dayRx)").containsMatchIn(t)) t else "klockan $t")
    }

    /** Infinitives after "kan du"/"vill du" ("kan du ringa mamma"): the command form. */
    private val infinitives = mapOf(
        "ringa" to "ring", "sätta" to "sätt", "ställa" to "ställ", "väcka" to "väck", "påminna" to "påminn", "stänga" to "stäng", "tända" to "tänd",
        "släcka" to "släck", "läsa" to "läs", "höja" to "höj", "sänka" to "sänk", "lägga" to "lägg", "skriva" to "skriv", "söka" to "sök", "köra" to "kör",
        "välja" to "välj", "låsa" to "lås", "hoppa" to "hoppa", "ge" to "ge", "säga" to "säg", "skapa" to "skapa", "ändra" to "ändra",
    )

    override fun reorder(clause: String): String {
        val first = clause.substringBefore(' ')
        val imp = infinitives[first] ?: return clause
        return imp + clause.substring(first.length)
    }

    private const val ME = "(?: mig| oss)?"

    override val holidayNames = mapOf(
        "julafton" to "christmas eve",
        "jul|julen|juldagen" to "christmas",
        "annandag jul|annandagen" to "boxing day",
        "nyårsafton" to "new year's eve",
        "nyår|nyåret|nyårsdagen" to "new year's day",
        "halloween" to "halloween",
        "alla hjärtans dag" to "valentine's day",
        "första april" to "april fool's day",
        "påsk|påsken|påskdagen" to "easter",
        "långfredag|långfredagen" to "good friday",
        "annandag påsk" to "easter monday",
        "mors dag" to "mother's day",
        "fars dag" to "father's day",
        "thanksgiving" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("engelska" to "english", "svenska" to "swedish", "tyska" to "german", "franska" to "french", "spanska" to "spanish", "italienska" to "italian", "portugisiska" to "portuguese", "nederländska" to "dutch", "holländska" to "dutch", "danska" to "danish", "norska" to "norwegian", "finska" to "finnish", "isländska" to "icelandic", "polska" to "polish", "ryska" to "russian", "ukrainska" to "ukrainian", "japanska" to "japanese", "kinesiska" to "chinese", "koreanska" to "korean", "arabiska" to "arabic", "grekiska" to "greek", "turkiska" to "turkish", "latin" to "latin")

    private val HOMES = setOf("hem", "hemma", "mig")

    override val rules by lazy { listOf(
        r("glöm det|strunta i det|avbryt|ingenting|det var inget|nej tack|hej då|hejdå|det var allt|det var bara det|tack det var allt|håll tyst|tyst med dig", "never mind"),
        r("hur många (?:saker|grejer|varor|punkter) (?:står|finns|är det) (?:på|i) (?:min |mitt |mina |vår |den )?((?:\\p{L}+ )*?\\p{L}*list(?:an|a|or)?(?: .+)?)") { m -> "how many items on my ${listEn(m.g(1))}" },
        r("stopp|stoppa|sluta|tyst", "stop"),

        // Taxis and ride apps.
        r("(?:ring|beställ|boka|skaffa|fixa|ordna)(?: mig| oss| åt mig| åt oss)? (?:en )?(taxi|uber|lyft|waymo|bolt|bil|skjuts)(?: (?:till|hem till) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:jag|vi) (?:behöver|vill ha|skulle vilja ha|vill beställa) (?:en )?(taxi|uber|lyft|waymo|bolt|skjuts)(?: (?:till|hem till) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:sätt|ställ|starta|gör|skapa)$ME(?: en| ett)? (?:timer|äggklocka|nedräkning)(?: på| för| om| i)? (.+?)(?: (?:för|till) (.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:timer|äggklocka)(?: på| för)? (.+?)(?: (?:för|till) (.+))?") { m -> "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(.+?) (?:timer|äggklocka)(?: (?:för|till) (.+))?") { m -> if (!startsWithAmount(m.g(1))) null else "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:sätt|ställ|starta|skapa)$ME(?: en)? timer", "set a timer"),
        r("(?:stoppa|stäng av|ta bort|avbryt|radera|nollställ)(?: alla| mina)? (timern|timer|timrar|timrarna|äggklockan|nedräkningen)") { m ->
            if (m.value.contains("alla") || m.g(1).startsWith("timrar")) "cancel all timers" else "cancel the timer" },
        r("visa$ME(?: mina| alla)? timrar(?:na)?|mina timrar|hur lång tid är det kvar(?: på timern)?|hur mycket tid är kvar", "show my timers"),

        // Alarms.
        r("väck (?:mig|oss) (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("(?:sätt|ställ|skapa|lägg in)$ME(?: ett| en)? (?:larm|väckning|alarm)(?: på| till| för| om)? (.+)|(?:ställ|sätt) väckarklockan(?: på| till)? (.+)") { m -> "set an alarm " + at(m.g(1) + m.g(2)) },
        r("(?:larm|alarm|väckning) (?!av|bort)(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:sätt|ställ|skapa)$ME(?: ett)? (?:larm|alarm|väckarklockan)", "set an alarm"),
        r("(?:ta bort|radera|stäng av|avbryt|stoppa|slå av)(?: alla| mina| mitt)? (larm(?:et|en)?|alarm(?:et|en)?|väckarklockan)(?: (?:klockan|kl|på|till) (.+))?") { m ->
            when {
                m.value.contains("alla") || m.g(1) == "larmen" || m.g(1) == "alarmen" -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("visa$ME(?: mina| alla)? larm(?:en)?|mina larm|vilka larm har jag", "show my alarms"),
        r("snooza|snooze|slumra|fem minuter till|5 minuter till|tio minuter till", "snooze"),

        // Reminders.
        r("(?:vilka|visa|läs upp|läs)(?: är)?(?: mina)? påminnelser(?:na)?(.*)|mina påminnelser(.*)|har jag (?:några )?påminnelser(.*)", "what are my reminders"),
        r("påminn (?:mig|oss) (.+)") { m -> remind(m.g(1)) },
        r("(?:sätt|skapa|lägg in|gör)(?: en)? påminnelse(?: om| för| att)? (.+)") { m -> remind(m.g(1)) },
        r("(?:sätt|skapa|ny|lägg in)(?: en)? påminnelse", "set a reminder"),

        // Calendar.
        r("(?:när|vad) är (?:mitt|min) nästa (?:möte|avtalade tid|bokning|händelse|aktivitet)(.*?)(?: med (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("var är (?:mitt|min) nästa (?:möte|avtalade tid|bokning)(.*)", "where is my next meeting $1"),
        r("vad (?:har jag|står det|händer)(.*?)(?: i (?:min |mitt )?(?:kalender|kalendern|almanacka|almanackan|schema|schemat))?(.*)|(?:min kalender|mitt schema|mina möten)(?: för)?(.*)") { m ->
            val r = slot((m.g(1) + " " + m.g(2) + " " + m.g(3)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("har jag (?:något|några möten|något möte|någonting|något inbokat|några planer)(.*)", "do i have anything $1"),
        r("(?:lägg till|lägg in|skriv in|boka in|sätt in)(?: ett| en)? (.+?) (?:i|till) (?:min |mitt )?(?:kalender|kalendern|almanacka|almanackan|schema)(.*)", "add $1 to my calendar $2"),
        r("(?:boka|planera|skapa)(?: ett| en)? (möte|tid|träff)(.*)") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:öppna|visa)$ME(?: min| mitt)? (?:kalender|kalendern|almanacka|almanackan|schema)(.*)", "show my calendar $1"),

        // Music.
        r("paus|pausa(?: musiken)?|stoppa musiken|stäng av musiken|sluta spela", "pause"),
        r("fortsätt(?: spela)?|återuppta(?: musiken)?|spela vidare|play", "resume"),
        r("nästa(?: låt| spår| sång)?|hoppa över(?: den här låten| låten)?|skippa(?: låten)?|byt låt", "next song"),
        r("(?:föregående|förra)(?: låt| låten| spår| spåret)?|tillbaka|backa", "previous song"),
        // "What song is this?": the song recognition app.
        r("vilken låt är (?:det här|det där|detta|det)|vad är det här för (?:låt|musik)|vad heter (?:den här låten|låten)|vem sjunger (?:det här|den här låten)|känn igen (?:den här låten|låten)", "what song is this"),
        r("spela (?:låten |den här låten |den )?igen|börja om(?: låten)?|spela om låten", "play this song again"),
        // Podcasts go to the podcast app: "spela min podd", "spela senaste avsnittet av Radiolab", "spela podden Radiolab".
        r("(?:spela|sätt på|fortsätt)$ME(?: min| mina| en)? (?:podd|podden|poddar|podcast|podcasten|poddradio)(?: (?:på|i|med) ($apps))?") { m -> "play my podcast" + on(m.g(1)) },
        r("spela$ME(?: det)?(?: senaste| nya| nyaste)? (?:avsnittet|avsnitt) (?:av|från|i|med) (?:podden |podcasten )?(.+?)(?: (?:på|i) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("spela$ME (?:podden|podcasten|podcast) (.+?)(?: (?:på|i) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:spela|sätt på)$ME(?: lite| någon| bra)? musik(?: (?:på|med|i) ($apps))?") { m -> "play music" + on(m.g(1)) },
        r("spela$ME(?: min| mina)? (?:spellista|spellistan|playlist|playlisten) (.+?)(?: (?:på|i) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("spela$ME(?: min)? (.+?) (?:spellista|playlist)(?: (?:på|i) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("spela$ME (?:albumet|skivan) (.+?)(?: (?:med|av) (.+?))?(?: (?:på|i) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("spela$ME (?:låten|sången) (.+?)(?: (?:med|av) (.+?))?(?: (?:på|i) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("spela$ME(?: något med| lite| något av| musik med| musik av)? (.+?) (?:på|i) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("spela$ME (?:något|lite|musik) (?:med|av) (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("spela$ME (.+?) (?:med|av) (.+)") { m -> "play ${asSaid(m.g(1))} by ${asSaid(m.g(2))}" },
        r("(?:spela|lyssna på)$ME (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("sätt på (?:radiokanalen |kanalen )?(.+?) radio|sätt på radiokanalen (.+)") { m -> "play ${asSaid(m.g(1) + m.g(2))} radio" },

        // Volume.
        r("(?:höj|öka|skruva upp)(?: volymen| ljudet)(.*)|volymen upp(.*)|högre|starkare", "turn up the volume $1$2"),
        r("(?:sänk|minska|skruva ner)(?: volymen| ljudet)(.*)|volymen ner(.*)|lägre|tystare", "turn down the volume $1$2"),
        r("(?:sätt|ställ|ändra) volymen (?:på|till) (.+)|volym(?:en)? (?:på |till )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("stäng av ljudet|tysta(?: telefonen)?|ljud av|mute|ljudet av", "mute"),
        r("slå på ljudet|sätt på ljudet|ljud på|ljudet på|unmute", "unmute"),

        // Silent mode.
        r("(?:sätt|ställ) (?:telefonen|mobilen|luren) (?:på|i) ljudlös(?:t)?(?: läge)?|ljudlöst läge|ljudlös|tyst läge", "put the phone on silent"),
        r("(?:sätt|ställ) (?:telefonen|mobilen|luren) (?:på|i) (?:vibration|vibrationsläge|vibrera)|vibrationsläge|vibration|vibrera", "put the phone on vibrate"),
        r("(?:slå|sätt) på ringsignalen|ringsignal(?:en)? på|normalt läge|stäng av ljudlöst", "turn the ringer on"),

        // Brightness.
        r("ljusare(.*)|(?:höj|öka) ljusstyrkan(.*)|ljusstyrkan upp(.*)", "turn up the brightness $1$2$3"),
        r("mörkare(.*)|(?:sänk|minska) ljusstyrkan(.*)|ljusstyrkan ner(.*)", "turn down the brightness $1$2$3"),
        r("(?:sätt|ställ|ändra) ljusstyrkan (?:på|till) (.+)|ljusstyrka(?:n)? (?:på |till )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:sätt|slå|knäpp|stäng) på ($settingRx)|(?:tänd|aktivera|starta|öppna) ($settingRx)|($settingRx) på") { m -> "turn on " + setting(m.g(1) + m.g(2) + m.g(3)) },
        r("(?:stäng|slå|knäpp) av ($settingRx)|(?:släck|avaktivera|inaktivera) ($settingRx)|($settingRx) av") { m -> "turn off " + setting(m.g(1) + m.g(2) + m.g(3)) },

        // Camera and screen.
        r("ta(?: en)? (?:selfie|selfiebild)(.*)", "take a selfie $1"),
        r("ta(?: ett| en)? (?:foto|bild|kort)(.*)|fota(.*)", "take a photo $1$2"),
        r("spela in(?: en| ett)? (?:video|videoklipp|film)(.*)|filma(.*)", "record a video $1$2"),
        r("öppna kameran|starta kameran", "open the camera"),
        r("ta(?: en)? (?:skärmdump|skärmbild|screenshot)|skärmdump|screenshot", "take a screenshot"),
        r("lås(?: skärmen| telefonen| mobilen)?", "lock the screen"),
        r("var är (?:min telefon|min mobil|telefonen|mobilen)|hitta (?:min telefon|min mobil)|jag hittar inte (?:min telefon|min mobil)|ring (?:min telefon|min mobil)", "find my phone"),

        // Time and date.
        r("(?:vad är klockan|hur mycket är klockan|vad är tiden|vad klockan är|klockan)(?: nu)?(?: i (.+?))?(?: nu| just nu)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1)) else "" },
        r("(?:vilken dag är det|vad är det för dag|vilket datum är det|vad är det för datum|vilket datum|vad är datumet|vilken dag var det)(?: (?:i dag|idag|i morgon|imorgon|i går|igår|i övermorgon))?(?: i (.+?))?(?: (?:i dag|idag|i morgon|imorgon|i går|igår|i övermorgon))?|(?:dagens )?datum(?:et)?") { m ->
            val v = m.value
            when {
                m.g(1).isNotEmpty() && m.g(1) !in setOf("dag", "morgon", "går", "övermorgon") -> "what day is it in " + place(m.g(1))
                Regex("i går|igår|var det").containsMatchIn(v) -> "what day was yesterday"
                v.contains("övermorgon") -> "what's the date in 2 days"
                Regex("i morgon|imorgon").containsMatchIn(v) -> "what's the date tomorrow"
                else -> "what's the date"
            } },

        // Chance.
        r("krona eller klave|singla slant|(?:kasta|slå|singla) (?:ett |en )?(?:mynt|slant)", "flip a coin"),
        r("(?:slå|kasta|rulla)(?: en| ett| (\\d+|två|tre|fyra|fem|sex))? tärning(?:ar|en|arna)?(?: med (\\d+) sidor)?") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:välj|ge mig|säg)(?: ett)?(?: slumpmässigt| slumpat)? (?:tal|nummer|siffra) (?:mellan|från) (.+?) (?:och|till) (.+)") { m ->
            fun n(s: String) = numbers(s.replace(Regex("^(?:en|ett)$"), "1"))
            "pick a number between ${n(m.g(1))} and ${n(m.g(2))}" },

        // Conversions and sums.
        r("(?:omvandla|konvertera|räkna om|översätt) (.+?) (?:till|i) (.+)") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("hur många (.+?) (?:är det |går det |finns det |blir det )?(?:på|i) (?:en |ett )?(.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2).let { if (startsWithAmount(it)) it else "1 $it" })}" },
        r("hur många (.+?) (?:är|blir) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("(?:hur mycket|vad) (?:är|blir) (.+?) i (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:hur mycket är|vad är|vad blir|räkna ut|beräkna) (.+)") { m -> if (!startsWithAmount(m.g(1)) && !m.g(1).contains("roten")) null else "what is ${calcEn(m.g(1))}" },
        r("(.+?) (?:i|till) (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },

        // Weather.
        r("(?:kommer det att regna|kommer det regna|blir det regn|regnar det|kommer det regn|regn)(.*)") { m -> weather("will it rain", m.g(1)) },
        r("(?:kommer det att snöa|kommer det snöa|blir det snö|snöar det|snö)(.*)") { m -> weather("will it snow", m.g(1)) },
        r("(?:blir det|är det) (?:varmt|hett)(.*)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:blir det|är det) kallt(.*)") { m -> weather("will it be cold", m.g(1)) },
        r("(?:hur varmt|hur kallt|hur många grader|vilken temperatur|vad är temperaturen|temperaturen)(?: (?:är det|blir det|är|blir))?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("(?:hur (?:är|blir|var) vädret|vad blir det för väder|vad är det för väder|vädret|väderprognos(?:en)?|väderleken|väder)(.*)") { m -> weather("what's the weather", m.g(1)) },

        // Messages, calls, notifications.
        r("läs(?: upp)?$ME(?: mina| de)? (?:nya |senaste |olästa )?(meddelanden|meddelandena|notiser|notiserna|aviseringar|aviseringarna|mejl|mejlen|mail|mailen|e post|sms|smsen)(?: från (.+?))?(?: (?:på|i) (.+?))?") { m ->
            val kind = when { m.g(1).startsWith("medd") || m.g(1).startsWith("sms") -> "messages"; m.g(1).startsWith("not") || m.g(1).startsWith("avis") -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("har jag (?:fått )?(?:några )?(?:nya )?(meddelanden|notiser|aviseringar|mejl|mail|sms)(?: från (.+))?") { m ->
            "read my " + (if (m.g(1).startsWith("medd") || m.g(1) == "sms") "messages" else if (m.g(1).startsWith("not") || m.g(1).startsWith("avis")) "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:skicka|skriv)(?: ett| en)? (?:mejl|mail|e post|e mail|epost) till (.+?)(?: (?:om|med ämnet|angående) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:skicka|skriv)(?: ett| en)? (sms|meddelande|textmeddelande|whatsapp|whatsappmeddelande|signalmeddelande|telegrammeddelande) till (.+)") { m ->
            val k = when { m.g(1).startsWith("whatsapp") -> "whatsapp"; m.g(1).startsWith("signal") -> "signal"; m.g(1).startsWith("telegram") -> "telegram"; m.g(1) == "sms" -> "sms"; else -> "" }
            message(m.g(2), k) },
        r("(?:sms a|smsa|messa|whatsappa) (.+?) (?:att|och säg att|och säg) (.+)") { m ->
            val k = if (m.value.startsWith("whatsapp")) "whatsapp " else if (m.value.startsWith("sms")) "sms " else ""
            "send a ${k}message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:säg till|meddela|berätta för|hälsa) (.+?) att (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("ring(?: upp| till)? (.+?)(?: (?:på|med) (?:högtalare|högtalaren|högtalartelefon))?") { m ->
            val who = m.g(1).replace(Regex(" (?:på (?:mobilen|jobbet|hemtelefonen))$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("högtalar")) " on speaker" else "" },

        // Tasks in Tasks.org: what's due.
        r("vad (?:ska|måste) (?:vara|bli) (?:klart|färdigt) (?:i ?dag)|(?:vilka|vad har jag för) uppgifter(?: har jag)?(?: för| till)? i ?dag", "what's due today"),
        r("vad (?:ska|måste) (?:vara|bli) (?:klart|färdigt) (?:i ?morgon|till i ?morgon)|(?:vilka|vad har jag för) uppgifter(?: har jag)?(?: för| till)? i ?morgon", "what's due tomorrow"),
        r("vad (?:ska|måste) (?:vara|bli) (?:klart|färdigt) (?:den här veckan|i veckan)|(?:vilka|vad har jag för) uppgifter(?: har jag)?(?: för)? (?:den här veckan|i veckan)", "what's due this week"),
        r("vad är (?:försenat|för sent)|vilka uppgifter är (?:försenade|sena)", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("(?:vad (?:står|finns|har (?:jag|vi)) (?:på|i)|läs(?: upp)?$ME|gå igenom) (?:min |mitt |mina |vår |den |det )?((?:\\p{L}+ )*?\\p{L}*list(?:an|a|or)?(?: .+)?)") { m -> "what's on my ${listEn(m.g(1))}" },
        r("vad (?:behöver|ska) (?:jag|vi) (?:köpa|handla)(?: i affären| på affären)?", "what do i need"),
        r("(?:ta bort|radera|plocka bort) (.+?) (?:från|ur|på) (?:min |mitt |mina |vår |den )?((?:\\p{L}+ )*?\\p{L}*list(?:an|a|or)?(?: .+)?)") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:stryk|bocka av|pricka av|kryssa av|kryssa för|markera) (.+?)(?: som (?:klar|klart|köpt|köpta|gjord|gjort))?(?: (?:på|i|från) (?:min |mitt |mina |vår |den )?((?:\\p{L}+ )*?\\p{L}*list(?:an|a|or)?(?: .+)?))?") { m ->
            if (pronoun(m.g(1))) null else "cross ${asSaid(m.g(1))} off my ${listEn(m.g(2))}" },
        // Stopwatch.
        r("(?:stoppa|stäng av|avsluta|nollställ) (?:stoppuret|tidtagaruret)", "stop the stopwatch"),
        r("(?:hur länge har|vad (?:står|visar)) (?:stoppuret|tidtagaruret)(?: gått| på)?", "what's the stopwatch at"),
        r("(?:starta|sätt igång|sätt på)(?: ett| en)? (?:stoppur|stoppuret|tidtagarur|tidtagaruret)|stoppur|tidtagarur", "start a stopwatch"),
        // Where I parked.
        r("(?:kom ihåg|spara|notera) var jag (?:har )?parkera(?:t|de)(?: bilen)?|spara (?:min )?parkering(?:splats|en)?|jag (?:har parkerat|parkerade|står parkerad)(?: bilen)?(?: här)?", "i parked here"),
        r("jag (?:har parkerat|parkerade|står parkerad)(?: bilen)? (.+)") { m -> "i parked ${asSaid(m.g(1))}" },
        r("var (?:har jag parkerat|parkerade jag|ställde jag bilen|står (?:min |)bilen|är (?:min |)bilen(?: parkerad)?)|hitta (?:min |)bilen", "where did i park"),
        r("(?:ta|led|guida|visa) mig (?:tillbaka )?till (?:min )?bil(?:en)?", "take me to my car"),
        // Days until.
        r("hur många (dagar|veckor|nätter) (?:är det )?(?:kvar )?(?:till|tills|innan) (.+)") { m ->
            "how many ${if (m.g(1) == "veckor") "weeks" else if (m.g(1) == "nätter") "sleeps" else "days"} until ${dayOrHoliday(m.g(2))}" },
        r("hur länge (?:är det )?(?:kvar )?(?:till|tills) (.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("hur många (dagar|veckor) (?:har gått )?sedan (.+)|hur många (dagar|veckor) sen (.+)|hur länge sedan (?:var )?(.+)") { m ->
            "how many ${if ((m.g(1) + m.g(3)) == "veckor") "weeks" else "days"} since ${dayOrHoliday(m.g(2) + m.g(4) + m.g(5))}" },
        r("(?:när|vilken dag) (?:är|infaller|blir|kommer) (.+?)(?: i år| nästa år)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (m.value.endsWith("nästa år")) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:när|vilken tid) (?:går|gick|kommer) solen upp(.*)|(?:när|vilken tid) är soluppgången(.*)|när (?:gryr det|blir det ljust)(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:när|vilken tid) (?:går|gick) solen ner(.*)|(?:när|vilken tid) är solnedgången(.*)|när blir det mörkt(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        // Spelling.
        r("hur stavas (?:ordet )?(.+)|hur stavar (?:man|du) (?:till )?(?:ordet )?(.+)|stava (?:till )?(?:ordet )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        // Things to remember.
        r("vad kommer du ihåg|vad har jag (?:sagt|bett) (?:åt )?dig att komma ihåg", "what do you remember"),
        r("vad kommer du ihåg om (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("kom ihåg att ((?:jag|min|mitt|mina|vi|vår|vårt|våra) .+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("glöm allt(?: du kommer ihåg| jag har sagt)?", "forget everything"),
        r("glöm (?:att |det om )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("hur säger (?:man|du) (.+) på (\\p{L}+)|vad (?:heter|betyder) (.+) på (\\p{L}+)|översätt (.+) till (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("vad (?:spelas|spelar du|spelar telefonen)(?: nu| just nu)?|vad är det som spelas(?: nu)?", "what's playing"),
        // Notes and lists.
        r("(?:lägg till|lägg|sätt upp|skriv upp|skriv) (.+?) (?:på|i|till) (?:min |mina )?(\\p{L}*list(?:an|a|or)?(?: .+)?)") { m -> "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2))} list" },
        r("(?:skapa|gör|starta|börja)(?: en)?(?: ny)? lista(?: (?:som heter|med namnet|kallad|för))? (.+)|(?:skapa|gör|starta|börja)(?: en)?(?: ny)? (\\p{L}+lista)|ny (\\p{L}+lista)") { m ->
            "start a list called ${asSaid(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:skriv|gör|ta)$ME(?: en)? anteckning(?: om| att| :)? ?(.*)|anteckna(?: att)? (.+)|anteckning (.+)|kom ihåg att (.+)") { m ->
            val t = m.g(1) + m.g(2) + m.g(3) + m.g(4); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:gå till|öppna|visa)(?: sidan| webbsidan| hemsidan)? ([a-z0-9-]+(?: punkt | ?\\. ?| )(?:com|se|nu|org|net|eu|io|fi|no|dk))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:punkt|\\.) ?| (?=com|se|nu|org|net|eu|io|fi|no|dk)"), ".").replace(" ", "") },
        r("hur lång tid tar det (?:att (?:ta sig|åka|gå|cykla|köra|komma) )?(?:för mig )?(.*)|hur långt är det (.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1) + m.g(2)); val dest = destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:navigera|vägbeskrivning|visa vägen|kör mig|ta mig|för mig|åk|hur tar jag mig|hur kommer jag)( till fots| gående| med cykel| på cykel| med bil| med buss| med tåg| med tunnelbanan| med kollektivtrafik)?(?: till)? (.+)|(?:jag vill|vi ska) (?:åka|köra|gå) till (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(2) + m.g(3) + m.g(1))
            var avoid = ""
            Regex(" (?:och )?(?:utan|undvik) (motorvägar|motorväg|tullar|vägtullar|biltullar|färjor|färja)").find(" $d")?.let { a ->
                val w = a.groupValues[1]
                avoid = " avoiding " + when { w.contains("tull") -> "tolls"; w.startsWith("färj") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" (?:via|förbi) (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            "navigate to ${destination(d)}$mode$avoid$via" },
        r("var (?:ligger|finns|är) (?:närmaste|närmsta|det närmaste|den närmaste) (.+)|(?:hitta|sök)$ME (?:en |ett |närmaste |närmsta )?(.+?) i närheten|(?:finns det )?(?:en |ett |något |någon )?(.+?) i närheten") { m -> "where is the nearest ${kind(m.g(1) + m.g(2) + m.g(3))}" },
        r("visa$ME (.+?) på kartan") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:batteri|batteriet|batterinivå|batterinivån|laddning|laddningen|batteriprocent)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(hörlurar|hörlurarna|lurar|lurarna|klocka|klockan|surfplatta|surfplattan|dator|datorn|laptop|laptopen|bil|bilen|högtalare|högtalaren|handkontroll|handkontrollen|mus|musen|tangentbord|tangentbordet|penna|pennan|kindle|sparkcykel|elsparkcykel|cykel|cykeln)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + when (other.value.removeSuffix("na").removeSuffix("en").removeSuffix("n").removeSuffix("et")) {
                "hörlurar", "lurar" -> "headphones"; "klocka", "klock" -> "watch"; "surfplatta", "surfplatt" -> "tablet"; "dator", "dato" -> "computer"
                "laptop", "lapto" -> "laptop"; "bil", "bi" -> "car"; "högtalare", "högtalar" -> "speaker"; "handkontroll", "handkontrol" -> "controller"
                "mus", "mu" -> "mouse"; "tangentbord" -> "keyboard"; "penna", "penn" -> "pen"; "kindle", "kindl" -> "kindle"
                "sparkcykel", "elsparkcykel", "sparkcyk", "elsparkcyk", "sparkcykl", "elsparkcykl" -> "scooter"
                else -> if (other.value.startsWith("cyk")) "bike" else "headphones" }
            else if (!Regex("sparläge|spar").containsMatchIn(m.value)) "battery" else null },

        // Videos and photos.
        r("visa$ME (?:videor|videos|videoklipp|klipp|filmer) (?:med|om|på|av) (.+?)(?: på youtube)?") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:visa|öppna)$ME(?: mina)? (?:foton|bilder|fotona|bilderna)(?: (?:från|på|av) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:öppna|starta)(?: appen)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:sök|googla|leta)(?: på nätet| på internet| på google)?(?: efter| på| upp)? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:var|vad|när|vem|vilken|vilket|vilka|hur) .*(?<!\\p{L})(?:min|mitt|mina|jag|vi|vår|vårt|våra|mig)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
