package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AddressRemindersTest {
    private val p = CommandParser(wakePhrase = "hey commander", clock = { LocalDateTime.of(2026, 12, 13, 14, 0) })
    private fun parse(s: String) = p.parse(s)
    private fun keys(place: String, leaving: Boolean = false, who: String? = null, every: Boolean = false) = AddressReminder("Drop off the keys", place, leaving, who, every)
    private val fake = keys("123 fake street")

    @Test fun arriving() {
        for (w in listOf("go to", "get to", "arrive at", "reach", "'m at")) {
            val i = if (w.startsWith("'")) "I$w" else "I $w"
            assertEquals(fake, parse("remind me to drop off the keys when $i 123 Fake Street"))
            assertEquals(fake, parse("remind me when $i 123 Fake Street to drop off the keys"))
            assertEquals(fake, parse("when $i 123 Fake Street remind me to drop off the keys"))
        }
    }
    @Test fun leaving() {
        assertEquals(fake.copy(leaving = true), parse("remind me to drop off the keys when I leave 123 Fake Street"))
        assertEquals(fake.copy(leaving = true), parse("remind me to drop off the keys before I leave 123 Fake Street"))
    }
    @Test fun justAt() {
        assertEquals(fake, parse("remind me to drop off the keys at 123 Fake Street"))
        assertEquals(keys("12 high street"), parse("remind me to drop off the keys at 12 High Street"))
        assertEquals(keys("12 high street in davis"), parse("remind me to drop off the keys at 12 High Street in Davis"))
        assertEquals(fake, parse("remind me at 123 Fake Street to drop off the keys"))
    }
    @Test fun spokenNumbers() {
        for (n in listOf("one twenty three", "one hundred and twenty three", "one two three", "123"))
            assertEquals(n, fake, parse("remind me to drop off the keys when I get to $n Fake Street"))
        assertEquals(keys("105 fake street"), parse("remind me to drop off the keys when I get to one oh five Fake Street"))
        assertEquals(keys("1234 fake street"), parse("remind me to drop off the keys when I get to twelve thirty four Fake Street"))
        assertEquals(keys("2100 fake street"), parse("remind me to drop off the keys when I get to two thousand one hundred Fake Street"))
    }
    @Test fun withTown() = assertEquals(keys("20 west 34th street new york"), parse("remind me to drop off the keys when I go to 20 West 34th Street, New York"))
    @Test fun everyTime() = assertEquals(fake.copy(every = true), parse("remind me to drop off the keys whenever I'm at 123 Fake Street"))

    @Test fun people() {
        assertEquals(keys("sam's house", who = "sam"), parse("remind me to drop off the keys when I get to Sam's house"))
        assertEquals(keys("sams house", who = "sams"), parse("remind me to drop off the keys when I get to Sams house"))
        assertEquals(keys("my mum's place", who = "mum"), parse("remind me to drop off the keys when I'm at my mum's place"))
        assertEquals(keys("sam's house", true, "sam"), parse("remind me to drop off the keys when I leave Sam's house"))
    }

    // A time is still a time, and the address stays in the text.
    @Test fun addressAndTime() {
        assertEquals(Reminder("Meet sam at 12 high street", LocalDateTime.of(2026, 12, 13, 17, 0)), parse("remind me to meet Sam at 12 High Street at 5 pm"))
        assertEquals("Meet sam at 12 high street", (parse("remind me to meet Sam at 12 High Street tomorrow") as Reminder).text)
        assertEquals("Meet sam at 12 high street", (parse("remind me at 5 pm to meet Sam at 12 High Street") as Reminder).text)
    }
    @Test fun timesUnchanged() {
        for (s in listOf("remind me to clean the drive at 5", "remind me at 5 to clean the drive", "remind me at 5 clean the drive", "remind me at 10 dog walk",
            "remind me to move the car at 5 pm from Fake Street", "remind me at 5 30 to go to 12 High Street", "remind me to walk the dog at 7 in the park"))
            assertTrue("$s -> ${parse(s)}", (parse(s) as? Reminder)?.at != null)
    }
    // Shops with numbers in their names, and places that belong to nobody, are looked up as before.
    @Test fun notAddresses() {
        for (place in listOf("24 hour fitness", "5 guys", "99 ranch market", "coffee house", "library on main street", "supermarket"))
            assertEquals(NearReminder("Drop off the keys", place), parse("remind me to drop off the keys when I go to the $place"))
        assertTrue(parse("remind me to drop off the keys when I leave home") is PlaceReminder)
    }
}
