package app.errand

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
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
            lm.getCurrentLocation(provider, null, exec) { fresh = it; latch.countDown() }
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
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

    fun save(context: Context, place: String, spot: Spot) = sp(context).edit { putString(key(place), "${spot.lat},${spot.lon}") }
    fun clear(context: Context, place: String) = sp(context).edit { remove(key(place)) }
    fun isSaved(context: Context, place: String) = sp(context).contains(key(place))

    // ---------- OpenStreetMap ----------

    /** Nominatim search, preferring results near [near]. */
    fun geocode(query: String, near: Spot?): Spot? {
        val bias = near?.let { "&viewbox=${it.lon - 0.7},${it.lat + 0.5},${it.lon + 0.7},${it.lat - 0.5}" } ?: ""
        val body = Net.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=${Uri.encode(query)}$bias") ?: return null
        val r = JSONArray(body).optJSONObject(0) ?: return null
        return Spot(r.getString("lat").toDouble(), r.getString("lon").toDouble(), r.optString("name").ifEmpty { null })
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

    fun distance(a: Spot, b: Spot): Float {
        val out = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, out)
        return out[0]
    }
}
