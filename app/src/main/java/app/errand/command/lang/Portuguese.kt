package app.errand.command.lang

/**
 * Portuguese commands, rewritten into the English Commander's parser understands. Brazilian first ("celular",
 * "me acorda", "quinze para as oito"), with the European words and forms too ("telemóvel", "acorda-me",
 * "oito menos um quarto").
 */
object Portuguese : Language("pt") {
    private val num = NumberWords(
        values = mapOf(
            "zero" to 0, "_um" to 1, "dois" to 2, "duas" to 2, "três" to 3, "tres" to 3, "quatro" to 4, "cinco" to 5, "seis" to 6, "sete" to 7,
            "oito" to 8, "nove" to 9, "dez" to 10, "onze" to 11, "doze" to 12, "treze" to 13, "catorze" to 14, "quatorze" to 14, "quinze" to 15,
            "dezesseis" to 16, "dezasseis" to 16, "dezessete" to 17, "dezassete" to 17, "dezoito" to 18, "dezenove" to 19, "dezanove" to 19,
            "vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50, "cinqüenta" to 50, "sessenta" to 60, "setenta" to 70,
            "oitenta" to 80, "noventa" to 90, "cem" to 100, "cento" to 100, "duzentos" to 200, "duzentas" to 200, "trezentos" to 300,
            "trezentas" to 300, "quatrocentos" to 400, "quatrocentas" to 400, "quinhentos" to 500, "quinhentas" to 500, "seiscentos" to 600,
            "seiscentas" to 600, "setecentos" to 700, "setecentas" to 700, "oitocentos" to 800, "oitocentas" to 800, "novecentos" to 900,
            "novecentas" to 900,
        ),
        hundred = emptySet(), thousand = setOf("mil"), joins = setOf("e"),
    )
    private const val TENS = "vinte|trinta|quarenta|cinquenta|sessenta|setenta|oitenta|noventa|cento|duzent[oa]s|trezent[oa]s|quatrocent[oa]s|quinhent[oa]s|seiscent[oa]s|setecent[oa]s|oitocent[oa]s|novecent[oa]s|mil"
    private const val COUNTED = "horas?|minutos?|segundos?|dias?|semanas?|mês|meses|anos?|dados?|xícaras?|chávenas?|litros?|quilos?|quilômetros?|quilómetros?|milhas?|libras?|metros?|graus?|vez|número|hora e meia"

    /** "um"/"uma" is "a": a number only inside a number ("vinte e um") or before a count of something. */
    override fun numbers(text: String): String {
        var t = " $text ".replace(" por cento ", " porcento ")
        t = Regex("(?<= )($TENS) e uma?(?= )").replace(t) { m -> m.groupValues[1] + " e _um" }
        t = Regex("(?<= )uma?(?= (?:$COUNTED) )").replace(t, "_um")
        t = Regex("(?<= )(?:a )?(?:uma? e meio|uma? e meia)(?= )").replace(t, "1.5")
        return num.convert(t.trim()).replace("_um", "um")
    }

    override val remindMe = "me lembre"
    override val remindConnector = "de |que |para |pra "
    override val joinWord = "e"
    override val joiners = " (?:e depois|e então|e também|depois|e) "
    override val fillers = listOf(
        "por favor", "pfv", "obrigado", "obrigada", "valeu", "hum+", "ah+", "é", "então", "olha", "ei", "oi", "olá", "ola", "commander",
        "você pode", "voce pode", "você poderia", "voce poderia", "você consegue", "pode", "podes", "poderia", "podia", "consegue", "consegues",
        "eu quero que você", "quero que você", "eu quero", "eu queria", "quero", "queria", "gostaria de", "eu gostaria de", "pra mim", "para mim",
    )

    override val yes = Regex("^(?:com certeza|pode mandar|pode enviar|pode sim|tá bom|ta bom|está bem|tudo bem|perfeito|exatamente|exato|beleza|claro|certo|isso|manda|envia|pode|bora|okay|sim|ok)(?: |$)")
    override val no = Regex("^(?:não manda|não envia|não obrigado|não obrigada|agora não|deixa pra lá|deixa para lá|esquece|cancela|nunca|nada|não|nao)(?: |$)")
    override val ordinals = listOf(
        Regex("^(?:o |a )?(?:primeir[oa]|número um|um|uma)$"),
        Regex("^(?:o |a )?(?:segund[oa]|número dois|dois|duas)$"),
        Regex("^(?:o |a )?(?:terceir[oa]|número três|três|tres)$"),
    )
    override val last = Regex("^(?:o |a )?últim[oa]$")

    private val months = mapOf(
        "janeiro" to "january", "fevereiro" to "february", "março" to "march", "marco" to "march", "abril" to "april", "maio" to "may",
        "junho" to "june", "julho" to "july", "agosto" to "august", "setembro" to "september", "outubro" to "october",
        "novembro" to "november", "dezembro" to "december",
    )
    private val days = mapOf(
        "segunda" to "monday", "terça" to "tuesday", "terca" to "tuesday", "quarta" to "wednesday", "quinta" to "thursday",
        "sexta" to "friday", "sábado" to "saturday", "sabado" to "saturday", "domingo" to "sunday",
    )
    private val monthRx = months.keys.joinToString("|")
    private val dayRx = "(?:${days.keys.joinToString("|")})(?: feira)?"
    private fun day(s: String) = days.getValue(s.removeSuffix(" feira"))

    private fun hm(h: Int, m: Int) = "$h:${m.toString().padStart(2, '0')}"
    private fun before(h: String) = (h.toInt() + 23) % 24
    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
    private val kindRx get() = placeKinds.keys.sortedByDescending { it.length }.joinToString("|")

    private const val AT = "(?:às |as |à |a |pelas |por volta das |lá pelas |para as |pras |até as |até às )"

    override val words by lazy { listOf(
        w("(\\d+),(\\d+)", "$1.$2"),
        w("(?:em|daqui a|dentro de) (\\d+)(?= (?:minut|hora|segund|dia|semana|mês|mes))", "in $1"), w("(?:durante|por) (\\d+)(?= (?:minut|hora|segund|dia|semana))", "for $1"),
        // Clock times: "às 7 e meia", "às 19h30", "quinze para as oito", "às oito menos um quarto".
        w("(?:$AT)?(\\d{1,2})h(\\d{2})?") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt()) },
        w("(?:$AT)?(\\d{1,2}) (?:minutos )?para (?:as|às|a|à) (\\d{1,2})(?: horas)?") { m -> "at " + hm(before(m.groupValues[2]), 60 - m.groupValues[1].toInt()) },
        w("(?:$AT)?(?:um )?quarto para (?:as|às|a|à) (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]), 45) },
        w("$AT(\\d{1,2})[:.](\\d{2})") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) e meia") { m -> "at " + hm(m.groupValues[1].toInt(), 30) },
        w("$AT(\\d{1,2}) e (?:um )?quarto") { m -> "at " + hm(m.groupValues[1].toInt(), 15) },
        w("$AT(\\d{1,2}) (?:horas )?e (\\d{1,2})(?: minutos)?") { m -> "at " + hm(m.groupValues[1].toInt(), m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2}) menos (?:um )?quarto") { m -> "at " + hm(before(m.groupValues[1]), 45) },
        w("$AT(\\d{1,2}) menos (\\d{1,2})") { m -> "at " + hm(before(m.groupValues[1]), 60 - m.groupValues[2].toInt()) },
        w("$AT(\\d{1,2})(?: horas| em ponto)?") { m -> "at " + hm(m.groupValues[1].toInt(), 0) },
        w("(?:ao |à |a |por volta do )?meio dia") { "at noon" }, w("(?:à |a )?meia noite") { "at midnight" },
        w("(\\d+:\\d+) da (?:manhã|madrugada)", "$1 am"), w("(\\d+:\\d+) da (?:tarde|noite)", "$1 pm"),
        // Lengths of time.
        w("meia hora") { "30 minutes" }, w("(?:1 )?quarto de hora") { "15 minutes" }, w("três quartos de hora|3 quartos de hora") { "45 minutes" },
        w("(\\d+(?:\\.5)?) horas?(?: e meia)?") { m ->
            val h = m.groupValues[1].toDouble() + if (m.value.endsWith("meia")) 0.5 else 0.0
            if (h == Math.floor(h)) m.value.replace(Regex(" horas?(?: e meia)?$"), if (h == 1.0) " hour" else " hours") else "${(h * 60).toInt()} minutes" },
        // Days.
        w("depois de amanhã") { "in 2 days" }, w("amanhã (?:de manhã|pela manhã|cedo)") { "tomorrow morning" },
        w("amanhã (?:à|de|pela) tarde") { "tomorrow afternoon" }, w("amanhã (?:à|de) noite") { "tomorrow evening" },
        w("hoje (?:de manhã|pela manhã)|esta manhã|nesta manhã") { "this morning" }, w("hoje (?:à|de) tarde|esta tarde|nesta tarde") { "this afternoon" },
        w("hoje (?:à|de) noite|esta noite|nesta noite|hoje a noite") { "tonight" },
        w("de manhã|pela manhã|da manhã") { "in the morning" }, w("(?:à|de|pela) tarde") { "in the afternoon" }, w("(?:à|de) noite") { "in the evening" },
        w("amanhã|amanha") { "tomorrow" }, w("hoje") { "today" }, w("ontem") { "yesterday" },
        w("(?:em |nos )?dias (?:úteis|de semana)|de segunda a sexta(?: feira)?|durante a semana") { "every weekday" },
        w("todos os dias|todo dia|todo o dia|diariamente") { "every day" },
        w("(?:tod[oa]s? (?:as |os )?)($dayRx)s?") { m -> "every " + day(m.groupValues[1]) },
        w("(?:a |na )?semana que vem|(?:a |na )?próxima semana") { "next week" }, w("(?:esta|essa|nesta) semana") { "this week" },
        w("(?:este |esse |neste |no )?fim de semana") { "this weekend" }, w("(?:o |no )?mês que vem|(?:o |no )?próximo mês") { "next month" },
        w("(?:na |no )?próxim[oa] ($dayRx)|(?:na |no )?($dayRx) que vem") { m -> "next " + day(m.groupValues[1].ifEmpty { m.groupValues[2] }) },
        w("(?:na |no |nesta |neste |esta |este )?($dayRx)") { m -> "on " + day(m.groupValues[1]) },
        w("(?:no )?(?:dia )?(\\d{1,2}) de ($monthRx)") { m -> "on " + months.getValue(m.groupValues[2]) + " " + m.groupValues[1] },
        w("(?:no )?primeiro de ($monthRx)") { m -> "on " + months.getValue(m.groupValues[1]) + " 1" },
        w("(?:no )?dia (\\d{1,2})") { m -> "on the " + ordinal(m.groupValues[1].toInt()) },
        w("horas?", "hours"), w("minutos?", "minutes"), w("segundos?", "seconds"), w("dias?", "days"), w("semanas?", "weeks"),
        // Places for place reminders.
        w("quando (?:eu )?(?:chegar|voltar|estiver|for) (?:em |a |para |pra )?casa") { "when i get home" },
        w("quando (?:eu )?sair de casa") { "when i leave home" },
        w("quando (?:eu )?(?:chegar|estiver) (?:ao|no|em) (?:trabalho|escritório|serviço)") { "when i get to work" },
        w("quando (?:eu )?sair do (?:trabalho|escritório|serviço)") { "when i leave work" },
        w("quando (?:eu )?(?:for|passar|chegar|estiver) (?:ao |à |a |na |no |pela |pelo |em |num |numa )(?:uma? )?($kindRx)") { m -> "when i go to the " + placeKind(m.groupValues[1]) },
        // Percentages and limits.
        w("(\\d+(?:\\.\\d+)?) ?(?:%|por cento|porcento)", "$1%"), w("(?:a |ao |em |no |para |pra )(\\d+(?:\\.\\d+)?%)", "to $1"),
        w("(?:no |ao )?máximo") { "max" }, w("(?:no |ao )?mínimo") { "min" },
    ) }

    override val places = mapOf(
        "londres" to "london", "paris" to "paris", "berlim" to "berlin", "moscou" to "moscow", "moscovo" to "moscow", "pequim" to "beijing",
        "nova york" to "new york", "nova iorque" to "new york", "lisboa" to "lisbon", "varsóvia" to "warsaw", "bruxelas" to "brussels",
        "genebra" to "geneva", "viena" to "vienna", "cairo" to "cairo", "atenas" to "athens", "copenhague" to "copenhagen", "copenhaga" to "copenhagen",
        "edimburgo" to "edinburgh", "munique" to "munich", "veneza" to "venice", "florença" to "florence", "milão" to "milan", "nápoles" to "naples",
        "turim" to "turin", "roma" to "rome", "sevilha" to "seville", "barcelona" to "barcelona", "madri" to "madrid", "madrid" to "madrid",
        "tóquio" to "tokyo", "los angeles" to "los angeles", "sydney" to "sydney", "dubai" to "dubai", "istambul" to "istanbul",
        "jerusalém" to "jerusalem", "cidade do cabo" to "cape town", "cidade do méxico" to "mexico city", "singapura" to "singapore",
        "nova orleans" to "new orleans", "são paulo" to "sao paulo", "brasília" to "brasilia", "belém" to "belem", "goiânia" to "goiania",
        "estados unidos" to "united states", "reino unido" to "united kingdom", "inglaterra" to "england", "escócia" to "scotland",
        "irlanda" to "ireland", "alemanha" to "germany", "espanha" to "spain", "frança" to "france", "itália" to "italy", "suíça" to "switzerland",
        "áustria" to "austria", "holanda" to "netherlands", "países baixos" to "netherlands", "bélgica" to "belgium", "grécia" to "greece",
        "china" to "china", "japão" to "japan", "índia" to "india", "austrália" to "australia", "nova zelândia" to "new zealand",
        "canadá" to "canada", "brasil" to "brazil", "méxico" to "mexico", "rússia" to "russia", "argentina" to "argentina", "egito" to "egypt",
        "egipto" to "egypt", "marrocos" to "morocco", "turquia" to "turkey", "polônia" to "poland", "polónia" to "poland", "suécia" to "sweden",
        "noruega" to "norway", "dinamarca" to "denmark", "finlândia" to "finland", "califórnia" to "california", "flórida" to "florida",
        "angola" to "angola", "moçambique" to "mozambique", "cabo verde" to "cape verde",
    )

    override val placeKinds = mapOf(
        "farmácia" to "pharmacy", "drogaria" to "pharmacy", "padaria" to "bakery", "pastelaria" to "bakery", "posto de gasolina" to "petrol station",
        "posto de combustível" to "petrol station", "bomba de gasolina" to "petrol station", "posto" to "petrol station", "supermercado" to "supermarket",
        "mercado" to "supermarket", "loja de conveniência" to "convenience store", "café" to "cafe", "cafeteria" to "cafe", "restaurante" to "restaurant",
        "hospital" to "hospital", "banco" to "bank", "caixa eletrônico" to "atm", "caixa automático" to "atm", "multibanco" to "atm",
        "estação de trem" to "train station", "estação de comboio" to "train station", "estação" to "train station", "estacionamento" to "car park",
        "parque de estacionamento" to "car park", "correios" to "post office", "correio" to "post office", "hotel" to "hotel", "bar" to "bar",
        "livraria" to "bookshop", "biblioteca" to "library", "cinema" to "cinema", "museu" to "museum", "parque" to "park", "praia" to "beach",
        "escola" to "school", "igreja" to "church", "pizzaria" to "pizzeria", "banheiro" to "toilets", "casa de banho" to "toilets",
        "academia" to "gym", "ginásio" to "gym", "açougue" to "butcher", "talho" to "butcher", "floricultura" to "florist", "florista" to "florist",
        "loja de ferragens" to "hardware store", "ferragens" to "hardware store", "shopping" to "shopping mall", "centro comercial" to "shopping mall",
        "aeroporto" to "airport", "lavanderia" to "laundry", "médico" to "doctors", "dentista" to "dentist", "veterinário" to "vet",
        "delegacia" to "police", "esquadra" to "police", "prefeitura" to "town hall", "câmara municipal" to "town hall",
    )

    private fun kind(s: String) = placeKind(s.trim().replace(Regex("^(?:(?:o|a|os|as|um|uma|algum|alguma) )+"), ""))

    private val settings = linkedMapOf(
        "(?:o )?wi ?fi|(?:a )?rede wi ?fi" to "wifi", "(?:o )?bluetooth" to "bluetooth",
        "(?:a )?lanterna|(?:o )?flash|(?:a )?luz do (?:celular|telefone|telemóvel)" to "flashlight", "(?:o )?modo (?:avião|de voo)" to "airplane mode",
        "(?:os )?dados(?: móveis)?|(?:o )?[45]g|(?:a )?internet móvel" to "mobile data", "(?:a )?localização|(?:o )?gps" to "location",
        "(?:o )?hotspot|(?:o )?ponto de acesso|(?:o )?roteador|(?:a )?partilha de internet|(?:o )?compartilhamento de internet" to "hotspot",
        "(?:o )?(?:modo|tema) escuro" to "dark mode",
        "(?:a )?economia de bateria|(?:a )?poupança de bateria|(?:o )?modo (?:de )?economia(?: de energia| de bateria)?|(?:a )?economia de energia" to "battery saver",
        "(?:a )?rotação(?: automática)?|(?:o )?girar automaticamente" to "auto rotate", "(?:o )?nfc" to "nfc",
        "(?:o )?brilho (?:automático|adaptável|adaptativo)" to "adaptive brightness",
        "(?:o )?(?:modo )?não (?:perturbe|perturbar|incomodar)" to "do not disturb",
    )
    private val settingRx = settings.keys.joinToString("|") { "(?:$it)" }
    private fun setting(s: String) = settings.entries.first { Regex("^(?:${it.key})$").matches(s) }.value

    private val apps = "spotify|youtube music|youtube|deezer|apple music|amazon music|soundcloud|tidal|vlc|pocket casts|antennapod|antenna pod|podcast addict|castbox|tunein|newpipe"
    private val messengers = "whatsapp|zap|zapzap|signal|telegram|messenger|sms|mensagem|threema|element|discord|instagram|teams|slack"
    private fun on(app: String) = if (app.isEmpty()) "" else " on " + asSaid(app)
    private fun app(a: String) = when (a) { "zap", "zapzap", "whats" -> "whatsapp"; "mensagem" -> "sms"; else -> a }

    private val rooms = Regex("(?<!\\p{L})(?:em|no|na|dentro d[oa]) (?:meu |minha )?(?:quarto|sala|cozinha|banheiro|casa de banho|escritório|garagem|porão|cave|sótão|corredor|entrada|geladeira|frigorífico|congelador|freezer|jardim|varanda|quintal)(?!\\p{L})|(?<!\\p{L})(?:em|dentro de) casa(?!\\p{L})")

    private fun weather(what: String, rest: String): String? {
        if (rooms.containsMatchIn(rest)) return null
        var r = " " + slot(rest.replace(Regex("(?<!\\p{L})(?:lá fora|fora|aí|hoje em dia)(?!\\p{L})"), " ")) + " "
        var place = ""
        Regex(" (?:em|no|na|nos|nas|para|pra|de|do|da) (?!today|tomorrow|tonight|this |next |on |in \\d|yesterday|the |\\d)([^ ].*?)(?= (?:today|tomorrow|tonight|this|next|on|in|at|yesterday|morning|evening|afternoon) | $)").find(r)?.let { m ->
            val p = m.groupValues[1].trim().replace(Regex("^(?:o|a|os|as) "), "")
            place = when (p) { "casa", "minha casa" -> "home"; "trabalho", "escritório" -> "work"; else -> place(p) }
            r = r.removeRange(m.range)
        }
        return listOf(what, if (place.isNotEmpty()) (if (place == "home" || place == "work") "at $place" else "in $place") else "", r.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun travelMode(s: String): Pair<String, String> {
        var t = s; var mode = ""
        listOf(
            " a pé| andando| caminhando| a andar" to " walking", " de bicicleta| de bike| de bici" to " by bike", " de carro" to " by car",
            " de transporte público| de transportes públicos| de (?:ônibus|onibus|autocarro|metrô|metro|trem|comboio|elétrico)" to " by train",
        ).forEach { (k, v) -> Regex(k).find(t)?.let { m -> mode = v; t = t.removeRange(m.range) } }
        return t.trim() to mode
    }

    private fun destination(d: String): String {
        val t = d.trim().replace(Regex("^(?:para|pra|pro|até|ao|à|aos|às|a|em|no|na)(?: |$)"), "").replace(Regex("^(?:o|a|os|as) "), "").trim()
        return when (t) {
            "", "casa", "minha casa" -> "home"
            "trabalho", "meu trabalho", "escritório", "serviço" -> "work"
            else -> asSaid(t)
        }
    }

    private val to = "(?:para (?:o |a )?|pra |pro |ao |à |a |pros |pras )"

    private fun message(rest: String, kind: String? = null): String {
        var who = rest; var app = kind ?: ""; var body = ""
        Regex(" (?:dizendo|a dizer|falando|avisando|com a mensagem|e diz|e diga|e fala)(?: que)? (.+)$| que (.+)$").find(who)?.let { m ->
            body = m.groupValues[1].ifEmpty { m.groupValues[2] }; who = who.substring(0, m.range.first)
        }
        Regex(" (?:no|pelo|por|via|pelo app|no app) ($messengers)$").find(who)?.let { m -> app = app(m.groupValues[1]); who = who.substring(0, m.range.first) }
        who = who.replace(Regex("^$to"), "").trim()
        val send = if (app.isNotEmpty()) "send a $app message to" else "send a message to"
        return "$send ${asSaid(who)}" + (if (body.isNotEmpty()) " saying ${asSaid(body)}" else "")
    }

    private val calc = listOf(
        "por cento de|porcento de|por cento do|por cento da|% de|% do|% da" to "percent of", "por cento|porcento" to "percent",
        "mais" to "plus", "menos" to "minus", "multiplicado por|vezes|x" to "times", "dividido por" to "divided by",
        "ao quadrado" to "squared", "ao cubo" to "cubed", "(?:a )?raiz quadrada de" to "square root of", "elevado a|elevado à" to "to the power of",
    )
    private fun calcEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "vírgula|virgula|ponto", "e meio|e meia", "e um quarto").replace(Regex("^(?:o|a|os|as) "), "") + " "
        calc.forEach { (k, v) -> t = t.replace(Regex(" (?:$k) "), " $v ") }
        return t.trim()
    }

    private val units = mapOf(
        "quilômetros?|quilómetros?|km" to "kilometres", "metros?" to "metres", "centímetros?|cm" to "centimetres", "milímetros?|mm" to "millimetres",
        "milhas?" to "miles", "pés|pé" to "feet", "polegadas?" to "inches", "jardas?" to "yards", "quilos?|quilogramas?|kg" to "kilograms",
        "gramas?" to "grams", "libras esterlinas?" to "pounds", "libras?" to "pounds", "onças?" to "ounces", "litros?" to "litres",
        "mililitros?|ml" to "millilitres", "centilitros?|cl" to "centilitres", "xícaras?|chávenas?|copos?" to "cups", "colheres de sopa|colher de sopa" to "tablespoons",
        "colheres de chá|colher de chá" to "teaspoons", "galões|galão" to "gallons", "graus celsius|celsius|graus centígrados|graus" to "celsius",
        "graus fahrenheit|fahrenheit" to "fahrenheit", "kelvin" to "kelvin", "euros?" to "euros", "dólares|dólar|dolares|dolar" to "dollars",
        "ienes|iene" to "yen", "francos suíços|franco suíço" to "swiss francs", "reais|real" to "reais",
        "horas?" to "hours", "minutos?" to "minutes", "segundos?" to "seconds", "dias?" to "days", "semanas?" to "weeks",
        "quilômetros por hora|km por hora|km h" to "kilometres per hour", "milhas por hora" to "miles per hour",
        "hectares?" to "hectares", "metros quadrados" to "square metres", "pés quadrados" to "square feet",
    )
    private fun unitEn(s: String): String {
        var t = " " + spokenDecimals(numbers(s).replace(Regex("(\\d+),(\\d+)"), "$1.$2"), "vírgula|virgula|ponto", "e meio|e meia", "e um quarto") + " "
        t = t.replace(Regex(" (?:o|a|os|as) "), " ")
        units.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> t = t.replace(Regex(" (?:de )?(?:$k) "), " $v ") }
        return t.trim()
    }

    /** "7", "as 7" → "às 7": a time on its own as a clock time. */
    private fun at(s: String): String {
        val t = s.trim().replace(Regex("^(?:para|pra|pelas|por volta d)(?: as| às| a| à)? "), "às ").replace(Regex("^(?:as|a) (?=\\d|\\p{L}+ (?:e|horas|da))"), "às ")
        return slot(if (Regex("^(?:às|as|à|ao |a meia|meio dia|meia noite|amanhã|hoje|esta|nesta|em |daqui|dentro|todos|todo|toda|de segunda|dias|no |na |próxim|segunda|terça|quarta|quinta|sexta|sábado|domingo|\\d+ (?:minutos )?para|quarto para|\\d{1,2}h)").containsMatchIn(t)) t else "às $t")
    }

    private val ME = "(?:me )?"
    private val SET = "(?:coloca|coloque|colocar|põe|ponha|pôr|poe|bota|bote|botar|define|defina|definir|configura|configure|configurar|cria|crie|criar|inicia|inicie|iniciar|programa|programe|programar|faz|faça|fazer|marca|marque|marcar|ativa|ative|ativar|liga|ligue|ligar)$ME"
    private val TIMER = "(?:timer|temporizador|cronômetro|cronómetro|contador|contagem regressiva)"
    private val PHONE = "(?:o |meu |o meu )?(?:celular|telemóvel|telefone|telemovel|aparelho)"

    override val holidayNames = mapOf(
        "véspera de natal|consoada" to "christmas eve",
        "natal" to "christmas",
        "véspera de ano novo|passagem de ano|réveillon" to "new year's eve",
        "ano novo|dia de ano novo" to "new year's day",
        "halloween|dia das bruxas" to "halloween",
        "dia dos namorados|são valentim" to "valentine's day",
        "dia das mentiras|primeiro de abril" to "april fool's day",
        "páscoa|domingo de páscoa" to "easter",
        "sexta feira santa" to "good friday",
        "dia da mãe|dia das mães" to "mother's day",
        "dia do pai|dia dos pais" to "father's day",
        "dia de ação de graças|ação de graças" to "thanksgiving",
        "black friday" to "black friday",
    )
    override val languageNames = mapOf("inglês" to "english", "português" to "portuguese", "alemão" to "german", "francês" to "french", "espanhol" to "spanish", "italiano" to "italian", "holandês" to "dutch", "neerlandês" to "dutch", "sueco" to "swedish", "norueguês" to "norwegian", "dinamarquês" to "danish", "finlandês" to "finnish", "polaco" to "polish", "polonês" to "polish", "russo" to "russian", "ucraniano" to "ukrainian", "japonês" to "japanese", "chinês" to "chinese", "coreano" to "korean", "árabe" to "arabic", "grego" to "greek", "turco" to "turkish", "latim" to "latin", "catalão" to "catalan")

    private val HOMES = setOf("casa", "minha casa")

    override val rules by lazy { listOf(
        r("deixa pra lá|deixa para lá|deixa|esquece|esqueça|cancela|cancelar|nada|não importa|tchau|até logo|até mais|é só isso|só isso|era só isso|cala a boca|cala te|fica quieto|obrigado é tudo", "never mind"),
        r("quantos (?:itens|artigos|produtos) (?:há |tem |estão )?na (?:minha )?(lista(?: de| do| da| para)? .+|lista)|quantas coisas (?:há |tem |estão )?na (?:minha )?(lista(?: de| do| da| para)? .+|lista)") { m -> "how many items on my ${listEn(m.g(1) + m.g(2))}" },
        r("(?:lembra te|lembre se|memoriza|memorize|guarda|grava) (?:de )?que (.+)") { m -> "remember that ${asSaid(m.g(1))}" },
        r("para|pare|parar|chega|stop|basta", "stop"),

        // Taxis and ride apps.
        r("(?:chama|chame|pede|peça|pedir|reserva|reserve|arranja|arranje|consegue|consiga)(?:-me|-nos| me| nos)? (?:um |uma )?(táxi|taxi|uber|lyft|waymo|bolt|carro|boleia|corrida)(?: (?:para|pra|até) (?:os |as |o |a )?(.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },
        r("(?:preciso de|precisamos de|quero|queremos) (?:um |uma )?(táxi|taxi|uber|lyft|waymo|bolt|carro|boleia|corrida)(?: (?:para|pra|até) (?:os |as |o |a )?(.+))?") { m -> rideEn(m.g(1), m.g(2), HOMES) },

        // Timers.
        r("$SET(?: (?:um|o))? $TIMER(?: (?:de|para|pra|por|em) | )(.+?)(?: (?:para|pra) (?:o |a |os |as )(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("$TIMER(?: (?:de|para|pra|por) | )(.+?)(?: (?:para|pra) (?:o |a |os |as )(.+))?") { m ->
            "set a ${slot(m.g(1))} timer" + if (m.g(2).isNotEmpty()) " for the ${asSaid(m.g(2))}" else "" },
        r("$SET(?: um)? $TIMER", "set a timer"),
        r("(?:cancela|cancele|cancelar|para|pare|parar|desliga|desligue|desligar|apaga|apague|apagar|remove|remova|exclui|exclua)(?: todos os| os| o)?(?: meus| meu)? ($TIMER(?:es|s)?)") { m ->
            if (m.value.contains("todos") || m.g(1).endsWith("s")) "cancel all timers" else "cancel the timer" },
        r("(?:mostra|mostre|mostrar|me mostra|abre)(?: os)?(?: meus)? (?:timers|temporizadores)|quanto (?:tempo )?(?:falta|resta)(?: no (?:timer|temporizador))?", "show my timers"),

        // Alarms.
        r("(?:me )?(?:acorda|acorde|acordar|desperta|desperte|despertar)(?: me)? (.+)") { m -> "wake me up " + at(m.g(1)) },
        r("$SET(?: um| o| meu)? (?:alarme|despertador) (?:para |pra |de )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("(?:alarme|despertador) (?:para |pra |às |as )?(.+)") { m -> "set an alarm " + at(m.g(1)) },
        r("$SET(?: um)? (?:alarme|despertador)", "set an alarm"),
        r("(?:cancela|cancele|cancelar|apaga|apague|apagar|remove|remova|remover|exclui|exclua|excluir|desativa|desative|desativar|desliga|desligue|desligar)(?: todos os| os| o)?(?: meus| meu)? (alarmes?|despertador(?:es)?)(?: (?:de|das|da|para|pra))?(.*)") { m ->
            when {
                m.value.contains("todos") || m.g(1).endsWith("s") -> "cancel all alarms"
                m.g(2).isNotBlank() -> "cancel my alarm " + at(m.g(2).trim())
                else -> "cancel my next alarm"
            }
        },
        r("(?:mostra|mostre|mostrar|me mostra|abre)(?: os)?(?: meus)? alarmes|quais são (?:os )?(?:meus )?alarmes|meus alarmes", "show my alarms"),
        r("soneca|adiar|adia|mais cinco minutos|mais 5 minutos|snooze", "snooze"),

        // Reminders.
        r("(?:quais são|mostra|me mostra|lê|leia|me diz|diz)(?: os)?(?: meus)? lembretes(.*)|meus lembretes(.*)|tenho (?:algum )?lembretes?(.*)", "what are my reminders"),
        r("(?:me )?(?:lembra|lembre|lembrar)(?: me)?(?: (?:de|que|para|pra|do|da) | )(.+)") { m -> remind(m.g(1)) },
        r("$SET(?: um)? lembrete(?: (?:para|pra|de|que) |: | )(.+)") { m -> remind(m.g(1)) },
        r("(?:cria|crie|novo|adiciona|coloca)(?: um)? lembrete", "set a reminder"),

        // Calendar.
        r("(?:qual é|qual|quando é|quando|a que horas é)(?: o meu| a minha| o| a| meu| minha)? próxim[oa] (?:reunião|compromisso|evento|consulta|encontro)(.*?)(?: com (.+))?") { m ->
            val day = slot(m.g(1)); if (day.isNotBlank()) "what's on $day" else "when is my next meeting" + if (m.g(2).isNotEmpty()) " with ${asSaid(m.g(2))}" else "" },
        r("onde (?:é|vai ser|será|fica)(?: o meu| a minha| o| a)? próxim[oa] (?:reunião|compromisso|evento|consulta)(.*)", "where is my next meeting $1"),
        r("tenho (?:alguma coisa|algo|compromissos|algum compromisso|reuniões|alguma reunião|planos)(.*)", "do i have anything $1"),
        r("o que (?:eu )?tenho(?: (?:na|no) (?:minha |meu )?(?:agenda|calendário))?(.*)|o que (?:tem|há) (?:na|no) (?:minha |meu )?(?:agenda|calendário)(.*)|(?:minha agenda|meu calendário|meus compromissos)(?: (?:de|para|pra))?(.*)") { m ->
            val r = slot((m.g(1) + " " + m.g(2) + " " + m.g(3)).trim()); if (r.isEmpty()) "what's on my calendar today" else "what's on $r" },
        r("(?:adiciona|adicione|adicionar|coloca|coloque|põe|ponha|bota|marca|marque|agenda|agende|anota|anote)(?: uma| um)? (.+?) (?:na|no|à|ao) (?:minha |meu )?(?:agenda|calendário)(.*)", "add $1 to my calendar $2"),
        r("(?:marca|marque|agenda|agende|cria|crie|organiza)(?: uma| um)? (reunião|consulta|compromisso|evento)(.*)") { m -> "schedule ${asSaid(m.g(1))} ${slot(m.g(2))}" },
        r("(?:abre|abra|mostra|mostre|me mostra)(?: a minha| o meu| a| o)? (?:agenda|calendário)(.*)", "show my calendar $1"),

        // Music.
        r("pausa|pausar|pause|põe em pausa|coloca em pausa|pausa a música|para a música|pare a música|parar a música", "pause"),
        r("(?:continua|continue|continuar|retoma|retome|retomar|volta a tocar|despausa)(?: a música| a reprodução)?|play", "resume"),
        r("(?:próxima|seguinte)(?: música| faixa| canção)?|(?:pula|pule|pular|passa|passe|avança|avance|salta)(?: (?:esta|essa|a) (?:música|faixa))?(?: para a próxima)?", "next song"),
        r("(?:música|faixa|canção) anterior|anterior|volta(?: uma música)?|voltar", "previous song"),
        // "What song is this?": the song recognition app.
        r("que (?:música|canção) é (?:essa|esta|essa que está tocando)|qual é (?:essa|esta) (?:música|canção)|como se chama (?:essa|esta) (?:música|canção)|quem canta (?:essa|esta)(?: música)?|(?:reconhece|identifica) (?:essa|esta) música", "what song is this"),
        r("(?:toca|toque|tocar) (?:de novo|outra vez|novamente)|(?:repete|repita|recomeça)(?: (?:esta|essa|a) música)?", "play this song again"),
        // Podcasts go to the podcast app: "toca o meu podcast", "toca o último episódio do Radiolab".
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota|ouvir|continua|continue)(?: o meu| os meus| meu| meus| o| os| um)? podcasts?(?: (?:no|na|pelo) ($apps))?") { m -> "play my podcast" + on(m.g(1)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota|ouvir)(?: o| um)?(?: último| novo)? (?:episódio|podcast) (?:d[oa] |de )?(?:podcast )?(.+?)(?: (?:no|na|pelo) ($apps))?") { m -> "play the podcast ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota|bote|quero ouvir|ouvir)(?: uma| umas| alguma| um pouco de)? músicas?(?: (?:no|na|pelo|com o) ($apps))?") { m -> "play music" + on(m.g(1)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota)(?: a| minha)? (?:playlist|lista de reprodução|lista) (.+?)(?: (?:no|na|pelo) ($apps))?") { m -> "play my ${asSaid(m.g(1))} playlist" + on(m.g(2)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota)(?: o)? álbum (.+?)(?: (?:de|do|da|dos) (.+?))?(?: (?:no|na|pelo) ($apps))?") { m ->
            "play the album ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota) (?:a música|a canção|o som) (.+?)(?: (?:de|do|da|dos) (.+?))?(?: (?:no|na|pelo) ($apps))?") { m ->
            "play the song ${asSaid(m.g(1))}" + (if (m.g(2).isNotEmpty()) " by ${asSaid(m.g(2))}" else "") + on(m.g(3)) },
        r("(?:toca|toque|tocar|reproduz|reproduza|coloca|coloque|põe|ponha|bota|ouvir)(?: algo d[eoa]| um pouco d[eoa]| músicas? d[eoa])? (.+?) (?:no|na|pelo) ($apps)") { m -> "play ${asSaid(m.g(1))}" + on(m.g(2)) },
        r("(?:toca|toque|tocar|reproduz|reproduza)(?: algo| um pouco| músicas?)? (?:de|do|da|dos) (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:toca|toque|tocar|reproduz|reproduza) (.+?) (?:de|do|da|dos) (.+)") { m -> "play ${asSaid(m.g(1))} by ${asSaid(m.g(2))}" },
        r("(?:toca|toque|tocar|reproduz|reproduza) (.+)") { m -> "play ${asSaid(m.g(1))}" },
        r("(?:sintoniza|coloca|põe|bota)(?: a)? (?:rádio|estação) (.+)") { m -> "play ${asSaid(m.g(1))} radio" },

        // Volume.
        r("(?:aumenta|aumente|aumentar|sobe|suba|subir)(?: o)? (?:volume|som)(.*)|mais alto", "turn up the volume $1"),
        r("(?:diminui|diminua|diminuir|abaixa|abaixe|abaixar|baixa|baixe|baixar|reduz|reduza)(?: o)? (?:volume|som)(.*)|mais baixo", "turn down the volume $1"),
        r("(?:coloca|coloque|põe|ponha|define|defina|ajusta|ajuste|muda|mude|bota)(?: o)? volume (?:a |ao |em |no |para |pra )(.+)|volume (?:a |ao |em |no |para |pra )?(.+)") { m -> "set the volume to " + slot(m.g(1) + m.g(2)) },
        r("(?:silencia|silencie|silenciar|muta|muda o som|tira o som|sem som|mudo)(?: $PHONE)?", "mute"),
        r("(?:ativa|ative|liga|ligue)(?: o)? som|tira do mudo|tirar do mudo|volta o som", "unmute"),

        // Silent mode.
        r("(?:coloca|coloque|põe|ponha|bota|deixa) $PHONE (?:no|em) (?:modo )?(?:silencioso|silêncio)|modo silencioso", "put the phone on silent"),
        r("(?:coloca|coloque|põe|ponha|bota|deixa) $PHONE (?:no|em|para) (?:modo )?(?:vibrar|vibração|vibratório|vibrador)|modo (?:vibrar|vibração|vibratório)|vibrar", "put the phone on vibrate"),
        r("(?:ativa|ative|liga|ligue)(?: o)? (?:toque|som de chamada|campainha)|tira do silencioso|tirar do silencioso|modo normal", "turn the ringer on"),

        // Brightness.
        r("(?:aumenta|aumente|sobe|suba)(?: o)? brilho(.*)|mais brilho", "turn up the brightness $1"),
        r("(?:diminui|diminua|abaixa|abaixe|baixa|reduz|reduza)(?: o)? brilho(.*)|menos brilho", "turn down the brightness $1"),
        r("(?:coloca|coloque|põe|ponha|define|defina|ajusta|ajuste|muda|bota)(?: o)? brilho (?:a |ao |em |no |para |pra )(.+)|brilho (?:a |ao |em |no |para |pra )?(.+)") { m -> "set brightness to " + slot(m.g(1) + m.g(2)) },

        // Switches.
        r("(?:liga|ligue|ligar|ativa|ative|ativar|acende|acenda|acender|abre|abra|habilita|habilite)$ME ($settingRx)|($settingRx) (?:ligad[oa]|ativad[oa]|on)") { m -> "turn on " + setting(m.g(1) + m.g(2)) },
        r("(?:desliga|desligue|desligar|desativa|desative|desativar|apaga|apague|apagar|desabilita|desabilite|fecha)$ME ($settingRx)|($settingRx) (?:desligad[oa]|desativad[oa]|off)") { m -> "turn off " + setting(m.g(1) + m.g(2)) },

        // Camera and screen.
        r("(?:tira|tire|tirar|faz|faça|fazer|bate|bata)$ME(?: uma| um)? (?:selfie|autorretrato)(.*)", "take a selfie $1"),
        r("(?:tira|tire|tirar|faz|faça|fazer|bate|bata)$ME(?: uma)? (?:foto|fotografia)(.*)", "take a photo $1"),
        r("(?:grava|grave|gravar|faz|faça)(?: um)? vídeo(.*)|filma|filmar", "record a video $1"),
        r("(?:abre|abra|abrir)(?: a)? (?:câmera|câmara|camera)", "open the camera"),
        r("(?:tira|tire|faz|faça|captura)(?: uma| um)? (?:captura de tela|captura de ecrã|print|printscreen|screenshot)|captura de tela|captura de ecrã|print da tela", "take a screenshot"),
        r("(?:bloqueia|bloqueie|bloquear|tranca|tranque)(?: $PHONE| a tela| o ecrã)?", "lock the screen"),
        r("(?:onde está|onde tá|cadê|encontra|encontre|acha|ache|procura) $PHONE|(?:perdi|não acho|não encontro) $PHONE", "find my phone"),

        // Time and date.
        r("(?:que horas são|que hora é|que horas|me diz as horas|diz as horas|horas)(?: agora)?(?: (?:em|no|na) (.+?))?(?: agora)?") { m ->
            "what time is it" + if (m.g(1).isNotEmpty()) " in " + place(m.g(1)) else "" },
        r("(?:que dia (?:é|será|foi|era)|qual é a data|qual a data|que data é|em que dia estamos|a data)(?: (?:de )?(hoje|amanhã|ontem|depois de amanhã))?(?: (?:em|no|na) (.+?))?(?: (hoje|amanhã|ontem|depois de amanhã))?") { m ->
            val day = m.g(1) + m.g(3)
            when {
                m.g(2).isNotEmpty() -> "what day is it in " + place(m.g(2))
                day == "ontem" || m.value.contains("foi") -> "what day was yesterday"
                day == "amanhã" -> "what's the date tomorrow"
                day == "depois de amanhã" -> "what's the date in 2 days"
                else -> "what's the date"
            } },

        // Chance.
        r("cara ou coroa|(?:joga|jogue|lança|lance|atira|atire|vira)(?: uma)? moeda(?: ao ar)?", "flip a coin"),
        r("(?:joga|jogue|lança|lance|rola|role|atira|atire)(?: um| o| os)? (\\d+ |dois |três |quatro |cinco |seis )?dados?(?: de (\\d+) (?:lados|faces))?") { m ->
            val n = numbers(m.g(1).trim()).ifEmpty { "1" }; "roll $n dice" + if (m.g(2).isNotEmpty()) " with ${m.g(2)} sides" else "" },
        r("(?:escolhe|escolha|me dá|me dê|dá|diz|me diz|sorteia|sorteie)(?: um)? número(?: aleatório| ao acaso)? (?:entre|de) (.+?) (?:e|a) (.+)") { m ->
            fun n(s: String) = numbers(" ${s.trim()} ".replace(Regex(" uma? "), " _um ").trim()).replace("um", "1")
            "pick a number between ${n(m.g(1))} and ${n(m.g(2))}" },

        // Conversions and sums.
        r("(?:converte|converta|converter|conversão de|passa) (.+?) (?:em|para|pra) (.+)") { m -> "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("quant(?:os|as) (.+?) (?:tem|há|cabem|existem|vão|dá) (?:em|num|numa|no|na) (.+)") { m -> "how many ${unitEn(m.g(1))} in ${unitEn(m.g(2))}" },
        r("quant(?:os|as) (.+?) (?:são|é|dá|dão|fazem) (.+)") { m -> if (!startsWithAmount(m.g(2))) null else "convert ${unitEn(m.g(2))} to ${unitEn(m.g(1))}" },
        r("(?:quanto|quantos) (?:é|são|dá|dão|vale|valem|fica|ficam) (.+?) (?:em|para) (.+)") { m -> if (!startsWithAmount(m.g(1))) null else "convert ${unitEn(m.g(1))} to ${unitEn(m.g(2))}" },
        r("(?:quanto é|quanto são|quanto dá|calcula|calcule|qual é|quanto)(?: a)? (.+)") { m -> if (!startsWithAmount(m.g(1)) && !m.g(1).contains("raiz")) null else "what is ${calcEn(m.g(1))}" },

        // Weather.
        r("(?:vai chover|irá chover|está chovendo|está a chover|tá chovendo|chove|vai ter chuva|tem previsão de chuva)(.*)") { m -> weather("will it rain", m.g(1)) },
        r("(?:vai nevar|está nevando|está a nevar|neva)(.*)") { m -> weather("will it snow", m.g(1)) },
        r("(?:vai fazer|vai estar|está|faz|tá) calor(.*)") { m -> weather("will it be hot", m.g(1)) },
        r("(?:vai fazer|vai estar|está|faz|tá) frio(.*)") { m -> weather("will it be cold", m.g(1)) },
        r("(?:qual é a temperatura|qual a temperatura|quantos graus (?:faz|está|tá|vai fazer)|a temperatura|temperatura)(?: lá fora)?(.*)") { m -> weather("what's the temperature", m.g(1)) },
        r("(?:como (?:está|vai estar|estará|tá|fica|vai ficar) o (?:tempo|clima)|qual é a previsão(?: do tempo)?|qual a previsão(?: do tempo)?|previsão do tempo|(?:o )?tempo|(?:o )?clima|previsão)(.*)") { m -> weather("what's the weather", m.g(1)) },

        // Messages, calls, notifications.
        r("(?:lê|leia|ler|me lê|me leia|lê me|leia me)(?: as| os)?(?: minhas| meus)? (?:novas |novos |últimas |últimos )?(mensagens|notificações|emails|e mails|mails|sms)(?: (?:de|do|da) (.+?))?(?: (?:no|na|do) (.+))?") { m ->
            val kind = when (m.g(1)) { "mensagens", "sms" -> "messages"; "notificações" -> "notifications"; else -> "emails" }
            "read my $kind" + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") + (if (m.g(3).isNotEmpty()) " on ${asSaid(m.g(3))}" else "") },
        r("(?:tenho|há|tem)(?: alguma| algum| novas| novos)? (?:novas |novos )?(mensagens?|notificações|notificação|emails?|e mails?)(?: (?:de|do|da) (.+))?") { m ->
            "read my " + (if (m.g(1).startsWith("mensage")) "messages" else if (m.g(1).startsWith("notifica")) "notifications" else "emails") + (if (m.g(2).isNotEmpty()) " from ${asSaid(m.g(2))}" else "") },
        r("(?:manda|mande|mandar|envia|envie|enviar|escreve|escreva|escrever)(?: um)? (?:e mail|email|mail|correio eletrónico)(?: (?:para|pra|pro|ao|à|a) (.+?))(?: (?:com o assunto|com assunto|sobre) (.+))?") { m ->
            "send an email to ${asSaid(m.g(1))}" + if (m.g(2).isNotEmpty()) " with subject ${asSaid(m.g(2))}" else "" },
        r("(?:manda|mande|mandar|envia|envie|enviar|escreve|escreva|escrever)(?: uma| um)? (?:mensagem|mensagenzinha|msg|sms|whatsapp|zap|zapzap|texto)(?: (?:no|pelo|por) (?:whatsapp|zap|signal|telegram))? $to(.+)") { m ->
            val kind = Regex("(?<!\\p{L})(whatsapp|zap|zapzap|signal|telegram|sms)(?!\\p{L})").find(m.value.substringBefore(" " + m.g(1)))?.value?.let { app(it) }
            message(m.g(1), kind) },
        r("(?:manda|mande|envia|envie)(?: um| uma)? (?:zap|whatsapp|mensagem|sms) (?!$to)(.+?) (?:dizendo|a dizer|que) (.+)") { m ->
            val k = if (Regex("zap|whatsapp").containsMatchIn(m.value)) "whatsapp " else if (m.value.contains("sms")) "sms " else ""
            "send a ${k}message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:diz|diga|fala|fale|avisa|avise|conta|conte)(?: (?:para|pra|pro|ao|à|a|o))? (.+?) que (.+)") { m -> "send a message to ${asSaid(m.g(1))} saying ${asSaid(m.g(2))}" },
        r("(?:liga|ligue|ligar|telefona|telefone|telefonar|chama|chame|faz uma ligação|faça uma ligação|disca|disque)(?: (?:para|pra|pro|ao|à|a|o|em))? (.+?)(?: (?:no|em|com|pelo) (?:viva voz|alta voz|alto falante))?") { m ->
            val who = m.g(1).replace(Regex("^(?:o|a) "), "").replace(Regex(" (?:no|para o) (?:celular|telemóvel|fixo|trabalho) d[eoa] .+$| no (?:celular|telemóvel|fixo|trabalho)$"), "")
            "call ${asSaid(who)}" + if (Regex("viva voz|alta voz|alto falante").containsMatchIn(m.value)) " on speaker" else "" },

        // Tasks in Tasks.org: what's due.
        r("o que (?:é que )?vence hoje|(?:quais|que) (?:são as minhas )?tarefas (?:eu )?(?:tenho |vencem )?(?:para |de )?hoje", "what's due today"),
        r("o que (?:é que )?vence amanhã|(?:quais|que) (?:são as minhas )?tarefas (?:eu )?(?:tenho |vencem )?(?:para |de )?amanhã", "what's due tomorrow"),
        r("o que (?:é que )?vence (?:esta|nesta|essa) semana|(?:quais|que) (?:são as minhas )?tarefas (?:eu )?(?:tenho |vencem )?(?:para )?(?:esta|nesta|essa) semana", "what's due this week"),
        r("o que (?:é que )?está (?:atrasado|em atraso|vencido)|(?:quais|que) tarefas estão (?:atrasadas|em atraso|vencidas)", "what's overdue"),
        // Lists on Nextcloud or in Tasks.org: read them, tick things off, take things off.
        r("o que (?:tem|há|está|é que está|é que tem) (?:na|em) (?:minha )?(lista(?: de| do| da| para)? .+|lista)|(?:lê|leia|ler)(?: me)? (?:a )?(?:minha )?(lista(?: de| do| da| para)? .+|lista)") { m -> "what's on my ${listEn(m.g(1) + m.g(2))}" },
        r("o que (?:eu )?(?:preciso|precisamos|tenho que|temos que) (?:de )?comprar", "what do i need"),
        r("(?:tira|tire|remove|remova|apaga|apague|retira|retire) (.+?) da (?:minha )?(lista(?: de| do| da| para)? .+|lista)") { m -> "remove ${asSaid(m.g(1))} from my ${listEn(m.g(2))}" },
        r("(?:risca|risque|marca|marque) (.+?)(?: como (?:feito|feita|comprado|comprada|feitos|comprados))?(?: (?:na|da) (?:minha )?(lista(?: de| do| da| para)? .+|lista))?") { m ->
            if (pronoun(m.g(1))) null else "cross ${asSaid(m.g(1))} off my ${listEn(m.g(2))}" },
        // Stopwatch.
        r("(?:para|pare|parar|desliga|desligue)(?: o)? cron[óô]metro", "stop the stopwatch"),
        r("(?:quanto (?:marca|tem)|como (?:está|vai)) o cron[óô]metro", "what's the stopwatch at"),
        r("(?:inicia|inicie|começa|comece|liga|ligue|põe|ponha|aciona|acione)(?: um| o)? cron[óô]metro|cron[óô]metro", "start a stopwatch"),
        // Where I parked.
        r("(?:lembra|lembre|guarda|guarde|grava|grave|anota|anote)(?: te| se)?(?: de)? onde (?:eu )?(?:estacionei|parei o carro|deixei o carro)|(?:eu )?estacionei(?: o carro)?(?: aqui)?", "i parked here"),
        r("(?:eu )?estacionei(?: o carro)? (.+)") { m -> "i parked ${asSaid(m.g(1))}" },
        r("onde (?:é que )?(?:eu )?(?:estacionei|deixei o carro|parei o carro)|onde está o (?:meu )?carro|encontra o meu carro", "where did i park"),
        r("(?:leva|leve|guia|guie) me (?:de volta )?(?:até|ao|para o) (?:meu )?carro", "take me to my car"),
        // Days until.
        r("quantos (dias|noites) (?:faltam |ainda faltam )?(?:para|até) (?:o |a )?(.+)|quantas (semanas) (?:faltam |ainda faltam )?(?:para|até) (?:o |a )?(.+)") { m ->
            val unit = m.g(1) + m.g(3)
            "how many ${if (unit == "semanas") "weeks" else if (unit == "noites") "sleeps" else "days"} until ${dayOrHoliday(m.g(2) + m.g(4))}" },
        r("quanto (?:tempo )?falta (?:para|até) (?:o |a )?(.+)") { m -> holiday(m.g(1))?.let { "how long until $it" } },
        r("quantos dias (?:passaram )?desde (?:o |a )?(.+)|quantas (semanas) (?:passaram )?desde (?:o |a )?(.+)|há quanto tempo (?:foi|era) (?:o |a )?(.+)") { m ->
            "how many ${if (m.g(2) == "semanas") "weeks" else "days"} since ${dayOrHoliday(m.g(1) + m.g(3) + m.g(4))}" },
        r("(?:quando (?:é|cai)|que dia (?:é|cai)) (?:o |a )?(.+?)(?: este ano| no próximo ano| para o ano)?") { m ->
            holiday(m.g(1))?.let { "when is $it" + if (Regex("próximo ano|para o ano").containsMatchIn(m.value)) " next year" else "" } },
        // Sunrise and sunset.
        r("(?:a que horas|quando) (?:nasce|sai) o sol(.*)|(?:a que horas|quando) é o nascer do sol(.*)|(?:a que horas|quando) amanhece(.*)") { m -> "when is sunrise ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        r("(?:a que horas|quando) (?:se põe o sol|o sol se põe)(.*)|(?:a que horas|quando) é o pôr do sol(.*)|(?:a que horas|quando) (?:escurece|anoitece)(.*)") { m -> "when is sunset ${slot(m.g(1) + m.g(2) + m.g(3))}" },
        // Spelling.
        r("como se (?:escreve|soletra) (?:a palavra )?(.+)|solet(?:ra|re)(?: me)? (?:a palavra )?(.+)") { m -> "how do you spell ${asSaid(m.g(1) + m.g(2))}" },
        // Things to remember.
        r("(?:de )?que (?:te lembras|você se lembra|se lembra)|o que (?:te lembras|você lembra|lembras|sabes)|o que (?:eu )?te disse(?: para lembrar)?", "what do you remember"),
        r("o que (?:sabes|sabe|lembras) (?:sobre|de) (.+)") { m -> "what do you remember about my ${asSaid(m.g(1))}" },
        r("(?:esquece|esqueça) tudo(?: o que (?:sabes|sabe|te disse))?", "forget everything"),
        r("(?:esquece|esqueça) (?:que |o que eu disse sobre )?(.+)") { m -> if (pronoun(m.g(1))) null else "forget ${asSaid(m.g(1))}" },
        // Translating.
        r("como (?:se diz|é que se diz|digo) (.+) em (\\p{L}+)|tradu(?:z|za) (.+) para (?:o )?(\\p{L}+)|o que significa (.+) em (\\p{L}+)") { m ->
            language(m.g(2) + m.g(4) + m.g(6))?.let { "how do you say ${asSaid(m.g(1) + m.g(3) + m.g(5))} in $it" } },
        // What this phone is playing.
        r("o que (?:está a tocar|está tocando|toca|estou a ouvir|estou ouvindo)(?: agora)?", "what's playing"),
        // Notes and lists.
        r("(?:adiciona|adicione|adicionar|coloca|coloque|põe|ponha|bota|bote|acrescenta|acrescente|inclui|inclua) (.+?) (?:na|à|a) (?:minha )?(lista(?: de| do| da| para)? .+|lista)") { m ->
            "add ${asSaid(m.g(1))} to my ${asSaid(m.g(2)).let { if (it.equals("lista", true)) "lista de compras" else it }} list" },
        r("(?:cria|crie|criar|começa|comece|faz|faça|nova)(?: uma)?(?: nova)? lista(?: (?:de|para|chamada|com o nome))? (.+)") { m -> "start a list called ${asSaid(m.g(1))}" },
        r("(?:cria|crie|faz|faça|escreve|escreva|toma|tome)(?: uma)? nota(?: que| de| :)? ?(.*)|(?:anota|anote|anotar|toma nota|tome nota)(?: que| de)? (.+)|nota (.+)") { m ->
            val t = m.g(1) + m.g(2) + m.g(3); if (t.isEmpty()) "take a note" else "take a note ${asSaid(t)}" },

        // Travel.
        r("(?:vai para|vá para|vai pra|abre|abra|entra em|entre em|acessa|acesse)(?: o site| a página| o)? ([a-z0-9-]+(?: ponto | ?\\. ?| )(?:com br|com|br|pt|org|net|eu|io))") { m ->
            "go to " + m.g(1).replace(Regex(" ?(?:ponto|\\.) ?| (?=com|br|pt|org|net|eu|io)"), ".").replace(" ", "") },
        r("quanto tempo (?:eu )?(?:levo|demoro|leva|demora|vou levar|vou demorar)(?: (?:para|pra|a))? (?:chegar|ir|voltar)(.*)|quanto tempo (?:até|para|pra) (.+)") { m ->
            val (d, mode) = travelMode(" " + m.g(1) + m.g(2)); val dest = if (m.value.contains("voltar") && d.isBlank()) "home" else destination(d)
            if (dest == "home") "how long to get home$mode" else if (dest == "work") "how long to get to work$mode" else "how long to get to $dest$mode" },
        r("(?:navega|navegue|navegar|me leva|me leve|leva me|leve me|levar me|me levar|rota|direções|como (?:eu )?(?:chego|faço para chegar|faço pra chegar|vou))( a pé| andando| caminhando| de bicicleta| de bike| de carro| de ônibus| de autocarro| de metrô| de metro| de trem| de comboio)?(?: (?:para|pra|pro|até|ao|à|a|em|no|na))? (.+)|(?:vamos|bora|quero ir) (?:para|pra|pro|até|ao|à|a) (.+)") { m ->
            var (d, mode) = travelMode(" " + m.g(2) + m.g(3) + m.g(1))
            var avoid = ""
            Regex(" (?:evitando|sem) (?:as |os )?(autoestradas?|autopistas?|rodovias?|pedágios?|portagens?|balsas?|ferries|ferry|barcos)").find(" $d")?.let { a ->
                val w = a.groupValues[1]
                avoid = " avoiding " + when { w.startsWith("ped") || w.startsWith("port") -> "tolls"; w.startsWith("bals") || w.startsWith("ferr") || w.startsWith("barc") -> "ferries"; else -> "motorways" }
                d = (" $d").removeRange(a.range).trim()
            }
            var via = ""
            Regex(" passando (?:por|pelo|pela) (.+)$").find(" $d")?.let { v -> via = " via " + asSaid(v.groupValues[1]); d = (" $d").substring(0, v.range.first).trim() }
            "navigate to ${destination(d)}$mode$avoid$via" },
        r("(?:(?:onde (?:fica|está|é|tem|há)|procura|procure|encontra|encontre|acha|ache|tem)(?: (?:uma?|o|a|algum|alguma))? )?(.+?)(?: mais próxim[oa]| (?:aqui )?perto(?: (?:de mim|daqui))?| por perto| aqui perto| nas redondezas)") { m -> "where is the nearest ${kind(m.g(1))}" },
        r("(?:mostra|mostre|me mostra|abre) (.+?) no mapa") { m -> "show ${asSaid(m.g(1))} on the map" },

        // Battery.
        r("(?:.* )?(?:bateria|carga)(?: .*)?") { m ->
            val other = Regex("(?<!\\p{L})(fones?(?: de ouvido)?|auscultadores|headphones?|relógio|smartwatch|tablet|computador|notebook|portátil|laptop|carro|caixa de som|coluna|comando|controle|mouse|rato|teclado|caneta|kindle|patinete|trotinete|bicicleta|bike)(?!\\p{L})").find(m.value)
            if (other != null) "battery on my " + when (other.value) {
                "relógio", "smartwatch" -> "watch"; "tablet" -> "tablet"; "computador" -> "computer"; "notebook", "portátil", "laptop" -> "laptop"
                "carro" -> "car"; "caixa de som", "coluna" -> "speaker"; "comando", "controle" -> "controller"; "mouse", "rato" -> "mouse"
                "teclado" -> "keyboard"; "caneta" -> "pen"; "kindle" -> "kindle"; "patinete", "trotinete" -> "scooter"; "bicicleta", "bike" -> "bike"
                else -> "headphones" }
            else if (!Regex("economia|poupança|economizar").containsMatchIn(m.value)) "battery" else null },

        // Videos and photos.
        r("(?:mostra|mostre|me mostra|me mostre|coloca|põe|procura|procure)(?: uns| alguns| um)? vídeos? (?:de|do|da|dos|das|sobre) (.+)") { m -> "show me videos of ${asSaid(m.g(1))}" },
        r("(?:mostra|mostre|me mostra|me mostre|abre|abra)(?: as)?(?: minhas)? fotos(?: (?:de|do|da|dos|das) (.+))?") { m -> if (m.g(1).isEmpty()) "show my photos" else "show my photos of ${asSaid(m.g(1))}" },

        // Apps and search.
        r("(?:abre|abra|abrir|inicia|inicie|iniciar|executa|execute)(?: o aplicativo| a aplicação| o app| a app| o| a)? (.+)") { m -> "open ${asSaid(m.g(1))}" },
        r("(?:pesquisa|pesquise|pesquisar|procura|procure|procurar|busca|busque|buscar|googla|googlar)(?: (?:na internet|no google|na web))?(?: (?:por|sobre))? (.+)") { m -> "search for ${asSaid(m.g(1))}" },
        // A question about my own things, which something remembered may answer.
        r("(?:onde|o que|que|quando|quem|qual|quais|quanto|quantos|como) .*(?<!\\p{L})(?:meu|minha|meus|minhas|eu|nós|nosso|nossa|nossos|nossas|me)(?!\\p{L}).*") { m -> "what do you remember about my ${asSaid(m.value)}" },
    ) }
}
