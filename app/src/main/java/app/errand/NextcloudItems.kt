package app.errand

import app.errand.NextcloudLists.Target
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reading and changing what's on a list: "what's on my shopping list", "cross milk off", "take eggs off the list",
 * and, for Pantry, adding an item the way a household list works (a ticked-off item comes back rather than a
 * duplicate, in the category it had). Every call blocks: run off the main thread.
 */
object NextcloudItems {

    /** One thing on a list. [key] is whatever the server needs to change it (an id, or a task's address and tag). */
    data class Item(val key: String, val name: String, val done: Boolean, val category: Long? = null, val extra: String = "")

    // ---------- Matching what was said ----------

    /** Lower case, plain spaces, without "the"/"some" and a plural "s", for comparing "the eggs" with "Eggs". */
    internal fun fold(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        .replace(Regex("^(?:the|some|a|an|my|our) "), "")
        .split(' ').joinToString(" ") { w -> if (w.length > 3 && w.endsWith("es") && w.dropLast(2).last() in "sxz") w.dropLast(2) else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w }

    /** The name before any detail: "Milk, big" → "milk", "Lemon powder (drink mix)" → "lemon powder". */
    internal fun base(name: String) = fold(name.substringBefore(',').substringBefore('(').substringBefore(" - "))

    /**
     * The item [said] means among [items]: the same name first, then the same name before its detail ("milk" for
     * "Milk, big") when only one item has it, then one name that contains the other. Null if none or it's unclear.
     */
    fun match(said: String, items: List<Item>): Item? {
        val s = fold(said)
        if (s.isEmpty()) return null
        items.filter { fold(it.name) == s }.let { if (it.isNotEmpty()) return it.firstOrNull { i -> !i.done } ?: it.first() }
        items.filter { base(it.name) == s }.let { if (it.size == 1) return it.first() }
        val words = Regex("\\b${Regex.escape(s)}\\b")
        items.filter { words.containsMatchIn(fold(it.name)) || Regex("\\b${Regex.escape(fold(it.name))}\\b").containsMatchIn(s) }
            .let { if (it.size == 1) return it.first() }
        return null
    }

    // ---------- Reading ----------

    /** What's on the list, in the list's own order. */
    fun items(a: Nextcloud.Account, t: Target): List<Item> = when (t) {
        is Target.Pantry -> pantryItems(a, t.id)
        is Target.Shopping -> shoppingItems(a, t.id)
        is Target.Task -> taskItems(a, t.href)
        is Target.NoteItem -> noteLines(a, t.title)?.second.orEmpty()
        is Target.NewNote -> emptyList()
    }

    // ---------- Changing ----------

    /** Ticks [item] off (or, on a note, takes its line out). */
    fun tick(a: Nextcloud.Account, t: Target, item: Item) {
        when (t) {
            is Target.Pantry -> pantryToggle(a, t.id, item)
            is Target.Shopping -> Nextcloud.check(Nextcloud.call("${a.server}${Nextcloud.SHOPPING_API}/lists/${t.id}/items/${item.key}/check", "PUT", a,
                JSONObject().put("checked", true).toString(), headers = mapOf("X-Shopping-List-Via" to "Commander")))
            is Target.Task -> completeTask(a, item)
            is Target.NoteItem -> removeLine(a, t.title, item)
            is Target.NewNote -> Unit
        }
    }

    /** Takes [item] off the list (Pantry and Shopping List keep it in their trash). */
    fun remove(a: Nextcloud.Account, t: Target, item: Item) {
        when (t) {
            is Target.Pantry -> Nextcloud.check(Nextcloud.call("${a.server}$PANTRY/houses/${house(a, t.id)}/lists/${t.id}/items/${item.key}", "DELETE", a))
            is Target.Shopping -> Nextcloud.check(Nextcloud.call("${a.server}${Nextcloud.SHOPPING_API}/lists/${t.id}/items/${item.key}", "DELETE", a))
            is Target.Task -> Nextcloud.check(Nextcloud.call(Nextcloud.absolute(a, item.key), "DELETE", a))
            is Target.NoteItem -> removeLine(a, t.title, item)
            is Target.NewNote -> Unit
        }
    }

    // ---------- Pantry ----------

    private const val PANTRY = "/ocs/v2.php/apps/pantry/api"

    /** Which Pantry house a list is in (the add-items API names lists by id only). */
    private val houses = ConcurrentHashMap<String, Long>()

    internal fun house(a: Nextcloud.Account, listId: String): Long {
        houses["${a.server}|$listId"]?.let { return it }
        val all = Nextcloud.ocsData(Nextcloud.call("${a.server}$PANTRY/houses", "GET", a).also { Nextcloud.check(it) }.body) as JSONArray
        for (i in 0 until all.length()) {
            val h = all.getJSONObject(i).getLong("id")
            if (Nextcloud.call("${a.server}$PANTRY/houses/$h/lists/$listId", "GET", a).code == 200) {
                houses["${a.server}|$listId"] = h
                return h
            }
        }
        error("Pantry list $listId not found")
    }

    private fun pantryItems(a: Nextcloud.Account, listId: String): List<Item> {
        val r = Nextcloud.call("${a.server}$PANTRY/houses/${house(a, listId)}/lists/$listId/items?limit=1000", "GET", a)
        Nextcloud.check(r)
        return parsePantryItems(r.body)
    }

    internal fun parsePantryItems(json: String): List<Item> {
        val arr = Nextcloud.ocsData(json) as JSONArray
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.isNull("deletedAt") && it.isNull("archivedAt") }
            .map { Item(it.get("id").toString(), it.getString("name"), it.optBoolean("done"), if (it.isNull("categoryId")) null else it.getLong("categoryId")) }
    }

    private fun pantryToggle(a: Nextcloud.Account, listId: String, item: Item) {
        Nextcloud.check(Nextcloud.call("${a.server}$PANTRY/houses/${house(a, listId)}/lists/$listId/items/${item.key}/toggle", "POST", a, "{}"))
    }

    /** What adding to a Pantry list did. */
    enum class PantryAdd { ADDED, ALREADY, BACK }

    /**
     * Adds [text] to a Pantry checklist like a household list: if it's there and ticked off it comes back (in its
     * category); if it's there and not ticked, nothing changes; otherwise it's added in the category Pantry remembers
     * for that name, or the one a similar item on the list has.
     */
    fun addPantry(a: Nextcloud.Account, listId: String, text: String): PantryAdd {
        val h = house(a, listId)
        val items = pantryItems(a, listId)
        match(text, items)?.let { found ->
            if (!found.done) return PantryAdd.ALREADY
            pantryToggle(a, listId, found)
            return PantryAdd.BACK
        }
        val category = remembered(a, h, text) ?: items.filter { base(it.name) == fold(text) }.mapNotNull { it.category }.distinct().singleOrNull()
        val body = JSONObject().put("name", text)
        if (category != null) body.put("categoryId", category)
        val r = Nextcloud.call("${a.server}$PANTRY/houses/$h/lists/$listId/items", "POST", a, body.toString())
        if (r.code == 403 || r.code == 404) Nextcloud.addPantry(a, listId, text) else Nextcloud.check(r)
        return PantryAdd.ADDED
    }

    /** The category Pantry's item memory gives [name] (highest uses minus rejections above zero), or null. */
    private fun remembered(a: Nextcloud.Account, house: Long, name: String): Long? = runCatching {
        val r = Nextcloud.call("${a.server}$PANTRY/houses/$house/item-memory", "GET", a)
        if (r.code != 200) return null
        bestCategory(r.body, name)
    }.getOrNull()

    internal fun bestCategory(json: String, name: String): Long? {
        val cats = (Nextcloud.ocsData(json) as JSONObject).optJSONArray("categories") ?: return null
        val key = name.trim().lowercase()
        val folded = fold(name)
        return (0 until cats.length()).map { cats.getJSONObject(it) }
            .filter { it.getString("nameKey").trim().lowercase().let { k -> k == key || fold(k) == folded } }
            .filter { it.getInt("uses") - it.getInt("rejections") > 0 }
            .maxWithOrNull(compareBy({ it.getInt("uses") - it.getInt("rejections") }, { it.optLong("updatedAt") }))
            ?.getLong("categoryId")
    }

    // ---------- Shopping List ----------

    private fun shoppingItems(a: Nextcloud.Account, listId: Long): List<Item> {
        val r = Nextcloud.call("${a.server}${Nextcloud.SHOPPING_API}/lists/$listId/items", "GET", a)
        Nextcloud.check(r)
        val arr = Nextcloud.ocsData(r.body) as JSONArray
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Item(it.get("id").toString(), it.getString("name"), it.optBoolean("checked")) }
    }

    // ---------- Task lists (CalDAV) ----------

    private fun taskItems(a: Nextcloud.Account, href: String): List<Item> {
        val body = """<?xml version="1.0"?><c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">""" +
            """<d:prop><d:getetag/><c:calendar-data/></d:prop><c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VTODO"/>""" +
            """</c:comp-filter></c:filter></c:calendar-query>"""
        val r = Nextcloud.call(Nextcloud.absolute(a, href), "REPORT", a, body, "application/xml; charset=utf-8", mapOf("Depth" to "1"))
        if (r.code != 207) error("REPORT ${r.code}")
        return parseTasks(r.body)
    }

    /** To-dos from a calendar-query answer: the summary, whether it's done, and (as [Item.extra]) the whole iCalendar text. */
    internal fun parseTasks(xml: String): List<Item> {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(xml.byteInputStream())
        val out = ArrayList<Pair<Item, String>>()
        val responses = doc.getElementsByTagNameNS("DAV:", "response")
        for (i in 0 until responses.length) {
            val r = responses.item(i) as Element
            val href = r.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent?.trim() ?: continue
            val ics = r.getElementsByTagNameNS("urn:ietf:params:xml:ns:caldav", "calendar-data").item(0)?.textContent ?: continue
            val props = icsProps(ics)
            val summary = props["SUMMARY"] ?: continue
            val done = props["STATUS"] == "COMPLETED" || props.containsKey("COMPLETED")
            out += Item(href, summary, done, extra = ics) to (props["CREATED"] ?: props["DTSTAMP"] ?: "")
        }
        return out.sortedBy { it.second }.map { it.first }
    }

    /** When a to-do is due on this phone's clock, and whether that has a time of day; null without a date. */
    internal fun dueOf(ics: String): Pair<java.time.LocalDateTime, Boolean>? {
        val todo = ics.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").substringAfter("BEGIN:VTODO", "").substringBefore("END:VTODO")
        val m = Regex("^DUE([^:\\n]*):(\\d{8})(?:T(\\d{6})(Z?))?", RegexOption.MULTILINE).find(todo) ?: return null
        val (params, day, time, utc) = m.destructured
        val date = java.time.LocalDate.parse(day, DateTimeFormatter.BASIC_ISO_DATE)
        if (time.isEmpty()) return date.atStartOfDay() to false
        val at = date.atTime(time.take(2).toInt(), time.substring(2, 4).toInt())
        val zone = if (utc == "Z") ZoneOffset.UTC else Regex("TZID=\"?([^;\"]+)").find(params)
            ?.let { runCatching { java.time.ZoneId.of(it.groupValues[1]) }.getOrNull() } ?: java.time.ZoneId.systemDefault()
        return at.atZone(zone).withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime() to true
    }

    /** Those of [items] (to-dos from a task list) that are due when [d] says, soonest first. */
    internal fun due(items: List<Item>, d: TasksOrg.Due, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): List<TasksOrg.Task> =
        items.mapIndexedNotNull { i, item -> dueOf(item.extra)?.let { Triple(i, item, it) } }
            .filter { (_, _, due) ->
                val (at, timed) = due; val day = at.toLocalDate()
                (d.from == null || day >= d.from) && (d.to == null || day < d.to) &&
                    (!d.overdue || if (timed) at < now else day < now.toLocalDate())
            }
            .sortedBy { it.third.first }.map { (i, item, _) -> TasksOrg.Task(i.toLong(), item.name, 0) }

    /** The VTODO's own properties (unfolded and unescaped), by name. */
    internal fun icsProps(ics: String): Map<String, String> {
        val lines = ics.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").split('\n')
        val out = HashMap<String, String>()
        var inTodo = false
        for (l in lines) {
            when {
                l == "BEGIN:VTODO" -> inTodo = true
                l == "END:VTODO" -> inTodo = false
                inTodo && l.contains(':') && !l.startsWith("BEGIN:") -> {
                    val name = l.substringBefore(':').substringBefore(';').uppercase()
                    if (name !in out) out[name] = l.substringAfter(':')
                        .replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
                }
            }
        }
        return out
    }

    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    /** The same to-do, marked completed now. */
    internal fun completed(ics: String, now: ZonedDateTime): String {
        val t = now.withZoneSameInstant(ZoneOffset.UTC).format(STAMP)
        val lines = ics.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").trimEnd('\n').split('\n').toMutableList()
        val start = lines.indexOf("BEGIN:VTODO").takeIf { it >= 0 } ?: error("no VTODO")
        val end = lines.indexOf("END:VTODO")
        val todo = lines.subList(start + 1, end).filterNot { l ->
            l.substringBefore(':').substringBefore(';').uppercase() in setOf("STATUS", "COMPLETED", "PERCENT-COMPLETE", "LAST-MODIFIED")
        }
        val out = lines.subList(0, start + 1) + todo + listOf("STATUS:COMPLETED", "COMPLETED:$t", "PERCENT-COMPLETE:100", "LAST-MODIFIED:$t") +
            lines.subList(end, lines.size)
        return out.joinToString("") { Nextcloud.fold(it) + "\r\n" }
    }

    private fun completeTask(a: Nextcloud.Account, item: Item) {
        Nextcloud.check(Nextcloud.call(Nextcloud.absolute(a, item.key), "PUT", a, completed(item.extra, ZonedDateTime.now()), "text/calendar; charset=utf-8"))
    }

    // ---------- Nextcloud Notes ----------

    /** The note called [title] and its "- item" lines. */
    private fun noteLines(a: Nextcloud.Account, title: String): Pair<JSONObject, List<Item>>? {
        val r = Nextcloud.call("${a.server}/index.php/apps/notes/api/v1/notes?exclude=content", "GET", a)
        Nextcloud.check(r)
        val notes = JSONArray(r.body).let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } }
        val found = notes.firstOrNull { Nextcloud.sameName(it.optString("title"), title) } ?: return null
        val note = Nextcloud.call("${a.server}/index.php/apps/notes/api/v1/notes/${found.getLong("id")}", "GET", a).also { Nextcloud.check(it) }
        val o = JSONObject(note.body)
        return o to listLines(o.optString("content"))
    }

    /** "- milk", "* eggs", "- [x] bread" → items; [Item.key] is the line number. */
    internal fun listLines(content: String): List<Item> = content.split('\n').mapIndexedNotNull { i, line ->
        Regex("^\\s*[-*+]\\s+(?:\\[([ xX])]\\s+)?(.+)$").find(line)?.let { m ->
            Item(i.toString(), m.groupValues[2].trim(), m.groupValues[1].equals("x", true))
        }
    }

    private fun removeLine(a: Nextcloud.Account, title: String, item: Item) {
        val (note, _) = noteLines(a, title) ?: return
        val lines = note.optString("content").split('\n').toMutableList()
        val i = item.key.toInt()
        if (i !in lines.indices) return
        lines.removeAt(i)
        Nextcloud.check(Nextcloud.call("${a.server}/index.php/apps/notes/api/v1/notes/${note.getLong("id")}", "PUT", a,
            JSONObject().put("content", lines.joinToString("\n")).toString()))
    }
}
