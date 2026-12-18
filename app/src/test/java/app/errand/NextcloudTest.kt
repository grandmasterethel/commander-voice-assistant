package app.errand

import app.errand.NextcloudLists.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class NextcloudTest {

    @Test fun addresses() {
        assertEquals("https://cloud.example.org", Nextcloud.normalise(" cloud.example.org/ "))
        assertEquals("http://192.168.1.5/nextcloud", Nextcloud.normalise("http://192.168.1.5/nextcloud/index.php"))
        assertEquals("https://cloud.example.org", Nextcloud.normalise("https://cloud.example.org/login"))
        assertNull(Nextcloud.normalise("not an address"))
        assertNull(Nextcloud.normalise(""))
    }

    @Test fun shoppingListsSkipReadOnly() {
        val json = """{"ocs":{"meta":{"status":"ok","statuscode":200},"data":[{"id":3,"title":"Groceries","permission":1},{"id":7,"title":"Gifts","permission":0},{"id":9,"title":"Hardware"}]}}"""
        assertEquals(listOf(3L to "Groceries", 9L to "Hardware"), Nextcloud.parseShoppingLists(json).map { it.id to it.title })
    }

    @Test fun taskListsFromPropfind() {
        val xml = """<?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav">
              <d:response><d:href>/remote.php/dav/calendars/tom/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/tom/personal/</d:href><d:propstat><d:prop><d:displayname>Personal</d:displayname>
                <d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>
                <cal:supported-calendar-component-set><cal:comp name="VEVENT"/></cal:supported-calendar-component-set></d:prop></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/tom/shopping/</d:href><d:propstat><d:prop><d:displayname>Shopping</d:displayname>
                <d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>
                <cal:supported-calendar-component-set><cal:comp name="VTODO"/></cal:supported-calendar-component-set></d:prop></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/tom/tasks-shared-by-anna/</d:href><d:propstat><d:prop><d:displayname/>
                <d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>
                <cal:supported-calendar-component-set><cal:comp name="VEVENT"/><cal:comp name="VTODO"/></cal:supported-calendar-component-set></d:prop></d:propstat></d:response>
            </d:multistatus>"""
        assertEquals(
            listOf("/remote.php/dav/calendars/tom/shopping/" to "Shopping", "/remote.php/dav/calendars/tom/tasks-shared-by-anna/" to "tasks-shared-by-anna"),
            Nextcloud.parseTaskLists(xml).map { it.href to it.name },
        )
    }

    @Test fun todoIsValidICalendar() {
        val ics = Nextcloud.vtodo("abc", "Milk, eggs; bread", ZonedDateTime.of(2026, 12, 17, 9, 30, 0, 0, ZoneOffset.UTC))
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"))
        assertTrue(ics.contains("\r\nSUMMARY:Milk\\, eggs\\; bread\r\n"))
        assertTrue(ics.contains("\r\nDTSTAMP:20261217T093000Z\r\n"))
        assertTrue(ics.endsWith("END:VTODO\r\nEND:VCALENDAR\r\n"))
    }

    @Test fun longLinesFold() {
        val folded = Nextcloud.fold("SUMMARY:" + "å".repeat(60))
        folded.split("\r\n").forEach { assertTrue(it.toByteArray().size <= 75) }
        assertEquals("SUMMARY:" + "å".repeat(60), folded.replace("\r\n ", ""))
    }

    @Test fun listKinds() {
        for (s in listOf("Shopping list", "Grocery list", "Einkaufsliste", "Boodschappenlijst", "Inköpslistan", "Lista de la compra", "Lista della spesa", "Liste de courses", "Lista de compras"))
            assertEquals(s, Nextcloud.Kind.SHOPPING, Nextcloud.kind(s))
        for (s in listOf("To-do list", "Todo list", "Task list", "Aufgabenliste", "Takenlijst", "Att göra-lista", "Att göra-listan", "Lista de tareas", "Lista de tarefas", "Liste de tâches", "To-do-Liste", "Lista delle cose da fare"))
            assertEquals(s, Nextcloud.Kind.TODO, Nextcloud.kind(s))
        assertNull(Nextcloud.kind("Hardware list"))
    }

    @Test fun namesMatch() {
        assertTrue(Nextcloud.sameName("Hardware", "Hardware list"))
        assertTrue(Nextcloud.sameName("Shopping", "my shopping list"))
        assertTrue(Nextcloud.sameName("Gifts", "Gift list"))
        assertFalse(Nextcloud.sameName("Hardware", "Shopping list"))
        assertFalse(Nextcloud.sameName("list", "list"))
    }

    private val features = Nextcloud.Features(
        shopping = listOf(Nextcloud.ShoppingList(3, "Groceries"), Nextcloud.ShoppingList(9, "Hardware")),
        tasks = listOf(Nextcloud.TaskList("/dav/tasks/", "Tasks"), Nextcloud.TaskList("/dav/packing/", "Packing")),
        notes = true,
        pantry = listOf(Nextcloud.PantryList("a1b2", "Groceries", "Home"), Nextcloud.PantryList("c3", "Costco", "Home")),
    )

    @Test fun shoppingGoesToTheChosenList() {
        assertEquals(Target.Shopping(3, "Groceries"), NextcloudLists.target("Shopping list", "Milk", "sl:3", "", features, false))
        assertEquals(Target.Task("/dav/tasks/", "Tasks"), NextcloudLists.target("Grocery list", "Milk", "dav:/dav/tasks/", "", features, false))
    }

    @Test fun todoGoesToTheChosenList() {
        assertEquals(Target.Task("/dav/tasks/", "Tasks"), NextcloudLists.target("To-do list", "Call the plumber", "sl:3", "dav:/dav/tasks/", features, false))
    }

    @Test fun otherListsByName() {
        assertEquals(Target.Shopping(9, "Hardware"), NextcloudLists.target("Hardware list", "Nails", "", "", features, false))
        assertEquals(Target.Task("/dav/packing/", "Packing"), NextcloudLists.target("Packing list", "Sun cream", "", "", features, false))
    }

    @Test fun unchosenAndUnknownGoToNotes() {
        assertNull(NextcloudLists.target("Shopping list", "Milk", "", "", features, false))
        assertEquals(Target.NoteItem("Shopping list"), NextcloudLists.target("Shopping list", "Milk", "", "", features, true))
        assertNull(NextcloudLists.target("Gift list", "Socks", "", "", features, false))
    }

    @Test fun plainNotes() {
        assertNull(NextcloudLists.target(null, "Buy a new kettle", "sl:3", "", features, false))
        assertEquals(Target.NewNote(""), NextcloudLists.target(null, "Buy a new kettle", "sl:3", "", features, true))
        assertEquals(Target.NewNote("Party list"), NextcloudLists.target("Party list", "", "", "", features, true))
        assertNull(NextcloudLists.target("Shopping list", "", "sl:3", "", features, false))
    }

    @Test fun featuresRoundTrip() {
        val back = Nextcloud.Features.fromJson(features.toJson())!!
        assertEquals(listOf(3L, 9L), back.shopping!!.map { it.id })
        assertEquals(listOf("Tasks", "Packing"), back.tasks.map { it.name })
        assertTrue(back.notes)
        assertNull(Nextcloud.Features.fromJson(Nextcloud.Features(null, emptyList(), false).toJson())!!.shopping)
    }

    @Test fun chunkedResponse() {
        val r = Nextcloud.parseHttp("HTTP/1.1 207 Multi-Status\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhällo\r\n0\r\n\r\n".toByteArray(Charsets.UTF_8))
        assertEquals(207, r.code)
        // "hällo" is 6 bytes in UTF-8, so a 5-byte chunk cuts it: the test is that the chunk size is in bytes.
        assertEquals("hällo".toByteArray().copyOf(5).toString(Charsets.UTF_8), r.body)
    }

    /** PROPFIND written by hand, against a server on this machine: method, path, headers and a chunked answer. */
    @Test fun propfindOverTheWire() {
        val server = java.net.ServerSocket(0)
        var request = ""
        val t = Thread {
            server.accept().use { s ->
                val input = s.getInputStream().bufferedReader()
                val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                val length = lines.first { it.startsWith("Content-Length:") }.substringAfter(":").trim().toInt()
                val body = CharArray(length).also { input.read(it) }
                request = lines.joinToString("\n") + "\n\n" + String(body)
                val xml = """<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav"><d:response><d:href>/remote.php/dav/calendars/tom%40home/inköp/</d:href>
                    <d:propstat><d:prop><d:displayname>Inköp</d:displayname><d:resourcetype><c:calendar/></d:resourcetype>
                    <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set></d:prop></d:propstat></d:response></d:multistatus>""".toByteArray()
                val out = s.getOutputStream()
                out.write("HTTP/1.1 207 Multi-Status\r\nContent-Type: application/xml\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
                for (part in listOf(xml.copyOfRange(0, 100), xml.copyOfRange(100, xml.size))) {
                    out.write("${Integer.toHexString(part.size)}\r\n".toByteArray()); out.write(part); out.write("\r\n".toByteArray())
                }
                out.write("0\r\n\r\n".toByteArray()); out.flush()
            }
        }.apply { start() }
        val lists = Nextcloud.taskLists(Nextcloud.Account("http://127.0.0.1:${server.localPort}", "tom", "secret", "tom@home"))
        t.join(5000); server.close()
        assertEquals(listOf("Inköp"), lists.map { it.name })
        assertTrue(request, request.startsWith("PROPFIND /remote.php/dav/calendars/tom%40home/ HTTP/1.1\n"))
        assertTrue(request.contains("\nDepth: 1\n"))
        assertTrue(request.contains("\nAuthorization: Basic dG9tOnNlY3JldA==\n"))
        assertTrue(request.endsWith("</d:propfind>"))
    }

    @Test fun pantryLists() {
        val json = """{"ocs":{"meta":{"status":"ok","statuscode":200},"data":[{"id":"a1b2","name":"Groceries","household":"Home"}]}}"""
        val l = Nextcloud.parsePantryLists(json)
        assertEquals(listOf("a1b2" to "Groceries"), l.map { it.id to it.name })
        assertEquals("Home", l[0].household)
    }

    @Test fun pantryChosenAndByName() {
        assertEquals(Target.Pantry("a1b2", "Groceries"), NextcloudLists.target("Shopping list", "Milk", "pantry:a1b2", "", features, false))
        assertEquals(Target.Pantry("c3", "Costco"), NextcloudLists.target("Costco list", "Paper towels", "", "", features, false))
        val back = Nextcloud.Features.fromJson(features.toJson())!!
        assertEquals(listOf("a1b2", "c3"), back.pantry!!.map { it.id })
        assertNull(Nextcloud.Features.fromJson(Nextcloud.Features(null, emptyList(), false).toJson())!!.pantry)
    }
}
