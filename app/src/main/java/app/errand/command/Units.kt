package app.errand.command

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/** Unit and currency names for conversions ("5 miles in km", "how many cups in a litre", "50 dollars in euros"). */
object Units {
    enum class Kind { LENGTH, MASS, VOLUME, TEMPERATURE, SPEED, AREA, DATA, TIME, ENERGY }

    /** [factor] converts to the kind's base unit (metre, kilogram, litre, m/s, m², byte, second, joule). */
    class Unit(val key: String, val kind: Kind, val factor: Double, val singular: String, val plural: String)

    private val uk get() = Locale.getDefault().country in setOf("GB", "IE")
    private val metricCup get() = Locale.getDefault().country in setOf("GB", "IE", "AU", "NZ", "CA", "ZA")

    private fun table(): List<Pair<Unit, List<String>>> {
        val L = Kind.LENGTH; val M = Kind.MASS; val V = Kind.VOLUME; val S = Kind.SPEED; val A = Kind.AREA
        val D = Kind.DATA; val T = Kind.TIME; val E = Kind.ENERGY; val C = Kind.TEMPERATURE
        fun u(key: String, kind: Kind, f: Double, sing: String, pl: String, vararg names: String) =
            Unit(key, kind, f, sing, pl) to (listOf(sing, pl) + names)
        return listOf(
            u("millimetre", L, 0.001, "millimetre", "millimetres", "millimeter", "millimeters", "mm"),
            u("centimetre", L, 0.01, "centimetre", "centimetres", "centimeter", "centimeters", "cm"),
            u("metre", L, 1.0, "metre", "metres", "meter", "meters", "m"),
            u("kilometre", L, 1000.0, "kilometre", "kilometres", "kilometer", "kilometers", "km", "kms", "k", "klicks"),
            u("inch", L, 0.0254, "inch", "inches", "\""),
            u("foot", L, 0.3048, "foot", "feet", "ft"),
            u("yard", L, 0.9144, "yard", "yards", "yd", "yds"),
            u("mile", L, 1609.344, "mile", "miles", "mi"),
            u("nautical mile", L, 1852.0, "nautical mile", "nautical miles", "nmi"),
            u("milligram", M, 1e-6, "milligram", "milligrams", "mg"),
            u("gram", M, 0.001, "gram", "grams", "g", "grammes", "gramme"),
            u("kilogram", M, 1.0, "kilogram", "kilograms", "kg", "kgs", "kilo", "kilos"),
            u("tonne", M, 1000.0, "tonne", "tonnes", "metric ton", "metric tons"),
            u("ounce", M, 0.028349523125, "ounce", "ounces", "oz"),
            u("pound", M, 0.45359237, "pound", "pounds", "lb", "lbs"),
            u("stone", M, 6.35029318, "stone", "stone", "stones", "st"),
            u("ton", M, if (uk) 1016.0469088 else 907.18474, "ton", "tons"),
            u("millilitre", V, 0.001, "millilitre", "millilitres", "milliliter", "milliliters", "ml", "mls"),
            u("centilitre", V, 0.01, "centilitre", "centilitres", "centiliter", "centiliters", "cl"),
            u("decilitre", V, 0.1, "decilitre", "decilitres", "deciliter", "deciliters", "dl"),
            u("litre", V, 1.0, "litre", "litres", "liter", "liters", "l"),
            u("teaspoon", V, if (uk) 0.005 else 0.00492892159375, "teaspoon", "teaspoons", "tsp"),
            u("tablespoon", V, if (uk) 0.015 else 0.01478676478125, "tablespoon", "tablespoons", "tbsp"),
            u("fluid ounce", V, if (uk) 0.0284130625 else 0.0295735295625, "fluid ounce", "fluid ounces", "fl oz"),
            u("cup", V, if (metricCup) 0.25 else 0.2365882365, "cup", "cups"),
            u("pint", V, if (uk) 0.56826125 else 0.473176473, "pint", "pints", "pt"),
            u("quart", V, if (uk) 1.1365225 else 0.946352946, "quart", "quarts", "qt"),
            u("gallon", V, if (uk) 4.54609 else 3.785411784, "gallon", "gallons", "gal"),
            u("us gallon", V, 3.785411784, "US gallon", "US gallons", "american gallon", "american gallons"),
            u("imperial gallon", V, 4.54609, "imperial gallon", "imperial gallons", "uk gallon", "uk gallons"),
            u("us pint", V, 0.473176473, "US pint", "US pints", "american pint", "american pints"),
            u("imperial pint", V, 0.56826125, "imperial pint", "imperial pints", "uk pint", "uk pints"),
            u("cubic metre", V, 1000.0, "cubic metre", "cubic metres", "cubic meter", "cubic meters", "m3", "m³"),
            u("cubic centimetre", V, 0.001, "cubic centimetre", "cubic centimetres", "cubic centimeter", "cubic centimeters", "cc", "cm3"),
            u("celsius", C, 0.0, "degree Celsius", "degrees Celsius", "c", "°c", "centigrade", "degrees centigrade", "degree c", "degrees c", "celsius"),
            u("fahrenheit", C, 0.0, "degree Fahrenheit", "degrees Fahrenheit", "f", "°f", "degree f", "degrees f", "fahrenheit"),
            u("kelvin", C, 0.0, "kelvin", "kelvin", "kelvins", "k"),
            u("mph", S, 0.44704, "mile per hour", "miles per hour", "mph", "miles an hour"),
            u("kph", S, 1 / 3.6, "kilometre per hour", "kilometres per hour", "kph", "km/h", "kmh", "kmph", "kilometers per hour", "km an hour", "kilometres an hour", "kilometers an hour"),
            u("m/s", S, 1.0, "metre per second", "metres per second", "m/s", "meters per second"),
            u("knot", S, 0.514444, "knot", "knots", "kt", "kn"),
            u("square metre", A, 1.0, "square metre", "square metres", "square meter", "square meters", "m2", "m²", "sq m", "sqm"),
            u("square foot", A, 0.09290304, "square foot", "square feet", "sq ft", "ft2", "sqft"),
            u("square kilometre", A, 1e6, "square kilometre", "square kilometres", "square kilometer", "square kilometers", "km2", "sq km"),
            u("square mile", A, 2589988.110336, "square mile", "square miles", "sq mi"),
            u("acre", A, 4046.8564224, "acre", "acres"),
            u("hectare", A, 10000.0, "hectare", "hectares", "ha"),
            u("bit", D, 0.125, "bit", "bits"),
            u("byte", D, 1.0, "byte", "bytes"),
            u("kilobyte", D, 1e3, "kilobyte", "kilobytes", "kb"),
            u("megabyte", D, 1e6, "megabyte", "megabytes", "mb", "megs"),
            u("gigabyte", D, 1e9, "gigabyte", "gigabytes", "gb", "gigs"),
            u("terabyte", D, 1e12, "terabyte", "terabytes", "tb"),
            u("second", T, 1.0, "second", "seconds", "sec", "secs"),
            u("minute", T, 60.0, "minute", "minutes", "min", "mins"),
            u("hour", T, 3600.0, "hour", "hours", "hr", "hrs"),
            u("day", T, 86400.0, "day", "days"),
            u("week", T, 604800.0, "week", "weeks"),
            u("month", T, 2629746.0, "month", "months"),
            u("year", T, 31556952.0, "year", "years"),
            u("joule", E, 1.0, "joule", "joules", "j"),
            u("kilojoule", E, 1000.0, "kilojoule", "kilojoules", "kj"),
            u("calorie", E, 4184.0, "calorie", "calories", "kcal", "cal", "kilocalorie", "kilocalories"),
            u("kilowatt hour", E, 3.6e6, "kilowatt hour", "kilowatt hours", "kwh"),
        )
    }

    private val byName: Map<String, Unit> by lazy {
        val m = HashMap<String, Unit>()
        for ((unit, names) in table()) for (n in names) m.putIfAbsent(n.lowercase(), unit)
        m
    }

    internal fun keys(): List<String> = table().map { it.first.key }

    fun unit(key: String): Unit? = table().firstOrNull { it.first.key == key }?.first

    /** A spoken unit ("kilometers", "degrees f", "a cup"), or null. "degrees" alone is returned as "degrees". */
    fun find(spoken: String): Unit? {
        val s = spoken.lowercase().trim().removePrefix("a ").removePrefix("an ").removePrefix("one ").removePrefix("the ").trim()
            .replace(Regex("^degrees? (?=celsius|centigrade|fahrenheit|kelvin)"), "")
        return byName[s] ?: byName[s.removeSuffix(".")]
    }

    fun convert(amount: Double, from: Unit, to: Unit): Double? {
        if (from.kind != to.kind) return null
        if (from.kind != Kind.TEMPERATURE) return amount * from.factor / to.factor
        val c = when (from.key) { "fahrenheit" -> (amount - 32) * 5 / 9; "kelvin" -> amount - 273.15; else -> amount }
        return when (to.key) { "fahrenheit" -> c * 9 / 5 + 32; "kelvin" -> c + 273.15; else -> c }
    }

    /** "5 miles", or in [lang] ("fr", "it", "es") "5 miles"/"5 miglia"/"5 millas", with that language's decimal comma. */
    fun describe(amount: Double, unit: Unit, lang: String = "en"): String {
        val n = format(amount, lang)
        val names = UnitNames.of(unit.key, lang) ?: (unit.singular to unit.plural)
        // French uses the singular below two ("1,5 kilomètre"); the others only for exactly one.
        val one = if (lang == "fr") kotlin.math.abs(amount) < 2 && n != "0" else n == "1"
        return "$n ${if (one) names.first else names.second}"
    }

    /** The plural name of [unit] in [lang]. */
    fun plural(unit: Unit, lang: String = "en"): String = UnitNames.of(unit.key, lang)?.second ?: unit.plural

    /** About four significant figures, no trailing zeros, thousands separated ("86,400"; in French "86 400,5", Italian/Spanish "86.400,5"). */
    fun format(v: Double, lang: String = "en"): String {
        if (v == 0.0) return "0"
        val bd = BigDecimal(v).round(MathContext(if (kotlin.math.abs(v) >= 10000) 7 else 4)).stripTrailingZeros()
        val plain = bd.toPlainString()
        val (whole, frac) = plain.split('.').let { it[0] to it.getOrNull(1) }
        val sign = if (whole.startsWith("-")) "-" else ""
        val (group, point) = when (lang) { "fr", "sv" -> "\u00A0" to ","; "it", "es", "de", "nl", "pt" -> "." to ","; else -> "," to "." }
        val digits = whole.removePrefix("-").reversed().chunked(3).joinToString(group).reversed()
        return sign + digits + (frac?.let { point + it } ?: "")
    }

    // ---------- Currencies (the European Central Bank's list, as served by frankfurter.dev) ----------

    private val dollarCountry = mapOf("CA" to "CAD", "AU" to "AUD", "NZ" to "NZD", "SG" to "SGD", "HK" to "HKD")

    fun currency(spoken: String): String? {
        val s = spoken.lowercase().trim().removePrefix("a ").removePrefix("an ").removePrefix("one ").removePrefix("the ").trim()
        if (s.length == 3 && s.uppercase() in codes) return s.uppercase()
        val localDollar = dollarCountry[Locale.getDefault().country] ?: "USD"
        return when {
            Regex("^(?:us |u\\.s\\. |american |united states )(?:dollars?|bucks)$").matches(s) -> "USD"
            Regex("^(?:canadian|canada) dollars?$").matches(s) -> "CAD"
            Regex("^(?:australian|aussie|australia) dollars?$").matches(s) -> "AUD"
            Regex("^(?:new zealand|nz|kiwi) dollars?$").matches(s) -> "NZD"
            Regex("^(?:singapore|singaporean) dollars?$").matches(s) -> "SGD"
            Regex("^(?:hong kong|hk) dollars?$").matches(s) -> "HKD"
            Regex("^(?:dollars?|bucks?)$").matches(s) -> localDollar
            Regex("^euros?$").matches(s) -> "EUR"
            Regex("^(?:british |uk |english )?(?:pounds?(?: sterling)?|quid|sterling)$").matches(s) -> "GBP"
            Regex("^(?:japanese )?yen$").matches(s) -> "JPY"
            Regex("^(?:chinese )?(?:yuan|renminbi|rmb)$").matches(s) -> "CNY"
            Regex("^(?:indian )?rupees?$").matches(s) -> "INR"
            Regex("^(?:indonesian )?rupiahs?$").matches(s) -> "IDR"
            Regex("^(?:swiss )?francs?$").matches(s) -> "CHF"
            Regex("^(?:swedish )?(?:krona|kronor)$").matches(s) -> "SEK"
            Regex("^(?:icelandic )?kr[oó]nur$|^icelandic kr[oó]na$").matches(s) -> "ISK"
            Regex("^danish (?:krone|kroner)$").matches(s) -> "DKK"
            Regex("^(?:norwegian )?(?:krone|kroner)$").matches(s) -> if (Locale.getDefault().country == "DK") "DKK" else "NOK"
            Regex("^(?:polish )?(?:zloty|zlotys|zlotych)$").matches(s) -> "PLN"
            Regex("^(?:hungarian )?forints?$").matches(s) -> "HUF"
            Regex("^(?:czech )?(?:korunas?|koruny|crowns)$").matches(s) -> "CZK"
            Regex("^(?:turkish )?liras?$").matches(s) -> "TRY"
            Regex("^(?:brazilian )?(?:reals?|reais)$").matches(s) -> "BRL"
            Regex("^(?:mexican )?pesos?$").matches(s) -> "MXN"
            Regex("^(?:philippine|filipino) pesos?$").matches(s) -> "PHP"
            Regex("^(?:south african )?rands?$").matches(s) -> "ZAR"
            Regex("^(?:korean |south korean )?won$").matches(s) -> "KRW"
            Regex("^(?:israeli )?(?:shekels?|sheqels?)$").matches(s) -> "ILS"
            Regex("^(?:malaysian )?ringgits?$").matches(s) -> "MYR"
            Regex("^(?:thai )?baht$").matches(s) -> "THB"
            Regex("^(?:romanian )?(?:lei|leu)$").matches(s) -> "RON"
            Regex("^(?:bulgarian )?lev$|^leva$").matches(s) -> "BGN"
            else -> null
        }
    }

    private val codes = setOf(
        "AUD", "BGN", "BRL", "CAD", "CHF", "CNY", "CZK", "DKK", "EUR", "GBP", "HKD", "HUF", "IDR", "ILS", "INR", "ISK", "JPY",
        "KRW", "MXN", "MYR", "NOK", "NZD", "PHP", "PLN", "RON", "SEK", "SGD", "THB", "TRY", "USD", "ZAR",
    )

    private val currencyNames = mapOf(
        "USD" to ("US dollar" to "US dollars"), "EUR" to ("euro" to "euros"), "GBP" to ("pound" to "pounds"),
        "JPY" to ("yen" to "yen"), "CNY" to ("yuan" to "yuan"), "INR" to ("rupee" to "rupees"), "CHF" to ("Swiss franc" to "Swiss francs"),
        "CAD" to ("Canadian dollar" to "Canadian dollars"), "AUD" to ("Australian dollar" to "Australian dollars"),
        "NZD" to ("New Zealand dollar" to "New Zealand dollars"), "SGD" to ("Singapore dollar" to "Singapore dollars"),
        "HKD" to ("Hong Kong dollar" to "Hong Kong dollars"), "SEK" to ("Swedish krona" to "Swedish kronor"),
        "NOK" to ("Norwegian krone" to "Norwegian kroner"), "DKK" to ("Danish krone" to "Danish kroner"), "PLN" to ("zloty" to "zloty"),
        "HUF" to ("forint" to "forints"), "CZK" to ("Czech koruna" to "Czech koruny"), "TRY" to ("Turkish lira" to "Turkish lira"),
        "BRL" to ("real" to "reais"), "MXN" to ("Mexican peso" to "Mexican pesos"), "PHP" to ("Philippine peso" to "Philippine pesos"),
        "ZAR" to ("rand" to "rand"), "KRW" to ("won" to "won"), "ILS" to ("shekel" to "shekels"), "MYR" to ("ringgit" to "ringgit"),
        "THB" to ("baht" to "baht"), "RON" to ("leu" to "lei"), "BGN" to ("lev" to "leva"), "IDR" to ("rupiah" to "rupiah"),
        "ISK" to ("Icelandic króna" to "Icelandic krónur"),
    )

    fun money(amount: Double, code: String): String {
        val n = when {
            amount == Math.floor(amount) || amount >= 1000 -> format(Math.round(amount).toDouble())
            else -> String.format(Locale.US, "%.2f", amount)
        }
        val (one, many) = currencyNames[code] ?: (code to code)
        return "$n ${if (n == "1") one else many}"
    }
}
