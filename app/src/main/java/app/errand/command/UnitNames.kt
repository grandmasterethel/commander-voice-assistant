package app.errand.command

/** Unit names for conversion answers in French, Italian and Spanish: singular to plural, by [Units.Unit.key]. */
internal object UnitNames {
    private fun t(vararg rows: String): Map<String, Pair<String, String>> =
        rows.associate { r -> r.split('|').let { it[0] to (it[1] to it[2]) } }

    private val fr = t(
        "millimetre|millimètre|millimètres", "centimetre|centimètre|centimètres", "metre|mètre|mètres", "kilometre|kilomètre|kilomètres",
        "inch|pouce|pouces", "foot|pied|pieds", "yard|yard|yards", "mile|mile|miles", "nautical mile|mille marin|milles marins",
        "milligram|milligramme|milligrammes", "gram|gramme|grammes", "kilogram|kilogramme|kilogrammes", "tonne|tonne|tonnes",
        "ounce|once|onces", "pound|livre|livres", "stone|stone|stones", "ton|tonne courte|tonnes courtes",
        "millilitre|millilitre|millilitres", "centilitre|centilitre|centilitres", "litre|litre|litres",
        "teaspoon|cuillère à café|cuillères à café", "tablespoon|cuillère à soupe|cuillères à soupe",
        "fluid ounce|once liquide|onces liquides", "cup|tasse|tasses", "pint|pinte|pintes", "quart|quart|quarts",
        "gallon|gallon|gallons", "us gallon|gallon américain|gallons américains", "imperial gallon|gallon impérial|gallons impériaux",
        "us pint|pinte américaine|pintes américaines", "imperial pint|pinte impériale|pintes impériales",
        "cubic metre|mètre cube|mètres cubes", "cubic centimetre|centimètre cube|centimètres cubes",
        "celsius|degré Celsius|degrés Celsius", "fahrenheit|degré Fahrenheit|degrés Fahrenheit", "kelvin|kelvin|kelvins",
        "mph|mile par heure|miles par heure", "kph|kilomètre par heure|kilomètres par heure", "m/s|mètre par seconde|mètres par seconde",
        "knot|nœud|nœuds", "square metre|mètre carré|mètres carrés", "square foot|pied carré|pieds carrés",
        "square kilometre|kilomètre carré|kilomètres carrés", "square mile|mile carré|miles carrés", "acre|acre|acres", "hectare|hectare|hectares",
        "bit|bit|bits", "byte|octet|octets", "kilobyte|kilooctet|kilooctets", "megabyte|mégaoctet|mégaoctets",
        "gigabyte|gigaoctet|gigaoctets", "terabyte|téraoctet|téraoctets",
        "second|seconde|secondes", "minute|minute|minutes", "hour|heure|heures", "day|jour|jours", "week|semaine|semaines",
        "month|mois|mois", "year|an|ans", "joule|joule|joules", "kilojoule|kilojoule|kilojoules", "calorie|calorie|calories",
        "kilowatt hour|kilowattheure|kilowattheures",
    )

    private val it = t(
        "millimetre|millimetro|millimetri", "centimetre|centimetro|centimetri", "metre|metro|metri", "kilometre|chilometro|chilometri",
        "inch|pollice|pollici", "foot|piede|piedi", "yard|iarda|iarde", "mile|miglio|miglia", "nautical mile|miglio nautico|miglia nautiche",
        "milligram|milligrammo|milligrammi", "gram|grammo|grammi", "kilogram|chilogrammo|chilogrammi", "tonne|tonnellata|tonnellate",
        "ounce|oncia|once", "pound|libbra|libbre", "stone|stone|stone", "ton|tonnellata corta|tonnellate corte",
        "millilitre|millilitro|millilitri", "centilitre|centilitro|centilitri", "litre|litro|litri",
        "teaspoon|cucchiaino|cucchiaini", "tablespoon|cucchiaio|cucchiai",
        "fluid ounce|oncia liquida|once liquide", "cup|tazza|tazze", "pint|pinta|pinte", "quart|quarto|quarti",
        "gallon|gallone|galloni", "us gallon|gallone americano|galloni americani", "imperial gallon|gallone imperiale|galloni imperiali",
        "us pint|pinta americana|pinte americane", "imperial pint|pinta imperiale|pinte imperiali",
        "cubic metre|metro cubo|metri cubi", "cubic centimetre|centimetro cubo|centimetri cubi",
        "celsius|grado Celsius|gradi Celsius", "fahrenheit|grado Fahrenheit|gradi Fahrenheit", "kelvin|kelvin|kelvin",
        "mph|miglio orario|miglia orarie", "kph|chilometro orario|chilometri orari", "m/s|metro al secondo|metri al secondo",
        "knot|nodo|nodi", "square metre|metro quadrato|metri quadrati", "square foot|piede quadrato|piedi quadrati",
        "square kilometre|chilometro quadrato|chilometri quadrati", "square mile|miglio quadrato|miglia quadrate", "acre|acro|acri", "hectare|ettaro|ettari",
        "bit|bit|bit", "byte|byte|byte", "kilobyte|kilobyte|kilobyte", "megabyte|megabyte|megabyte",
        "gigabyte|gigabyte|gigabyte", "terabyte|terabyte|terabyte",
        "second|secondo|secondi", "minute|minuto|minuti", "hour|ora|ore", "day|giorno|giorni", "week|settimana|settimane",
        "month|mese|mesi", "year|anno|anni", "joule|joule|joule", "kilojoule|kilojoule|kilojoule", "calorie|caloria|calorie",
        "kilowatt hour|chilowattora|chilowattora",
    )

    private val es = t(
        "millimetre|milímetro|milímetros", "centimetre|centímetro|centímetros", "metre|metro|metros", "kilometre|kilómetro|kilómetros",
        "inch|pulgada|pulgadas", "foot|pie|pies", "yard|yarda|yardas", "mile|milla|millas", "nautical mile|milla náutica|millas náuticas",
        "milligram|miligramo|miligramos", "gram|gramo|gramos", "kilogram|kilogramo|kilogramos", "tonne|tonelada|toneladas",
        "ounce|onza|onzas", "pound|libra|libras", "stone|stone|stones", "ton|tonelada corta|toneladas cortas",
        "millilitre|mililitro|mililitros", "centilitre|centilitro|centilitros", "litre|litro|litros",
        "teaspoon|cucharadita|cucharaditas", "tablespoon|cucharada|cucharadas",
        "fluid ounce|onza líquida|onzas líquidas", "cup|taza|tazas", "pint|pinta|pintas", "quart|cuarto de galón|cuartos de galón",
        "gallon|galón|galones", "us gallon|galón estadounidense|galones estadounidenses", "imperial gallon|galón imperial|galones imperiales",
        "us pint|pinta estadounidense|pintas estadounidenses", "imperial pint|pinta imperial|pintas imperiales",
        "cubic metre|metro cúbico|metros cúbicos", "cubic centimetre|centímetro cúbico|centímetros cúbicos",
        "celsius|grado Celsius|grados Celsius", "fahrenheit|grado Fahrenheit|grados Fahrenheit", "kelvin|kelvin|kelvin",
        "mph|milla por hora|millas por hora", "kph|kilómetro por hora|kilómetros por hora", "m/s|metro por segundo|metros por segundo",
        "knot|nudo|nudos", "square metre|metro cuadrado|metros cuadrados", "square foot|pie cuadrado|pies cuadrados",
        "square kilometre|kilómetro cuadrado|kilómetros cuadrados", "square mile|milla cuadrada|millas cuadradas", "acre|acre|acres", "hectare|hectárea|hectáreas",
        "bit|bit|bits", "byte|byte|bytes", "kilobyte|kilobyte|kilobytes", "megabyte|megabyte|megabytes",
        "gigabyte|gigabyte|gigabytes", "terabyte|terabyte|terabytes",
        "second|segundo|segundos", "minute|minuto|minutos", "hour|hora|horas", "day|día|días", "week|semana|semanas",
        "month|mes|meses", "year|año|años", "joule|julio|julios", "kilojoule|kilojulio|kilojulios", "calorie|caloría|calorías",
        "kilowatt hour|kilovatio hora|kilovatios hora",
    )

    /** (singular, plural) for [key] in [lang], or null for English or an unknown unit. */
    fun of(key: String, lang: String): Pair<String, String>? = when (lang) { "fr" -> fr; "it" -> it; "es" -> es; else -> null }?.get(key)
}
