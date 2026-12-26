package app.errand

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Where things are: the phone's own location (no Google location services needed), saved home and work
 * coordinates, and OpenStreetMap lookups for addresses and routes. Network calls block: call off the main thread.
 */
object Places {
    data class Spot(val lat: Double, val lon: Double, val name: String? = null)

    private fun sp(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

    fun hasLocation(context: Context, fine: Boolean = false) = context.checkSelfPermission(
        if (fine) Manifest.permission.ACCESS_FINE_LOCATION else Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    /** The newest known fix if it's under [maxAgeMs] old, otherwise a fresh one (waits up to [timeoutMs]). */
    fun current(context: Context, maxAgeMs: Long = 10 * 60_000L, timeoutMs: Long = 10_000L): Spot? {
        if (!hasLocation(context)) return null
        val lm = context.getSystemService(LocationManager::class.java)
        val last = try {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (_: SecurityException) { null }
        if (last != null && System.currentTimeMillis() - last.time < maxAgeMs) return Spot(last.latitude, last.longitude)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            ?: return last?.let { Spot(it.latitude, it.longitude) }
        val latch = CountDownLatch(1)
        var fresh: Location? = null
        val exec = Executors.newSingleThreadExecutor()
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(provider, null, exec) { fresh = it; latch.countDown() }
                latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            } else {
                // Android 10 calls all four of these, and crashes on any that isn't written out.
                val listener = object : LocationListener {
                    override fun onLocationChanged(l: Location) { fresh = l; latch.countDown() }
                    @Deprecated("Android 10 still calls it") override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) = Unit
                    override fun onProviderEnabled(p: String) = Unit
                    override fun onProviderDisabled(p: String) = latch.countDown()
                }
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                try { latch.await(timeoutMs, TimeUnit.MILLISECONDS) } finally { lm.removeUpdates(listener) }
            }
        } catch (_: SecurityException) {
        } finally { exec.shutdown() }
        return (fresh ?: last)?.let { Spot(it.latitude, it.longitude) }
    }

    // ---------- Saved places ----------

    private fun key(place: String) = "place_$place"

    /** "home" or "work" as coordinates: set from "use my current location", or looked up from the saved address. */
    fun saved(context: Context, place: String, allowLookup: Boolean): Spot? {
        val s = sp(context)
        s.getString(key(place), null)?.split(',')?.let { p ->
            val lat = p.getOrNull(0)?.toDoubleOrNull(); val lon = p.getOrNull(1)?.toDoubleOrNull()
            if (lat != null && lon != null) return Spot(lat, lon, place)
        }
        val address = s.getString(if (place == "home") Prefs.HOME_ADDRESS else Prefs.WORK_ADDRESS, "")!!.trim()
        if (address.isEmpty() || !allowLookup) return null
        // Cache the lookup, keyed by the address, so it's only done once.
        val cacheKey = "geocode_$place"
        s.getString(cacheKey, null)?.split('|')?.let { c ->
            if (c.size == 3 && c[0] == address) return Spot(c[1].toDouble(), c[2].toDouble(), place)
        }
        val found = geocode(address, null) ?: return null
        s.edit { putString(cacheKey, "$address|${found.lat}|${found.lon}") }
        return found.copy(name = place)
    }

    fun save(context: Context, place: String, spot: Spot, from: String = "here", label: String = "") = sp(context).edit {
        putString(key(place), "${spot.lat},${spot.lon}"); putString(key(place) + "_from", from); putString(key(place) + "_label", label)
    }
    fun clear(context: Context, place: String) = sp(context).edit { remove(key(place)); remove(key(place) + "_from"); remove(key(place) + "_label") }
    /** "here" (saved from the phone's location) or "address" (looked up from the typed address); null if not saved. */
    fun savedFrom(context: Context, place: String) = if (isSaved(context, place)) sp(context).getString(key(place) + "_from", "here") else null
    fun savedLabel(context: Context, place: String) = sp(context).getString(key(place) + "_label", "")!!

    /**
     * Looks up the typed home/work address now and saves where it is, so place reminders and journeys work (offline too).
     * Returns the map's name for what it found, or null if the address wasn't found. Blocks: call off the main thread.
     */
    fun lookUpAddress(context: Context, place: String): String? {
        val address = sp(context).getString(if (place == "home") Prefs.HOME_ADDRESS else Prefs.WORK_ADDRESS, "")!!.trim()
        if (address.isEmpty()) return null
        // OpenStreetMap's search is picky: try the address as typed, then without unit/suite numbers, then without a leading name.
        val noUnit = address.replace(Regex("(?i)\\b(?:suite|ste|unit|apt|apartment|floor|fl|room|rm|#)\\.?\\s*[\\w-]+,?"), "")
            .replace(Regex("\\s+,"), ",").replace(Regex("\\s+"), " ").trim().trim(',')
        val noName = noUnit.substringAfter(',', noUnit).trim()
        for (q in listOf(address, noUnit, noName).distinct().filter { it.isNotBlank() }) {
            val found = geocodeNamed(q) ?: continue
            save(context, place, found.first, "address", found.second)
            return found.second
        }
        return null
    }
    fun isSaved(context: Context, place: String) = sp(context).contains(key(place))

    // ---------- OpenStreetMap ----------

    /** Nominatim search returning the place and its full name ("Acme Ltd, 12 High Street, Springfield, …"). */
    private fun geocodeNamed(query: String): Pair<Spot, String>? {
        val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=${Uri.encode(query)}") ?: return null
        val r = runCatching { JSONArray(body).optJSONObject(0) }.getOrNull() ?: return null
        return Spot(r.getString("lat").toDouble(), r.getString("lon").toDouble(), r.optString("name").ifEmpty { null }) to r.optString("display_name")
    }

    /** Nominatim search, preferring results near [near]. */
    fun geocode(query: String, near: Spot?): Spot? {
        val bias = near?.let { "&viewbox=${it.lon - 0.7},${it.lat + 0.5},${it.lon + 0.7},${it.lat - 0.5}" } ?: ""
        val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=${Uri.encode(query)}$bias") ?: return null
        val r = JSONArray(body).optJSONObject(0) ?: return null
        return Spot(r.getString("lat").toDouble(), r.getString("lon").toDouble(), r.optString("name").ifEmpty { null })
    }

    /** A street address on the map. [exact] is false when only the street (or postcode) was found, not the building. */
    class Address(val spot: Spot, val label: String, val exact: Boolean)

    /**
     * Looks up an address, close to [near] first ("12 High Street" is in every town), then anywhere. [queries] are ways
     * of writing the same address; the first that finds the building wins. Blocking.
     */
    fun address(queries: List<String>, near: Spot?): Address? {
        var second: Address? = null
        var first = true
        for (q in queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()) for (local in listOf(true, false)) {
            if (local && near == null) continue
            if (!first) Thread.sleep(1100) // Nominatim asks for at most one request a second
            first = false
            val box = if (local) "&bounded=1&viewbox=${near!!.lon - 0.7},${near.lat + 0.5},${near.lon + 0.7},${near.lat - 0.5}" else ""
            val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=10&q=${Uri.encode(q)}$box") ?: continue
            val found = pickAddress(body, q, near) ?: continue
            if (found.exact) return found
            if (second == null) second = found
            break // the street is nearby: the same number in a street far away isn't what was meant
        }
        return second
    }

    /** The best match in Nominatim's answer to [query]: the building, nearest first, else the street. */
    internal fun pickAddress(body: String, query: String, near: Spot?): Address? {
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        val asked = Regex("^\\d+").find(query)?.value?.toLongOrNull()
        val all = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optInt("place_rank") >= 25 }.map { r ->
            val a = r.optJSONObject("address") ?: org.json.JSONObject()
            fun one(vararg keys: String) = keys.firstNotNullOfOrNull { k -> a.optString(k).ifEmpty { null } }
            val house = one("house_number")
            val spot = Spot(r.getString("lat").toDouble(), r.getString("lon").toDouble(), r.optString("name").ifEmpty { null })
            val street = one("road", "pedestrian", "footway", "residential", "square")
            val town = one("city", "town", "village", "hamlet", "municipality", "suburb")
            // Far away, the town alone could be anywhere: add the state or country.
            val region = if (near != null && distance(spot, near) > FAR_M) one("state", "country") else null
            val line = if (street == null) spot.name else if (house == null) street else houseLine(house, street, one("country_code"))
            val label = listOfNotNull(line ?: one("postcode"), town, region).distinct().joinToString(", ").ifEmpty { r.optString("display_name") }
            Address(spot, label, if (asked != null) numberMatches(asked, house) else r.optInt("place_rank") >= 30)
        }
        val exact = all.filter { it.exact }
        return (if (near != null) exact.minByOrNull { distance(it.spot, near) } else exact.firstOrNull()) ?: all.firstOrNull()
    }

    /** Ways to write a contact's address for the search, which is picky: without flat numbers, with only the town, and as saved. */
    internal fun waysToWrite(whole: String, street: String, city: String, postcode: String): List<String> {
        val plain = street.replace(Regex("(?i)(?:\\b(?:suite|ste|unit|apt|apartment|flat|floor|fl|room|rm)\\b|#)\\.?\\s*[\\w-]+,?"), "")
            .replace(Regex("\\s+"), " ").trim().trim(',').trim()
        fun join(vararg s: String) = s.filter { it.isNotBlank() }.joinToString(", ")
        return (if (plain.isEmpty() || (city.isBlank() && postcode.isBlank())) listOf(whole) else listOf(join(plain, city, postcode), join(plain, city.ifBlank { postcode }), whole))
            .filter { it.isNotBlank() }.distinct()
    }

    /** Beyond this, an address is checked with the user before it's used. */
    const val FAR_M = 150_000f

    /** The number goes after the street in most of Europe, and before it in English- and French-speaking countries. */
    private fun houseLine(house: String, street: String, country: String?) =
        if (country in setOf("de", "at", "ch", "nl", "be", "it", "es", "pt", "br", "se", "no", "dk", "fi", "pl", "cz")) "$street $house" else "$house $street"

    /** Whether the map's house number ("12", "12a", "10-14", "10;12") covers the one asked for. */
    internal fun numberMatches(asked: Long, house: String?): Boolean {
        val n = Regex("\\d+").findAll(house ?: return false).mapNotNull { it.value.toLongOrNull() }.toList()
        return asked in n || (n.size == 2 && '-' in house && n[0] < n[1] && asked in n[0]..n[1])
    }

    /** OpenStreetMap's own words for some everyday places. */
    private val synonyms = mapOf(
        "train station" to "railway station", "rail station" to "railway station", "gas station" to "fuel",
        "petrol station" to "fuel", "gas" to "fuel", "petrol" to "fuel", "chemist" to "pharmacy", "drugstore" to "pharmacy",
        "atm" to "atm", "cash machine" to "atm", "cashpoint" to "atm", "toilet" to "toilets", "bathroom" to "toilets",
        "coffee shop" to "cafe", "coffee" to "cafe", "grocery store" to "supermarket", "groceries" to "supermarket",
        "car park" to "parking", "parking lot" to "parking", "hospital" to "hospital", "doctor" to "doctors",
    )

    /** The closest match for a kind of place ("train station", "pharmacy") around [near], or null. */
    fun nearest(kind: String, near: Spot): Spot? {
        val q = kind.lowercase().trim().removeSuffix("s").let { k -> synonyms[k] ?: synonyms[kind.lowercase().trim()] ?: kind }
        for (span in listOf(0.08, 0.3)) {
            val box = "${near.lon - span * 1.5},${near.lat + span},${near.lon + span * 1.5},${near.lat - span}"
            val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=20&bounded=1&viewbox=$box&q=${Uri.encode(q)}") ?: return null
            val arr = JSONArray(body)
            val best = (0 until arr.length()).map { arr.getJSONObject(it) }
                .map { Spot(it.getString("lat").toDouble(), it.getString("lon").toDouble(), it.optString("name").ifEmpty { null }) }
                .minByOrNull { distance(it, near) }
            if (best != null) return best
            Thread.sleep(1100) // Nominatim asks for at most one request a second
        }
        return null
    }

    data class Route(val seconds: Double, val metres: Double)

    /** Road route from the FOSSGIS OSRM servers. [profile]: car, bike or foot. */
    fun route(from: Spot, to: Spot, profile: String): Route? {
        val body = Net.get("https://routing.openstreetmap.de/routed-$profile/route/v1/driving/" +
            "${from.lon},${from.lat};${to.lon},${to.lat}?overview=false") ?: return null
        val r = org.json.JSONObject(body).optJSONArray("routes")?.optJSONObject(0) ?: return null
        return Route(r.getDouble("duration"), r.getDouble("distance"))
    }

    /** The road route's shape (simplified), start to end; null if the router can't be reached. */
    fun routeLine(from: Spot, to: Spot, profile: String): List<Spot>? {
        val body = Net.get("https://routing.openstreetmap.de/routed-$profile/route/v1/driving/" +
            "${from.lon},${from.lat};${to.lon},${to.lat}?overview=simplified&geometries=geojson", readTimeoutMs = 8000) ?: return null
        val coords = org.json.JSONObject(body).optJSONArray("routes")?.optJSONObject(0)?.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
        return (0 until coords.length()).map { coords.getJSONArray(it) }.map { Spot(it.getDouble(1), it.getDouble(0), null) }
    }

    /** Metres from [p] to the nearest point of the line through [line] (flat-earth maths, fine at these distances). */
    fun distanceToLine(p: Spot, line: List<Spot>): Double {
        if (line.isEmpty()) return Double.MAX_VALUE
        val kx = 111_320.0 * Math.cos(Math.toRadians(p.lat)); val ky = 110_540.0
        fun x(s: Spot) = (s.lon - p.lon) * kx
        fun y(s: Spot) = (s.lat - p.lat) * ky
        if (line.size == 1) return Math.hypot(x(line[0]), y(line[0]))
        var best = Double.MAX_VALUE
        for (i in 0 until line.size - 1) {
            val ax = x(line[i]); val ay = y(line[i]); val bx = x(line[i + 1]); val by = y(line[i + 1])
            val dx = bx - ax; val dy = by - ay
            val len = dx * dx + dy * dy
            val t = if (len == 0.0) 0.0 else ((-ax) * dx + (-ay) * dy) / len
            val c = t.coerceIn(0.0, 1.0)
            best = minOf(best, Math.hypot(ax + c * dx, ay + c * dy))
        }
        return best
    }

    /** Metres between [a] and [b] along the earth's surface (haversine: within a fraction of a percent of Android's
     *  own sum, and it works in plain JVM tests). */
    fun distance(a: Spot, b: Spot): Float {
        val r = 6_371_008.8
        val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(a.lat)) * Math.cos(Math.toRadians(b.lat)) * Math.sin(dLon / 2).let { it * it }
        return (2 * r * Math.asin(Math.sqrt(h).coerceAtMost(1.0))).toFloat()
    }
}
