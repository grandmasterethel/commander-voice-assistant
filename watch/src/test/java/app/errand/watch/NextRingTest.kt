package app.errand.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar

class NextRingTest {
    private val wed = LocalDateTime.of(2026, 12, 23, 18, 0) // a Wednesday

    @Test fun laterToday() = assertEquals(LocalDateTime.of(2026, 12, 23, 19, 30), nextRing(wed, 19, 30))
    @Test fun passedTodayIsTomorrow() = assertEquals(LocalDateTime.of(2026, 12, 24, 7, 0), nextRing(wed, 7, 0))
    @Test fun thisMinuteIsTomorrow() = assertEquals(LocalDateTime.of(2026, 12, 24, 18, 0), nextRing(wed, 18, 0))
    @Test fun namedDay() = assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), nextRing(wed, 9, 0, day = LocalDate.of(2026, 12, 26)))
    @Test fun namedDayPassed() = assertNull(nextRing(wed, 9, 0, day = LocalDate.of(2026, 12, 23)))
    @Test fun sunday() = assertEquals(LocalDateTime.of(2026, 12, 27, 9, 0), nextRing(wed, 9, 0, listOf(Calendar.SUNDAY)))
    @Test fun saturday() = assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), nextRing(wed, 9, 0, listOf(Calendar.SATURDAY)))
    // 7:00 tomorrow, set in New York: due at 12:00 by London's clock and 04:00 by Los Angeles's.
    @Test fun flownEast() = assertEquals(LocalDateTime.of(2026, 12, 24, 7, 0), sameClockTime(wed, LocalDateTime.of(2026, 12, 24, 12, 0), 7, 0))
    @Test fun flownWest() = assertEquals(LocalDateTime.of(2026, 12, 24, 7, 0), sameClockTime(wed, LocalDateTime.of(2026, 12, 24, 4, 0), 7, 0))
    @Test fun sameZoneUnchanged() = assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), sameClockTime(wed, LocalDateTime.of(2026, 12, 26, 9, 0), 9, 0))
    @Test fun sameWeekdayNextWeek() = assertEquals(LocalDateTime.of(2026, 12, 30, 9, 0), nextRing(wed, 9, 0, listOf(Calendar.WEDNESDAY)))
}
