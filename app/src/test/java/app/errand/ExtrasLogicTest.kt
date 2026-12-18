package app.errand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class ExtrasLogicTest {

    // ---- remembered things ----
    @Test fun recallByWords() {
        val facts = listOf("my locker is 42", "I put the spare key under the blue pot", "the wifi password is on the fridge")
        assertEquals("my locker is 42", Memories.best("what's my locker number", facts) { it })
        assertEquals("I put the spare key under the blue pot", Memories.best("where did I put the spare key", facts) { it })
        assertEquals("the wifi password is on the fridge", Memories.best("where is the wifi password", facts) { it })
        assertNull(Memories.best("what's my blood type", facts) { it })
    }
    @Test fun sameSubjectReplaces() {
        assertTrue(Memories.sameSubject("my locker is 42", "my locker is 12"))
        assertFalse(Memories.sameSubject("my locker is 42", "my bike lock is 12"))
    }
    @Test fun saidBackToYou() {
        assertEquals("your locker is 42", Memories.toYou("my locker is 42"))
        assertEquals("you put the spare key under your mat", Memories.toYou("I put the spare key under my mat"))
        assertEquals("you were born in May", Memories.toYou("I was born in May"))
        assertEquals("the car was serviced in June", Memories.toYou("the car was serviced in June"))
    }

    // ---- sun ----
    @Test fun sunsetInNewYork() {
        // New York City on 17 December 2026: sunset about 4:31 pm EST, sunrise about 7:16 am.
        val zone = ZoneId.of("America/New_York")
        val set = SunTimes.time(LocalDate.of(2026, 12, 17), 40.71, -74.01, rise = false, zone = zone)!!
        val rise = SunTimes.time(LocalDate.of(2026, 12, 17), 40.71, -74.01, rise = true, zone = zone)!!
        assertTrue("$set", set.hour == 16 && set.minute in 25..37)
        assertTrue("$rise", rise.hour == 7 && rise.minute in 10..22)
        assertEquals(LocalDate.of(2026, 12, 17), set.toLocalDate())
    }
    @Test fun polarNight() = assertNull(SunTimes.time(LocalDate.of(2026, 12, 21), 78.2, 15.6, rise = true, zone = ZoneOffset.UTC))

    // ---- route ----
    @Test fun distanceToRoute() {
        val line = listOf(Places.Spot(38.5, -121.8), Places.Spot(38.5, -121.7))
        val d = Places.distanceToLine(Places.Spot(38.502, -121.75), line)
        assertTrue("$d", d in 200.0..245.0)
        assertTrue(Places.distanceToLine(Places.Spot(38.5, -121.9), line) > 8000)
    }

    // ---- lists ----
    private val items = listOf(
        NextcloudItems.Item("1", "Milk, shelf stable", false, 4), NextcloudItems.Item("2", "Milk, big", true, 17),
        NextcloudItems.Item("3", "Eggs", true, 17), NextcloudItems.Item("4", "Paper towel", false, 15), NextcloudItems.Item("5", "Tomato paste", false, 12),
    )
    @Test fun matchItems() {
        assertEquals("3", NextcloudItems.match("eggs", items)?.key)
        assertEquals("3", NextcloudItems.match("the egg", items)?.key)
        assertEquals("4", NextcloudItems.match("paper towels", items)?.key)
        assertNull(NextcloudItems.match("milk", items)) // two kinds of milk: unclear
        assertEquals("5", NextcloudItems.match("tomato paste", items)?.key)
        assertNull(NextcloudItems.match("bananas", items))
    }
    @Test fun noteLines() {
        val l = NextcloudItems.listLines("# Shopping\n- milk\n* eggs\n- [x] bread\nnot an item")
        assertEquals(listOf("milk", "eggs", "bread"), l.map { it.name })
        assertEquals(listOf(false, false, true), l.map { it.done })
        assertEquals("1", l[0].key)
    }
    @Test fun tasksFromReport() {
        val xml = """<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
            <d:response><d:href>/dav/tasks/a.ics</d:href><d:propstat><d:prop><d:getetag>"1"</d:getetag><c:calendar-data>BEGIN:VCALENDAR
BEGIN:VTODO
UID:a
CREATED:20261201T100000Z
SUMMARY:Call the plumber\, today
END:VTODO
END:VCALENDAR</c:calendar-data></d:prop></d:propstat></d:response>
            <d:response><d:href>/dav/tasks/b.ics</d:href><d:propstat><d:prop><c:calendar-data>BEGIN:VCALENDAR
BEGIN:VTODO
UID:b
CREATED:20261130T100000Z
SUMMARY:Old thing
STATUS:COMPLETED
END:VTODO
END:VCALENDAR</c:calendar-data></d:prop></d:propstat></d:response></d:multistatus>"""
        val t = NextcloudItems.parseTasks(xml)
        assertEquals(listOf("Old thing", "Call the plumber, today"), t.map { it.name })
        assertEquals(listOf(true, false), t.map { it.done })
    }
    @Test fun completingATask() {
        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VTODO\r\nUID:a\r\nSUMMARY:Milk\r\nSTATUS:NEEDS-ACTION\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
        val done = NextcloudItems.completed(ics, ZonedDateTime.of(2026, 12, 17, 12, 0, 0, 0, ZoneOffset.UTC))
        assertTrue(done.contains("STATUS:COMPLETED\r\n"))
        assertFalse(done.contains("NEEDS-ACTION"))
        assertTrue(done.contains("COMPLETED:20261217T120000Z\r\n"))
        assertTrue(done.indexOf("STATUS:COMPLETED") < done.indexOf("END:VTODO"))
        assertTrue(done.endsWith("END:VCALENDAR\r\n"))
    }
    @Test fun pantryMemory() {
        val json = """{"ocs":{"meta":{"status":"ok"},"data":{"categories":[{"nameKey":"milk","categoryId":7,"uses":3,"rejections":0,"updatedAt":1},
            {"nameKey":"milk","categoryId":9,"uses":1,"rejections":0,"updatedAt":2},{"nameKey":"eggs","categoryId":5,"uses":1,"rejections":2,"updatedAt":3}],"quantities":[],"serverTime":4}}}"""
        assertEquals(7L, NextcloudItems.bestCategory(json, "Milk"))
        assertNull(NextcloudItems.bestCategory(json, "Eggs"))
        assertNull(NextcloudItems.bestCategory(json, "Bread"))
    }
    @Test fun pantryItems() {
        val json = """{"ocs":{"meta":{},"data":[{"id":1,"name":"Milk","done":false,"categoryId":3,"deletedAt":null,"archivedAt":null},
            {"id":2,"name":"Gone","done":false,"categoryId":null,"deletedAt":5,"archivedAt":null}]}}"""
        val l = NextcloudItems.parsePantryItems(json)
        assertEquals(listOf("Milk"), l.map { it.name })
        assertEquals(3L, l[0].category)
    }
}

class VelaBuildsTest {
    @org.junit.Test fun anyVelaBuildIsVela() {
        org.junit.Assert.assertTrue(AppResolver.isVela("app.vela"))
        org.junit.Assert.assertTrue(AppResolver.isVela("app.vela.dev"))
        org.junit.Assert.assertFalse(AppResolver.isVela("app.velaxyz"))
        org.junit.Assert.assertFalse(AppResolver.isVela(null))
        org.junit.Assert.assertFalse(AppResolver.isVela("com.google.android.apps.maps"))
    }
}
