package app.errand.command

import java.time.ZoneId

/** Finds a time zone for a spoken place ("london england", "tokyo", "california", "eastern time"), without the internet. */
object TimeZones {
    /** Countries, regions and zone names that aren't a city in the tz database. */
    private val names = mapOf(
        "england" to "Europe/London", "britain" to "Europe/London", "great britain" to "Europe/London",
        "uk" to "Europe/London", "the uk" to "Europe/London", "united kingdom" to "Europe/London", "the united kingdom" to "Europe/London",
        "scotland" to "Europe/London", "wales" to "Europe/London", "northern ireland" to "Europe/London",
        "ireland" to "Europe/Dublin", "france" to "Europe/Paris", "germany" to "Europe/Berlin", "spain" to "Europe/Madrid",
        "italy" to "Europe/Rome", "portugal" to "Europe/Lisbon", "netherlands" to "Europe/Amsterdam", "the netherlands" to "Europe/Amsterdam",
        "holland" to "Europe/Amsterdam", "belgium" to "Europe/Brussels", "switzerland" to "Europe/Zurich", "austria" to "Europe/Vienna",
        "sweden" to "Europe/Stockholm", "norway" to "Europe/Oslo", "denmark" to "Europe/Copenhagen", "finland" to "Europe/Helsinki",
        "poland" to "Europe/Warsaw", "greece" to "Europe/Athens", "turkey" to "Europe/Istanbul", "russia" to "Europe/Moscow",
        "ukraine" to "Europe/Kyiv", "czech republic" to "Europe/Prague", "czechia" to "Europe/Prague", "hungary" to "Europe/Budapest",
        "iceland" to "Atlantic/Reykjavik", "israel" to "Asia/Jerusalem", "egypt" to "Africa/Cairo", "south africa" to "Africa/Johannesburg",
        "nigeria" to "Africa/Lagos", "kenya" to "Africa/Nairobi", "india" to "Asia/Kolkata", "pakistan" to "Asia/Karachi",
        "china" to "Asia/Shanghai", "beijing" to "Asia/Shanghai", "japan" to "Asia/Tokyo", "korea" to "Asia/Seoul", "south korea" to "Asia/Seoul",
        "thailand" to "Asia/Bangkok", "vietnam" to "Asia/Ho_Chi_Minh", "philippines" to "Asia/Manila", "the philippines" to "Asia/Manila",
        "indonesia" to "Asia/Jakarta", "malaysia" to "Asia/Kuala_Lumpur", "uae" to "Asia/Dubai", "united arab emirates" to "Asia/Dubai",
        "saudi arabia" to "Asia/Riyadh", "new zealand" to "Pacific/Auckland", "australia" to "Australia/Sydney",
        "mexico" to "America/Mexico_City", "brazil" to "America/Sao_Paulo", "argentina" to "America/Argentina/Buenos_Aires",
        "buenos aires" to "America/Argentina/Buenos_Aires", "colombia" to "America/Bogota", "peru" to "America/Lima", "chile" to "America/Santiago",
        "hawaii" to "Pacific/Honolulu", "alaska" to "America/Anchorage",
        // US and Canadian time zones and states.
        "eastern" to "America/New_York", "eastern time" to "America/New_York", "est" to "America/New_York", "edt" to "America/New_York",
        "central" to "America/Chicago", "central time" to "America/Chicago", "cst" to "America/Chicago", "cdt" to "America/Chicago",
        "mountain" to "America/Denver", "mountain time" to "America/Denver", "mst" to "America/Denver", "mdt" to "America/Denver",
        "pacific" to "America/Los_Angeles", "pacific time" to "America/Los_Angeles", "pst" to "America/Los_Angeles", "pdt" to "America/Los_Angeles",
        "california" to "America/Los_Angeles", "washington state" to "America/Los_Angeles", "oregon" to "America/Los_Angeles", "nevada" to "America/Los_Angeles",
        "san francisco" to "America/Los_Angeles", "seattle" to "America/Los_Angeles", "las vegas" to "America/Los_Angeles",
        "arizona" to "America/Phoenix", "colorado" to "America/Denver", "utah" to "America/Denver",
        "texas" to "America/Chicago", "illinois" to "America/Chicago", "dallas" to "America/Chicago", "houston" to "America/Chicago",
        "new york" to "America/New_York", "new york city" to "America/New_York", "nyc" to "America/New_York", "florida" to "America/New_York",
        "miami" to "America/New_York", "boston" to "America/New_York", "washington dc" to "America/New_York", "washington d c" to "America/New_York",
        "atlanta" to "America/New_York", "philadelphia" to "America/New_York", "ontario" to "America/Toronto",
        "quebec" to "America/Toronto", "montreal" to "America/Toronto", "british columbia" to "America/Vancouver",
        "alberta" to "America/Edmonton", "calgary" to "America/Edmonton", "newfoundland" to "America/St_Johns",
        "east coast" to "America/New_York", "the east coast" to "America/New_York", "west coast" to "America/Los_Angeles", "the west coast" to "America/Los_Angeles",
        "gmt" to "GMT", "greenwich mean time" to "GMT", "utc" to "UTC", "zulu" to "UTC",
    )

    /** tz database cities ("New_York" → "new york"), the last part of each zone id. */
    private val cities: Map<String, String> by lazy {
        ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
            .sorted() // stable choice when two zones share a city name
            .associateBy { it.substringAfterLast('/').replace('_', ' ').lowercase() }
    }

    private fun clean(s: String) = s.lowercase().replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("the ").removeSuffix(" time zone").removeSuffix(" timezone").trim()

    /** "london england" → Europe/London; tries the whole name, then fewer words from the front ("london"), then from the back ("england"). */
    fun zoneFor(place: String): ZoneId? {
        val words = clean(place).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val tries = buildList {
            add(words.joinToString(" "))
            for (n in words.size - 1 downTo 1) add(words.take(n).joinToString(" "))
            for (n in words.size - 1 downTo 1) add(words.takeLast(n).joinToString(" "))
        }
        for (t in tries) {
            (names[t] ?: cities[t])?.let { return runCatching { ZoneId.of(it) }.getOrNull() }
        }
        return null
    }

    /** "London England" → "London, England": what to call the place in the answer. */
    fun spoken(place: String) = clean(place).split(' ').joinToString(" ") { w ->
        if (w in setOf("uk", "usa", "us", "uae", "nyc", "gmt", "utc", "est", "pst", "cst", "mst")) w.uppercase() else w.replaceFirstChar { it.uppercase() }
    }
}
