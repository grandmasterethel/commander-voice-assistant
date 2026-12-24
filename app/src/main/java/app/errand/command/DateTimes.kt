package app.errand.command

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Dates and date-times in normalized text, for calendar events, reminders and weather. */
object DateTimes {
    data class Found(val dateTime: LocalDateTime, val hasTime: Boolean, val hasDate: Boolean, val ranges: List<IntRange>)

    private val months = listOf("january", "february", "march", "april", "may", "june", "july", "august",
        "september", "october", "november", "december")
    private val monthRx = "(${months.joinToString("|")}|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)"
    private val days = DayOfWeek.entries.associateBy { it.name.lowercase() }
    private val dayRx = "(monday|tuesday|wednesday|thursday|friday|saturday|sunday)"

    private val relDay = Regex("\\b(today|tonight|tomorrow|the day after tomorrow|day after tomorrow)\\b")
    private val weekday = Regex("\\b(?:(next|this|on|coming)\\s+)?$dayRx\\b")
    private val monthDay = Regex("\\b(?:on\\s+)?$monthRx\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b")
    private val dayMonth = Regex("\\b(?:on\\s+)?(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+of\\s+$monthRx\\b")
    private val theNth = Regex("\\b(?:on\\s+)?the\\s+(\\d{1,2})(st|nd|rd|th)\\b")
    private val partOfDay = Regex("\\b(?:in the |this |tomorrow )?(morning|afternoon|evening|night)\\b")
    private val atTime = Regex("\\b(?:at|by|around|for)\\s+(?=\\d|noon|midnight|half|quarter)")
    private val inDuration = Regex("\\bin\\s+(?=\\d|an?\\b|half)")

    private fun monthIndex(m: String) = months.indexOfFirst { it.startsWith(m.take(3)) } + 1

    fun find(text: String, now: LocalDateTime): Found? {
        val ranges = mutableListOf<IntRange>()

        // "in 2 hours", "in 30 minutes"
        inDuration.find(text)?.let { m ->
            Durations.find(text.substring(m.range.first))?.let { d ->
                val r = d.ranges.map { (it.first + m.range.first)..(it.last + m.range.first) }
                return Found(now.plusSeconds(d.seconds.toLong()), true, true, listOf(m.range) + r)
            }
        }

        var date: LocalDate? = null
        var hint: String? = null
        relDay.find(text)?.let { m ->
            ranges += m.range
            date = when (m.groupValues[1]) {
                "today" -> now.toLocalDate()
                "tonight" -> { hint = "night"; now.toLocalDate() }
                "tomorrow" -> now.toLocalDate().plusDays(1)
                else -> now.toLocalDate().plusDays(2)
            }
        }
        if (date == null) monthDay.find(text)?.let { m ->
            ranges += m.range; date = upcoming(monthIndex(m.groupValues[1]), m.groupValues[2].toInt(), now.toLocalDate())
        }
        if (date == null) dayMonth.find(text)?.let { m ->
            ranges += m.range; date = upcoming(monthIndex(m.groupValues[2]), m.groupValues[1].toInt(), now.toLocalDate())
        }
        if (date == null) weekday.find(text)?.let { m ->
            ranges += m.range
            val dow = days.getValue(m.groupValues[2])
            val base = now.toLocalDate()
            // "next friday" = the coming friday (never today); "friday"/"this friday" may be today.
            date = if (m.groupValues[1] == "next") base.with(TemporalAdjusters.next(dow)) else base.with(TemporalAdjusters.nextOrSame(dow))
        }
        if (date == null) theNth.find(text)?.let { m ->
            val d = m.groupValues[1].toInt()
            if (d in 1..31) {
                ranges += m.range
                var c = now.toLocalDate().withDayOfMonth(1)
                while (d > c.lengthOfMonth() || c.withDayOfMonth(d) < now.toLocalDate()) c = c.plusMonths(1).withDayOfMonth(1)
                date = c.withDayOfMonth(d)
            }
        }

        // Time of day: explicit clock time, else a part of the day.
        var time: LocalTime? = null
        val timeSearch = blank(text, ranges)
        val at = atTime.find(timeSearch)
        val spokenText = if (at != null) timeSearch.substring(at.range.first) else timeSearch
        TimeOfDay.find(spokenText)?.let { t ->
            val mer = t.meridiem ?: when (hint ?: partOfDay.find(timeSearch)?.groupValues?.get(1)) {
                "morning" -> "am"; "afternoon", "evening" -> "pm"; "night" -> if (t.hour in 1..4) "am" else "pm"; else -> null
            }
            val adjusted = TimeOfDay.Spoken(t.hour, t.minute, mer)
            val (h, mi) = if (date == null || mer != null) TimeOfDay.resolve(adjusted, now.toLocalTime())
                else TimeOfDay.resolve(adjusted.copy(meridiem = if (t.hour in 7..11) "am" else if (t.hour in 1..6 || t.hour == 12) "pm" else null), now.toLocalTime())
            time = LocalTime.of(h, mi)
            locate(timeSearch, t, at)?.let { ranges += it }
        }
        partOfDay.find(timeSearch)?.let { m ->
            ranges += m.range
            if (time == null) time = when (m.groupValues[1]) {
                "morning" -> LocalTime.of(9, 0); "afternoon" -> LocalTime.of(14, 0)
                "evening" -> LocalTime.of(18, 0); else -> LocalTime.of(20, 0)
            }
        }
        if (time == null && hint == "night") time = LocalTime.of(20, 0)

        if (date == null && time == null) return null
        val hasTime = time != null
        val hasDate = date != null
        var dt = LocalDateTime.of(date ?: now.toLocalDate(), time ?: LocalTime.of(9, 0))
        if (!hasDate && dt <= now) dt = dt.plusDays(1)
        return Found(dt, hasTime, hasDate, ranges.sortedBy { it.first })
    }

    private fun upcoming(month: Int, day: Int, today: LocalDate): LocalDate? {
        if (month !in 1..12) return null
        for (y in today.year..today.year + 1) {
            val d = runCatching { LocalDate.of(y, month, day) }.getOrNull() ?: continue
            if (d >= today) return d
        }
        return null
    }

    /** Replace already-used spans with spaces so they aren't parsed twice (keeps offsets). */
    private fun blank(text: String, ranges: List<IntRange>): String {
        val sb = StringBuilder(text)
        ranges.forEach { r -> for (i in r) if (i < sb.length) sb.setCharAt(i, ' ') }
        return sb.toString()
    }

    /** Span of the clock time (plus a leading "at"), for removing it from titles. */
    private fun locate(text: String, t: TimeOfDay.Spoken, at: MatchResult?): IntRange? {
        val start = at?.range?.first ?: Regex("\\b(?:noon|midnight|half|quarter|\\d{1,2})").find(text)?.range?.first ?: return null
        val tail = Regex("^(?:at|by|around|for)?\\s*(?:noon|midday|midnight|(?:half|quarter|\\d{1,2})(?:(?::|\\s)\\d{2})?(?:\\s*(?:minutes? )?(?:past|after|to|till|til|before|of)\\s+\\d{1,2})?)(?:\\s*(?:oclock|o clock))?(?:\\s*(?:am|pm))?")
            .find(text.substring(start)) ?: return null
        return start until start + tail.value.length
    }

    private val dueWords = Regex("\\b(?:due|by|for|on|at|before|until|the)\\b|,")

    /** A date (or time) when [text] is nothing else: "for friday", "due on the 1st", "by tomorrow at 5 pm"; else null. */
    fun whole(text: String, now: LocalDateTime): Found? {
        if (Regex("^(?:(?:due|by|for|before) )?next week$").matches(text.trim()))
            return Found(now.toLocalDate().plusDays(7).atStartOfDay(), false, true, emptyList())
        val f = find(text, now)?.takeIf { it.hasDate || it.hasTime } ?: return null
        return f.takeIf { strip(text, f.ranges).replace(dueWords, " ").isBlank() }
    }

    /** Text with the found spans removed, tidied. */
    fun strip(text: String, ranges: List<IntRange>): String =
        blank(text, ranges).replace(Regex("\\s+"), " ").trim()

    /** Single day offset from today, for weather questions ("tomorrow", "on friday"). */
    fun dayOffset(text: String, today: LocalDate): Int {
        val f = find(text, today.atTime(12, 0)) ?: return 0
        if (!f.hasDate) return 0
        return (f.dateTime.toLocalDate().toEpochDay() - today.toEpochDay()).toInt().coerceIn(0, 15)
    }
}
