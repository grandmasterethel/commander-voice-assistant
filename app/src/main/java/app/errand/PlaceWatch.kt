package app.errand

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Reminders that repeat until dismissed:
 *  - near: every time you're at a place, a chain ("CVS") or a kind of shop ("supermarket"), found with
 *    OpenStreetMap's search. The nearest matches around you are watched with Android's proximity alerts; leaving that
 *    area looks them up again where you are.
 *  - approach: every time you come within a travel time of a place ("an hour from home"), checked every 10-60 min.
 * Both use the phone's own location (no Google location services), which Android updates only a few times an hour in
 * the background, so a reminder can come a few minutes late. Network lookups block: call off the main thread.
 */
object PlaceWatch {
    private const val KEY = "place_watch"
    private const val CHANNEL = "place_reminders"
    private const val ACTION_NEAR = "app.errand.PLACE_NEAR"
    private const val ACTION_AREA = "app.errand.PLACE_AREA"
    private const val ACTION_DONE = "app.errand.PLACE_DONE"
    private const val ACTION_CHECK = "app.errand.PLACE_CHECK"
    private const val MAX_POINTS = 15
    private const val SEARCH_M = 15_000
    private const val POINT_RADIUS_M = 150f
    private const val REPEAT_GAP_MS = 45 * 60_000L

    // ---------- Storage ----------

    private fun sp(c: Context) = PreferenceManager.getDefaultSharedPreferences(c)
    @Synchronized fun all(c: Context): List<JSONObject> =
        runCatching { JSONArray(sp(c).getString(KEY, "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    @Synchronized private fun saveAll(c: Context, list: List<JSONObject>) = sp(c).edit { putString(KEY, JSONArray(list).toString()) }
    private fun update(c: Context, id: Int, change: (JSONObject) -> Unit) =
        saveAll(c, all(c).onEach { if (it.getInt("id") == id) change(it) })

    /** Words for the settings list: "at a supermarket: buy eggs". */
    fun describe(o: JSONObject) = (if (o.getString("type") == "near") "at ${o.getString("label")}" else
        "${Spoken.duration(o.getInt("seconds"))} from ${o.getString("label")}") + ": " + o.getString("text")

    // ---------- Finding places ----------

    /** Kinds of place, and the words OpenStreetMap's search (Nominatim) knows them by. */
    private val KINDS = mapOf(
        "supermarket" to "supermarket", "grocery store" to "supermarket", "grocery" to "supermarket", "groceries" to "supermarket",
        "food store" to "supermarket", "pharmacy" to "pharmacy", "chemist" to "pharmacy", "drugstore" to "pharmacy", "drug store" to "pharmacy",
        "gas station" to "fuel", "petrol station" to "fuel", "post office" to "post office", "bank" to "bank", "atm" to "atm",
        "cash machine" to "atm", "library" to "library", "bakery" to "bakery", "hardware store" to "hardware store",
        "pet store" to "pet shop", "pet shop" to "pet shop", "bookshop" to "bookshop", "bookstore" to "bookshop", "book store" to "bookshop",
        "coffee shop" to "cafe", "cafe" to "cafe", "liquor store" to "alcohol shop", "off licence" to "alcohol shop", "butcher" to "butcher",
        "garden centre" to "garden centre", "garden center" to "garden centre", "dry cleaner" to "dry cleaning", "hospital" to "hospital",
        "gym" to "fitness centre", "train station" to "railway station", "station" to "railway station", "convenience store" to "convenience store",
        "corner shop" to "convenience store", "shopping mall" to "mall", "mall" to "mall", "department store" to "department store", "florist" to "florist",
    )

    class Found(val mode: String, val value: String, val label: String, val points: List<Places.Spot>)

    /** What [place] means near [here]: a kind of place, a chain or brand, or one named place. Null if nothing was found. */
    fun find(place: String, here: Places.Spot): Found? {
        val key = place.lowercase().trim().let { k -> if (k in KINDS) k else k.removeSuffix("s").takeIf { it in KINDS } ?: k }
        KINDS[key]?.let { q ->
            val pts = search(q, here)
            return if (pts.isEmpty()) null else Found("kind", key, "a $key", pts)
        }
        // A chain or brand ("cvs" → every CVS Pharmacy around), or one place that happens to be nearby.
        val pts = search(place.trim(), here)
        if (pts.isNotEmpty()) return Found("name", place.trim(), pts.first().name ?: place.trim(), pts)
        // One particular place further away, looked up by name or address.
        val spot = Places.geocode(place, here)?.takeIf { Places.distance(it, here) < 150_000 } ?: return null
        return Found("point", "${spot.lat},${spot.lon}", spot.name ?: place.trim(), listOf(spot))
    }

    /** A reminder's place near a route: the reminder, where the place is, and how far it is from the route. */
    class OnTheWay(val reminder: JSONObject, val spot: Places.Spot, val offRoute: Double)

    /**
     * The "near" reminder whose place is closest to [line] (a route), within [maxOff] metres of it and not at either
     * end (arriving there sets the reminder off anyway). Looks along the route with OpenStreetMap's search as well as
     * at the places already watched. Blocking.
     */
    fun onTheWay(c: Context, line: List<Places.Spot>, maxOff: Double): OnTheWay? = onTheWay(stops(c), line, maxOff)

    /** Reminders that a journey could stop for: the repeating "near" ones, and one-off ones at an address. */
    fun stops(c: Context): List<JSONObject> = all(c).filter { it.optString("type") == "near" } + Reminders.addresses(c)

    /** [onTheWay] over the given reminders, with [search] for the places along the route (separate for tests). */
    internal fun onTheWay(
        reminders: List<JSONObject>, line: List<Places.Spot>, maxOff: Double,
        search: (String, List<Places.Spot>) -> List<Places.Spot> = ::searchAlong,
    ): OnTheWay? {
        if (line.size < 2) return null
        val start = line.first(); val end = line.last()
        var best: OnTheWay? = null
        for (o in reminders.filter { it.getString("type") == "near" }.take(4)) {
            val candidates = ArrayList<Places.Spot>()
            o.optJSONArray("points")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { p -> candidates += Places.Spot(p.getDouble(0), p.getDouble(1), null) } }
            val query = when (o.optString("mode")) { "kind" -> KINDS[o.getString("value")]; "name" -> o.getString("value"); else -> null }
            if (query != null) candidates += search(query, line)
            for (s in candidates) {
                if (Places.distance(s, start) < 400 || Places.distance(s, end) < 400) continue
                val off = Places.distanceToLine(s, line)
                if (off <= maxOff && (best == null || off < best.offRoute)) best = OnTheWay(o, s, off)
            }
        }
        return best
    }

    /** Matches for [query] in the box around a route (skipped for very long routes, where the box is too big to search). */
    private fun searchAlong(query: String, line: List<Places.Spot>): List<Places.Spot> {
        val pad = 0.01
        val minLat = line.minOf { it.lat } - pad; val maxLat = line.maxOf { it.lat } + pad
        val minLon = line.minOf { it.lon } - pad; val maxLon = line.maxOf { it.lon } + pad
        if (maxLat - minLat > 1.5 || maxLon - minLon > 1.5) return emptyList()
        val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=50&bounded=1&viewbox=$minLon,$maxLat,$maxLon,$minLat&q=${java.net.URLEncoder.encode(query, "UTF-8")}")
            ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Places.Spot(it.getString("lat").toDouble(), it.getString("lon").toDouble(), it.optString("name").ifEmpty { null }) }
    }

    /** Matches for [query] within about [SEARCH_M] of [here], nearest first. */
    private fun search(query: String, here: Places.Spot): List<Places.Spot> {
        val dLat = SEARCH_M / 111_000.0
        val dLon = dLat / Math.cos(Math.toRadians(here.lat)).coerceAtLeast(0.2)
        val box = "${here.lon - dLon},${here.lat + dLat},${here.lon + dLon},${here.lat - dLat}"
        val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=40&bounded=1&viewbox=$box&q=${java.net.URLEncoder.encode(query, "UTF-8")}")
            ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Places.Spot(it.getString("lat").toDouble(), it.getString("lon").toDouble(), it.optString("name").ifEmpty { null }) }
            .filter { Places.distance(it, here) <= SEARCH_M * 1.1 }
            .sortedBy { Places.distance(it, here) }.distinctBy { "%.4f,%.4f".format(it.lat, it.lon) }.take(MAX_POINTS)
    }

    // ---------- Adding and removing ----------

    private fun newId(c: Context): Int {
        val used = all(c).map { it.getInt("id") }.toSet()
        while (true) Random.nextInt(1, 20_000).let { if (it !in used) return it }
    }

    fun addNear(c: Context, text: String, found: Found, here: Places.Spot): JSONObject {
        val o = JSONObject().put("id", newId(c)).put("type", "near").put("text", text).put("label", found.label)
            .put("mode", found.mode).put("value", found.value).put("lastFired", 0L)
        setPoints(o, found.points, here)
        saveAll(c, all(c) + o)
        armNear(c, o)
        return o
    }

    fun addApproach(c: Context, text: String, label: String, target: Places.Spot, seconds: Int, near: Boolean): JSONObject {
        val o = JSONObject().put("id", newId(c)).put("type", "approach").put("text", text).put("label", label)
            .put("lat", target.lat).put("lon", target.lon).put("seconds", seconds).put("near", near)
        saveAll(c, all(c) + o)
        scheduleCheck(c, 10 * 60_000L)
        return o
    }

    fun rename(c: Context, id: Int, text: String) = update(c, id) { it.put("text", text) }

    fun remove(c: Context, id: Int) {
        all(c).firstOrNull { it.getInt("id") == id }?.let { disarm(c, it) }
        saveAll(c, all(c).filter { it.getInt("id") != id })
        c.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
    }

    private fun setPoints(o: JSONObject, points: List<Places.Spot>, here: Places.Spot) {
        o.put("points", JSONArray(points.map { JSONArray().put(it.lat).put(it.lon) }))
        // The watched area: leaving it means the nearest matches have changed, so look again.
        val reach = points.maxOfOrNull { Places.distance(it, here) } ?: 0f
        o.put("centerLat", here.lat).put("centerLon", here.lon).put("area", maxOf(3_000f, minOf(reach, SEARCH_M.toFloat())).toDouble())
    }

    // ---------- Proximity alerts ----------

    private fun lm(c: Context) = c.getSystemService(LocationManager::class.java)
    private fun pending(c: Context, action: String, code: Int, id: Int, idx: Int = 0) = PendingIntent.getBroadcast(c, code,
        Intent(c, PlaceWatchReceiver::class.java).setAction(action).putExtra("id", id).putExtra("idx", idx),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE) // mutable: the system adds whether you entered or left

    private fun armNear(c: Context, o: JSONObject) {
        val id = o.getInt("id")
        val pts = o.getJSONArray("points")
        try {
            for (i in 0 until pts.length()) {
                val p = pts.getJSONArray(i)
                lm(c).addProximityAlert(p.getDouble(0), p.getDouble(1), POINT_RADIUS_M, -1, pending(c, ACTION_NEAR, 100_000 + id * 20 + i, id, i))
            }
            if (o.getString("mode") != "point")
                lm(c).addProximityAlert(o.getDouble("centerLat"), o.getDouble("centerLon"), o.getDouble("area").toFloat(), -1,
                    pending(c, ACTION_AREA, 100_000 + id * 20 + 19, id))
        } catch (e: SecurityException) { Log.w("Errand", "place reminder: no location permission") }
    }

    private fun disarm(c: Context, o: JSONObject) {
        val id = o.getInt("id")
        if (o.getString("type") == "near") {
            for (i in 0 until 20) runCatching { lm(c).removeProximityAlert(pending(c, if (i == 19) ACTION_AREA else ACTION_NEAR, 100_000 + id * 20 + i, id, i)) }
        }
    }

    /** After a reboot or an app update, proximity alerts and alarms are gone; set them again. */
    fun rearm(c: Context) {
        all(c).forEach { if (it.getString("type") == "near") armNear(c, it) }
        if (all(c).any { it.getString("type") == "approach" }) scheduleCheck(c, 5 * 60_000L)
    }

    // ---------- Firing ----------

    private fun notificationId(id: Int) = 300_000 + id

    private fun notify(c: Context, o: JSONObject, title: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.place_watc_place_reminders), NotificationManager.IMPORTANCE_HIGH))
        val id = o.getInt("id")
        val done = PendingIntent.getBroadcast(c, 200_000 + id,
            Intent(c, PlaceWatchReceiver::class.java).setAction(ACTION_DONE).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = o.getString("text")
        runCatching {
            nm.notify(notificationId(id), Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(tr(R.string.place_watc_tap_done_to_stop_this_reminder, text)))
                .setCategory(Notification.CATEGORY_REMINDER)
                .addAction(Notification.Action.Builder(null, "Done", done).build())
                .build())
        }
    }

    internal fun onNear(c: Context, id: Int, entering: Boolean) {
        if (!entering) return
        val o = all(c).firstOrNull { it.getInt("id") == id } ?: return
        val now = System.currentTimeMillis()
        if (now - o.optLong("lastFired") < REPEAT_GAP_MS) return // still there, or back within the hour
        update(c, id) { it.put("lastFired", now) }
        Log.i("Errand", "place reminder: at ${o.getString("label")}")
        notify(c, o, tr(R.string.place_watc_you_re_at, o.getString("label")))
    }

    /** Left the watched area: look up the nearest matches around where you are now. */
    internal fun onLeftArea(c: Context, id: Int) {
        val o = all(c).firstOrNull { it.getInt("id") == id } ?: return
        val here = Places.current(c, maxAgeMs = 5 * 60_000L, timeoutMs = 20_000L) ?: return
        val found = find(o.getString("value"), here)?.takeIf { it.mode == o.getString("mode") } ?: return
        disarm(c, o)
        setPoints(o, found.points, here)
        saveAll(c, all(c).map { if (it.getInt("id") == id) o else it })
        armNear(c, o)
        Log.i("Errand", "place reminder: watching ${found.points.size} near the new area")
    }

    // ---------- Travel time ----------

    private fun scheduleCheck(c: Context, inMs: Long) {
        val pi = PendingIntent.getBroadcast(c, 199_999, Intent(c, PlaceWatchReceiver::class.java).setAction(ACTION_CHECK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + inMs, pi)
    }

    /** Travel time in seconds from [from] to [to]: a road route when online, else a rough estimate from the distance. */
    fun travelSeconds(c: Context, from: Places.Spot, to: Places.Spot): Double {
        val d = Places.distance(from, to).toDouble()
        val online = !BuildConfig.OFFLINE && Prefs(c).onlineLookups
        if (online && d < 500_000) Places.route(from, to, "car")?.let { return it.seconds }
        return d * 1.3 / (if (d > 20_000) 22.0 else 11.0) // ~80 km/h on longer trips, ~40 km/h in town
    }

    /** Checks every travel-time reminder, fires the ones you've come within range of, and schedules the next check. */
    internal fun check(c: Context) {
        val list = all(c).filter { it.getString("type") == "approach" }
        if (list.isEmpty()) return
        val here = Places.current(c, maxAgeMs = 5 * 60_000L, timeoutMs = 20_000L)
        var next = 30 * 60_000L
        if (here != null) for (o in list) {
            val target = Places.Spot(o.getDouble("lat"), o.getDouble("lon"))
            val limit = o.getInt("seconds").toDouble()
            // Straight-line distance at motorway speed is a lower bound on travel time: skip the route lookup when far off.
            val lowerBound = Places.distance(here, target) / 33.0
            val secs = if (lowerBound > limit * 1.5) lowerBound else travelSeconds(c, here, target)
            val near = o.optBoolean("near")
            when {
                !near && secs <= limit -> {
                    update(c, o.getInt("id")) { it.put("near", true) }
                    Log.i("Errand", "place reminder: within ${o.getInt("seconds")} s of ${o.getString("label")}")
                    notify(c, o, tr(R.string.place_watc_about_from, Spoken.duration(o.getInt("seconds")), o.getString("label")))
                }
                // Well outside again (with some slack, so it doesn't flicker): ready for the next trip.
                near && secs > limit * 1.3 + 300 -> update(c, o.getInt("id")) { it.put("near", false) }
            }
            if (!near && secs > limit) next = minOf(next, ((secs - limit) * 1000 / 2).toLong())
        }
        scheduleCheck(c, next.coerceIn(10 * 60_000L, 60 * 60_000L))
    }

    internal fun handle(c: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        when (intent.action) {
            ACTION_NEAR -> if (intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING))
                onNear(c, id, intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false))
            ACTION_AREA -> if (!intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, true)) onLeftArea(c, id)
            ACTION_DONE -> remove(c, id)
            ACTION_CHECK -> check(c)
        }
    }
}

class PlaceWatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        thread { try { PlaceWatch.handle(app, intent) } finally { pending.finish() } }
    }
}
