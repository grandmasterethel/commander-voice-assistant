package app.errand.command.lang

/** French commands, rewritten into the English Commander's parser understands. */
object French : Language("fr") {
    private val num = NumberWords(
        values = mapOf(
            "zéro" to 0, "un" to 1, "une" to 1, "deux" to 2, "trois" to 3, "quatre" to 4, "cinq" to 5, "six" to 6, "sept" to 7,
            "huit" to 8, "neuf" to 9, "dix" to 10, "onze" to 11, "douze" to 12, "treize" to 13, "quatorze" to 14, "quinze" to 15,
            "seize" to 16, "vingt" to 20, "vingts" to 20, "trente" to 30, "quarante" to 40, "cinquante" to 50, "soixante" to 60,
        ),
        hundred = setOf("cent", "cents"), thousand = setOf("mille"), joins = setOf("et"),
        times = { c, v -> if (v == 20 && c % 100 == 4) c - 4 + 80 else null },
    )

    override fun numbers(text: String) = num.convert(text.replace(Regex("(?<=^| )d'(?=un |une |onze )"), "de "))

    /** A time on its own ("7h", "sept heures") as a clock time: "à 7h". */
    private fun at(s: String): String = slot(if (Regex("^(?:à|a|vers|pour|dans|midi|minuit|demain|ce |cet |le |lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)(?: |$)").containsMatchIn(s.trim())) s else "à $s")

    override val remindMe = "rappelle moi"
    override val remindConnector = "de |d' ?|que |qu' ?"
    override val joinWord = "et"
    override val joiners = " (?:et puis|et ensuite|puis|ensuite|et aussi|et) "
    override val fillers = listOf(
        "s'il te plaît", "s'il te plait", "s'il vous plaît", "s'il vous plait", "stp", "svp", "merci", "euh+", "bon", "alors",
        "hé", "eh", "ok", "d'accord", "commander", "est ce que tu peux", "est ce que tu pourrais", "tu peux", "tu pourrais", "peux tu",
        "pourrais tu", "pouvez vous", "je veux que tu", "je voudrais que tu", "j'aimerais que tu", "je veux", "je voudrais", "j'aimerais",
    )

    override val yes = Regex("^(?:oui|ouais|ouai|oui oui|ok|d'accord|bien sûr|vas y|allez|envoie(?: le)?|c'est ça|exact|exactement|parfait|volontiers|carrément|absolument|si)\\b")
    override val no = Regex("^(?:ne l'envoie pas|pas maintenant|laisse tomber|n'envoie pas|pas du tout|surtout pas|non merci|annule|arrête|oublie|jamais|stop|non|nan)\\b")
    override val ordinals = listOf(
        Regex("^(?:le |la )?(?:numéro un|première|premier|1er|une|un)$"),
        Regex("^(?:le |la )?(?:numéro deux|deuxième|seconde|second|deux)$"),
        Regex("^(?:le |la )?(?:troisième|numéro trois|trois)$"),
    )
    override val last = Regex("^(?:le |la )?dernière?$")

    private val months = mapOf(
        "janvier" to "january", "février" to "february", "fevrier" to "february", "mars" to "march", "avril" to "april", "mai" to "may",
        "juin" to "june", "juillet" to "july", "août" to "august", "aout" to "august", "septembre" to "september",
        "octobre" to "october", "novembre" to "november", "décembre" to "december", "decembre" to "december",
    )
    private val days = mapOf(
        "lundi" to "monday", "mardi" to "tuesday", "mercredi" to "wednesday", "jeudi" to "thursday", "vendredi" to "friday",
        "samedi" to "saturday", "dimanche" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: String, m: Int) = "${h}:${m.toString().padStart(2, '0')}"

    override val words by lazy { listOf(
        w("(\\d+),(\\d+)", "$1.$2"),
        // "pour 2 heures": how long, not a clock time.
        w("pour (\\d+) (heures?|minutes?)", "for $1 $2"),
        // Clock times: "à 7h30", "à 7 heures et demie", "à 19 h".
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)? ?(\\d{1,2})(?: minutes?)?") { m -> "at " + hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)? et demie") { m -> "at " + hm(m.groupValues[1], 30) },
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)? et quart") { m -> "at " + hm(m.groupValues[1], 15) },
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)? moins le quart") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 45) },
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)? moins (\\d{1,2})") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 60 - m.groupValues[2].toInt()) },
        w("(?:à |a |vers |pour )(\\d{1,2}) ?h(?:eures?)?") { m -> "at " + hm(m.groupValues[1], 0) },
        w("(\\d{1,2}) ?h ?(\\d{2})") { m -> hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("(?:à |a |vers )midi et demi") { "at 12:30 pm" }, w("(?:à |a |vers )midi") { "at noon" }, w("(?:à |a |vers )minuit") { "at midnight" },
        w("midi") { "noon" }, w("minuit") { "midnight" },
        w("(\\d+:\\d+) du matin", "$1 am"), w("(\\d+:\\d+) (?:de l'après midi|de l'aprèm|du soir|de la nuit)", "$1 pm"),
        // Lengths of time.
        w("(?:1 )?demi heure") { "30 minutes" }, w("(?:1 )?quart d'heure") { "15 minutes" }, w("trois quarts d'heure|3 quarts d'heure") { "45 minutes" },
        w("(\\d+) heures? et demie") { m -> "${m.groupValues[1].toInt() * 60 + 30} minutes" },
        w("(\\d+) ?h(?= )", "$1 hours"), w("(\\d+) ?min(?= )", "$1 minutes"),
        w("(?:dans|d'ici) (\\d+)", "in $1"), w("pendant (\\d+)", "for $1"),
        // Days.
        w("après demain") { "in 2 days" }, w("aujourd'hui") { "today" }, w("demain") { "tomorrow" }, w("hier") { "yesterday" },
        w("ce soir|cette nuit") { "tonight" }, w("ce matin") { "this morning" }, w("cet après midi|cet aprèm") { "this afternoon" },
        w("(?:le |au )?matin") { "morning" }, w("(?:le |au )?soir") { "evening" }, w("(?:l')?après midi") { "afternoon" },
        w("(?:la )?semaine prochaine") { "next week" }, w("cette semaine") { "this week" }, w("(?:ce|le) week end|(?:ce|le) weekend") { "this weekend" },
        w("(?:le )?mois prochain") { "next month" },
        w("(?:le |ce )?($dayRx) prochain") { m -> "next " + days.getValue(m.groupValues[1]) },
        w("(?:le |ce )?($dayRx)(?: matin| soir)?") { m -> "on " + days.getValue(m.groupValues[1]) + when { m.value.endsWith("matin") -> " morning"; m.value.endsWith("soir") -> " evening"; else -> "" } },
        w("(?:le )?(\\d{1,2})(?:er)? ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("(?:le )?(?:1er|premier) ($monthRx)") { m -> "on " + months.getValue(m.groupValues[1]) + " 1" },
        w("le (\\d{1,2})(?:er)?") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("heures?", "hours"), w("minutes?", "minutes"), w("secondes?", "seconds"), w("jours?", "days"), w("semaines?", "weeks"),
        // Places for place reminders.
        w("quand (?:j'arrive|je rentre|je serai|je suis) (?:à la maison|chez moi)|quand je rentre") { "when i get home" },
        w("quand (?:je pars|je quitte|je sors) (?:de la maison|de chez moi|la maison)") { "when i leave home" },
        w("quand (?:j'arrive|je suis|je serai) au (?:travail|bureau|boulot)") { "when i get to work" },
        w("quand (?:je pars|je quitte|je sors) (?:du|le) (?:travail|bureau|boulot)") { "when i leave work" },
        w("quand (?:je vais|je passe|j'arrive|je suis|je serai) (?:à la |au |à l'|chez |à |aux |dans une |dans un )($kindRx)") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+) ?(?:%|pour cent|pourcent)", "$1%"), w("(?:à |au )(\\d+%)", "to $1"),
        w("(?:au |à )?maximum|à fond|au max") { "max" }, w("(?:au |à )?minimum|au min") { "min" },
    ) }

    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")

    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

    override val places = mapOf(
        "londres" to "london", "paris" to "paris", "new york" to "new york", "pékin" to "beijing", "moscou" to "moscow",
        "tokyo" to "tokyo", "rome" to "rome", "lisbonne" to "lisbon", "varsovie" to "warsaw", "bruxelles" to "brussels",
        "genève" to "geneva", "vienne" to "vienna", "le caire" to "cairo", "athènes" to "athens", "copenhague" to "copenhagen",
        "édimbourg" to "edinburgh", "munich" to "munich", "venise" to "venice", "florence" to "florence", "milan" to "milan",
        "naples" to "naples", "séville" to "seville", "barcelone" to "barcelona", "berlin" to "berlin", "madrid" to "madrid",
        "montréal" to "montreal", "québec" to "quebec", "los angeles" to "los angeles", "san francisco" to "san francisco",
        "la nouvelle orléans" to "new orleans", "singapour" to "singapore", "hong kong" to "hong kong", "sydney" to "sydney",
        "dubaï" to "dubai", "istanbul" to "istanbul", "jérusalem" to "jerusalem", "le cap" to "cape town", "mexico" to "mexico city",
        "états unis" to "united states", "royaume uni" to "united kingdom", "angleterre" to "england", "écosse" to "scotland",
        "irlande" to "ireland", "allemagne" to "germany", "espagne" to "spain", "italie" to "italy", "france" to "france",
        "belgique" to "belgium", "suisse" to "switzerland", "autriche" to "austria", "pays bas" to "netherlands",
        "portugal" to "portugal", "grèce" to "greece", "chine" to "china", "japon" to "japan", "inde" to "india",
        "australie" to "australia", "nouvelle zélande" to "new zealand", "canada" to "canada", "brésil" to "brazil",
        "mexique" to "mexico", "russie" to "russia", "argentine" to "argentina", "égypte" to "egypt", "maroc" to "morocco",
        "algérie" to "algeria", "tunisie" to "tunisia", "sénégal" to "senegal", "côte d'ivoire" to "ivory coast",
        "thaïlande" to "thailand", "corée du sud" to "south korea", "turquie" to "turkey", "pologne" to "poland",
        "suède" to "sweden", "norvège" to "norway", "danemark" to "denmark", "finlande" to "finland", "californie" to "california",
        "floride" to "florida", "la réunion" to "reunion", "martinique" to "martinique", "guadeloupe" to "guadeloupe",
    )

    override val placeKinds = mapOf(
        "pharmacie" to "pharmacy", "boulangerie" to "bakery", "station service" to "petrol station", "station essence" to "petrol station",
        "supermarché" to "supermarket", "supérette" to "convenience store", "épicerie" to "convenience store", "café" to "cafe",
        "restaurant" to "restaurant", "hôpital" to "hospital", "banque" to "bank", "distributeur" to "atm", "distributeur de billets" to "atm",
        "dab" to "atm", "gare" to "train station", "parking" to "car park", "poste" to "post office", "bureau de poste" to "post office",
        "hôtel" to "hotel", "bar" to "bar", "pub" to "pub", "librairie" to "bookshop", "bibliothèque" to "library", "cinéma" to "cinema",
        "musée" to "museum", "parc" to "park", "plage" to "beach", "école" to "school", "église" to "church", "pizzeria" to "pizzeria",
        "toilettes" to "toilets", "salle de sport" to "gym", "boucherie" to "butcher", "fleuriste" to "florist", "quincaillerie" to "hardware store",
        "magasin de bricolage" to "hardware store", "centre commercial" to "shopping mall", "aéroport" to "airport", "laverie" to "laundry",
        "médecin" to "doctors", "dentiste" to "dentist", "vétérinaire" to "vet", "commissariat" to "police", "mairie" to "town hall",
        "marché" to "marketplace", "magasin" to "shop", "fast food" to "fast food",
    )

    // ---------- What things are called ----------

    private val settings = linkedMapOf(
        "(?:le )?wi ?fi|(?:le )?wifi" to "wifi", "(?:le )?bluetooth" to "bluetooth", "(?:la )?lampe(?: torche| de poche)?|(?:la )?torche|(?:le )?flash" to "flashlight",
        "(?:le )?mode avion" to "airplane mode", "(?:les )?données(?: mobiles| cellulaires)?|(?:la )?[45]g" to "mobile data",
        "(?:la )?localisation|(?:le )?gps|(?:la )?géolocalisation" to "location", "(?:le )?point d'accès|(?:le )?partage de connexion|(?:le )?hotspot" to "hotspot",
        "(?:le )?(?:mode|thème) sombre" to "dark mode", "(?:l')?économiseur de batterie|(?:le )?mode économie(?: d'énergie| de batterie)?" to "battery saver",
        "(?:la )?rotation(?: automatique| auto)?" to "auto rotate", "(?:le )?nfc" to "nfc", "(?:la )?luminosité (?:automatique|adaptative)" to "adaptive brightness",
        "(?:le )?(?:mode )?ne pas déranger" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|radio france|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|texto|message|threema|element|discord|instagram|teams|slack|google messages"

    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})(?:dans|à|au) (?:la |le |l'|ma |mon )?(?:salle de bains|salle à manger|salle de bain|réfrigérateur|congélateur|buanderie|toilettes|chambre|cuisine|grenier|couloir|véranda|séjour|bureau|garage|entrée|jardin|salon|frigo|cave)(?!\\p{L})|(?<!\\p{L})(?:intérieur|à l'intérieur)(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        // Dates into English first, so what's left after "à", "en", "pour" is the place: "à Paris demain" → "in paris tomorrow".
        var r = " " + slot(rest) + " "
        var place = ""
        Regex(" (?:pour|dans|aux|sur|en|au|à|a) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the )((?:le |la |les |l')?[^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim()
            place = when (p) { "la maison", "maison", "chez moi" -> "home"; "travail", "le travail", "bureau", "le bureau", "boulot", "le boulot" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " à pied" to " walking", " en marchant" to " walking", " (?:en|à) vélo" to " by bike", " en voiture" to " by car",
            " en (?:transports?(?: en commun)?|train|bus|métro|tram)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String = when (d.trim()) {
        "la maison", "maison", "chez moi", "à la maison", "à la maison" -> "home"
        "travail", "le travail", "au travail", "bureau", "au bureau", "le bureau", "boulot", "au boulot" -> "work"
        else -> asSaid(d.trim())
    }

    private fun message(rest: String, prefix: String = "send a message to"): String {
        // "ted sur signal pour lui dire que j'arrive" → who, app, body.
        var who = rest; var app = ""; var body = ""
        Regex(" (?:pour (?:lui |leur )?dire|en (?:lui |leur )?disant|qui dit|disant|en disant)(?: que| qu'| :)? ?(.+)$| (?:que|qu') (.+)$").find(who)?.let { m ->
            body = m.groupValues[1].ifEmpty { m.groupValues[2] }; who = who.substring(0, m.range.first)
        }
        Regex(" (?:sur|par|via|avec|en) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        if (app == "texto" || app == "message") app = "sms"
        who = who.removePrefix("à ").removePrefix("a ").trim()
        val send = if (app.isNotEmpty() && prefix == "send a message to") "send a $app message to" else prefix
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "pour cent de|pour 100 de|pour 100 d'|% de" to "percent of", "pour 100|pour cent" to "percent",
        "plus" to "plus", "moins" to "minus", "fois|multiplié par|x" to "times", "divisé par|sur" to "divided by",
        "au carré" to "squared", "au cube" to "cubed", "racine carrée de" to "square root of", "puissance" to "to the power of",
        "pour cent de|% de" to "percent of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "virgule|point", "et demie?", "et quart").replace(Regex("^(?:le|la|les|l') "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val units = mapOf(
        "kilomètres?|km" to "kilometres", "mètres?" to "metres", "centimètres?|cm" to "centimetres", "millimètres?|mm" to "millimetres",
        "miles?" to "miles", "pieds?" to "feet", "pouces?" to "inches", "yards?" to "yards", "kilos?|kilogrammes?|kg" to "kilograms",
        "grammes?" to "grams", "livres sterling" to "pounds", "livres?" to "pounds", "onces?" to "ounces", "litres?" to "litres",
        "millilitres?|ml" to "millilitres", "centilitres?|cl" to "centilitres", "tasses?" to "cups",
        "cuillères? à soupe" to "tablespoons", "cuillères? à café" to "teaspoons", "gallons?" to "gallons",
        "degrés celsius|celsius|degrés" to "celsius", "degrés fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin",
        "euros?" to "euros", "dollars?(?: américains?)?" to "dollars", "dollars? canadiens?" to "canadian dollars", "yens?" to "yen",
        "francs? suisses?" to "swiss francs", "pesos?" to "pesos", "roubles?" to "roubles", "yuans?" to "yuan",
        "heures?" to "hours", "minutes?" to "minutes", "secondes?" to "seconds", "jours?" to "days", "semaines?" to "weeks",
        "kilomètres heure|km h|kilomètres par heure" to "kilometres per hour", "miles par heure" to "miles per hour",
        "hectares?" to "hectares", "acres?" to "acres", "mètres carrés" to "square metres", "pieds carrés" to "square feet",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "virgule|point", "et demie?", "et quart") + " "
        units.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:de |d')?(?:$k) "), " $v ") }
        return t.trim()
    }

    override val holidayNames = mapOf(
        "veille de noël|réveillon de noël|réveillon" to "christmas eve",
        "noël" to "christmas",
        "saint sylvestre|réveillon du nouvel an" to "new year's eve",
        "nouvel an|jour de l'an|premier de l'an" to "new year's day",
        "halloween" to "halloween",
        "saint valentin" to "valentine's day",
        "poisson d'avril|premier avril" to "april fool's day",
        "saint patrick" to "st patrick's day",
        "pâques" to "easter",
        "vendredi saint" to "good friday",
        "lundi de pâques" to "easter monday",
        "fête des mères" to "mother's day",
        "fête des pères" to "father's day",
        "thanksgiving" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("anglais" to "english", "français" to "french", "allemand" to "german", "espagnol" to "spanish", "italien" to "italian", "portugais" to "portuguese", "néerlandais" to "dutch", "hollandais" to "dutch", "suédois" to "swedish", "norvégien" to "norwegian", "danois" to "danish", "finnois" to "finnish", "polonais" to "polish", "russe" to "russian", "ukrainien" to "ukrainian", "japonais" to "japanese", "chinois" to "chinese", "coréen" to "korean", "arabe" to "arabic", "grec" to "greek", "turc" to "turkish", "latin" to "latin", "catalan" to "catalan", "breton" to "welsh")

    private val HOMES = setOf("maison", "la maison", "moi", "chez moi")

    override val rules by lazy { listOf(
        // Never mind.
        r("annule|laisse tomber|rien|oublie|oublie ça|c'est bon|ça ira|non merci|rien du tout|tais toi|silence|ferme la|au revoir|à plus|merci c'est tout|c'est tout", "never mind"),
        r("stop|arrête|arrête toi", "stop"),

        // Taxis and ride apps.
        r("(?:appelle|appelez|commande|commandez|réserve|réservez|trouve|trouvez)(?:-moi|-nous| moi| nous)? (?:un |une )?(taxi|uber|lyft|waymo|bolt|vtc|voiture)(?: (?:pour (?:aller )?|jusqu'|vers )(?:à |au |aux |à la |chez )?(.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:j'ai|on a|nous avons) besoin d'(?:un |une )?(taxi|uber|lyft|waymo|bolt|vtc|voiture)(?: (?:pour (?:aller )?|jusqu'|vers )(?:à |au |aux |à la |chez )?(.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:je|nous) (?:veux|voudrais|voulons|voudrions) (?:un |une )?(taxi|uber|lyft|waymo|bolt|vtc)(?: (?:pour (?:aller )?|jusqu'|vers )(?:à |au |aux |à la |chez )?(.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:programme|enclenche|commence|démarrer|démarre|active|ajoute|lancer|mettre|lance|règle|mets|crée|fais|met)(?: moi)? (?:un |une |le )?(?:minuteur|minuterie|compte à rebours|chrono|timer)(?: (?:de|pour|sur) | d'| )(.+?)(?: pour (?:le |la |les |l')?(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:minuteur|minuterie|timer|compte à rebours)(?: (?:de|pour) | d'| )(.+?)(?: pour (?:le |la |les |l')?(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:mets|lance|démarre|crée)(?: moi)? (?:un |une )?(?:minuteur|minuterie|timer|compte à rebours)", "set a timer"),
        r("(?:annule|arrête|supprime|stoppe|enlève|éteins|coupe)(?: tous les| les| mon| mes| le)? (?:minuteurs?|minuteries?|timers?|comptes? à rebours)(.*)") { m ->
            if (m.value.contains("tous") || m.value.contains("minuteurs") || m.value.contains("minuteries")) "cancel all timers" else "cancel the timer" },
        r("(?:montre|affiche|ouvre)(?: moi)? (?:les |mes )?(?:minuteurs?|minuteries?|timers?)|combien de temps (?:reste t il|il reste)(?: sur le minuteur)?", "show my timers"),

        // Alarms.
        r("(?:réveilles|réveille|reveille)(?: moi)? (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("(?:programme|ajoute|active|mettre|règle|régle|lance|mets|crée|fixe|met)(?: moi)? (?:une |un |l')?(?:alarme|réveil) (?:(?:pour|de) )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:alarme|réveil) (?:pour )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:mets|met|programme|crée|ajoute)(?: moi)? (?:une |un )?(?:alarme|réveil)", "set an alarm"),
        r("(?:annule|supprime|désactive|enlève|arrête|éteins|coupe|retire)(?: toutes les| tous les| mon| les| mes| l'| ma| le| la)? ?(alarmes?|réveils?)(?: (?:de|d'|à|a|pour))?(.*)") { m ->
            when {
                m.value.contains("toutes") || m.value.contains("tous") || m.g(1).endsWith("s") -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("(?:montre|affiche|ouvre)(?: moi)? (?:les |mes )?(?:alarmes|réveils)|quelles sont mes alarmes|mes alarmes", "show my alarms"),
        r("(?:répète|rappelle moi dans 10 minutes|snooze|repousse(?: l'alarme)?|encore (?:5|cinq|dix|10) minutes)", "snooze"),

        // Reminders.
        r("(?:quels sont|quels|liste|lis|montre|affiche|dis)(?: moi)? (?:sont )?mes rappels(.*)|mes rappels(.*)|est ce que j'ai des rappels(.*)", "what are my reminders"),
        r("(?:rappelles|rappelle|rapelle)(?: moi| nous)(?: (?:de|à|que|pour) | (?:d'|qu')| )(.+)") { m -> remind(m.g(1)) },
        r("(?:fais|fait)(?: moi)? penser (?:à |a |de |d')?(.+)") { m -> remind(m.g(1)) },
        r("(?:programme|ajoute|mettre|créer|crée|mets|fais)(?: moi)? (?:un |le )?(?:rappel|pense bête)(?: (?:pour|de|d'|à|qui dit|:))? (.+)") { m -> remind(m.g(1)) },
        r("(?:crée|mets|ajoute|programme|nouveau|fais)(?: moi)? (?:un )?(?:rappel|pense bête)", "set a reminder"),

        // Calendar.
        r("(?:quel est|c'est quand|quand est|quand a lieu|c'est quoi|quelle est)(?: mon| ma| le| la)? prochaine? (?:rendez vous|réunion|événement|rdv|réu)(.*?)(?: avec (.+))?") { m ->
            "when is my next meeting " + slot(m.g(1)) + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("où (?:est|a lieu|se passe)(?: mon| ma| le| la)? prochaine? (?:rendez vous|réunion|événement|rdv)(.*)", "where is my next meeting $1"),
        r("(?:qu'est ce que|qu'est ce qu')(?: j'ai| il y a)(?: de prévu| au programme| dans (?:mon |l')?agenda| sur (?:mon |l')?agenda| dans mon calendrier)?(.*)|qu'ai je(?: de prévu)?(.*)|(?:j'ai quoi|quoi de prévu|qu'est ce qui est prévu|c'est quoi mon programme|quel est mon programme)(.*)") { m ->
            val r = slot((m.g(1) + m.g(2) + m.g(3)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("(?:mon|l') ?(?:agenda|programme|emploi du temps)(?: (?:de|d'|pour))?(.*)", "what's on my calendar $1"),
        r("(?:est ce que j'ai|ai je|j'ai) (?:quelque chose|des rendez vous|un rendez vous|des réunions|une réunion)(?: de prévu)?(.*)", "do i have anything $1"),
        r("(?:programme|planifie|inscris|ajouter|ajoute|mettre|mets|note|crée)(?: une| un)?(?: événement| rendez vous| rdv)? (.+?) (?:à|a|dans|sur) (?:mon |l'|le |ma )?(?:agenda|calendrier)(.*)", "add $1 to my calendar $2"),
        r("(?:crée|programme|planifie|prends|fixe|organise|ajoute)(?: une| un)? (rendez vous|réunion|rdv|événement)(.*)") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:ouvre|montre|affiche)(?: moi)? (?:mon |l'|le )?(?:agenda|calendrier)(.*)", "show my calendar $1"),

        // Music.
        r("pause|mets (?:en )?pause|mets la musique en pause|arrête la musique|stoppe la musique|coupe la musique|stop la musique", "pause"),
        r("(?:remets la musique|reprendre|reprends|continue|reprend|relance|lecture)(?: la musique| la lecture)?", "resume"),
        r("(?:chanson|morceau|titre|piste) suivante?|suivante?|passe(?: à la suivante| au suivant| la chanson| ce morceau| ce titre)?|saute(?: cette chanson| ce morceau)?|zappe", "next song"),
        r("(?:chanson|morceau|titre|piste) précédente?|précédente?|reviens en arrière|retour en arrière|reviens à la chanson précédente", "previous song"),
        // "What song is this?": the song recognition app.
        r("(?:c(?:'| )est )?quoi cette (?:chanson|musique|morceau)|c(?:'| )est quoi (?:cette chanson|ce morceau|cette musique)(?: qui passe)?|quel(?:le)? est (?:cette chanson|ce morceau|le titre de cette chanson)|quelle (?:chanson|musique) (?:est ce|est-ce|c(?:'| )est|passe)|comment s(?:'| )appelle (?:cette chanson|ce morceau)|qui chante (?:ça|cette chanson)|(?:reconnais|identifie) (?:cette chanson|ce morceau)", "what song is this"),
        r("(?:remets|rejoue|recommence)(?: cette chanson| ce morceau| la chanson| le morceau)?(?: depuis le début)?", "play this song again"),
        // Podcasts go to the podcast app: "mets mon podcast", "lance le dernier épisode de Radiolab", "mets le podcast Radiolab".
        r("(?:joue|mets|lance|passe|écoute|reprends)(?: moi)? (?:mon|mes|le|les|un|du|des) (?:podcasts?|balados?)(?: (?:sur|avec) ($apps))?") { m -> "play my podcast" + on(m.g(1)) },
        r("(?:joue|mets|lance|passe|écoute)(?: moi)? (?:le |un |mon )?(?:(?:dernier|nouvel|nouveau) )?(?:épisode|podcast|balado) (?:de |du |d )?(?:la |le |l )?(?:podcast |balado )?(.+?)(?: (?:sur|avec) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:écoute|mettre|lance|passe|jouer|joue|mets)(?: moi)? (?:de la |la |du |des |un peu de )?musique(?: (?:sur|avec) ($apps))?") { m -> "play music" + on(m.g(1)) },
        r("(?:joue|mets|lance|passe)(?: moi)? (?:la )?(?:playlist|liste de lecture) (.+?)(?: (?:sur|avec) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:joue|mets|lance|passe)(?: moi)? (?:l')?album (.+?)(?: (?:de|d') (.+?))?(?: (?:sur|avec) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:joue|mets|lance|passe)(?: moi)? (?:la chanson|le morceau|le titre) (.+?)(?: (?:de|d') (.+?))?(?: (?:sur|avec) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:joue|mets|lance|passe|écoute)(?: moi)? (?:du |de la |des |de l')?(.+?) (?:sur|avec) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:joue|passe)(?: moi)? (?:du |de la |des |de l')?(.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:mets|lance)(?: moi)? (?:la radio|radio) (.+)") { m -> "play ${asSaid(m.g(1))} radio" },

        // Volume.
        r("(?:monte|augmente|hausse|remonte)(?: le son| le volume)(.*)|plus fort|parle plus fort|monte|augmente le son", "turn up the volume $1"),
        r("(?:baisse|diminue|descends|réduis)(?: le son| le volume)(.*)|moins fort|parle moins fort|baisse", "turn down the volume $1"),
        r("(?:mets|règle|met|monte|baisse)(?: le)? (?:son|volume) (?:sur|au|à|a) (.+)", "set the volume to $1"),
        r("volume (?:au|à|a)? ?(.+)", "set the volume to $1"),
        r("(?:coupe le son|mets en sourdine|mets le son en sourdine|sourdine|mute|coupe le volume)", "mute"),
        r("(?:remets le son|rétablis le son|enlève la sourdine|réactive le son|unmute)", "unmute"),

        // Silent mode, Do Not Disturb.
        r("(?:mets|passe|met)(?: le| mon)? téléphone en (?:mode )?(?:silencieux|silence)|(?:active le )?mode silencieux|silencieux", "put the phone on silent"),
        r("(?:mets|passe|met)(?: le| mon)? téléphone en (?:mode )?vibreur|(?:active le )?mode vibreur|vibreur", "put the phone on vibrate"),
        r("(?:remets|active|rallume)(?: la)? sonnerie|(?:enlève|désactive|coupe) le mode silencieux|mode normal", "turn the ringer on"),

        // Brightness.
        r("(?:monte|augmente)(?: la)? luminosité(.*)|plus lumineux|plus clair", "turn up the brightness $1"),
        r("(?:baisse|diminue|réduis)(?: la)? luminosité(.*)|moins lumineux|plus sombre", "turn down the brightness $1"),
        r("(?:mets|règle|met)(?: la)? luminosité (?:sur|au|à|a) (.+)|luminosité (?:au|à|a)? ?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches: Wi-Fi, Bluetooth, the flashlight…
        r("(?:enclenche|démarre|activer|allumer|allume|active|ouvre|lance|mets)(?: moi)? ($settingRx)") { m -> "turn on " + setting(m.g(1)) },
        r("(?:désactiver|désactive|éteindre|éteins|éteint|arrête|enlève|stoppe|coupe|ferme)(?: moi)? ($settingRx)") { m -> "turn off " + setting(m.g(1)) },
        r("($settingRx) (?:on|activé|allumé)") { m -> "turn on " + setting(m.g(1)) },
        r("($settingRx) (?:off|désactivé|éteint)") { m -> "turn off " + setting(m.g(1)) },

        // Camera and screen.
        r("(?:prends|fais|prendre|faire|prend)(?: moi)? (?:un |une )?(?:selfie|égoportrait)(.*)", "take a selfie $1"),
        r("(?:prends|fais|prendre|faire|prend)(?: moi)? (?:une |la )?photo(.*)", "take a photo $1"),
        r("(?:enregistre une vidéo|prends une vidéo|fais une vidéo|filmer|filme)(.*)", "record a video $1"),
        r("(?:ouvre|lance)(?: l'| la| le)? (?:appareil photo|caméra)", "open the camera"),
        r("(?:fais|prends|faire)(?: une)? capture(?: d'écran)?|capture d'écran", "take a screenshot"),
        r("verrouille(?: le téléphone| l'écran| mon téléphone)?", "lock the screen"),
        r("(?:où est|trouve|retrouve|cherche|fais sonner) mon (?:téléphone|portable)|j'ai perdu mon (?:téléphone|portable)", "find my phone"),

        // Time and date.
        r("(?:quelle heure (?:est il|il est)|il est quelle heure|c'est quelle heure|l'heure|donne moi l'heure|quelle heure)(?: (?:aux|en|au|à|a) (.+?))?(?: maintenant| en ce moment)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1)) else "" },
        r("(?:quel jour|quelle date)(?: (?:sommes nous|on est|est on|est il|est ce|serons nous|sera t il|était il|c'était|ce sera))?(?: (?:aux|en|au|à|a) (.+?))?(?: (aujourd'hui|demain|hier|après demain|.+))?|(?:la date|quelle est la date)(?: d'aujourd'hui)?(?: (?:de |d')?(demain|hier|aujourd'hui))?|on est (?:le )?combien(?: aujourd'hui)?|(?:demain|hier) c'est quel jour") { m ->
            val day = slot(m.g(2).ifEmpty { m.g(3) }.ifEmpty { if (m.value.startsWith("demain")) "demain" else if (m.value.startsWith("hier")) "hier" else "" })
            if (m.g(1).isNotEmpty()) "what day is it in " + place(m.g(1))
            else when (day) { "", "today" -> "what's the date"; "tomorrow" -> "what's the date tomorrow"; "yesterday" -> "what day was yesterday"; else -> "what's the date $day" } },

        // Chance.
        r("pile ou face|(?:lance|tire|jette)(?: une)? pièce|(?:tire|joue) à pile ou face", "flip a coin"),
        r("(?:lance|jette|tire|roule)(?: moi)? (?:un |une |le )?(\\d+ |deux |trois |quatre |cinq |six )?dés?(?: à (\\d+) faces)?") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:choisis|donne moi|tire)(?: moi)? un nombre(?: au hasard| aléatoire)? entre (.+?) et (.+)|nombre (?:au hasard|aléatoire) entre (.+?) et (.+)") { m ->
            "pick a number between ${numbers(m.g(1) + m.g(3))} and ${numbers(m.g(2) + m.g(4))}" },

        // Conversions and sums.
        r("(?:convertis|convertir|conversion de|convertit) (.+?) en (.+)") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("combien (?:de |d')(.+?) (?:dans|font|fait|y a t il dans|il y a dans|en) (.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2))}" },
        r("combien (?:font|fait|vaut|valent) (.+?) en (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:combien (?:font|fait|ça fait)|calcule|c'est combien|ça fait combien) (.+)") { m -> "what is ${calcEn(m.g(1))}" },
        r("(\\d[\\d ,.]*) (?:plus|moins|fois|multiplié par|divisé par|x) (.+)") { m -> "what is ${calcEn(m.value)}" },

        // Weather.
        r("(?:va t il|est ce qu'il va|il va|va til|est ce qu'il) pleuvoir(.*)|pleuvra t il(.*)|(?:est ce qu'il pleut|il pleut|pleut il)(.*)") { m -> weather("will it rain", m.g(1) + m.g(2) + m.g(3)) },
        r("(?:va t il|est ce qu'il va|il va) neiger(.*)|neigera t il(.*)|(?:est ce qu'il neige|il neige|neige t il)(.*)") { m -> weather("will it snow", m.g(1) + m.g(2) + m.g(3)) },
        r("(?:va t il|est ce qu'il va|il va) faire chaud(.*)|(?:fait il|est ce qu'il fait|il fait|fera t il) chaud(.*)") { m -> weather("will it be hot", m.g(1) + m.g(2)) },
        r("(?:va t il|est ce qu'il va|il va) faire froid(.*)|(?:fait il|est ce qu'il fait|il fait|fera t il) froid(.*)") { m -> weather("will it be cold", m.g(1) + m.g(2)) },
        r("(?:quelle (?:est la )?température|combien fait il|il fait combien|combien de degrés|quelle température fait il|quelle température il fait)(?: dehors)?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("(?:quel temps (?:fait il|fera t il|va t il faire|il fait|il va faire|fera il)|il fait quel temps|la météo|météo|quelle est la météo|c'est quoi la météo|donne moi la météo|(?:les )?prévisions(?: météo)?|quel temps|il va faire quel temps|il fera quel temps)(.*)") { m -> weather("what's the weather", m.g(1)) },

        // Messages, calls, notifications.
        r("(?:lis|lire|lit|relis)(?: moi)? (?:mes |les )?(?:nouveaux |derniers |dernières )?(messages|notifications|notifs|mails|e mails|emails|courriels|sms|textos)(?: (?:de|d') (.+?))?(?: (?:sur|dans) (.+))?") { m ->
            val kind = when (m.g(1)) { "messages", "sms", "textos" -> "messages"; "notifications", "notifs" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:est ce que j'ai|ai je|j'ai) (?:des |de |un )?(?:nouveaux? )?(messages?|notifications?|mails?|e mails?|courriels?)(?: (?:de|d') (.+))?") { m ->
            "read my " + (if (m.g(1).startsWith("message")) "messages" else if (m.g(1).startsWith("notif")) "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:envoyer|envoies|envoie|écrire|rédige|écris|écrit|fais)(?: une| un)? (?:mail|e mail|email|courriel) (?:à |a )(.+?)(?: (?:avec (?:pour |comme )?(?:objet|sujet)|objet|sujet) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:envoyer|envoies|renvoie|envoie|écrire|écris|écrit|manda)(?: une| un)?(?: petit)?(?: (?:message|sms|texto|mot|whatsapp|signal|telegram))?(?: (?:whatsapp|signal|telegram))? (?:à|a) (.+)") { m -> message(m.g(1)) },
        r("(?:dis|dit|demande|réponds|répond)(?: à| a) (.+?) (?:que|qu'|de|d') (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:appelle|appeler|appelles|appel|téléphone(?: à)?|passe un (?:coup de fil|appel) à|compose(?: le numéro de)?|rappelle|appelez) (.+?)(?: (?:sur|en) (?:le )?haut parleur)?") { m ->
            val who = m.g(1).replace(Regex(" (?:sur son|sur le|au) (?:portable|mobile|fixe|travail|bureau)$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("haut parleur")) " on speaker" else "" },

        r("combien (?:d'articles|de choses|d'éléments|de trucs) (?:il y a |y a t il |sont |reste t il )?(?:sur|dans) (?:ma |la |mes |les )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses)") { m -> "how many items on my ${listEn(m.g(1))}" },
        // Tasks in Tasks.org: what's due.
        r("(?:quelles sont mes|quelles|j'ai quelles) tâches(?: (?:ai je|j'ai))?(?: (?:pour|d'))? ?aujourd'hui|qu'est ce qui est à (?:faire|rendre)(?: pour)? aujourd'hui", "what's due today"),
        r("(?:quelles sont mes|quelles|j'ai quelles) tâches(?: (?:ai je|j'ai))?(?: (?:pour|de))? demain|qu'est ce qui est à (?:faire|rendre)(?: pour)? demain", "what's due tomorrow"),
        r("(?:quelles sont mes|quelles|j'ai quelles) tâches(?: (?:ai je|j'ai))?(?: (?:pour|de))? cette semaine|qu'est ce qui est à (?:faire|rendre)(?: pour)? cette semaine", "what's due this week"),
        r("qu'est ce qui est en retard|quelles (?:tâches sont|sont mes tâches) en retard", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("(?:qu'est ce qu'il y a|qu'y a t il|il y a quoi|qu'est ce que j'ai|c'est quoi) (?:sur|dans) (?:ma |la |mes |les )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses)|(?:lis|lit|lire)(?: moi)? (?:ma |la |mes |les )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses)") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("qu'est ce que (?:je dois|j'ai besoin d'|on doit|il faut) (?:acheter|prendre)(?: au magasin| au supermarché)?", "what do i need"),
        r("(?:enlève|retire|supprime|efface|ôte) (.+?) (?:de|des|du) (?:ma |la |mes |les )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses)") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:coche|raye|barre) (.+?)(?: (?:sur|de|dans) (?:ma |la |mes |les )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses))?|marque (.+?) comme (?:fait|faite|faits|acheté|achetée|achetés)(?: (?:sur|dans) (?:ma |la )?(liste(?: (?:de |des |d'|du |pour )?.+)?|courses))?") { m ->
            val item = m.g(1) + m.g(3); if (pronoun(item)) null else "cross ${asSaid(item)} off my ${listEn(m.g(2) + m.g(4))}" },
        // Stopwatch.
        r("(?:arrête|stoppe|stop|coupe)(?: le)? chrono(?:mètre)?", "stop the stopwatch"),
        r("(?:où en est|que dit|qu'indique|combien indique) le chrono(?:mètre)?|depuis combien de temps (?:tourne le chrono(?:mètre)?|le chrono(?:mètre)? tourne)", "what's the stopwatch at"),
        r("(?:lance|démarre|commence|mets|déclenche)(?: un| le)? chrono(?:mètre)?|chrono(?:mètre)?", "start a stopwatch"),
        // Where I parked.
        r("(?:souviens toi|rappelle toi|retiens|note|enregistre|mémorise) (?:de )?(?:l'endroit )?où (?:je me suis garée?|je suis garée?|j'ai garé (?:la|ma) voiture|je me gare)|je (?:me suis|suis) garée?(?: ici)?|j'ai garé (?:la|ma) voiture(?: ici)?", "i parked here"),
        r("je (?:me suis|suis) garée? (.+)|j'ai garé (?:la|ma) voiture (.+)") { m -> "i parked ${asSaid(m.g(1) + m.g(2))}" },
        r("où (?:est ce que )?(?:je me suis garée?|je suis garée?|j'ai garé (?:la|ma) voiture|j'ai laissé (?:la|ma) voiture)|où est (?:ma|la) voiture|trouve ma voiture", "where did i park"),
        r("(?:emmène|ramène|guide|conduis) moi (?:à|jusqu'à|vers) (?:ma|la) voiture", "take me to my car"),
        // Days until.
        r("combien (?:de|d') ?(jours|semaines|dodos|nuits) (?:reste t il |il reste |encore )?(?:avant|jusqu'à) (.+)|dans combien de (jours|semaines) (?:est|c'est|sera|tombe|arrive) (.+)") { m ->
            val unit = m.g(1) + m.g(3)
            "how many ${if (unit == "semaines") "weeks" else if (unit == "dodos" || unit == "nuits") "sleeps" else "days"} until ${dayOrHoliday(m.g(2) + m.g(4))}" },
        r("combien de temps (?:reste t il |il reste |encore )?(?:avant|jusqu'à) (.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("(?:il y a )?combien de (jours|semaines) (?:depuis|que) (.+)|il y a combien de (jours|semaines) (?:était|c'était) (.+)") { m ->
            "how many ${if ((m.g(1) + m.g(3)) == "semaines") "weeks" else "days"} since ${dayOrHoliday(m.g(2) + m.g(4))}" },
        r("(?:quand (?:est|tombe|sera|c'est)|c'est quand|quel jour (?:est|tombe|sera)) (.+?)(?: cette année| l'année prochaine)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (m.value.endsWith("l'année prochaine")) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:à quelle heure|quand) (?:se lève|va se lever|se lèvera) le soleil(.*)|(?:à quelle heure|quand) (?:est|a lieu) le lever du soleil(.*)|lever du soleil(.*)|(?:à quelle heure|quand) (?:fait il|il fait) jour(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4))}" },
        r("(?:à quelle heure|quand) (?:se couche|va se coucher|se couchera) le soleil(.*)|(?:à quelle heure|quand) (?:est|a lieu) le coucher du soleil(.*)|coucher du soleil(.*)|(?:à quelle heure|quand) (?:fait il|il fait|est ce qu'il fait) nuit(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3) + m.g(4))}" },
        // Spelling.
        r("comment (?:s'écrit|on écrit|épelle t on|on épelle|épeler|écrire) (?:le mot )?(.+)|épelle(?: moi)? (?:le mot )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2))}" },
        // Things to remember.
        r("(?:de )?quoi (?:te souviens tu|tu te souviens)|qu'est ce que tu (?:sais|retiens|as retenu)|qu'est ce que je t'ai dit(?: de retenir)?", "what do you remember"),
        r("qu'est ce que tu sais (?:sur|de) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("(?:retiens|souviens toi|rappelle toi|mémorise) (?:que |qu')(.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("oublie tout(?: ce que (?:tu sais|je t'ai dit))?", "forget everything"),
        r("oublie (?:que |qu'|ce que je t'ai dit sur )?(.+)") { m -> if (pronoun(m.g(1)) || m.g(1) == "tout ça") null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("comment (?:dit on|on dit|dire) (.+) en (\\p{L}+)|tradui[st] (.+) en (\\p{L}+)|(?:que veut dire|c'est quoi) (.+) en (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("qu'est ce qui (?:passe|joue)(?: en ce moment| maintenant)?|qu'est ce que (?:ça|ca) joue|qu'est ce qu'on écoute(?: en ce moment)?", "what's playing"),
        // Notes and lists.
        r("(?:ajoute|mets|rajoute|note) (.+?) (?:à|a|dans|sur) (?:ma |la |mes |les )?(liste (?:de |des |d'|du )?.+|courses)") { m ->
            "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2))} list" },
        r("(?:crée|commence|fais|nouvelle|démarre)(?: une)?(?: nouvelle)? liste(?: (?:appelée|pour|des|de|d'))? (.+)") { m -> "start a list called ${asSaid(m.g(1))}" },
        r("(?:prends|prendre|crée|fais|écris|ajoute)(?: une)? note(?: que| qu'| de| :)? ?(.*)|note (?:que |qu')?(.+)") { m ->
            val t = m.g(1) + m.g(2); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:va|aller|ouvre) (?:sur )?(?:le site )?([a-z0-9-]+(?: point | ?\\. ?)(?:com|fr|org|net|be|ch|ca|io|eu|it|es|de|co uk))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:point|\\.) ?"), ".").replace(" ", "") },
        r("(?:combien de temps|il faut combien de temps|ça prend combien de temps)(?: (?:il faut|ça prend|faut il|me faut il|je mets))?(?: pour)? (?:aller|rentrer|arriver|me rendre|y aller)(?: (?:jusqu'au|jusqu'à|chez|aux|au|en|à))?(.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1)); val dest = if (m.value.contains("rentrer")) "home" else destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:emmène|amène|conduis|guide|ramène|emmener|conduire)(?: moi)?(?: (?:jusqu'à|chez|vers|aux|au|en|à))? (.+)|(?:comment je vais|comment aller|comment on va|navigation|itinéraire|directions|direction|navigue|chemin)(?: (?:jusqu'au|jusqu'à|vers|chez|pour|aux|au|en|à))? (.+)|(?:va|allons|on va|aller|on y va) (?:jusqu'à|chez|vers|aux|au|à) (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(1) + m.g(2) + m.g(3))
            var avoid = ""
            Regex(" en évitant (?:les )?(autoroutes?|péages?|ferries)").find(" $d")?.let { a ->
                avoid = " avoiding " + when { a.groupValues[1].startsWith("péage") -> "tolls"; a.groupValues[1].startsWith("ferr") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" en passant par (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            if (d.isBlank()) null else "navigate to ${destination(d)}$mode$avoid$via" },
        r("(?:où est|où se trouve|trouve|cherche|il y a)(?: moi)? (?:un |une |le |la |l'|des )?(.+?)(?: le plus proche| la plus proche| les plus proches| près d'ici| à proximité| autour de moi| pas loin| dans le coin)") { m -> "where is the nearest ${placeKind(m.g(1))}" },
        r("(?:montre|affiche|ouvre)(?: moi)? (.+?) sur (?:la |une )?carte") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:batterie|charge)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(écouteurs|casque|oreillettes|montre|tablette|ordinateur|pc|voiture|enceinte|manette|souris|clavier|stylet|liseuse|trottinette|vélo)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + mapOf("écouteurs" to "headphones", "casque" to "headphones", "oreillettes" to "earbuds", "montre" to "watch",
                "tablette" to "tablet", "ordinateur" to "computer", "pc" to "laptop", "voiture" to "car", "enceinte" to "speaker", "manette" to "controller",
                "souris" to "mouse", "clavier" to "keyboard", "stylet" to "pen", "liseuse" to "kindle", "trottinette" to "scooter", "vélo" to "bike").getValue(other.value)
            else if (Regex("(?<!\\p{L})(?:en charge|batterie|charger|charge|chargé)(?!\\p{L})").containsMatchIn(m.value) && !Regex("(?<!\\p{L})(?:économiseur|économie)(?!\\p{L})").containsMatchIn(m.value)) "battery" else null },

        // Videos and photos.
        r("(?:montre|mets|lance|regarde|cherche)(?: moi)? (?:une |des |la )?vidéos? (?:de |d'|sur |du |des )(.+)") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:montre|affiche|ouvre)(?: moi)? (?:mes |les )?photos(?: (?:des|de|d'|du) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Websites, apps, search.
        r("(?:démarrer|démarre|affiche|ouvrir|lancer|ouvre|lance)(?: l'application| l'appli| l'app| application| appli)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:rechercher|recherche|chercher|cherche|google|trouve)(?: moi)?(?: sur (?:internet|le web|google))? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:où|que|qu'est ce que|quel|quelle|quels|quelles|quand|qui|combien|c'est quoi) .*(?<!\\p{L})(?:mon|ma|mes|je|j|nous|notre|nos|moi|m)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
