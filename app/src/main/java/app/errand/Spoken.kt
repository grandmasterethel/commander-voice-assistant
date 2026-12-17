package app.errand

import android.text.format.DateFormat
import app.errand.command.TimeOfDay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** Spoken pieces in Commander's language: durations, clock times, days. */
object Spoken {
    private fun res() = Lang.context().resources

    /** "1 hour 30 minutes", "1 heure 30 minutes". */
    fun duration(seconds: Int): String {
        val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
        return listOfNotNull(
            res().getQuantityString(R.plurals.hours, h, h).takeIf { h > 0 },
            res().getQuantityString(R.plurals.minutes, m, m).takeIf { m > 0 },
            res().getQuantityString(R.plurals.seconds, s, s).takeIf { s > 0 },
        ).joinToString(" ").ifEmpty { res().getQuantityString(R.plurals.seconds, 0, 0) }
    }

    /** A clock time as the phone shows it: "7:30 AM" in English with a 12-hour clock, else "07:30" or the language's own style. */
    fun clock(h: Int, m: Int): String {
        val app = Lang.context()
        return when {
            DateFormat.is24HourFormat(app) -> "%02d:%02d".format(h, m)
            Lang.code == "en" -> TimeOfDay.format(h, m)
            else -> LocalTime.of(h, m).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Lang.speechLocale))
        }
    }

    fun weekday(d: java.time.DayOfWeek): String = d.getDisplayName(TextStyle.FULL, Lang.speechLocale)

    /** "today", "tomorrow", "on Friday", "on December 18" (and the same in Commander's language). */
    fun day(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d.toEpochDay() - today.toEpochDay()) {
        0L -> tr(R.string.day_today)
        1L -> tr(R.string.day_tomorrow)
        -1L -> tr(R.string.day_yesterday)
        in 2..6 -> tr(R.string.day_on_weekday, weekday(d.dayOfWeek))
        else -> tr(R.string.day_on_date, d.format(DateTimeFormatter.ofPattern(tr(R.string.day_date_pattern), Lang.speechLocale)))
    }

    /** "a and b", "a, b and c". */
    fun list(items: List<String>): String = when (items.size) {
        0 -> ""; 1 -> items[0]
        else -> tr(R.string.list_and, items.dropLast(1).joinToString(", "), items.last())
    }
}
