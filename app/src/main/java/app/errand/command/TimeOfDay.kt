package app.errand.command

import java.time.LocalTime
import java.util.Calendar

/** Clock times and repeat days for alarms. Works on normalized text (digits, lowercase). */
object TimeOfDay {
    data class Spoken(val hour: Int, val minute: Int, val meridiem: String?)

    private const val MER = "(am|pm|in the morning|this morning|in the afternoon|this afternoon|in the evening|this evening|at night|tonight)"
    private val noon = Regex("\\b(noon|midday)\\b")
    private val midnight = Regex("\\bmidnight\\b")
    private val past = Regex("\\b(half|quarter|\\d{1,2})(?: minutes?)? (?:past|after) (\\d{1,2})\\b(?:\\s*$MER)?")
    private val to = Regex("\\b(quarter|\\d{1,2})(?: minutes?)? (?:to|till|til|before|of) (\\d{1,2})\\b(?:\\s*$MER)?")
    private val colon = Regex("\\b(\\d{1,2}):(\\d{2})\\b(?:\\s*$MER)?")
    private val glued = Regex("\\b(\\d{1,2})(\\d{2})\\s*$MER")
    private val spaced = Regex("\\b(\\d{1,2}) (\\d{2})\\b(?:\\s*$MER)?")
    private val hourOnly = Regex("\\b(\\d{1,2})(?:\\s*(?:oclock|o clock))?(?:\\s*$MER)?(?!\\s*(?:hours?|minutes?|mins?|seconds?|secs?)\\b)")

    fun find(text: String): Spoken? {
        if (noon.containsMatchIn(text)) return Spoken(12, 0, "pm")
        if (midnight.containsMatchIn(text)) return Spoken(0, 0, "24h")
        past.find(text)?.let { m ->
            val min = when (val a = m.groupValues[1]) { "half" -> 30; "quarter" -> 15; else -> a.toInt() }
            return ok(m.groupValues[2].toInt(), min, m.groupValues[3])
        }
        to.find(text)?.let { m ->
            val before = if (m.groupValues[1] == "quarter") 15 else m.groupValues[1].toInt()
            val h = m.groupValues[2].toInt()
            if (before in 1..59 && h in 1..24) return Spoken(if (h == 1) 12 else h - 1, 60 - before, m.groupValues[3].ifEmpty { null })
        }
        colon.find(text)?.let { return ok(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3]) }
        glued.find(text)?.let { return ok(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3]) }
        spaced.find(text)?.let { return ok(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3]) }
        hourOnly.find(text)?.let { return ok(it.groupValues[1].toInt(), 0, it.groupValues[2]) }
        return null
    }

    private fun ok(h: Int, m: Int, mer: String) =
        if (h in 0..23 && m in 0..59) Spoken(h, m, mer.ifEmpty { null }) else null

    /** Picks a 24-hour time. With no am/pm, chooses whichever of h/h+12 comes next after [now]. */
    fun resolve(t: Spoken, now: LocalTime): Pair<Int, Int> {
        val h = t.hour; val m = t.minute
        return when (t.meridiem) {
            "24h" -> h to m
            "am", "in the morning", "this morning" -> h % 12 to m
            "at night" -> (if (h == 12) 0 else if (h < 5) h else h % 12 + 12) to m
            null -> if (h == 0 || h > 12) h to m else {
                val a = h % 12; val p = a + 12
                if (until(a, m, now) <= until(p, m, now)) a to m else p to m
            }
            else -> h % 12 + 12 to m
        }
    }

    private fun until(h: Int, m: Int, now: LocalTime): Int {
        val d = ((h * 60 + m) - (now.hour * 60 + now.minute) + 1440) % 1440
        return if (d == 0) 1440 else d
    }

    private val dayNames = listOf(
        "sunday" to Calendar.SUNDAY, "monday" to Calendar.MONDAY, "tuesday" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY, "thursday" to Calendar.THURSDAY, "friday" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY,
    )
    private val weekdays = listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)

    /** Repeat days, or empty for a one-off alarm. "on monday" is one-off; "every monday"/"on mondays" repeat. */
    fun days(text: String): List<Int> {
        if (Regex("\\b(every ?day|daily|each day)\\b").containsMatchIn(text)) return dayNames.map { it.second }.sorted()
        if (Regex("\\bweekdays?\\b|\\bwork ?days\\b").containsMatchIn(text)) return weekdays
        if (Regex("\\bweekends?\\b").containsMatchIn(text)) return listOf(Calendar.SATURDAY, Calendar.SUNDAY).sorted()
        val recurring = Regex("\\b(every|each)\\b").containsMatchIn(text)
        return dayNames.filter { (name, _) ->
            Regex("\\b${name}s\\b").containsMatchIn(text) || (recurring && Regex("\\b$name\\b").containsMatchIn(text))
        }.map { it.second }.sorted()
    }

    fun format(h: Int, m: Int): String {
        val ap = if (h < 12) "AM" else "PM"
        val hh = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(hh, m, ap)
    }
}
