package app.errand.watch

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar

/**
 * When an alarm for [hour]:[minute] rings next after [now]: on [day] if one was named (null if that has passed), on the
 * next of [days] (java.util.Calendar's day numbers), or else the next time the clock shows it.
 */
fun nextRing(now: LocalDateTime, hour: Int, minute: Int, days: List<Int> = emptyList(), day: LocalDate? = null): LocalDateTime? {
    if (day != null) return day.atTime(hour, minute).takeIf { it > now }
    return (0L..7L).map { now.toLocalDate().plusDays(it).atTime(hour, minute) }
        .firstOrNull { it > now && (days.isEmpty() || calendarDay(it.toLocalDate()) in days) }
}

/** A one-off alarm for [hour]:[minute] that was due at [was] in another time zone: the same time by today's clock, still ahead of [now]. */
fun sameClockTime(now: LocalDateTime, was: LocalDateTime, hour: Int, minute: Int): LocalDateTime =
    (-1L..2L).map { was.toLocalDate().plusDays(it).atTime(hour, minute) }.filter { it > now }
        .minByOrNull { java.time.Duration.between(was, it).abs() } ?: was

/** java.time counts Monday as 1; Calendar counts Sunday as 1. */
private fun calendarDay(d: LocalDate) = d.dayOfWeek.value % 7 + Calendar.SUNDAY
