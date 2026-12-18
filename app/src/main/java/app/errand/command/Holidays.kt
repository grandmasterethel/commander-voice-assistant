package app.errand.command

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Named days for "how many days until Christmas?" and "what day is Thanksgiving?". Dates that move follow the US
 * (Thanksgiving, Mother's Day), except Mother's Day in the UK and Ireland ([country]).
 */
object Holidays {
    class Holiday(val key: String, val date: (year: Int) -> LocalDate)

    private fun nth(year: Int, month: Int, dow: DayOfWeek, n: Int) =
        LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, dow))
    private fun last(year: Int, month: Int, dow: DayOfWeek) = LocalDate.of(year, month, 1).with(TemporalAdjusters.lastInMonth(dow))

    /** Western Easter Sunday (the anonymous Gregorian algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    private fun fixed(key: String, month: Int, day: Int) = Holiday(key) { LocalDate.of(it, month, day) }

    /** Spoken names (in English, after a language's rules) → the holiday. */
    fun all(country: String): List<Pair<Regex, Holiday>> = listOf(
        "christmas eve" to fixed("christmas_eve", 12, 24),
        "christmas(?: day)?|xmas" to fixed("christmas", 12, 25),
        "boxing day" to fixed("boxing_day", 12, 26),
        "new year'?s eve" to fixed("new_years_eve", 12, 31),
        "new year'?s(?: day)?|the new year|new year" to fixed("new_year", 1, 1),
        "halloween" to fixed("halloween", 10, 31),
        "valentine'?s(?: day)?" to fixed("valentines", 2, 14),
        "(?:saint|st\\.?) patrick'?s(?: day)?" to fixed("st_patricks", 3, 17),
        "april fool'?s(?: day)?" to fixed("april_fools", 4, 1),
        "groundhog day" to fixed("groundhog", 2, 2),
        "earth day" to fixed("earth_day", 4, 22),
        "juneteenth" to fixed("juneteenth", 6, 19),
        "independence day|(?:the )?fourth of july|(?:the )?4th of july" to fixed("independence", 7, 4),
        "veterans'? day|remembrance day|armistice day" to fixed("veterans", 11, 11),
        "bonfire night|guy fawkes(?: night| day)?" to fixed("bonfire", 11, 5),
        "easter(?: sunday)?" to Holiday("easter") { easter(it) },
        "good friday" to Holiday("good_friday") { easter(it).minusDays(2) },
        "easter monday" to Holiday("easter_monday") { easter(it).plusDays(1) },
        "thanksgiving(?: day)?" to Holiday("thanksgiving") { nth(it, 11, DayOfWeek.THURSDAY, 4) },
        "black friday" to Holiday("black_friday") { nth(it, 11, DayOfWeek.THURSDAY, 4).plusDays(1) },
        "mother'?s day|mothering sunday" to Holiday("mothers_day") {
            if (country == "GB" || country == "IE") easter(it).minusDays(21) else nth(it, 5, DayOfWeek.SUNDAY, 2)
        },
        "father'?s day" to Holiday("fathers_day") { nth(it, 6, DayOfWeek.SUNDAY, 3) },
        "memorial day" to Holiday("memorial_day") { last(it, 5, DayOfWeek.MONDAY) },
        "labou?r day" to Holiday("labor_day") { nth(it, 9, DayOfWeek.MONDAY, 1) },
        "(?:martin luther king|mlk)(?: jr\\.?)?(?: day)?" to Holiday("mlk") { nth(it, 1, DayOfWeek.MONDAY, 3) },
        "presidents'? day|washington'?s birthday" to Holiday("presidents") { nth(it, 2, DayOfWeek.MONDAY, 3) },
        "columbus day|indigenous peoples'? day" to Holiday("columbus") { nth(it, 10, DayOfWeek.MONDAY, 2) },
    ).map { (pattern, h) -> Regex("^(?:the )?(?:$pattern)(?: this year| next year)?$") to h }

    /**
     * [text] ("christmas", "next easter") as "@key" (for the spoken name, string holiday_key) and the holiday's next
     * date from [today] (or the last one, with [past]). Null if it isn't a holiday.
     */
    fun find(text: String, today: LocalDate, past: Boolean = false, country: String = java.util.Locale.getDefault().country): Pair<String, LocalDate>? {
        val t = text.lowercase().trim().removePrefix("next ").removePrefix("last ").removeSuffix("?").trim()
        val h = all(country).firstOrNull { it.first.matches(t) }?.second ?: return null
        val nextYear = Regex("\\bnext year$").containsMatchIn(text.lowercase())
        var d = h.date(today.year)
        if (past) { if (d > today) d = h.date(today.year - 1) }
        else if (d < today || nextYear) d = h.date(today.year + 1)
        return "@" + h.key to d
    }
}
