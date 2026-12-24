package app.errand.command.lang

/** Spanish commands, rewritten into the English Commander's parser understands. */
object Spanish : Language("es") {
    private val num = NumberWords(
        values = mapOf(
            "cero" to 0, "uno" to 1, "una" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
            "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
            "dieciséis" to 16, "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
            "veintiuno" to 21, "veintiún" to 21, "veintiuna" to 21, "veintidós" to 22, "veintidos" to 22, "veintitrés" to 23, "veintitres" to 23,
            "veinticuatro" to 24, "veinticinco" to 25, "veintiséis" to 26, "veintiseis" to 26, "veintisiete" to 27, "veintiocho" to 28,
            "veintinueve" to 29, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70, "ochenta" to 80,
            "noventa" to 90, "cien" to 100, "ciento" to 100, "doscientos" to 200, "doscientas" to 200, "trescientos" to 300, "trescientas" to 300,
            "cuatrocientos" to 400, "cuatrocientas" to 400, "quinientos" to 500, "quinientas" to 500, "seiscientos" to 600, "seiscientas" to 600,
            "setecientos" to 700, "setecientas" to 700, "ochocientos" to 800, "ochocientas" to 800, "novecientos" to 900, "novecientas" to 900,
        ),
        hundred = emptySet(), thousand = setOf("mil"), joins = setOf("y"),
    )

    override fun numbers(text: String) = num.convert(text)

    override val remindMe = "recuérdame"
    override val remindConnector = "que |de |para "
    override val joinWord = "y"
    override val joiners = " (?:y luego|luego|después|y después|y también|y) "
    override val fillers = listOf(
        "por favor", "porfa", "porfavor", "gracias", "eh+", "este", "bueno", "pues", "vale", "ok", "okay", "oye", "hola", "commander",
        "puedes", "podrías", "me puedes", "me podrías", "quiero que", "quisiera que", "quiero", "quisiera", "me gustaría",
    )

    override val yes = Regex("^(?:por supuesto|de acuerdo|correcto|perfecto|adelante|envíalo|mándalo|exacto|claro|venga|órale|bueno|vale|okay|dale|sale|sip|sí|si|ok)(?: |$)")
    override val no = Regex("^(?:no lo envíes|no lo mandes|no gracias|para nada|ahora no|olvídalo|cancela|déjalo|basta|nunca|para|nop|no)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:el |la )?(?:primer[oa]?|número uno|uno|una)$"),
        Regex("^(?:el |la )?(?:segund[oa]|número dos|dos)$"),
        Regex("^(?:el |la )?(?:tercer[oa]?|número tres|tres)$"),
    )
    override val last = Regex("^(?:el |la )?últim[oa]$")

    private val months = mapOf(
        "enero" to "january", "febrero" to "february", "marzo" to "march", "abril" to "april", "mayo" to "may", "junio" to "june",
        "julio" to "july", "agosto" to "august", "septiembre" to "september", "setiembre" to "september", "octubre" to "october",
        "noviembre" to "november", "diciembre" to "december",
    )
    private val days = mapOf(
        "lunes" to "monday", "martes" to "tuesday", "miércoles" to "wednesday", "miercoles" to "wednesday", "jueves" to "thursday",
        "viernes" to "friday", "sábado" to "saturday", "sabado" to "saturday", "domingo" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = days.keys.joinToString("|")

    private fun hm(h: String, m: Int) = "${h}:${m.toString().padStart(2, '0')}"
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")

    private const val AT = "(?:a las |a la |para las |para la |sobre las |hacia las |a eso de las )"

    override val words by lazy { listOf(
        w("(\\d+),(\\d+)", "$1.$2"),
        // Clock times: "a las 7 y media", "a las 19:30", "a la 1".
        w("$AT(\\d{1,2})[:.](\\d{2})") { m -> "at " + hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) y media") { m -> "at " + hm(m.groupValues[1], 30) },
        w("$AT(\\d{1,2}) y cuarto") { m -> "at " + hm(m.groupValues[1], 15) },
        w("$AT(\\d{1,2}) y (\\d{1,2})(?: minutos)?") { m -> "at " + hm(m.groupValues[1], m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) menos cuarto") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 45) },
        w("$AT(\\d{1,2}) menos (\\d{1,2})") { m -> "at " + hm(((m.groupValues[1].toInt() + 23) % 24).toString(), 60 - m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2})(?: en punto| horas)?") { m -> "at " + hm(m.groupValues[1], 0) },
        w("(?:al |a |hacia el )mediodía|(?:al |a )medio día") { "at noon" }, w("(?:a la |a )medianoche") { "at midnight" },
        w("mediodía") { "noon" }, w("medianoche") { "midnight" },
        w("(\\d+:\\d+) de la (?:mañana|madrugada)", "$1 am"), w("(\\d+:\\d+) de la (?:tarde|noche)", "$1 pm"),
        // Lengths of time.
        w("media hora") { "30 minutes" }, w("(?:1 )?cuarto de hora") { "15 minutes" }, w("tres cuartos de hora|3 cuartos de hora") { "45 minutes" },
        w("(\\d+) horas? y media") { m -> "${m.groupValues[1].toInt() * 60 + 30} minutes" },
        w("(?:en|dentro de) (\\d+)", "in $1"), w("durante (\\d+)", "for $1"), w("por (\\d+) (horas?|minutos?)", "for $1 $2"),
        // Days ("mañana" is both "tomorrow" and "morning").
        w("pasado mañana") { "in 2 days" }, w("mañana por la mañana|mañana temprano") { "tomorrow morning" },
        w("mañana por la (?:tarde|noche)") { m -> if (m.value.endsWith("tarde")) "tomorrow afternoon" else "tomorrow evening" },
        w("esta mañana") { "this morning" }, w("esta tarde") { "this afternoon" }, w("esta noche") { "tonight" },
        w("por la mañana|de la mañana") { "in the morning" }, w("por la tarde") { "in the afternoon" }, w("por la noche") { "in the evening" },
        w("mañana") { "tomorrow" }, w("hoy") { "today" }, w("ayer") { "yesterday" },
        w("(?:la )?semana que viene|(?:la )?próxima semana|(?:la )?semana próxima") { "next week" }, w("esta semana") { "this week" },
        w("(?:este |el )?fin de semana|(?:el )?finde") { "this weekend" }, w("(?:el )?mes que viene|(?:el )?próximo mes") { "next month" },
        w("(?:el )?($dayRx) que viene|(?:el )?próximo ($dayRx)|(?:el )?($dayRx) próximo") { m ->
            "next " + days.getValue(m.groupValues[1].ifEmpty { m.groupValues[2] }.ifEmpty { m.groupValues[3] }) },
        w("(?:el |este )?($dayRx)") { m -> "on " + days.getValue(m.groupValues[1]) },
        w("(?:el )?(\\d{1,2}) de ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("(?:el )?primero de ($monthRx)") { m -> "on " + months.getValue(m.groupValues[1]) + " 1" },
        w("el (\\d{1,2})") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("horas?", "hours"), w("minutos?", "minutes"), w("segundos?", "seconds"), w("días?", "days"), w("semanas?", "weeks"),
        // Places for place reminders.
        w("cuando (?:llegue|vuelva|regrese|esté) a casa|cuando esté en casa|cuando vuelva|cuando llegue a mi casa") { "when i get home" },
        w("cuando (?:salga|me vaya) de (?:casa|mi casa)") { "when i leave home" },
        w("cuando (?:llegue|esté) (?:al trabajo|a la oficina|en el trabajo|en la oficina)") { "when i get to work" },
        w("cuando (?:salga|me vaya) (?:del trabajo|de la oficina)") { "when i leave work" },
        w("cuando (?:vaya|pase|llegue|esté) (?:al |a la |a |por el |por la |en el |en la )($kindRx)") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+) ?(?:%|por ciento|porciento)", "$1%"), w("(?:a |al |en )(\\d+%)", "to $1"),
        w("(?:al )?máximo|a tope") { "max" }, w("(?:al )?mínimo") { "min" },
    ) }

    override val places = mapOf(
        "londres" to "london", "parís" to "paris", "paris" to "paris", "berlín" to "berlin", "moscú" to "moscow", "pekín" to "beijing",
        "nueva york" to "new york", "lisboa" to "lisbon", "varsovia" to "warsaw", "bruselas" to "brussels", "ginebra" to "geneva", "viena" to "vienna",
        "el cairo" to "cairo", "atenas" to "athens", "copenhague" to "copenhagen", "edimburgo" to "edinburgh", "múnich" to "munich",
        "venecia" to "venice", "florencia" to "florence", "milán" to "milan", "nápoles" to "naples", "turín" to "turin", "roma" to "rome",
        "sevilla" to "seville", "barcelona" to "barcelona", "madrid" to "madrid", "tokio" to "tokyo", "los ángeles" to "los angeles",
        "san francisco" to "san francisco", "sídney" to "sydney", "dubái" to "dubai", "estambul" to "istanbul", "jerusalén" to "jerusalem",
        "ciudad del cabo" to "cape town", "ciudad de méxico" to "mexico city", "singapur" to "singapore", "nueva orleans" to "new orleans",
        "estados unidos" to "united states", "reino unido" to "united kingdom", "inglaterra" to "england", "escocia" to "scotland",
        "irlanda" to "ireland", "alemania" to "germany", "españa" to "spain", "francia" to "france", "italia" to "italy", "suiza" to "switzerland",
        "austria" to "austria", "países bajos" to "netherlands", "holanda" to "netherlands", "bélgica" to "belgium", "portugal" to "portugal",
        "grecia" to "greece", "china" to "china", "japón" to "japan", "india" to "india", "australia" to "australia", "nueva zelanda" to "new zealand",
        "canadá" to "canada", "brasil" to "brazil", "méxico" to "mexico", "rusia" to "russia", "argentina" to "argentina", "egipto" to "egypt",
        "marruecos" to "morocco", "turquía" to "turkey", "polonia" to "poland", "suecia" to "sweden", "noruega" to "norway", "dinamarca" to "denmark",
        "finlandia" to "finland", "california" to "california", "florida" to "florida", "colombia" to "colombia", "chile" to "chile", "perú" to "peru",
        "venezuela" to "venezuela", "cuba" to "cuba", "ecuador" to "ecuador", "bolivia" to "bolivia", "uruguay" to "uruguay", "paraguay" to "paraguay",
        "costa rica" to "costa rica", "panamá" to "panama", "puerto rico" to "puerto rico", "república dominicana" to "dominican republic",
        "guatemala" to "guatemala", "honduras" to "honduras", "el salvador" to "el salvador", "nicaragua" to "nicaragua", "bogotá" to "bogota",
        "lima" to "lima", "santiago" to "santiago", "buenos aires" to "buenos aires", "caracas" to "caracas", "la habana" to "havana",
    )

    override val placeKinds = mapOf(
        "farmacia" to "pharmacy", "panadería" to "bakery", "gasolinera" to "petrol station", "estación de servicio" to "petrol station",
        "supermercado" to "supermarket", "tienda" to "convenience store", "colmado" to "convenience store", "cafetería" to "cafe", "café" to "cafe",
        "restaurante" to "restaurant", "hospital" to "hospital", "banco" to "bank", "cajero" to "atm", "cajero automático" to "atm",
        "estación" to "train station", "estación de tren" to "train station", "aparcamiento" to "car park", "parking" to "car park",
        "estacionamiento" to "car park", "correos" to "post office", "oficina de correos" to "post office", "hotel" to "hotel", "bar" to "bar",
        "librería" to "bookshop", "biblioteca" to "library", "cine" to "cinema", "museo" to "museum", "parque" to "park", "playa" to "beach",
        "colegio" to "school", "escuela" to "school", "iglesia" to "church", "pizzería" to "pizzeria", "baños" to "toilets", "aseos" to "toilets",
        "gimnasio" to "gym", "carnicería" to "butcher", "floristería" to "florist", "ferretería" to "hardware store", "centro comercial" to "shopping mall",
        "aeropuerto" to "airport", "lavandería" to "laundry", "médico" to "doctors", "dentista" to "dentist", "veterinario" to "vet",
        "comisaría" to "police", "ayuntamiento" to "town hall", "mercado" to "marketplace",
    )

    private val settings = linkedMapOf(
        "(?:el )?wi ?fi|(?:el )?wifi|(?:el )?güifi" to "wifi", "(?:el )?bluetooth" to "bluetooth",
        "(?:la )?linterna|(?:la )?luz del (?:teléfono|móvil|celular)|(?:el )?flash" to "flashlight", "(?:el )?modo avión" to "airplane mode",
        "(?:los )?datos(?: móviles)?|(?:el )?[45]g" to "mobile data", "(?:la )?ubicación|(?:el )?gps|(?:la )?localización" to "location",
        "(?:el )?punto de acceso|(?:el )?hotspot|(?:la )?zona wi ?fi|(?:el )?compartir internet" to "hotspot",
        "(?:el )?(?:modo|tema) oscuro" to "dark mode", "(?:el )?ahorro de (?:batería|energía)|(?:el )?modo ahorro(?: de energía| de batería)?" to "battery saver",
        "(?:la )?rotación(?: automática)?|(?:el )?giro automático" to "auto rotate", "(?:el )?nfc" to "nfc", "(?:el )?brillo (?:automático|adaptativo)" to "adaptive brightness",
        "(?:el )?(?:modo )?no molestar" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|signal|telegram|messenger|sms|mensaje|texto|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)

    private val rooms = Regex("(?<!\\p{L})(?:en|dentro de) (?:la |el |mi )?(?:habitación|dormitorio|cuarto|recámara|cocina|salón|sala|comedor|baño|oficina|despacho|garaje|sótano|ático|pasillo|entrada|nevera|refrigerador|frigorífico|congelador|jardín|terraza|balcón|casa)(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest) + " "
        var place = ""
        Regex(" (?:en|de|para|sobre|a) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the )((?:el |la |los |las )?[^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim()
            place = when (p) { "casa", "mi casa" -> "home"; "trabajo", "el trabajo" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " a pie| andando| caminando" to " walking", " en bici(?:cleta)?" to " by bike", " en (?:coche|carro|auto)" to " by car",
            " en (?:transporte público|tren|autobús|bus|metro|tranvía)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String = when (d.trim()) {
        "casa", "a casa", "mi casa" -> "home"
        "trabajo", "el trabajo", "al trabajo", "oficina", "la oficina", "a la oficina" -> "work"
        else -> asSaid(d.trim())
    }

    private fun message(rest: String): String {
        var who = rest; var app = ""; var body = ""
        Regex(" (?:diciendo|que diga|que dice|para decir(?:les|le)?|y dile|y decirle)(?: que)? (.+)$| que (.+)$").find(who)?.let { m ->
            body = m.groupValues[1].ifEmpty { m.groupValues[2] }; who = who.substring(0, m.range.first)
        }
        Regex(" (?:por|en|con|vía|a través de) ($messengers)$").find(who)?.let { m -> app = m.groupValues[1]; who = who.substring(0, m.range.first) }
        if (app == "mensaje" || app == "texto") app = "sms"
        who = who.replace(Regex("^a "), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "por ciento de|porciento de|por 100 de|por 100 del|por ciento del|% de" to "percent of", "por 100|por ciento|porciento" to "percent",
        "por ciento de|porciento de|% de" to "percent of", "más" to "plus", "menos" to "minus", "multiplicado por|por|x|veces" to "times",
        "dividido (?:por|entre)|entre" to "divided by", "al cuadrado" to "squared", "al cubo" to "cubed", "raíz cuadrada de" to "square root of",
        "elevado a la|elevado a" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "coma|punto", "y medio|y media", "y cuarto").replace(Regex("^(?:el|la|los|las) "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val units = mapOf(
        "kilómetros?|km" to "kilometres", "metros?" to "metres", "centímetros?|cm" to "centimetres", "milímetros?|mm" to "millimetres",
        "millas?" to "miles", "pies?" to "feet", "pulgadas?" to "inches", "yardas?" to "yards", "kilos?|kilogramos?|kg" to "kilograms",
        "gramos?" to "grams", "libras esterlinas?" to "pounds", "libras?" to "pounds", "onzas?" to "ounces", "litros?" to "litres",
        "mililitros?|ml" to "millilitres", "centilitros?|cl" to "centilitres", "tazas?" to "cups", "cucharadas?" to "tablespoons",
        "cucharaditas?" to "teaspoons", "galones|galón" to "gallons", "grados celsius|celsius|grados centígrados|grados" to "celsius",
        "grados fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin", "euros?" to "euros", "dólares?" to "dollars", "yenes|yen" to "yen",
        "francos suizos?|franco suizo" to "swiss francs", "pesos? mexicanos?" to "mexican pesos", "pesos?" to "pesos",
        "horas?" to "hours", "minutos?" to "minutes", "segundos?" to "seconds", "días?" to "days", "semanas?" to "weeks",
        "kilómetros por hora|km por hora|km h" to "kilometres per hour", "millas por hora" to "miles per hour",
        "hectáreas?" to "hectares", "metros cuadrados" to "square metres", "pies cuadrados" to "square feet",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "coma|punto", "y medio|y media", "y cuarto") + " "
        units.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:de )?(?:$k) "), " $v ") }
        return t.trim()
    }

    /** "7", "las 7" → "a las 7": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:para |a eso de |sobre |hacia )?(las|la) "), "a $1 ")
        return slot(if (Regex("^(?:a las|a la|al |a medianoche|mañana|hoy|esta|en |dentro|el |los |lunes|martes|miércoles|jueves|viernes|sábado|domingo)").containsMatchIn(t)) t else "a las $t")
    }

    override val holidayNames = mapOf(
        "nochebuena" to "christmas eve",
        "navidad|día de navidad" to "christmas",
        "nochevieja" to "new year's eve",
        "año nuevo" to "new year's day",
        "halloween" to "halloween",
        "san valentín" to "valentine's day",
        "san patricio" to "st patrick's day",
        "pascua|domingo de pascua|domingo de resurrección" to "easter",
        "viernes santo" to "good friday",
        "lunes de pascua" to "easter monday",
        "día de la madre" to "mother's day",
        "día del padre" to "father's day",
        "acción de gracias|día de acción de gracias" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("inglés" to "english", "español" to "spanish", "castellano" to "spanish", "alemán" to "german", "francés" to "french", "italiano" to "italian", "portugués" to "portuguese", "neerlandés" to "dutch", "holandés" to "dutch", "sueco" to "swedish", "noruego" to "norwegian", "danés" to "danish", "finlandés" to "finnish", "polaco" to "polish", "ruso" to "russian", "ucraniano" to "ukrainian", "japonés" to "japanese", "chino" to "chinese", "coreano" to "korean", "árabe" to "arabic", "griego" to "greek", "turco" to "turkish", "latín" to "latin", "catalán" to "catalan", "gallego" to "galician", "euskera" to "basque")

    private val HOMES = setOf("casa", "mi casa")

    override val rules by lazy { listOf(
        r("cancela|cancelar|déjalo|olvídalo|nada|no importa|olvida|eso es todo|no gracias|cállate|silencio|adiós|hasta luego|ya está|nada más", "never mind"),
        r("cuántos (?:artículos|productos|elementos) (?:hay |tengo |quedan )?en (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra)|cuántas cosas (?:hay |tengo |quedan )?en (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra)") { m -> "how many items on my ${listEn(m.g(1) + m.g(2))}" },
        r("qué (?:hay|tengo|tenemos) en (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra)|(?:lee|léeme|leer) (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra)") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("para|detente|basta|stop|alto|para ya", "stop"),

        // Taxis and ride apps.
        r("(?:pídeme|pide(?:nos)?|pídenos|llámame|llama(?:nos)?|consígueme|consigue|resérvame|reserva|búscame|busca)(?: un| una)? (taxi|uber|lyft|waymo|cabify|bolt|coche|carro)(?: (?:para ir a la|para ir al|para ir a|hasta la|hasta el|hasta|a la|al|a) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:necesito|necesitamos|quiero|queremos) (?:un |una )?(taxi|uber|lyft|waymo|cabify|bolt|coche|carro|viaje)(?: (?:para ir a la|para ir al|para ir a|hasta la|hasta el|hasta|a la|al|a) (.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("(?:configura|establece|programa|empieza|arranca|inicia|activa|ponme|poner|crea|pon|haz)(?: un| el)? (?:temporizador|cronómetro|timer|contador|cuenta atrás|cuenta regresiva)(?: (?:de|para|por) | )(.+?)(?: para (?:el |la |los |las )(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:temporizador|timer|cuenta atrás)(?: (?:de|para) | )(.+?)(?: para (?:el |la |los |las )(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("(?:configura|inicia|ponme|crea|pon)(?: un)? (?:temporizador|timer|cuenta atrás)", "set a timer"),
        r("(?:cancela|para|detén|elimina|quita|apaga|borra)(?: todos los| los| mis| el| mi)? (temporizador(?:es)?|cronómetros?|timers?|cuenta atrás)(.*)") { m ->
            if (m.value.contains("todos") || m.g(1).endsWith("es") || m.g(1).endsWith("s")) "cancel all timers" else "cancel the timer" },
        r("(?:muestra|muéstrame|enséñame|abre)(?: los| mis)? temporizadores|cuánto (?:queda|falta)(?: del temporizador| en el temporizador)?", "show my timers"),

        // Alarms.
        r("(?:despiértame|despierta me|despertarme|despiertame) (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("(?:configura|establece|programa|activa|agrega|ponme|añade|crea|pon)(?: una| la)? alarma (?:para |a )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("alarma (?:para |a )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:ponme|crea|pon)(?: una)? alarma", "set an alarm"),
        r("(?:cancela|borra|elimina|desactiva|quita|apaga)(?: todas las| las| mis| la| mi)? (alarmas?)(?: (?:de|para|a))?(.*)") { m ->
            when {
                m.value.contains("todas") || m.g(1) == "alarmas" -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("(?:muestra|muéstrame|enséñame|abre)(?: las| mis)? alarmas|cuáles son mis alarmas|mis alarmas", "show my alarms"),
        r("(?:pospón|posponer|aplaza|snooze|cinco minutos más|5 minutos más)(?: la alarma)?", "snooze"),

        // Reminders.
        r("(?:cuáles son|muestra|muéstrame|lee|léeme|dime|qué)(?: son)?(?: mis)? recordatorios(.*)|mis recordatorios(.*)|tengo recordatorios(.*)", "what are my reminders"),
        r("(?:recuérdame|recuerdame|recuérdanos|recordarme)(?: (?:que|de|para) | )(.+)") { m -> remind(m.g(1)) },
        r("(?:programa|agrega|ponme|añade|crea|pon|haz)(?: un)? recordatorio(?: (?:para|de|que) |: | )(.+)") { m -> remind(m.g(1)) },
        r("(?:crea|pon|añade|nuevo|agrega)(?: un)? recordatorio", "set a reminder"),

        // Calendar.
        r("(?:cuál es|cuándo es|a qué hora es|cuándo tengo)(?: mi| la| el)? próxim[oa] (?:reunión|cita|evento|compromiso)(.*?)(?: con (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("(?:dónde está|dónde será|dónde es)(?: mi| la| el)? próxim[oa] (?:reunión|cita|evento)(.*)", "where is my next meeting $1"),
        r("(?:tengo algo|tengo citas|tengo reuniones|tengo alguna cita|tengo alguna reunión|tengo planes)(.*)", "do i have anything $1"),
        r("(?:qué tengo pendiente|qué tengo planeado|qué tengo|qué hay)(?: (?:en|para) (?:la agenda|el calendario|mi agenda|mi calendario))?(?: programado| planeado| pendiente)?(.*)|(?:mi agenda|mi calendario|mis citas|mis eventos)(?: (?:de|para))?(.*)") { m ->
            val r = slot((m.g(1) + m.g(2)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("(?:añade|agrega|pon|apunta|anota|crea|programa)(?: una| un)? (.+?) (?:en|al|a) (?:mi |la |el )?(?:agenda|calendario)(.*)", "add $1 to my calendar $2"),
        r("(?:crea|programa|agenda|organiza|añade|pon|agrega)(?: una| un)? (reunión|cita|evento)(.*)") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:abre|muestra|muéstrame|enséñame)(?: mi| la| el)? (?:agenda|calendario)(.*)", "show my calendar $1"),

        // Music.
        r("pausa|pon pausa|pausa la música|para la música|detén la música|pausar|pon en pausa", "pause"),
        r("(?:vuelve a poner|reproduce|continúa|reanudar|reanuda|sigue)(?: la música| la reproducción)?|play", "resume"),
        r("(?:canción|tema|pista) siguiente|siguiente(?: canción| tema| pista)?|próxima canción|pasa(?: a la siguiente| de canción| la canción)?|salta(?: esta canción| la canción)?|otra canción", "next song"),
        r("(?:canción|tema|pista) anterior|anterior|vuelve atrás|atrás|retrocede", "previous song"),
        // "What song is this?": the song recognition app.
        r("qué (?:canción|tema|música) es (?:esta|este|esto|la que suena)|cuál es esta canción|cómo se llama (?:esta canción|este tema)|quién canta (?:esta canción|esto)|(?:reconoce|identifica) (?:esta canción|este tema)", "what song is this"),
        r("(?:repite|pon otra vez|reinicia)(?: esta canción| la canción| el tema)?(?: desde el principio)?", "play this song again"),
        // Podcasts go to the podcast app: "pon mi pódcast", "reproduce el último episodio de Radiolab".
        r("(?:reproduce|ponme|pon|escucha|sigue con|continúa con)(?: mi| mis| el| los| un)? (?:podcasts?|pódcasts?)(?: (?:en|con) ($apps))?") { m -> "play my podcast" + on(m.g(1)) },
        r("(?:reproduce|ponme|pon|escucha)(?: el| un| mi)?(?: último| nuevo)? (?:episodio|podcast|pódcast) (?:de |del )?(?:podcast |pódcast )?(.+?)(?: (?:en|con) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:quiero escuchar|reproduce|escuchar|ponme|toca|pon)(?: algo de| un poco de| la)? música(?: (?:en|con) ($apps))?") { m -> "play music" + on(m.g(1)) },
        r("(?:reproduce|ponme|toca|pon)(?: la| mi)? (?:playlist|lista de reproducción|lista) (.+?)(?: (?:en|con) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:reproduce|ponme|toca|pon)(?: el)? álbum (.+?)(?: de (.+?))?(?: (?:en|con) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:reproduce|ponme|toca|pon) (?:la canción|el tema) (.+?)(?: de (.+?))?(?: (?:en|con) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:reproduce|escucha|ponme|toca|pon)(?: algo de| un poco de)? (.+?) (?:en|con) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:reproduce|toca)(?: algo de| un poco de)? (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:sintoniza|ponme|pon)(?: la)? (?:radio|emisora) (.+)") { m -> "play ${asSaid(m.g(1))} radio" },

        // Volume.
        r("(?:sube|aumenta|subir|súbele)(?: el)? (?:volumen|sonido)(.*)|más alto|más fuerte|sube", "turn up the volume $1"),
        r("(?:disminuye|bájale|reduce|bajar|baja)(?: el)? (?:volumen|sonido)(.*)|más bajo|más suave|baja", "turn down the volume $1"),
        r("(?:configura|ajusta|ponme|pon)(?: el)? volumen (?:a |al |en )(.+)|volumen (?:a |al |en )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("silencia(?: el teléfono| el móvil)?|silenciar|mutea|quita el sonido|sin sonido", "mute"),
        r("activa el sonido|quita el silencio|vuelve a poner el sonido|reactiva el sonido", "unmute"),

        // Silent mode.
        r("(?:configura|ponme|pon)(?: el)? (?:teléfono|móvil|celular) en (?:modo )?silencio|modo silencio(?:so)?|silencio total", "put the phone on silent"),
        r("(?:configura|ponme|pon)(?: el)? (?:teléfono|móvil|celular) en (?:modo )?vibración|modo vibración|vibración|vibrar", "put the phone on vibrate"),
        r("(?:activa|vuelve a poner|pon)(?: el)? (?:tono|timbre|sonido de llamada)|modo normal|quita el modo silencio", "turn the ringer on"),

        // Brightness.
        r("(?:sube|aumenta)(?: el)? brillo(.*)|más brillo", "turn up the brightness $1"),
        r("(?:baja|disminuye|reduce)(?: el)? brillo(.*)|menos brillo", "turn down the brightness $1"),
        r("(?:pon|ajusta|configura)(?: el)? brillo (?:a |al |en )(.+)|brillo (?:a |al |en )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:enciéndeme|enciende|habilita|encender|actívame|activar|prender|activa|prende|abre|pon)(?: me)? ($settingRx)") { m -> "turn on " + setting(m.g(1)) },
        r("(?:deshabilita|desactivar|desactiva|apágame|cierra|apagar|apaga|quita)(?: me)? ($settingRx)") { m -> "turn off " + setting(m.g(1)) },

        // Camera and screen.
        r("(?:hazme|haz|toma|tómame|sácame|saca)(?: una| un)? (?:selfie|autofoto)(.*)", "take a selfie $1"),
        r("(?:tómame|sácame|hazme|toma|saca|haz)(?: una)? foto(.*)", "take a photo $1"),
        r("(?:grabar|graba|hazme|haz)(?: un)? (?:vídeo|video)(.*)", "record a video $1"),
        r("(?:abre|abrir)(?: la)? cámara", "open the camera"),
        r("(?:haz|toma|saca|captura)(?: una)? captura(?: de pantalla)?|captura de pantalla|pantallazo", "take a screenshot"),
        r("bloquea(?: el teléfono| la pantalla| el móvil)?", "lock the screen"),
        r("(?:dónde está|encuentra|busca|haz sonar)(?: mi)? (?:teléfono|móvil|celular)|(?:he perdido|perdí)(?: mi| el) (?:teléfono|móvil|celular)", "find my phone"),

        // Time and date.
        r("(?:qué hora es|qué horas son|dime la hora|la hora|me dices la hora|tienes hora)(?: (?:en|de) (.+?))?(?: en este momento| ahora mismo| ahora)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1)) else "" },
        r("(?:qué día|qué fecha|cuál es la fecha|a qué estamos|a cuántos estamos|la fecha)(?: es| será| era| de)?(?: (?:en) (.+?))?(?: (hoy|mañana|ayer|pasado mañana|.+))?|(?:mañana|ayer) qué día (?:es|será|era)") { m ->
            val day = slot(m.g(2).ifEmpty { if (m.value.startsWith("mañana")) "mañana" else if (m.value.startsWith("ayer")) "ayer" else "" })
            if (m.g(1).isNotEmpty()) "what day is it in " + place(m.g(1))
            else when (day) { "", "today" -> "what's the date"; "tomorrow" -> "what's the date tomorrow"; "yesterday" -> "what day was yesterday"; else -> "what's the date $day" } },

        // Chance.
        r("cara o cruz|cara o sello|(?:lanza|tira)(?: una)? moneda", "flip a coin"),
        r("(?:lanza|tira)(?: un| el| los)? (\\d+ |dos |tres |cuatro |cinco |seis )?dados?(?: de (\\d+) caras)?") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:elige|dame|dime)(?: un)? número(?: al azar| aleatorio)? (?:entre|del) (.+?) (?:y|al) (.+)") { m -> "pick a number between ${numbers(m.g(1))} and ${numbers(m.g(2))}" },

        // Conversions and sums.
        r("(?:convierte|convertir|conversión de|pasa) (.+?) a (.+)") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("cuánt(?:os|as) (.+?) (?:hay )?en (.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2))}" },
        r("cuánt(?:os|as) (.+?) (?:son|hacen) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("cuánto (?:serían|valen|vale|son|es) (.+?) en (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:cuánto es|cuánto son|calcula|cuánto da) (.+)") { m -> "what is ${calcEn(m.g(1))}" },

        // Weather.
        r("(?:va a llover|lloverá|está lloviendo|llueve|habrá lluvia|hay lluvia)(.*)") { m -> weather("will it rain", m.g(1)) },
        r("(?:va a nevar|nevará|está nevando|nieva)(.*)") { m -> weather("will it snow", m.g(1)) },
        r("(?:va a hacer|hará|hace) calor(.*)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:va a hacer|hará|hace) frío(.*)") { m -> weather("will it be cold", m.g(1)) },
        r("(?:qué temperatura (?:hace|hay|hará|va a hacer)|cuántos grados (?:hace|hay|hará)|cuál es la temperatura|la temperatura|temperatura)(?: afuera| fuera)?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("(?:qué tiempo (?:hace|hará|va a hacer)|cómo está el tiempo|cómo estará el tiempo|el tiempo|el clima|qué clima (?:hace|hará)|cómo está el clima|(?:el )?pronóstico(?: del tiempo)?|tiempo|clima)(.*)") { m -> weather("what's the weather", m.g(1)) },

        // Messages, calls, notifications.
        r("(?:léeme|leer|lee|lea)(?: mis| los| las)? (?:nuevos |nuevas |últimos |últimas )?(mensajes|notificaciones|correos|emails|e mails|sms)(?: de (.+?))?(?: en (.+))?") { m ->
            val kind = when (m.g(1)) { "mensajes", "sms" -> "messages"; "notificaciones" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:tengo|hay)(?: algún| algunos| nuevos| nuevas)? (?:nuevos |nuevas )?(mensajes?|notificaciones?|correos?)(?: de (.+))?") { m ->
            "read my " + (if (m.g(1).startsWith("mensaje")) "messages" else if (m.g(1).startsWith("notif")) "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:escribe|envíale|mándale|envía|envia|manda)(?: un)? (?:correo|email|e mail|mail)(?: electrónico)? a (.+?)(?: (?:con (?:el )?asunto|asunto) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:escríbele|escribir|escribe|envíale|mándale|enviar|mandar|envía|envia|manda)(?: un)?(?: mensaje| sms| whatsapp| texto| mensajito)?(?: (?:de|por) (?:whatsapp|signal|telegram))? a (.+)") { m -> message(m.g(1)) },
        r("(?:dile|dí|di|decirle) a (.+?) que (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:marca el número de|haz una llamada|telefonea|llámale|llamar|llama|marca)(?: a)? (.+?)(?: (?:en|con el|con) (?:altavoz|manos libres))?") { m ->
            val who = m.g(1).replace(Regex(" (?:al|a su) (?:móvil|celular|fijo|trabajo|oficina)$"), "")
            "call ${asSaid(who)}" + if (m.value.contains("altavoz") || m.value.contains("manos libres")) " on speaker" else "" },

        // Tasks in Tasks.org: what's due.
        r("qué vence hoy|(?:qué|cuáles son mis) tareas (?:tengo |vencen )?(?:para |de )?hoy", "what's due today"),
        r("qué vence mañana|(?:qué|cuáles son mis) tareas (?:tengo |vencen )?(?:para |de )?mañana", "what's due tomorrow"),
        r("qué vence esta semana|(?:qué|cuáles son mis) tareas (?:tengo |vencen )?(?:para |de )?esta semana", "what's due this week"),
        r("qué (?:está|tengo) (?:atrasado|vencido|pendiente de antes)|qué tareas (?:están|tengo) (?:atrasadas|vencidas)", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("qué (?:necesito|necesitamos|tengo que|tenemos que) (?:comprar)?(?: en el súper| en la tienda)?", "what do i need"),
        r("(?:quita|borra|elimina|saca) (.+?) de (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra)") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:tacha|marca|tilda) (.+?)(?: como (?:hecho|hecha|comprado|comprada|hechos|comprados))?(?: (?:de|en) (?:mi |la )?(lista(?: de la| del| de| para)? .+|lista|compra))?") { m ->
            if (pronoun(m.g(1))) null else "cross ${asSaid(m.g(1))} off my ${listEn(m.g(2))}" },
        // Stopwatch.
        r("(?:para|detén|deten|pausa|apaga)(?: el)? cronómetro", "stop the stopwatch"),
        r("(?:cuánto (?:lleva|marca)|qué marca|cómo va) el cronómetro", "what's the stopwatch at"),
        r("(?:inicia|empieza|pon|arranca|activa)(?: un| el)? cronómetro|cronómetro", "start a stopwatch"),
        // Where I parked.
        r("(?:recuerda|guarda|apunta|anota) dónde (?:he aparcado|aparqué|estacioné|he estacionado|he dejado el coche|dejé el coche)|(?:he aparcado|aparqué|estacioné|he estacionado)(?: el coche)?(?: aquí)?", "i parked here"),
        r("(?:he aparcado|aparqué|estacioné|he estacionado)(?: el coche)? (.+)") { m -> "i parked ${asSaid(m.g(1))}" },
        r("dónde (?:he aparcado|aparqué|estacioné|he estacionado|dejé el coche|he dejado el coche|está (?:mi|el) coche)|encuentra mi coche", "where did i park"),
        r("(?:llévame|guíame) (?:de vuelta )?(?:a|al|hasta) (?:mi |el )?coche", "take me to my car"),
        // Days until.
        r("cuántos (días|semanas|noches) (?:faltan |quedan |hay )?(?:para|hasta) (?:el |la )?(.+)|cuántas (semanas) (?:faltan |quedan |hay )?(?:para|hasta) (?:el |la )?(.+)") { m ->
            val unit = m.g(1) + m.g(3)
            "how many ${if (unit == "semanas") "weeks" else if (unit == "noches") "sleeps" else "days"} until ${dayOrHoliday(m.g(2) + m.g(4))}" },
        r("cuánto (?:tiempo )?(?:falta|queda) (?:para|hasta) (?:el |la )?(.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("cuántos días (?:han pasado )?desde (?:el |la )?(.+)|cuántas (semanas) (?:han pasado )?desde (?:el |la )?(.+)|hace cuánto (?:fue|era) (?:el |la )?(.+)") { m ->
            "how many ${if (m.g(2) == "semanas") "weeks" else "days"} since ${dayOrHoliday(m.g(1) + m.g(3) + m.g(4))}" },
        r("(?:cuándo (?:es|cae)|qué día (?:es|cae)) (?:el |la )?(.+?)(?: este año| el año que viene| el próximo año)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (Regex("año que viene|próximo año").containsMatchIn(m.value)) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:a qué hora|cuándo) sale el sol(.*)|(?:a qué hora|cuándo) es el amanecer(.*)|(?:a qué hora|cuándo) amanece(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:a qué hora|cuándo) se pone el sol(.*)|(?:a qué hora|cuándo) es (?:el atardecer|la puesta de sol|la puesta del sol)(.*)|(?:a qué hora|cuándo) (?:anochece|oscurece|se hace de noche)(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        // Spelling.
        r("cómo se (?:escribe|deletrea) (?:la palabra )?(.+)|deletrea(?:me)? (?:la palabra )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2))}" },
        // Things to remember.
        r("qué (?:recuerdas|te acuerdas)|qué te he dicho(?: que recuerdes)?", "what do you remember"),
        r("qué (?:sabes|recuerdas) (?:de|sobre) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("(?:recuerda|acuérdate de|memoriza) que (.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("olvida(?:lo)? todo(?: lo que (?:sabes|te he dicho))?", "forget everything"),
        r("olvida (?:que |lo de )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("cómo se dice (.+) en (\\p{L}+)|traduce (.+) (?:al|a|en) (\\p{L}+)|qué significa (.+) en (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("qué (?:está sonando|suena|se está reproduciendo|estoy escuchando)(?: ahora)?", "what's playing"),
        // Notes and lists.
        r("(?:añade|agrega|pon|apunta|mete) (.+?) (?:a|en) (?:mi |la )?(lista(?: de la| del| de)? .+|compra)") { m ->
            "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2)).let { if (it.equals("compra", true)) "lista de la compra" else it }} list" },
        r("(?:crea|empieza|haz|nueva)(?: una)?(?: nueva)? lista(?: (?:de|para|llamada))? (.+)") { m -> "start a list called ${asSaid(m.g(1))}" },
        r("(?:escribe|tomar|toma|crea|haz)(?: una)? nota(?: que| de| :)? ?(.*)|(?:apunta|anota) (?:que )?(.+)") { m ->
            val t = m.g(1) + m.g(2); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:ve a|abre|ir a|entra en)(?: la página| el sitio| la web)? ([a-z0-9-]+(?: punto | ?\\. ?)(?:com|es|org|net|mx|ar|co|cl|eu|io|fr|it))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:punto|\\.) ?"), ".").replace(" ", "") },
        r("(?:cuánto tiempo|cuánto tardo|cuánto se tarda|cuánto me lleva|cuánto falta)(?: (?:se tarda|tardo|me lleva|lleva))?(?: en)? (?:llegar|ir|volver)(?: (?:hasta el|hasta la|hasta|a la|al|a))?(.*)") { m ->
            val (d, mode) = travelMode(" " + m.g(1)); val dest = if (m.value.contains("volver") && d.isBlank()) "home" else destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:cómo se llega|indicaciones|direcciones|navegación|cómo llego|condúceme|cómo voy|llévame|llevame|navegar|guíame|navega|ruta)(?: (?:para ir a|hasta|hacia|a la|para|al|a))? (.+)|(?:vamos|voy|ir) (?:hacia|hasta|a la|al|a) (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(1) + m.g(2))
            var avoid = ""
            Regex(" evitando (?:las |los )?(autopistas?|autovías?|peajes?|ferris|ferrys|transbordadores)").find(" $d")?.let { a ->
                avoid = " avoiding " + when { a.groupValues[1].startsWith("peaje") -> "tolls"; a.groupValues[1].startsWith("ferr") || a.groupValues[1].startsWith("trans") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" pasando por (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            if (d.isBlank()) null else "navigate to ${destination(d)}$mode$avoid$via" },
        r("(?:dónde está|dónde hay|dónde queda|busca|encuentra|hay)(?: alguna| algún| una| un| el| la)? (.+?)(?: más cercan[oa]| cerca(?: de aquí| de mí)?| por aquí| en la zona)") { m -> "where is the nearest ${placeKind(m.g(1))}" },
        r("(?:muestra|muéstrame|enséñame|abre) (.+?) en el mapa") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:batería|bateria|carga)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(auriculares|cascos|audífonos|reloj|tableta|tablet|ordenador|computadora|portátil|laptop|pc|coche|carro|auto|altavoz|bocina|mando|control|ratón|mouse|teclado|lápiz|kindle|patinete|bici|bicicleta)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + mapOf("auriculares" to "headphones", "cascos" to "headphones", "audífonos" to "headphones", "reloj" to "watch",
                "tableta" to "tablet", "tablet" to "tablet", "ordenador" to "computer", "computadora" to "computer", "portátil" to "laptop", "laptop" to "laptop",
                "pc" to "laptop", "coche" to "car", "carro" to "car", "auto" to "car", "altavoz" to "speaker", "bocina" to "speaker", "mando" to "controller",
                "control" to "controller", "ratón" to "mouse", "mouse" to "mouse", "teclado" to "keyboard", "lápiz" to "pen", "kindle" to "kindle",
                "patinete" to "scooter", "bici" to "bike", "bicicleta" to "bike").getValue(other.value)
            else if (!Regex("(?<!\\p{L})ahorro(?!\\p{L})").containsMatchIn(m.value)) "battery" else null },

        // Videos and photos.
        r("(?:muéstrame|enséñame|ponme|busca|pon)(?: unos| un)? (?:vídeos?|videos?) (?:sobre|del|de) (.+)") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:muestra|muéstrame|enséñame|abre)(?: mis| las)? fotos(?: (?:del|de) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:abre|abrir|inicia|lanza|arranca|ejecuta|ábreme)(?: la app| la aplicación| app| aplicación)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:encuentra|búscame|googlea|buscar|busca)(?: en (?:internet|google|la web))? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:dónde|qué|cuándo|quién|cuál|cuáles|cuánto|cuántos|cómo) .*(?<!\\p{L})(?:mi|mis|yo|nosotros|nuestro|nuestra|nuestros|nuestras|me)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
