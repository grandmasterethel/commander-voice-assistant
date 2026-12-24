package app.errand.command.lang

/** Italian commands, rewritten into the English Commander's parser understands. */
object Italian : Language("it") {
    private val numberValues = mapOf(
        "zero" to 0, "uno" to 1, "una" to 1, "un" to 1, "due" to 2, "tre" to 3, "tré" to 3, "quattro" to 4, "cinque" to 5, "sei" to 6,
        "sette" to 7, "otto" to 8, "nove" to 9, "dieci" to 10, "undici" to 11, "dodici" to 12, "tredici" to 13, "quattordici" to 14,
        "quindici" to 15, "sedici" to 16, "diciassette" to 17, "diciotto" to 18, "diciannove" to 19,
        "venti" to 20, "vent" to 20, "trenta" to 30, "trent" to 30, "quaranta" to 40, "quarant" to 40, "cinquanta" to 50, "cinquant" to 50,
        "sessanta" to 60, "sessant" to 60, "settanta" to 70, "settant" to 70, "ottanta" to 80, "ottant" to 80, "novanta" to 90, "novant" to 90,
    )
    private val numberParts = (numberValues.keys + listOf("cento", "cent", "mille", "mila")).sortedByDescending { it.length }

    /** "ventitré" → venti, tré; "duecentoquaranta" → due, cento, quaranta. */
    private fun splitNumber(w: String): List<String>? {
        if (w.isEmpty()) return emptyList()
        for (p in numberParts) if (w.startsWith(p)) splitNumber(w.removePrefix(p))?.let { return listOf(p) + it }
        return null
    }

    private val num = NumberWords(
        values = numberValues, hundred = setOf("cento", "cent"), thousand = setOf("mille", "mila"), joins = setOf("e"),
        split = { w -> splitNumber(w)?.takeIf { it.size > 1 && it.none { p -> p == "un" || p == "una" } } },
    )

    override fun numbers(text: String) = num.convert(text.replace(Regex("(?<=^| )(un|l)'(?=ora )"), "$1 ").replace(Regex("(?<=^| )all'una"), "alle 1"))

    override val remindMe = "ricordami"
    override val remindConnector = "di |che |d' ?|per "
    override val joinWord = "e"
    override val joiners = " (?:e poi|poi|e dopo|e anche|e) "
    override val fillers = listOf(
        "per favore", "per piacere", "per cortesia", "grazie", "ehm+", "allora", "dunque", "ok", "okay", "va bene", "senti", "ehi", "ciao",
        "commander", "puoi", "potresti", "mi puoi", "mi potresti", "riesci a", "vorrei che tu", "voglio che tu", "voglio", "vorrei", "mi piacerebbe",
    )

    override val yes = Regex("^(?:assolutamente|certamente|volentieri|d'accordo|perfetto|va bene|mandalo|invialo|esatto|giusto|sicuro|certo|okay|vai|dai|sì|si|ok)(?: |$)")
    override val no = Regex("^(?:assolutamente no|lascia perdere|lascia stare|non mandarlo|non inviare|non mandare|non adesso|per niente|no grazie|non ora|annulla|basta|stop|mai|no)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:il |la )?(?:prim[oa]|numero uno|uno|una)$"),
        Regex("^(?:il |la )?(?:second[oa]|numero due|due)$"),
        Regex("^(?:il |la )?(?:terz[oa]|numero tre|tre)$"),
    )
    override val last = Regex("^(?:l')?ultim[oa]$")

    private val months = mapOf(
        "gennaio" to "january", "febbraio" to "february", "marzo" to "march", "aprile" to "april", "maggio" to "may", "giugno" to "june",
        "luglio" to "july", "agosto" to "august", "settembre" to "september", "ottobre" to "october", "novembre" to "november", "dicembre" to "december",
    )
    private val days = mapOf(
        "lunedì" to "monday", "lunedi" to "monday", "martedì" to "tuesday", "martedi" to "tuesday", "mercoledì" to "wednesday",
        "mercoledi" to "wednesday", "giovedì" to "thursday", "giovedi" to "thursday", "venerdì" to "friday", "venerdi" to "friday",
        "sabato" to "saturday", "domenica" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: String, m: Int) = "${h}:${m.toString().padStart(2, '0')}"
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")

    private const val AT = "(?:alle |all'|alle ore |verso le |per le |a )"

    override val words by lazy { listOf(
        w("(\\d+),(\\d+)", "$1.$2"),
        // Clock times: "alle 7 e 30", "alle 7 e mezza", "alle 19".
        w("$AT(\\d{1,2}) e (\\d{1,2})(?: minuti)?") { m -> "at " + hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2})[:.](\\d{2})") { m -> "at " + hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) e mezz[ao]") { m -> "at " + hm(m.groupValues[1], 30) },
        w("$AT(\\d{1,2}) e un quarto") { m -> "at " + hm(m.groupValues[1], 15) },
        w("$AT(\\d{1,2}) meno un quarto") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 45) },
        w("$AT(\\d{1,2}) meno (\\d{1,2})") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 60 - m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2})(?: in punto)?") { m -> "at " + hm(m.groupValues[1], 0) },
        w("(?:a |verso )mezzogiorno(?: e mezz[ao])?") { m -> if (m.value.contains("mezz")) "at 12:30 pm" else "at noon" },
        w("(?:a |verso )mezzanotte") { "at midnight" }, w("mezzogiorno") { "noon" }, w("mezzanotte") { "midnight" },
        w("(\\d+:\\d+) (?:del mattino|di mattina|della mattina|di mattino)", "$1 am"),
        w("(\\d+:\\d+) (?:del pomeriggio|di pomeriggio|di sera|della sera|di notte|della notte)", "$1 pm"),
        // Lengths of time.
        w("mezz'ora|mezz ora|mezzora|1 mezz'ora") { "30 minutes" }, w("(?:1 )?quarto d'ora|(?:1 )?quarto d ora") { "15 minutes" },
        w("tre quarti d'ora|3 quarti d'ora") { "45 minutes" },
        w("(\\d+) or[ae] e mezz[ao]") { m -> "${m.groupValues[1].toInt() * 60 + 30} minutes" },
        w("(?:tra|fra|entro) (\\d+)", "in $1"), w("per un'? ?ora", "for 1 hour"), w("per mezz'? ?ora", "for 30 minutes"), w("per (\\d+) or[ae]", "for $1 hours"), w("per (\\d+) minut[oi]", "for $1 minutes"),
        // Days.
        w("dopodomani") { "in 2 days" }, w("oggi pomeriggio|questo pomeriggio") { "this afternoon" }, w("oggi") { "today" },
        w("domattina|domani mattina") { "tomorrow morning" }, w("domani sera") { "tomorrow evening" }, w("domani") { "tomorrow" }, w("ieri") { "yesterday" },
        w("stasera|stanotte|questa sera|questa notte") { "tonight" }, w("stamattina|stamani|questa mattina") { "this morning" },
        w("(?:la |di |in )?mattina") { "morning" }, w("(?:la |di )?sera") { "evening" }, w("(?:il |di )?pomeriggio") { "afternoon" },
        w("(?:la )?settimana prossima|(?:la )?prossima settimana") { "next week" }, w("questa settimana") { "this week" },
        w("(?:questo |il |nel )?(?:fine settimana|weekend|week end)") { "this weekend" }, w("(?:il )?mese prossimo|(?:il )?prossimo mese") { "next month" },
        w("(?:il |la )?($dayRx) prossim[oa]|(?:il |la )?prossim[oa] ($dayRx)") { m -> "next " + days.getValue(m.groupValues[1].ifEmpty { m.groupValues[2] }) },
        w("(?:il |la |di |per )?($dayRx)(?: mattina| sera)?") { m -> "on " + days.getValue(m.groupValues[1]) + when { m.value.endsWith("mattina") -> " morning"; m.value.endsWith("sera") -> " evening"; else -> "" } },
        w("(?:il |l')?(\\d{1,2}) ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("(?:il )?primo ($monthRx)") { m -> "on " + months.getValue(m.groupValues[1]) + " 1" },
        w("il (\\d{1,2})") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("or[ae]", "hours"), w("minut[oi]", "minutes"), w("second[oi]", "seconds"), w("giorn[oi]", "days"), w("settiman[ae]", "weeks"),
        // Places for place reminders.
        w("quando (?:arrivo|torno|rientro|sono|sarò) a casa|quando torno|quando rientro") { "when i get home" },
        w("quando (?:esco|parto|vado via) (?:di casa|da casa)|quando lascio casa") { "when i leave home" },
        w("quando (?:arrivo|sono|sarò) (?:al lavoro|in ufficio)") { "when i get to work" },
        w("quando (?:esco|vado via|parto) (?:dal lavoro|dall'ufficio)") { "when i leave work" },
        w("quando (?:vado|passo|arrivo|sono) (?:al |alla |allo |in |a |all'|dal |dalla )($kindRx)") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+) ?(?:%|per cento|percento)", "$1%"), w("(?:a |al )(\\d+%)", "to $1"),
        w("(?:al )?massimo|al max") { "max" }, w("(?:al )?minimo|al min") { "min" },
    ) }

    override val places = mapOf(
        "londra" to "london", "parigi" to "paris", "berlino" to "berlin", "mosca" to "moscow", "pechino" to "beijing", "new york" to "new york",
        "nuova york" to "new york", "lisbona" to "lisbon", "varsavia" to "warsaw", "bruxelles" to "brussels", "ginevra" to "geneva",
        "vienna" to "vienna", "il cairo" to "cairo", "cairo" to "cairo", "atene" to "athens", "copenaghen" to "copenhagen", "edimburgo" to "edinburgh",
        "monaco di baviera" to "munich", "venezia" to "venice", "firenze" to "florence", "milano" to "milan", "napoli" to "naples",
        "torino" to "turin", "genova" to "genoa", "siviglia" to "seville", "barcellona" to "barcelona", "madrid" to "madrid", "roma" to "rome",
        "tokyo" to "tokyo", "los angeles" to "los angeles", "san francisco" to "san francisco", "sydney" to "sydney", "dubai" to "dubai",
        "istanbul" to "istanbul", "gerusalemme" to "jerusalem", "città del capo" to "cape town", "città del messico" to "mexico city",
        "singapore" to "singapore", "stati uniti" to "united states", "regno unito" to "united kingdom", "inghilterra" to "england",
        "scozia" to "scotland", "irlanda" to "ireland", "germania" to "germany", "spagna" to "spain", "francia" to "france", "italia" to "italy",
        "svizzera" to "switzerland", "austria" to "austria", "paesi bassi" to "netherlands", "olanda" to "netherlands", "belgio" to "belgium",
        "portogallo" to "portugal", "grecia" to "greece", "cina" to "china", "giappone" to "japan", "india" to "india", "australia" to "australia",
        "nuova zelanda" to "new zealand", "canada" to "canada", "brasile" to "brazil", "messico" to "mexico", "russia" to "russia",
        "argentina" to "argentina", "egitto" to "egypt", "marocco" to "morocco", "turchia" to "turkey", "polonia" to "poland", "svezia" to "sweden",
        "norvegia" to "norway", "danimarca" to "denmark", "finlandia" to "finland", "california" to "california", "florida" to "florida",
        "sicilia" to "sicily", "sardegna" to "sardinia",
    )

    override val placeKinds = mapOf(
        "farmacia" to "pharmacy", "panetteria" to "bakery", "panificio" to "bakery", "forno" to "bakery", "distributore" to "petrol station",
        "benzinaio" to "petrol station", "stazione di servizio" to "petrol station", "supermercato" to "supermarket", "alimentari" to "convenience store",
        "bar" to "cafe", "caffè" to "cafe", "ristorante" to "restaurant", "ospedale" to "hospital", "banca" to "bank", "bancomat" to "atm",
        "stazione" to "train station", "parcheggio" to "car park", "posta" to "post office", "ufficio postale" to "post office", "albergo" to "hotel",
        "hotel" to "hotel", "pub" to "pub", "libreria" to "bookshop", "biblioteca" to "library", "cinema" to "cinema", "museo" to "museum",
        "parco" to "park", "spiaggia" to "beach", "scuola" to "school", "chiesa" to "church", "pizzeria" to "pizzeria", "bagno pubblico" to "toilets",
        "bagni pubblici" to "toilets", "palestra" to "gym", "macelleria" to "butcher", "fioraio" to "florist", "ferramenta" to "hardware store",
        "centro commerciale" to "shopping mall", "aeroporto" to "airport", "lavanderia" to "laundry", "medico" to "doctors", "dentista" to "dentist",
        "veterinario" to "vet", "polizia" to "police", "questura" to "police", "comune" to "town hall", "mercato" to "marketplace", "negozio" to "shop",
    )

    private val settings = linkedMapOf(
        "(?:il )?wi ?fi|(?:il )?wifi" to "wifi", "(?:il )?bluetooth" to "bluetooth",
        "(?:la )?torcia(?: elettrica)?|(?:la )?luce del telefono|(?:il )?flash" to "flashlight", "(?:la )?modalità aereo" to "airplane mode",
        "(?:i )?dati(?: mobili| cellulare)?|(?:il )?[45]g" to "mobile data", "(?:la )?posizione|(?:il )?gps|(?:la )?localizzazione" to "location",
        "(?:l')?hotspot|(?:il )?tethering|(?:il )?router portatile" to "hotspot", "(?:la )?modalità scura|(?:il )?tema scuro" to "dark mode",
        "(?:il )?risparmio (?:energetico|batteria)|(?:la )?modalità risparmio(?: energetico| batteria)?" to "battery saver",
        "(?:la )?rotazione(?: automatica)?" to "auto rotate", "(?:l')?nfc" to "nfc", "(?:la )?luminosità (?:automatica|adattiva)" to "adaptive brightness",
        "(?:la )?(?:modalità )?non disturbare" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|messaggio|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})(?:in|nella|nel|dentro) (?:la |il |l'|mia |mio )?(?:camera(?: da letto)?|cucina|soggiorno|salotto|bagno|sala da pranzo|studio|ufficio|garage|cantina|soffitta|corridoio|ingresso|frigo|frigorifero|congelatore|giardino|balcone|terrazzo|terrazza|casa)(?!\\p{L})|(?<!\\p{L})dentro casa(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest) + " "
        var place = ""
        Regex(" (?:nella|alla|per|nel|sul|ad|in|su|al|a) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the )((?:il |la |lo |l')?[^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim()
            place = when (p) { "casa", "casa mia" -> "home"; "lavoro", "il lavoro" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " a piedi" to " walking", " in bici(?:cletta)?" to " by bike", " in (?:macchina|auto)" to " by car",
            " (?:con i |coi )?mezzi(?: pubblici)?| in (?:treno|autobus|bus|metro|metropolitana|tram)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String = when (d.trim()) {
        "casa", "a casa", "casa mia", "la casa" -> "home"
        "lavoro", "il lavoro", "al lavoro", "ufficio", "l'ufficio", "in ufficio" -> "work"
        else -> asSaid(d.trim())
    }

    private fun message(rest: String): String {
        var who = rest; var app = ""; var body = ""
        Regex(" (?:per dirgli|per dirle|per dire|dicendo|che dice|e digli|e dille|e di')(?: che)? (.+)$| che (.+)$").find(who)?.let { m ->
            body = m.groupValues[1].ifEmpty { m.groupValues[2] }; who = who.substring(0, m.range.first)
        }
        Regex(" (?:su|con|via|tramite|per|in) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        if (app == "messaggio") app = "sms"
        who = who.replace(Regex("^(?:ad|a) "), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "per cento di|percento di|per 100 di|per 100 del|per 100 della|per cento del|per cento della|% di" to "percent of", "per 100|per cento|percento" to "percent",
        "per cento di|percento di|% di" to "percent of", "più" to "plus", "meno" to "minus", "moltiplicato per|per|x|volte" to "times",
        "diviso per|diviso" to "divided by", "al quadrato" to "squared", "al cubo" to "cubed", "radice quadrata di" to "square root of",
        "elevato alla|elevato a" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "virgola|punto", "e mezzo|e mezza", "e un quarto").replace(Regex("^(?:il|lo|la|i|gli|le|l') "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val units = mapOf(
        "chilometri|chilometro|km" to "kilometres", "metri|metro" to "metres", "centimetri|centimetro|cm" to "centimetres",
        "millimetri|millimetro|mm" to "millimetres", "miglia|miglio" to "miles", "piedi|piede" to "feet", "pollici|pollice" to "inches",
        "iarde|iarda" to "yards", "chili|chilo|chilogrammi|chilogrammo|kg" to "kilograms", "grammi|grammo" to "grams", "libbre|libbra" to "pounds",
        "once|oncia" to "ounces", "litri|litro" to "litres", "millilitri|ml" to "millilitres", "centilitri|cl" to "centilitres", "tazze|tazza" to "cups",
        "cucchiai|cucchiaio" to "tablespoons", "cucchiaini|cucchiaino" to "teaspoons", "galloni|gallone" to "gallons",
        "gradi celsius|celsius|gradi centigradi|gradi" to "celsius", "gradi fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin",
        "euro" to "euros", "dollari|dollaro" to "dollars", "sterline|sterlina" to "pounds", "yen" to "yen", "franchi svizzeri|franco svizzero" to "swiss francs",
        "ore|ora" to "hours", "minuti|minuto" to "minutes", "secondi|secondo" to "seconds", "giorni|giorno" to "days", "settimane|settimana" to "weeks",
        "chilometri orari|chilometri all'ora|km h" to "kilometres per hour", "miglia orarie|miglia all'ora" to "miles per hour",
        "ettari|ettaro" to "hectares", "metri quadri|metri quadrati" to "square metres",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "virgola|punto", "e mezzo|e mezza", "e un quarto") + " "
        units.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:di |d')?(?:$k) "), " $v ") }
        return t.trim()
    }

    /** "le 7" → "alle 7": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:per|verso|intorno al?le) (?:le |l')"), "alle ")
        return slot(if (Regex("^(?:alle|all'|a |ad |verso|mezzogiorno|mezzanotte|domani|stasera|oggi|tra|fra|il |la |lunedì|martedì|mercoledì|giovedì|venerdì|sabato|domenica)").containsMatchIn(t)) t else "alle $t")
    }

    override val holidayNames = mapOf(
        "vigilia di natale" to "christmas eve",
        "natale" to "christmas",
        "santo stefano" to "boxing day",
        "ultimo dell'anno|san silvestro|notte di san silvestro" to "new year's eve",
        "capodanno|primo dell'anno" to "new year's day",
        "halloween" to "halloween",
        "san valentino" to "valentine's day",
        "pesce d'aprile|primo aprile" to "april fool's day",
        "san patrizio" to "st patrick's day",
        "pasqua" to "easter",
        "venerdì santo" to "good friday",
        "pasquetta|lunedì dell'angelo" to "easter monday",
        "festa della mamma" to "mother's day",
        "festa del papà" to "father's day",
        "ringraziamento|giorno del ringraziamento" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("inglese" to "english", "italiano" to "italian", "tedesco" to "german", "francese" to "french", "spagnolo" to "spanish", "portoghese" to "portuguese", "olandese" to "dutch", "svedese" to "swedish", "norvegese" to "norwegian", "danese" to "danish", "finlandese" to "finnish", "polacco" to "polish", "russo" to "russian", "ucraino" to "ukrainian", "giapponese" to "japanese", "cinese" to "chinese", "coreano" to "korean", "arabo" to "arabic", "greco" to "greek", "turco" to "turkish", "latino" to "latin", "catalano" to "catalan")

    private val HOMES = setOf("casa", "a casa", "casa mia")

    override val rules by lazy { listOf(
        r("annulla|lascia stare|lascia perdere|niente|non importa|dimentica|basta così|no grazie|zitto|silenzio|ciao ciao|arrivederci|è tutto|nient'altro", "never mind"),
        r("quant[ie] (?:cose|articoli|voci|elementi) (?:ci sono )?(?:sulla|nella) (?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa)") { m -> "how many items on my ${listEn(m.g(1))}" },
        r("(?:cosa|che cosa|che) c(?:'| )è (?:sulla|nella) (?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa)|(?:leggi|leggimi) (?:la )?(?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa)") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("stop|basta|fermati|ferma", "stop"),

        // Taxis and ride apps.
        r("(?:chiamami|chiamaci|chiama|prenotami|prenota|ordinami|ordina|trovami|trova)(?: un)? (taxi|uber|lyft|waymo|bolt|passaggio)(?: (?:fino alla|fino al|fino a|per|alla|allo|al|a|in) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:ho bisogno di|abbiamo bisogno di|voglio|vogliamo|vorrei|vorremmo) un (taxi|uber|lyft|waymo|bolt|passaggio)(?: (?:fino alla|fino al|fino a|per|alla|allo|al|a|in) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:fai partire|programma|impostami|aggiungi|imposta|mettimi|inizia|attiva|metti|avvia|fammi|crea)(?: un| il)? (?:timer|conto alla rovescia|countdown|cronometro)(?: (?:di|da|per) | )(.+?)(?: per (?:il |la |lo |i |le |gli |l')(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:timer|conto alla rovescia)(?: (?:di|da|per) | )(.+?)(?: per (?:il |la |lo |i |le |gli |l')(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:imposta|metti|avvia|crea)(?: un)? (?:timer|conto alla rovescia)", "set a timer"),
        r("(?:annulla|cancella|ferma|stoppa|elimina|spegni|togli)(?: il| i| tutti i)? (?:timer|conto alla rovescia|countdown)(.*)") { m ->
            if (m.value.contains("tutti")) "cancel all timers" else "cancel the timer" },
        r("(?:fammi vedere|mostrami|mostra|apri)(?: il| i)?(?: miei| mio)? timer|i miei timer|quanto manca(?: al timer)?", "show my timers"),

        // Alarms.
        r("(?:svegliami|sveglia mi|svegliarmi) (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("(?:programma|impostami|aggiungi|imposta|mettimi|attiva|metti|punta|crea)(?: una| la)? sveglia (.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("sveglia (?!a )(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:imposta|metti|crea)(?: una)? sveglia", "set an alarm"),
        r("(?:annulla|cancella|elimina|disattiva|togli|spegni|rimuovi)(?: la| le| tutte le)?(?: mia| mie)? (sveglie?)(?: (?:delle ore|per le|delle|della|dell'|alle|di))?(.*)") { m ->
            when {
                m.value.contains("tutte") || m.g(1) == "sveglie" -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("(?:fammi vedere|mostrami|mostra|apri)(?: le)?(?: mie)? sveglie|quali sono le mie sveglie|le mie sveglie", "show my alarms"),
        r("(?:posticipa|rimanda|snooze|altri (?:5|cinque|dieci|10) minuti)(?: la sveglia)?", "snooze"),

        // Reminders.
        r("(?:quali sono|mostrami|leggimi|mostra|elenca|leggi|dimmi)(?: i)?(?: miei)? promemoria(.*)|i miei promemoria(.*)|ho (?:dei |qualche )?promemoria(.*)", "what are my reminders"),
        r("(?:ricordami|ricorda mi|ricordarmi|ricordatemi|ricordaci)(?: (?:di|che|per) | d'| )(.+)") { m -> remind(m.g(1)) },
        r("(?:programma|aggiungi|imposta|mettimi|metti|fammi|crea)(?: un)? promemoria(?: (?:per|di|che) | d'|: | )(.+)") { m -> remind(m.g(1)) },
        r("(?:crea|imposta|aggiungi|nuovo|metti)(?: un)? promemoria", "set a reminder"),

        // Calendar.
        r("(?:qual è|quando è|quand'è|quando ho|a che ora è|quando c'è)(?: il| la)?(?: mio| mia)? prossim[oa] (?:appuntamento|riunione|evento|incontro|impegno)(.*?)(?: con (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("(?:dov'è|dove è|dove si tiene|dove si trova)(?: il| la)?(?: mio| mia)? prossim[oa] (?:appuntamento|riunione|evento|incontro)(.*)", "where is my next meeting $1"),
        r("(?:cosa|che cosa|che) (?:ho|c'è|abbiamo)(?: in programma| in agenda| nel calendario| sul calendario| da fare| di impegni)?(.*)|(?:i miei impegni|la mia agenda|il mio programma|gli impegni)(?: (?:di|per))?(.*)") { m ->
            val r = slot((m.g(1) + m.g(2)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("ho (?:qualcosa|impegni|appuntamenti|riunioni|qualche impegno|qualche appuntamento)(?: in programma)?(.*)", "do i have anything $1"),
        r("(?:inserisci|programma|aggiungi|segnami|metti|segna|crea)(?: un'| una| uno| un)? (.+?) (?:nella|alla|nel|sul|al|in) (?:mio |mia )?(?:calendario|agenda)(.*)", "add $1 to my calendar $2"),
        r("(?:crea|fissa|programma|organizza|aggiungi|prendi|metti)(?: una| un)? (appuntamento|riunione|evento|incontro)(.*)") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:fammi vedere|mostrami|mostra|apri)(?: il| la)?(?: mio| mia)? (?:calendario|agenda)(.*)", "show my calendar $1"),

        // Music.
        r("pausa|metti in pausa|metti pausa|ferma la musica|stoppa la musica|stop musica|metti la musica in pausa", "pause"),
        r("(?:riprendi|continua|fai ripartire|rimetti|riparti)(?: la musica| la riproduzione)?|play", "resume"),
        r("(?:canzone|brano|traccia|pezzo) successiv[oa]|(?:la )?prossim[oa](?: canzone| brano| traccia| pezzo)?|successiv[oa]|avanti|salta(?: questa canzone| questo brano| la canzone)?|passa alla prossima|cambia canzone", "next song"),
        r("(?:canzone|brano|traccia|pezzo) precedente|precedente|indietro|torna indietro|torna alla canzone precedente", "previous song"),
        // "What song is this?": the song recognition app.
        r("che (?:canzone|brano|musica) è (?:questa|questo)|che canzone (?:sta suonando|c è)|come si chiama (?:questa canzone|questo brano)|chi canta (?:questa canzone|questa)|(?:riconosci|identifica) (?:questa canzone|questo brano)", "what song is this"),
        r("(?:rimetti|ricomincia|riascolta|ripeti|rifai)(?: questa canzone| questo brano| la canzone| il brano)?(?: da capo| dall'inizio)?", "play this song again"),
        // Podcasts go to the podcast app: "metti il mio podcast", "riproduci l'ultimo episodio di Radiolab".
        r("(?:fai partire|riproduci|ascolta|mettimi|metti|riprendi)(?: il mio| i miei| il| i| un)? podcast(?: (?:su|con) ($apps))?") { m -> "play my podcast" + on(m.g(1)) },
        r("(?:fai partire|riproduci|ascolta|mettimi|metti) (?:l'|l |il |un |lo )?(?:ultimo |nuovo )?(?:episodio|podcast) (?:di |del |della |dello )?(?:podcast )?(.+?)(?: (?:su|con) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:fammi ascoltare|fai partire|riproduci|ascolta|mettimi|metti|suona)(?: un po' di| un po di| della| la| un po')? musica(?: (?:su|con) ($apps))?") { m -> "play music" + on(m.g(1)) },
        r("(?:fai partire|riproduci|mettimi|metti|suona)(?: la mia| la)? playlist (.+?)(?: (?:su|con) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:fai partire|riproduci|mettimi|metti|suona)(?: l')?(?: )?album (.+?)(?: di (.+?))?(?: (?:su|con) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:fai partire|riproduci|mettimi|metti|suona) (?:la canzone|il brano|il pezzo) (.+?)(?: di (.+?))?(?: (?:su|con) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:fai partire|riproduci|ascolta|mettimi|metti|suona)(?: un po' di| della| dei| degli| delle| del| lo| la| il| i| gli| le)? (.+?) (?:su|con) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:riproduci|suona|fammi ascoltare)(?: un po' di| della| dei| degli| delle| del)? (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:accendi|ascolta|mettimi|metti)(?: la)? radio (.+)") { m -> "play ${asSaid(m.g(1))} radio" },

        // Volume.
        r("(?:alza|aumenta)(?: il)? (?:volume|audio)(.*)|più forte|alza", "turn up the volume $1"),
        r("(?:abbassa|diminuisci|riduci)(?: il)? (?:volume|audio)(.*)|più piano|abbassa", "turn down the volume $1"),
        r("(?:metti|imposta|porta)(?: il)? volume (?:a |al )(.+)|volume (?:a |al )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("togli l'audio|silenzia(?: il telefono)?|muto|metti in muto|disattiva l'audio|azzera il volume", "mute"),
        r("rimetti l'audio|riattiva l'audio|togli il muto", "unmute"),

        // Silent mode.
        r("(?:metti|imposta)(?: il)? telefono (?:sul|in|su) (?:modalità )?silenzios[oa]|(?:attiva la )?modalità silenziosa|silenzioso", "put the phone on silent"),
        r("(?:metti|imposta)(?: il)? telefono (?:sul|in|su) (?:modalità )?vibrazione|(?:attiva la )?modalità vibrazione|vibrazione|vibra", "put the phone on vibrate"),
        r("(?:riattiva|rimetti|attiva)(?: la)? suoneria|modalità normale|togli (?:la modalità )?silenzios[oa]", "turn the ringer on"),

        // Brightness.
        r("(?:alza|aumenta)(?: la)? luminosità(.*)|più luminoso", "turn up the brightness $1"),
        r("(?:abbassa|diminuisci|riduci)(?: la)? luminosità(.*)|meno luminoso|più scuro", "turn down the brightness $1"),
        r("(?:metti|imposta|porta)(?: la)? luminosità (?:a |al )(.+)|luminosità (?:a |al )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:accendere|accendimi|attivare|accendi|abilita|attiva|metti|apri)(?: mi)? ($settingRx)") { m -> "turn on " + setting(m.g(1)) },
        r("(?:disattivare|disabilita|disattiva|spegnere|spegnimi|spegni|chiudi|togli)(?: mi)? ($settingRx)") { m -> "turn off " + setting(m.g(1)) },

        // Camera and screen.
        r("(?:scattami|scattare|scatta|fammi|fai)(?: uno| un)? selfie(.*)", "take a selfie $1"),
        r("(?:scattami|scattare|scatta|fammi|fai)(?: una)? foto(.*)", "take a photo $1"),
        r("(?:registra|girami|gira|fai)(?: un)? video(.*)", "record a video $1"),
        r("(?:apri|avvia)(?: la)? (?:fotocamera|camera)", "open the camera"),
        r("(?:fai|cattura|scatta)(?: uno| lo)? screenshot|(?:fai|cattura)(?: una)? schermata|screenshot", "take a screenshot"),
        r("blocca(?: il telefono| lo schermo)?", "lock the screen"),
        r("(?:dov'è|dove è|trova|ritrova|fai squillare)(?: il)?(?: mio)? telefono|ho perso(?: il)?(?: mio)? telefono", "find my phone"),

        // Time and date.
        r("(?:che ora è|che ore sono|mi dici l'ora|dimmi l'ora|l'ora|ora esatta|sai che ore sono)(?: (?:negli|nelle|nella|nel|in|ad|a) (.+?))?(?: adesso| ora| in questo momento)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1)) else "" },
        r("(?:che giorno|che data|qual è la data|quanti ne abbiamo|la data)(?: è| sarà| era| abbiamo)?(?: (?:in|ad|a) (.+?))?(?: (oggi|domani|ieri|dopodomani|.+))?|(?:domani|ieri) che giorno (?:è|sarà|era)") { m ->
            val day = slot(m.g(2).ifEmpty { if (m.value.startsWith("domani")) "domani" else if (m.value.startsWith("ieri")) "ieri" else "" })
            if (m.g(1).isNotEmpty() && m.g(1) !in setOf("oggi", "domani", "ieri")) "what day is it in " + place(m.g(1))
            else when (day.ifEmpty { slot(m.g(1)) }) { "", "today" -> "what's the date"; "tomorrow" -> "what's the date tomorrow"; "yesterday" -> "what day was yesterday"; else -> "what's the date $day" } },

        // Chance.
        r("testa o croce|lancia(?: una)? moneta|tira(?: una)? moneta", "flip a coin"),
        r("(?:lancia|tirami|tira)(?: un| il| i)? (\\d+ |due |tre |quattro |cinque |sei )?dad[oi](?: a (\\d+) facce)?") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:scegli|dammi|dimmi)(?: un)? numero(?: a caso| casuale)? (?:tra|fra|da) (.+?) (?:e|a) (.+)") { m -> "pick a number between ${numbers(m.g(1))} and ${numbers(m.g(2))}" },

        // Conversions and sums.
        r("(?:conversione di|convertire|trasforma|converti) (.+?) in (.+)") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("quant[ie] (.+?) (?:ci sono )?in (.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2))}" },
        r("quant[ie] (.+?) (?:sono|fanno) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("quanto (?:valgono|fanno|sono|vale|fa) (.+?) in (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:quanto fanno|quanto fa|quanto è|quant'è|calcola) (.+)") { m -> "what is ${calcEn(m.g(1))}" },

        // Weather.
        r("(?:pioverà|piove|sta piovendo|ci sarà pioggia|è prevista pioggia|prevista pioggia|pioggia)(.*)") { m -> weather("will it rain", m.g(1)) },
        r("(?:nevicherà|nevica|sta nevicando|ci sarà neve|neve)(.*)") { m -> weather("will it snow", m.g(1)) },
        r("(?:farà|fa|sarà) caldo(.*)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:farà|fa|sarà) freddo(.*)") { m -> weather("will it be cold", m.g(1)) },
        r("(?:che temperatura (?:ci sarà|farà|c'è|fa)|quanti gradi (?:ci saranno|ci sono|farà|fa)|qual è la temperatura|la temperatura|temperatura)(?: fuori)?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("(?:che tempo (?:ci sarà|farà|c'è|fa)|com'è il tempo|come sarà il tempo|com'è il meteo|il meteo|meteo|che tempo|(?:le )?previsioni(?: del tempo| meteo)?)(.*)") { m -> weather("what's the weather", m.g(1)) },

        // Messages, calls, notifications.
        r("(?:leggimi|rileggi|leggi)(?: i| le)?(?: miei| mie)? (?:nuovi |nuove |ultimi |ultime )?(messaggi|notifiche|email|e mail|mail|sms)(?: (?:di|da) (.+?))?(?: (?:su|in) (.+))?") { m ->
            val kind = when (m.g(1)) { "messaggi", "sms" -> "messages"; "notifiche" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:ho|ci sono)(?: dei| delle| nuovi| nuove)? (?:nuovi |nuove )?(messaggi|notifiche|email|mail)(?: (?:di|da) (.+))?") { m ->
            "read my " + (if (m.g(1) == "messaggi") "messages" else if (m.g(1) == "notifiche") "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:manda|invia|scrivi|spedisci)(?: una)? (?:email|e mail|mail) (?:a |ad )(.+?)(?: (?:con oggetto|oggetto) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:spedisci|mandami|scrivi|manda|invia)(?: un)?(?: messaggio| sms| messaggino| whatsapp)?(?: (?:whatsapp|signal|telegram))? (?:a |ad )(.+)") { m -> message(m.g(1)) },
        r("(?:digli|dille|dici|di'|dì|di) (?:ad|a) (.+?) che (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:chiama|chiamare|telefona(?: a)?|fai una chiamata a|componi(?: il numero di)?|richiama) (.+?)(?: (?:in|con il|col) vivavoce)?") { m ->
            val who = m.g(1).replace(Regex(" (?:al|sul) (?:cellulare|fisso|lavoro|ufficio)$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("vivavoce")) " on speaker" else "" },

        // Tasks in Tasks.org: what's due.
        r("(?:cosa|che cosa) scade oggi|(?:quali|che) (?:attività|compiti) (?:ho|scadono)(?: per)? oggi", "what's due today"),
        r("(?:cosa|che cosa) scade domani|(?:quali|che) (?:attività|compiti) (?:ho|scadono)(?: per)? domani", "what's due tomorrow"),
        r("(?:cosa|che cosa) scade questa settimana|(?:quali|che) (?:attività|compiti) (?:ho|scadono)(?: per)? questa settimana", "what's due this week"),
        r("(?:cosa|che cosa) (?:è|c'è|c è) (?:in ritardo|scaduto)|(?:quali|che) (?:attività|compiti) sono (?:in ritardo|scaduti|scadute)", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("cosa (?:devo|dobbiamo) (?:comprare|prendere)(?: al supermercato)?", "what do i need"),
        r("(?:togli|rimuovi|elimina|cancella|leva) (.+?) dalla (?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa)") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:spunta|barra|depenna) (.+?)(?: (?:sulla|dalla|nella) (?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa))?|segna (.+?) come (?:fatto|fatta|fatti|comprato|comprata|comprati|preso|presa)(?: (?:sulla|nella) (?:mia )?(lista(?: della| delle| dei| degli| del| di| per)? .+|lista|spesa))?") { m ->
            val item = m.g(1) + m.g(3); if (pronoun(item)) null else "cross ${asSaid(item)} off my ${listEn(m.g(2) + m.g(4))}" },
        // Stopwatch.
        r("(?:ferma|stoppa|blocca|spegni)(?: il)? cronometro", "stop the stopwatch"),
        r("(?:a che punto è|quanto segna|cosa segna) il cronometro|da quanto (?:va|gira) il cronometro", "what's the stopwatch at"),
        r("(?:avvia|fai partire|inizia|metti|attiva)(?: un| il)? cronometro|cronometro", "start a stopwatch"),
        // Where I parked.
        r("(?:ricorda|ricordati|salva|segna) dove (?:ho parcheggiato|ho lasciato (?:la macchina|l(?:'| )auto)|parcheggio)|ho parcheggiato(?: la macchina| l(?:'| )auto)?(?: qui| qua)?|ho lasciato la macchina qui", "i parked here"),
        r("ho parcheggiato(?: la macchina| l(?:'| )auto)? (.+)") { m -> "i parked ${asSaid(m.g(1))}" },
        r("dove (?:ho parcheggiato|ho lasciato (?:la macchina|l(?:'| )auto))|dov(?:'| )è (?:la mia|la) (?:macchina|auto)|trova la mia (?:macchina|auto)", "where did i park"),
        r("(?:portami|guidami|riportami) (?:alla|fino alla) (?:mia )?(?:macchina|auto)", "take me to my car"),
        // Days until.
        r("quant[ie] (giorni|settimane|notti) (?:mancano |ci sono |restano |rimangono )?(?:fino )?(?:a |al |alla |allo |all(?:'| )|ad |prima di )(.+)") { m ->
            "how many ${if (m.g(1) == "settimane") "weeks" else if (m.g(1) == "notti") "sleeps" else "days"} until ${dayOrHoliday(m.g(2))}" },
        r("quanto (?:tempo )?manca (?:a |al |alla |allo |all(?:'| )|ad |fino a )(.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("quant[ie] (giorni|settimane) (?:sono passat[ie] )?(?:da |dal |dalla |dall(?:'| ))(.+)|quanto tempo è passato (?:da |dal |dalla |dall(?:'| ))(.+)") { m ->
            "how many ${if (m.g(1) == "settimane") "weeks" else "days"} since ${dayOrHoliday(m.g(2) + m.g(3))}" },
        r("(?:quando (?:è|cade)|che giorno (?:è|cade)) (.+?)(?: quest(?:'| )anno| l(?:'| )anno prossimo)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (m.value.endsWith("anno prossimo")) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:a che ora|quando) (?:sorge|sorgerà) il sole(.*)|(?:a che ora|quando) è l(?:'| )alba(.*)|(?:a che ora|quando) fa giorno(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:a che ora|quando) (?:tramonta|tramonterà) il sole(.*)|(?:a che ora|quando) è il tramonto(.*)|(?:a che ora|quando) fa buio(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        // Spelling.
        r("come si (?:scrive|scrivono) (?:la parola )?(.+)|(?:fai lo spelling di|fammi lo spelling di|sillaba) (?:la parola )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2))}" },
        // Things to remember.
        r("cosa (?:ricordi|ti ricordi)|cosa ti ho detto(?: di ricordare)?", "what do you remember"),
        r("cosa (?:sai|ricordi) (?:su|di) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("(?:ricorda|ricordati) che (.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("dimentica tutto(?: quello che (?:sai|ti ho detto))?", "forget everything"),
        r("dimentica (?:che |quello che ti ho detto su )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("come si dice (.+) in (\\p{L}+)|traduci (.+) in (\\p{L}+)|cosa (?:vuol dire|significa) (.+) in (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("cosa (?:sta suonando|c(?:'| )è in riproduzione|sto ascoltando|suona)(?: adesso| ora)?", "what's playing"),
        // Notes and lists.
        r("(?:aggiungi|metti|scrivi|segna) (.+?) (?:alla|nella|sulla) (?:mia )?(lista(?: della| delle| dei| degli| del| di)? .+|spesa)") { m ->
            "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2)).let { if (it.equals("spesa", true)) "lista della spesa" else it }} list" },
        r("(?:crea|inizia|fai|nuova)(?: una)?(?: nuova)? lista(?: (?:di|della|dei|per|chiamata))? (.+)") { m -> "start a list called ${asSaid(m.g(1))}" },
        r("(?:prendi|scrivi|crea|fai|aggiungi)(?: una)? nota(?: che| di| :)? ?(.*)|annota (?:che )?(.+)|prendi appunti? (.+)") { m ->
            val t = m.g(1) + m.g(2) + m.g(3); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:vai|apri)(?: sul| su)?(?: il sito)? ([a-z0-9-]+(?: punto | ?\\. ?)(?:com|it|org|net|eu|ch|io|es|fr|de|co uk))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:punto|\\.) ?"), ".").replace(" ", "") },
        r("(?:quanto tempo|quanto ci metto|quanto ci vuole|quanto ci si mette)(?: (?:ci vuole|ci metto|serve))?(?: per)? (?:andare|arrivare|tornare|raggiungere)(?: (?:fino a|alla|allo|all'|al|in|da|ad|a))?(.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1)); val dest = if (m.value.contains("tornare") && d.isBlank()) "home" else destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:portami|guidami|accompagnami|riportami)(?: (?:fino a|verso|alla|allo|alle|all'|al|ai|in|da|ad|a))? (.+)|(?:come si arriva|navigazione|indicazioni|come arrivo|itinerario|come vado|percorso|naviga|strada)(?: (?:fino a|verso|alla|allo|all'|per|al|ai|in|da|ad|a))? (.+)|(?:andiamo|vado|andare) (?:verso|alla|allo|all'|al|ai|in|da|ad|a) (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(1) + m.g(2) + m.g(3))
            var avoid = ""
            Regex(" evitando (?:le |i )?(autostrad[ae]|pedaggi?|traghetti)").find(" $d")?.let { a ->
                avoid = " avoiding " + when { a.groupValues[1].startsWith("pedagg") -> "tolls"; a.groupValues[1].startsWith("traghett") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" passando (?:per|da) (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            if (d.isBlank()) null else "navigate to ${destination(d)}$mode$avoid$via" },
        r("(?:dov'è|dove si trova|dove trovo|trova|cerca|c'è)(?: mi)? (?:un |una |il |la |lo |l'|uno |dei |delle )?(.+?)(?: più vicin[oaie]| qui vicino| nelle vicinanze| vicino a me| qui intorno| in zona)") { m -> "where is the nearest ${placeKind(m.g(1))}" },
        r("(?:fammi vedere|mostrami|mostra|apri) (.+?) sulla mappa") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:batteria|carica)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(auricolari|cuffie|cuffiette|orologio|smartwatch|tablet|computer|pc|portatile|macchina|auto|cassa|controller|joystick|mouse|tastiera|penna|kindle|monopattino|bici)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + mapOf("auricolari" to "earbuds", "cuffie" to "headphones", "cuffiette" to "earbuds", "orologio" to "watch", "smartwatch" to "watch",
                "tablet" to "tablet", "computer" to "computer", "pc" to "laptop", "portatile" to "laptop", "macchina" to "car", "auto" to "car", "cassa" to "speaker",
                "controller" to "controller", "joystick" to "controller", "mouse" to "mouse", "tastiera" to "keyboard", "penna" to "pen", "kindle" to "kindle",
                "monopattino" to "scooter", "bici" to "bike").getValue(other.value)
            else if (!Regex("(?<!\\p{L})risparmio(?!\\p{L})").containsMatchIn(m.value)) "battery" else null },

        // Videos and photos.
        r("(?:mostrami|fammi vedere|metti|cerca|guarda)(?: dei| un| il| i)? video (?:di |su |del |della |dei |degli |sul |sulla )(.+)") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:mostrami|fammi vedere|apri|mostra)(?: le)?(?: mie)? foto(?: (?:della|delle|degli|del|dei|di) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:fai partire|aprire|lancia|aprimi|avvia|apri)(?: l'applicazione| applicazione| l'app| app)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:ricerca|cercami|google|cerca|trova)(?: su (?:internet|google|il web))? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:dove|cosa|che cosa|che|quando|chi|quale|quali|quanto|quanti|com(?:'| )?è) .*(?<!\\p{L})(?:mio|mia|miei|mie|io|ho|noi|nostro|nostra|nostri|mi)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
