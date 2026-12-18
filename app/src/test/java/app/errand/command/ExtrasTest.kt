package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Lists, stopwatch, parking, days until, sunrise and sunset, spelling, remembering, translating, what's playing. */
class ExtrasTest {
    private val now = LocalDateTime.of(2026, 12, 17, 18, 0)
    private val p = CommandParser(wakePhrase = "hey commander", clock = { now })
    private fun parse(s: String) = p.parse(s)

    @Before fun us() = Locale.setDefault(Locale.US)

    // ---- lists ----
    @Test fun readList() {
        for (q in listOf("what's on my shopping list", "what is on the shopping list?", "read my shopping list", "read me the shopping list", "what's on my list"))
            assertEquals(q, ReadList("Shopping list"), parse(q))
        assertEquals(ReadList("To-do list"), parse("what's on my to-do list"))
        assertEquals(ReadList("Big y list"), parse("what's on the big y list"))
        assertEquals(ReadList("Shopping list"), parse("what do I need from the store"))
    }
    @Test fun countList() {
        for (q in listOf("how many items on my shopping list", "how many items are on the shopping list?", "how many things are in my shopping list",
            "how many items in shopping list", "how long is my shopping list", "how many things on my list"))
            assertEquals(q, ReadList("Shopping list", countOnly = true), parse(q))
        assertEquals(ReadList("Big y list", countOnly = true), parse("how many items are on the big y list"))
    }
    @Test fun calendarStillCalendar() = assertTrue(parse("what's on my calendar today") is Agenda)
    @Test fun crossOff() {
        assertEquals(ListItemDone("Milk", "Shopping list", false), parse("cross milk off my shopping list"))
        assertEquals(ListItemDone("Eggs", "Shopping list", false), parse("tick off the eggs"))
        assertEquals(ListItemDone("Bread", "Shopping list", false), parse("mark bread as bought"))
        assertEquals(ListItemDone("Call the plumber", "To-do list", false), parse("cross call the plumber off my to-do list"))
        assertEquals(ListItemDone("Milk", "Shopping list", false), parse("check milk off the list"))
    }
    @Test fun removeFromList() {
        assertEquals(ListItemDone("Milk", "Shopping list", true), parse("remove milk from my shopping list"))
        assertEquals(ListItemDone("Paper towels", "Costco list", true), parse("take paper towels off the Costco list"))
    }
    @Test fun addingStillAdds() = assertEquals(Note("Milk", "Shopping list"), parse("add milk to my shopping list"))

    // ---- stopwatch ----
    @Test fun stopwatch() {
        assertEquals(Stopwatch(StopwatchAction.START), parse("start a stopwatch"))
        assertEquals(Stopwatch(StopwatchAction.START), parse("stopwatch"))
        assertEquals(Stopwatch(StopwatchAction.STOP), parse("stop the stopwatch"))
        assertEquals(Stopwatch(StopwatchAction.CHECK), parse("how long has the stopwatch been running"))
        assertEquals(Stopwatch(StopwatchAction.CHECK), parse("what's the stopwatch at"))
    }

    // ---- parking ----
    @Test fun parkingSave() {
        assertEquals(Parking(save = true), parse("remember where I parked"))
        assertEquals(Parking(save = true), parse("I parked here"))
        assertEquals(Parking(save = true), parse("I've parked the car"))
        assertEquals(Parking(save = true, note = "on level 3"), parse("I parked on level 3"))
        assertEquals(Parking(save = true), parse("save my parking spot"))
    }
    @Test fun parkingFind() {
        for (q in listOf("where did I park", "where's my car", "where is my car parked", "find my car", "where did I leave the car"))
            assertEquals(q, Parking(save = false), parse(q))
        assertEquals(Parking(save = false, go = true), parse("take me to my car"))
    }

    // ---- days until ----
    @Test fun daysUntilHoliday() {
        assertEquals(DaysUntil(LocalDate.of(2026, 12, 25), "@christmas"), parse("how many days until Christmas"))
        assertEquals(DaysUntil(LocalDate.of(2027, 3, 28), "@easter"), parse("how long until easter"))
        assertEquals(DaysUntil(LocalDate.of(2027, 11, 25), "@thanksgiving"), parse("when is thanksgiving"))
        assertEquals(DaysUntil(LocalDate.of(2027, 7, 4), "@independence"), parse("what day is the fourth of july"))
        assertEquals(DaysUntil(LocalDate.of(2026, 12, 25), "@christmas", weeks = true), parse("how many weeks until christmas"))
        assertEquals(DaysUntil(LocalDate.of(2026, 12, 25), "@christmas"), parse("how many sleeps until christmas"))
    }
    @Test fun daysUntilDate() {
        assertEquals(DaysUntil(LocalDate.of(2027, 3, 3), "march 3rd"), parse("how many days until march 3rd"))
        assertEquals(DaysUntil(LocalDate.of(2026, 10, 31), "@halloween", since = true), parse("how many days since halloween"))
    }
    @Test fun whenIsMeetingNotAHoliday() = assertTrue(parse("when is my next meeting") !is DaysUntil)

    @Test fun holidays() {
        assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027))
        assertEquals(LocalDate.of(2026, 4, 5), Holidays.easter(2026))
        assertEquals(LocalDate.of(2027, 5, 9), Holidays.find("mother's day", LocalDate.of(2026, 12, 17), country = "US")!!.second)
        assertEquals(LocalDate.of(2027, 3, 7), Holidays.find("mothers day", LocalDate.of(2026, 12, 17), country = "GB")!!.second)
        assertEquals(LocalDate.of(2027, 12, 25), Holidays.find("christmas next year", LocalDate.of(2026, 12, 17))!!.second)
        assertNull(Holidays.find("my birthday", LocalDate.of(2026, 12, 17)))
    }

    // ---- sun ----
    @Test fun sun() {
        assertEquals(Sun(false, LocalDate.of(2026, 12, 17)), parse("when is sunset"))
        assertEquals(Sun(true, LocalDate.of(2026, 12, 18)), parse("what time is sunrise tomorrow"))
        assertEquals(Sun(false, LocalDate.of(2026, 12, 17)), parse("when does it get dark"))
        assertEquals(Sun(true, LocalDate.of(2026, 12, 18)), parse("when does the sun come up tomorrow"))
    }

    // ---- spelling ----
    @Test fun spell() {
        assertEquals(Spell("necessary"), parse("how do you spell necessary"))
        assertEquals(Spell("rhythm"), parse("spell rhythm"))
        assertEquals(Spell("mississippi"), parse("how is mississippi spelled"))
    }

    // ---- remembering ----
    @Test fun remember() {
        assertEquals(Remember("my locker is 42"), parse("remember that my locker is 42"))
        assertEquals(Remember("I put the spare key under the blue pot"), parse("remember I put the spare key under the blue pot"))
        assertTrue(parse("remember to buy milk") !is Remember)
        assertEquals(ListMemories, parse("what do you remember"))
        assertEquals(Forget("my locker"), parse("forget my locker"))
        assertEquals(Forget("", all = true), parse("forget everything"))
    }
    @Test fun recallKeepsTheOtherMeaning() {
        val r = parse("where are my keys") as Recall
        assertEquals("where are my keys", r.question)
        assertTrue(r.otherwise is ShowMap || r.otherwise is Unknown || r.otherwise is WebSearch)
        assertTrue(parse("what's the weather") is Weather)
        assertTrue(parse("what's my battery") is Battery)
    }

    // ---- translating ----
    @Test fun translate() {
        assertEquals(Translate("thank you", "es"), parse("how do you say thank you in Spanish"))
        assertEquals(Translate("where is the station", "fr"), parse("translate where is the station into French"))
        assertEquals(Translate("cheers", "sv"), parse("what's cheers in swedish"))
        assertTrue(parse("what's 5 miles in km") is Convert)
    }

    // ---- what's playing ----
    @Test fun whatsPlaying() {
        for (q in listOf("what's playing", "what is playing right now", "what's currently playing")) assertEquals(q, IdentifySong, parse(q))
    }
}
