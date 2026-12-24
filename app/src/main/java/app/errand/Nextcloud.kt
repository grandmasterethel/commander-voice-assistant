package app.errand

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The user's own Nextcloud: lists and notes that Commander adds to without opening an app.
 *  - Shopping lists in the Shopping List server app (github.com/otherworld-dev/Shopping-List, its OCS API), which reads one spoken
 *    line ("2 litres of milk") itself and can be shared with a household.
 *  - Checklists in Pantry (github.com/chenasraf/nextcloud-pantry), through its shopping-list API, made for apps that
 *    add items; Pantry has its own Android and iPhone apps for the household.
 *  - Task lists (Nextcloud Tasks, or any CalDAV list of to-dos), written as VTODOs over CalDAV.
 *  - Nextcloud Notes: new notes, and items added to a note named like the list.
 * Signs in with Nextcloud's Login Flow v2 (the browser gives Commander an app password), or a typed app password.
 * Network calls block: call them off the main thread.
 */
object Nextcloud {
    private const val TAG = "Errand"
    private const val AGENT = "Commander (Android voice assistant)"

    class Account(val server: String, val login: String, val password: String, val userId: String)

    /** "cloud.example.org/" → "https://cloud.example.org"; null if it isn't an address. Plain http only when typed. */
    fun normalise(address: String): String? {
        var a = address.trim().trimEnd('/')
        if (a.isEmpty() || a.any { it.isWhitespace() }) return null
        if (!a.startsWith("http://", true) && !a.startsWith("https://", true)) a = "https://$a"
        a = a.removeSuffix("/index.php").removeSuffix("/login")
        return runCatching { URL(a) }.getOrNull()?.takeIf { !it.host.isNullOrEmpty() }?.let { a }
    }

    // ---------- HTTP ----------

    class Response(val code: Int, val body: String)

    private fun basic(a: Account) = "Basic " + Base64.getEncoder().encodeToString("${a.login}:${a.password}".toByteArray())

    internal fun call(url: String, method: String, auth: Account?, body: String? = null, type: String? = null,
                     headers: Map<String, String> = emptyMap()): Response {
        if (method == "PROPFIND" || method == "REPORT") return Raw.request(url, method, headers + listOfNotNull(
            "Authorization" to auth?.let(::basic), "Content-Type" to (type ?: "application/xml"), "Accept" to "application/xml",
        ).filter { it.second != null }.associate { it.first to it.second!! }, body.orEmpty())
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 15_000
        c.requestMethod = method
        c.setRequestProperty("User-Agent", AGENT)
        c.setRequestProperty("OCS-APIRequest", "true")
        c.setRequestProperty("Accept", "application/json")
        auth?.let { c.setRequestProperty("Authorization", basic(it)) }
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type ?: "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Response(code, text)
        } finally { c.disconnect() }
    }

    /**
     * One HTTP/1.1 request written by hand, for WebDAV's PROPFIND, which HttpURLConnection refuses. TLS uses the
     * phone's trusted certificates and checks the host name as HttpsURLConnection would.
     */
    private object Raw {
        fun request(url: String, method: String, headers: Map<String, String>, body: String): Response {
            val u = URL(url)
            val https = u.protocol.equals("https", true)
            val port = if (u.port != -1) u.port else u.defaultPort
            val plain = java.net.Socket().apply { connect(java.net.InetSocketAddress(u.host, port), 6000); soTimeout = 15_000 }
            val socket = if (!https) plain else {
                val ssl = (javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory)
                    .createSocket(plain, u.host, port, true) as javax.net.ssl.SSLSocket
                ssl.startHandshake()
                if (!javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(u.host, ssl.session)) {
                    ssl.close(); throw javax.net.ssl.SSLPeerUnverifiedException("certificate is not for ${u.host}")
                }
                ssl
            }
            socket.use { s ->
                val bytes = body.toByteArray()
                val host = if (u.port == -1) u.host else "${u.host}:${u.port}"
                val head = StringBuilder("$method ${u.file.ifEmpty { "/" }} HTTP/1.1\r\nHost: $host\r\nUser-Agent: $AGENT\r\n" +
                    "Connection: close\r\nContent-Length: ${bytes.size}\r\n")
                headers.forEach { (k, v) -> head.append("$k: $v\r\n") }
                head.append("\r\n")
                val out = s.getOutputStream()
                out.write(head.toString().toByteArray()); out.write(bytes); out.flush()
                return parse(s.getInputStream().readBytes())
            }
        }

        /** Status and body of a whole HTTP/1.1 response (Connection: close), plain or chunked. */
        fun parse(all: ByteArray): Response {
            val text = String(all, Charsets.ISO_8859_1)
            val end = text.indexOf("\r\n\r\n").takeIf { it >= 0 } ?: error("no HTTP headers")
            val lines = text.substring(0, end).split("\r\n")
            val code = lines[0].split(" ").getOrNull(1)?.toIntOrNull() ?: error("bad status: ${lines[0]}")
            val chunked = lines.any { it.lowercase().startsWith("transfer-encoding:") && it.lowercase().contains("chunked") }
            var raw = all.copyOfRange(end + 4, all.size)
            if (chunked) {
                val outBytes = java.io.ByteArrayOutputStream(); var i = 0
                while (i < raw.size) {
                    val nl = String(raw, i, minOf(raw.size - i, 20), Charsets.ISO_8859_1).indexOf("\r\n")
                    if (nl < 0) break
                    val n = String(raw, i, nl, Charsets.ISO_8859_1).substringBefore(';').trim().toInt(16)
                    if (n == 0) break
                    outBytes.write(raw, i + nl + 2, n); i += nl + 2 + n + 2
                }
                raw = outBytes.toByteArray()
            }
            return Response(code, String(raw, Charsets.UTF_8))
        }
    }

    internal fun parseHttp(all: ByteArray) = Raw.parse(all)

    // ---------- Signing in ----------

    /** Login Flow v2, step 1: where the user logs in, and how to ask whether they have. */
    class LoginFlow(val loginUrl: String, val pollUrl: String, val token: String)

    fun startLogin(server: String): Result<LoginFlow> = runCatching {
        val r = call("$server/index.php/login/v2", "POST", null, "", "application/x-www-form-urlencoded")
        if (r.code != 200) error(if (r.code == 404) "notfound" else "http ${r.code}")
        val o = JSONObject(r.body)
        val poll = o.getJSONObject("poll")
        LoginFlow(o.getString("login"), poll.getString("endpoint"), poll.getString("token"))
    }

    /** Step 2, asked every few seconds: the account once the user has logged in and allowed Commander, else null. */
    fun pollLogin(flow: LoginFlow): Account? = runCatching {
        val r = call(flow.pollUrl, "POST", null, "token=" + URLEncoder.encode(flow.token, "UTF-8"), "application/x-www-form-urlencoded")
        if (r.code != 200) return null
        val o = JSONObject(r.body)
        val partial = Account(o.getString("server").trimEnd('/'), o.getString("loginName"), o.getString("appPassword"), "")
        userId(partial)?.let { Account(partial.server, partial.login, partial.password, it) }
    }.getOrNull()

    /** The user id that DAV paths use (it can differ from the login name, such as an email address). Null if refused. */
    fun userId(a: Account): String? = runCatching {
        val r = call("${a.server}/ocs/v2.php/cloud/user?format=json", "GET", a)
        if (r.code != 200) null else JSONObject(r.body).getJSONObject("ocs").getJSONObject("data").getString("id")
    }.onFailure { Log.w(TAG, "Nextcloud: $it") }.getOrNull()

    /** Checks a typed app password: the full account if it works. */
    fun signIn(server: String, login: String, password: String): Result<Account> = runCatching {
        val partial = Account(server, login, password, "")
        val r = call("$server/ocs/v2.php/cloud/user?format=json", "GET", partial)
        when (r.code) {
            200 -> Account(server, login, password, JSONObject(r.body).getJSONObject("ocs").getJSONObject("data").getString("id"))
            401, 403 -> error("refused")
            404 -> error("notfound")
            else -> error("http ${r.code}")
        }
    }

    // ---------- What the server has ----------

    class ShoppingList(val id: Long, val title: String)
    class TaskList(val href: String, val name: String)
    /** A Pantry checklist; [household] is the Pantry "house" it belongs to. */
    class PantryList(val id: String, val name: String, val household: String)

    /** What this Nextcloud offers Commander: kept in settings so the lists can be chosen without asking it each time. */
    class Features(val shopping: List<ShoppingList>?, val tasks: List<TaskList>, val notes: Boolean, val pantry: List<PantryList>? = null) {
        fun toJson(): String = JSONObject()
            .put("shopping", shopping?.let { l -> JSONArray(l.map { JSONObject().put("id", it.id).put("title", it.title) }) })
            .put("tasks", JSONArray(tasks.map { JSONObject().put("href", it.href).put("name", it.name) }))
            .put("notes", notes)
            .put("pantry", pantry?.let { l -> JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("household", it.household) }) })
            .toString()

        companion object {
            fun fromJson(s: String?): Features? = runCatching {
                val o = JSONObject(s ?: return null)
                val sh = o.optJSONArray("shopping")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { ShoppingList(it.getLong("id"), it.getString("title")) } }
                val t = o.getJSONArray("tasks").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { TaskList(it.getString("href"), it.getString("name")) } }
                val pa = o.optJSONArray("pantry")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { PantryList(it.getString("id"), it.getString("name"), it.optString("household")) } }
                Features(sh, t, o.optBoolean("notes"), pa)
            }.getOrNull()
        }
    }

    /** Asks the server what it has. Throws if it can't be reached. */
    fun features(a: Account): Features {
        val shopping = call("${a.server}$SHOPPING_API/lists", "GET", a).let { r ->
            if (r.code == 401) error("refused")
            if (r.code != 200) null else parseShoppingLists(r.body)
        }
        val tasks = runCatching { taskLists(a) }.getOrDefault(emptyList())
        val notes = runCatching {
            val r = call("${a.server}/ocs/v2.php/cloud/capabilities?format=json", "GET", a)
            r.code == 200 && JSONObject(r.body).getJSONObject("ocs").getJSONObject("data").getJSONObject("capabilities").has("notes")
        }.getOrDefault(false)
        val pantry = runCatching {
            val r = call("${a.server}$PANTRY_API/lists", "GET", a)
            if (r.code != 200) null else parsePantryLists(r.body)
        }.getOrNull()
        return Features(shopping, tasks, notes, pantry)
    }

    /** The Shopping List app's API (OCS only, as its own Android app uses it); answers come as {"ocs":{"data":…}}. */
    internal const val SHOPPING_API = "/ocs/v2.php/apps/shopping_list/api/v1"

    /** Pantry's API for apps that add to shopping lists (OCS). */
    internal const val PANTRY_API = "/ocs/v2.php/apps/pantry/api/shoppinglist/v1"

    internal fun parsePantryLists(json: String): List<PantryList> {
        val a = ocsData(json) as JSONArray
        return (0 until a.length()).map { a.getJSONObject(it) }.map { PantryList(it.getString("id"), it.getString("name"), it.optString("household")) }
    }

    /** An item on a Pantry checklist. Pantry takes [text] as the item's name. */
    fun addPantry(a: Account, listId: String, text: String) {
        val body = JSONObject().put("items", JSONArray().put(JSONObject().put("raw", text).put("source", JSONObject().put("app", "Commander"))))
        check(call("${a.server}$PANTRY_API/lists/${enc(listId)}/items", "POST", a, body.toString()))
    }

    internal fun ocsData(json: String): Any = JSONObject(json).getJSONObject("ocs").get("data")

    internal fun parseShoppingLists(json: String): List<ShoppingList> {
        val a = ocsData(json) as JSONArray
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optInt("permission", 1) != 0 } // 0: shared with this user to view only
            .map { ShoppingList(it.getLong("id"), it.getString("title")) }
    }

    internal fun taskLists(a: Account): List<TaskList> {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">""" +
            """<d:prop><d:displayname/><d:resourcetype/><c:supported-calendar-component-set/></d:prop></d:propfind>"""
        val r = call("${a.server}/remote.php/dav/calendars/${enc(a.userId)}/", "PROPFIND", a, body, "application/xml; charset=utf-8", mapOf("Depth" to "1"))
        if (r.code != 207) error("PROPFIND ${r.code}")
        return parseTaskLists(r.body)
    }

    /** Calendar collections that hold to-dos (VTODO), from a CalDAV PROPFIND answer. */
    internal fun parseTaskLists(xml: String): List<TaskList> {
        val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = f.newDocumentBuilder().parse(xml.byteInputStream())
        val out = ArrayList<TaskList>()
        val responses = doc.getElementsByTagNameNS("DAV:", "response")
        for (i in 0 until responses.length) {
            val r = responses.item(i) as Element
            val href = r.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent?.trim() ?: continue
            val isCalendar = r.getElementsByTagNameNS("urn:ietf:params:xml:ns:caldav", "calendar").length > 0
            val comps = r.getElementsByTagNameNS("urn:ietf:params:xml:ns:caldav", "comp")
            val todo = (0 until comps.length).any { (comps.item(it) as Element).getAttribute("name") == "VTODO" }
            if (!isCalendar || !todo) continue
            val name = r.getElementsByTagNameNS("DAV:", "displayname").item(0)?.textContent?.trim()?.ifEmpty { null }
                ?: href.trimEnd('/').substringAfterLast('/')
            out += TaskList(href, name)
        }
        return out
    }

    // ---------- Adding ----------

    /** What happened to an item: added, or already there. */
    enum class Added { ADDED, ALREADY }

    /** One spoken line onto a shopping list: the server works out the quantity and the shop area. */
    fun addShopping(a: Account, listId: Long, text: String): Added {
        val url = "${a.server}$SHOPPING_API/lists/$listId/items"
        val via = mapOf("X-Shopping-List-Via" to "Commander")
        var r = call(url, "POST", a, JSONObject().put("text", text).toString(), headers = via)
        // Servers before 1.13 (October 2026) take only a name.
        if (r.code == 400) r = call(url, "POST", a, JSONObject().put("name", text).toString(), headers = via)
        check(r)
        return if (runCatching { (ocsData(r.body) as JSONObject).optString("outcome") }.getOrNull() == "unchanged") Added.ALREADY else Added.ADDED
    }

    /** A to-do on a CalDAV task list. */
    fun addTask(a: Account, listHref: String, summary: String, due: java.time.LocalDateTime? = null, timed: Boolean = false) {
        val uid = UUID.randomUUID().toString()
        val url = absolute(a, listHref).trimEnd('/') + "/$uid.ics"
        check(call(url, "PUT", a, vtodo(uid, summary, ZonedDateTime.now(ZoneOffset.UTC), due?.atZone(java.time.ZoneId.systemDefault()), timed), "text/calendar; charset=utf-8", mapOf("If-None-Match" to "*")))
    }

    /** A new note in Nextcloud Notes; the app names it after its first line when [title] is empty. */
    fun addNote(a: Account, title: String, content: String) {
        check(call("${a.server}/index.php/apps/notes/api/v1/notes", "POST", a, JSONObject().put("title", title).put("content", content).toString()))
    }

    /** Adds "- [item]" to the note called [title], or starts that note. */
    fun appendToNote(a: Account, title: String, item: String) {
        val r = call("${a.server}/index.php/apps/notes/api/v1/notes?exclude=content", "GET", a)
        check(r)
        val notes = JSONArray(r.body).let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } }
        val found = notes.firstOrNull { sameName(it.optString("title"), title) }
        if (found == null) { addNote(a, title, "- $item"); return }
        val id = found.getLong("id")
        val note = call("${a.server}/index.php/apps/notes/api/v1/notes/$id", "GET", a).also { check(it) }
        val content = JSONObject(note.body).optString("content").trimEnd()
        check(call("${a.server}/index.php/apps/notes/api/v1/notes/$id", "PUT", a, JSONObject().put("content", "$content\n- $item").toString()))
    }

    class Refused : Exception("refused")
    internal fun check(r: Response) {
        if (r.code == 401 || r.code == 403) throw Refused()
        if (r.code !in 200..299) error("HTTP ${r.code}")
    }

    internal fun absolute(a: Account, href: String) =
        if (href.startsWith("http")) href else URL(URL(a.server), href).toString()

    internal fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    // ---------- iCalendar ----------

    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    /** [due]: a day, or a day and time when [timed]. */
    internal fun vtodo(uid: String, summary: String, now: ZonedDateTime, due: ZonedDateTime? = null, timed: Boolean = false): String {
        val t = now.withZoneSameInstant(ZoneOffset.UTC).format(STAMP)
        return listOfNotNull(
            "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Commander//Voice assistant//EN", "BEGIN:VTODO",
            "UID:$uid", "DTSTAMP:$t", "CREATED:$t", "LAST-MODIFIED:$t", "SUMMARY:" + escape(summary),
            due?.let { if (timed) "DUE:" + it.withZoneSameInstant(ZoneOffset.UTC).format(STAMP) else "DUE;VALUE=DATE:" + it.format(DateTimeFormatter.BASIC_ISO_DATE).take(8) },
            "STATUS:NEEDS-ACTION",
            "END:VTODO", "END:VCALENDAR",
        ).joinToString("") { fold(it) + "\r\n" }
    }

    internal fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")

    /** Lines longer than 75 bytes continue on the next line after a space (RFC 5545). */
    internal fun fold(line: String): String {
        val out = StringBuilder(); var bytes = 0
        for (ch in line) {
            val n = ch.toString().toByteArray().size
            if (bytes + n > 75) { out.append("\r\n "); bytes = 1 }
            out.append(ch); bytes += n
        }
        return out.toString()
    }

    // ---------- Which list ----------

    /** Words that make a list a shopping list, in Commander's languages. */
    private val SHOPPING = Regex("shop|grocer|einkauf|lebensmittel|boodschap|inköp|handla|compra|mercado|spesa|course|supermar")
    /** And a to-do list. */
    private val TODO = Regex("to ?-?do|task|aufgab|erledig|todo|taken|tâche|faire|cose da fare|attivit|tarea|pendiente|tarefa|afazer|att göra|uppgift|göromål")

    enum class Kind { SHOPPING, TODO }
    fun kind(listName: String): Kind? = listName.lowercase().let { n ->
        when { SHOPPING.containsMatchIn(n) -> Kind.SHOPPING; TODO.containsMatchIn(n) -> Kind.TODO; else -> null }
    }

    /** "my Hardware list", "Liste Baumarkt", "lista de la ferretería" → the name alone, to compare with a list's title. */
    internal fun bare(name: String) = name.lowercase()
        .replace(Regex("\\b(?:my|the|mi|mia|mis|meine?|mijn|minha|min|ma|mon|la|le|il|el|de|del|della|die|der|het|a|o)\\b"), " ")
        .replace(Regex("(?:listan|listen|lijst|liste|lista|list)$|\\b(?:listan|listen|lijst|liste|lista|list)\\b"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun sameName(a: String, b: String): Boolean {
        val x = bare(a); val y = bare(b)
        return x.isNotEmpty() && (x == y || x.removeSuffix("s") == y.removeSuffix("s"))
    }
}
