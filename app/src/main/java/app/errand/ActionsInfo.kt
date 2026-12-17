package app.errand

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.location.LocationManager
import androidx.preference.PreferenceManager
import android.net.Uri
import android.os.BatteryManager
import app.errand.CommandExecutor.Outcome
import app.errand.command.Calc
import app.errand.command.Command
import app.errand.command.WeatherQuestion
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

internal fun CommandExecutor.tellTime(place: String? = null): Outcome {
    if (place == null) return Outcome("It's ${timeText(LocalDateTime.now())}.", kind = Kind.ANSWER)
    val name = app.errand.command.TimeZones.spoken(place)
    fun answer(zone: java.time.ZoneId, label: String): Outcome {
        val there = java.time.ZonedDateTime.now(zone)
        val day = when (java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), there.toLocalDate())) {
            1L -> " tomorrow"; -1L -> " yesterday"; else -> ""
        }
        return Outcome("In $label it's ${timeText(there.toLocalDateTime())}$day.", kind = Kind.ANSWER)
    }
    app.errand.command.TimeZones.zoneFor(place)?.let { return answer(it, name) }
    if (!prefs.onlineLookups) return Outcome("I don't know the time zone for $name.", kind = Kind.FAILED)
    return background {
        val body = Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name=${Uri.encode(place)}")
        val r = body?.let { runCatching { JSONObject(it).optJSONArray("results")?.optJSONObject(0) }.getOrNull() }
        val zone = r?.optString("timezone")?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
        if (zone == null) Outcome("I don't know the time zone for $name.", kind = Kind.FAILED)
        else answer(zone, r.optString("name").ifEmpty { name })
    }
}

internal fun CommandExecutor.tellDate(c: Command.TellDate = Command.TellDate()): Outcome {
    val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
    if (c.place != null) {
        val zone = app.errand.command.TimeZones.zoneFor(c.place)
            ?: return Outcome("I don't know the time zone for ${app.errand.command.TimeZones.spoken(c.place)}.", kind = Kind.FAILED)
        val there = java.time.ZonedDateTime.now(zone).toLocalDate()
        return Outcome("In ${app.errand.command.TimeZones.spoken(c.place)} it's ${there.format(full)}.", kind = Kind.ANSWER)
    }
    val d = c.date ?: return Outcome("Today is ${LocalDate.now().format(full)}.", kind = Kind.ANSWER)
    val label = when (d) {
        LocalDate.now().plusDays(1) -> "Tomorrow is"
        LocalDate.now().minusDays(1) -> "Yesterday was"
        else -> if (d.isBefore(LocalDate.now())) "That was" else "That's"
    }
    return Outcome("$label ${d.format(full)}.", kind = Kind.ANSWER)
}

internal fun CommandExecutor.battery(other: String? = null): Outcome {
    val bm = context.getSystemService(BatteryManager::class.java)
    val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val status = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = bm.isCharging || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val left = if (charging) runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L) else -1L
    val tail = when {
        charging && left > 0 -> ", charging. Full in about ${app.errand.command.Durations.describe(((left / 60000) * 60).toInt().coerceAtLeast(60))}"
        charging -> ", charging"
        else -> ""
    }
    if (other != null) return Outcome("I can only check this phone's battery, not your $other. The phone is at $pct percent$tail.", kind = Kind.ANSWER)
    return Outcome("Battery is at $pct percent$tail.", kind = Kind.ANSWER)
}

internal fun CommandExecutor.calculate(c: Command.Calculate): Outcome {
    val v = runCatching { Calc.eval(c.expression) }.getOrNull() ?: return Outcome("I couldn't work that out.", kind = Kind.FAILED)
    val shown = c.expression.replace("%of", "% of").replace("sqrt", "√").replace("*", "×").replace("/", "÷").replace(Regex("\\s+"), " ")
    return Outcome("$shown = ${Calc.format(v)}", kind = Kind.ANSWER)
}

// ---------- Search ----------

private val engines = mapOf(
    "google" to "https://www.google.com/search?q=",
    "duckduckgo" to "https://duckduckgo.com/?q=",
    "bing" to "https://www.bing.com/search?q=",
    "brave" to "https://search.brave.com/search?q=",
    "startpage" to "https://www.startpage.com/do/search?q=",
    "ecosia" to "https://www.ecosia.org/search?q=",
)

internal fun CommandExecutor.openUrl(url: String): Outcome {
    start(preferring(prefs.browserApp, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)))
    return Outcome("Opening ${Uri.parse(url).host?.removePrefix("www.") ?: url}.", speak = false, closeNow = true)
}

internal fun CommandExecutor.webSearch(query: String): Outcome {
    val engine = prefs.searchEngine
    if (engine == "google" && prefs.browserApp.isEmpty() && !prefs.privacy.noGoogle) {
        val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        if (i.resolveActivity(context.packageManager) != null) {
            start(i); return Outcome("Searching for $query.", speak = false, closeNow = true)
        }
    }
    openUrl((engines[engine] ?: engines.getValue("google")) + Uri.encode(query))
    return Outcome("Searching for $query.", speak = false, closeNow = true)
}

internal fun CommandExecutor.imageSearch(query: String): Outcome {
    val url = when (prefs.searchEngine) {
        "duckduckgo" -> "https://duckduckgo.com/?ia=images&iax=images&q="
        "bing" -> "https://www.bing.com/images/search?q="
        "brave" -> "https://search.brave.com/images?q="
        else -> "https://www.google.com/search?tbm=isch&q="
    } + Uri.encode(query)
    openUrl(url)
    return Outcome("Here are pictures of $query.", speak = false, closeNow = true)
}

// ---------- Dictionary ----------

internal fun CommandExecutor.define(c: Command.Define): Outcome {
    val fallback = { webSearch(if (c.synonyms) "synonyms for ${c.word}" else "define ${c.word}") }
    if (prefs.privacy.offline) return Outcome("Looking up words needs the internet, and Commander is in offline mode.", kind = Kind.FAILED)
    if (!prefs.onlineLookups) return fallback()
    return background {
        val body = Net.get("https://api.dictionaryapi.dev/api/v2/entries/en/${Uri.encode(c.word)}") ?: return@background fallback()
        val entry = JSONArray(body).getJSONObject(0)
        val meanings = entry.getJSONArray("meanings")
        if (c.synonyms) {
            val syn = linkedSetOf<String>()
            for (i in 0 until meanings.length()) {
                val m = meanings.getJSONObject(i)
                m.optJSONArray("synonyms")?.let { a -> for (j in 0 until a.length()) syn += a.getString(j) }
                val defs = m.getJSONArray("definitions")
                for (j in 0 until defs.length()) defs.getJSONObject(j).optJSONArray("synonyms")?.let { a -> for (k in 0 until a.length()) syn += a.getString(k) }
            }
            if (syn.isEmpty()) return@background fallback()
            Outcome("Synonyms for ${c.word}: ${syn.take(6).joinToString(", ")}.", kind = Kind.ANSWER)
        } else {
            val m = meanings.getJSONObject(0)
            val def = m.getJSONArray("definitions").getJSONObject(0).getString("definition")
            Outcome("${entry.optString("word", c.word).replaceFirstChar(Char::uppercase)}, ${m.optString("partOfSpeech")}: $def", kind = Kind.ANSWER)
        }
    }
}

// ---------- Weather (Open-Meteo, no account needed) ----------

private fun wmo(code: Int) = when (code) {
    0 -> "clear"; 1 -> "mostly clear"; 2 -> "partly cloudy"; 3 -> "overcast"
    45, 48 -> "foggy"; 51, 53, 55 -> "drizzly"; 56, 57 -> "freezing drizzle"
    61 -> "light rain"; 63 -> "rain"; 65 -> "heavy rain"; 66, 67 -> "freezing rain"
    71 -> "light snow"; 73 -> "snow"; 75 -> "heavy snow"; 77 -> "snow grains"
    80, 81 -> "rain showers"; 82 -> "heavy showers"; 85, 86 -> "snow showers"
    95 -> "thunderstorms"; 96, 99 -> "thunderstorms with hail"; else -> "mixed conditions"
}

private data class Place(val lat: Double, val lon: Double, val name: String?)

/** Where the phone is, or else the saved home location (devices with no location source, such as a smart display). */
private fun CommandExecutor.here(): Place? {
    val loc = if (!has(Manifest.permission.ACCESS_COARSE_LOCATION)) null else try {
        val lm = context.getSystemService(LocationManager::class.java)
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: SecurityException) { null }
    if (loc != null) return Place(loc.latitude, loc.longitude, null)
    return Places.saved(context, "home", allowLookup = prefs.onlineLookups)?.let { Place(it.lat, it.lon, null) }
}

private fun CommandExecutor.hasSavedHome() =
    PreferenceManager.getDefaultSharedPreferences(context).let { it.getString(Prefs.HOME_ADDRESS, "")!!.isNotBlank() || it.contains("place_home") }

private fun geocode(name: String): Place? {
    val body = Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name=${Uri.encode(name)}") ?: return null
    val r = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
    return Place(r.getDouble("latitude"), r.getDouble("longitude"), r.optString("name", name))
}

internal fun CommandExecutor.weather(c: Command.Weather): Outcome {
    val day = when (c.dayOffset) { 0 -> "today"; 1 -> "tomorrow"; else -> dayText(LocalDate.now().plusDays(c.dayOffset.toLong())).removePrefix("on ") }
    val fallback = { webSearch(listOfNotNull("weather", c.place, day.takeIf { c.dayOffset > 0 }).joinToString(" ")) }
    if (prefs.privacy.offline) return Outcome("Weather needs the internet, and Commander is in offline mode.", kind = Kind.FAILED)
    if (c.dayOffset < 0) return Outcome("I can only tell you the forecast, not past weather.", kind = Kind.FAILED)
    if (!prefs.onlineLookups) return fallback()
    if (c.place == null && !has(Manifest.permission.ACCESS_COARSE_LOCATION) && !hasSavedHome())
        return Outcome("To tell you the local weather I need your approximate location.", permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION))
    return background {
        val saved = c.place?.lowercase()?.let { p ->
            when (p) { "home", "my house", "the house" -> "home"; "work", "the office", "my office", "my work" -> "work"; else -> null }
        }
        val place = (when {
            saved != null -> Places.saved(context, saved, allowLookup = prefs.onlineLookups)?.let { Place(it.lat, it.lon, saved) }
                ?: return@background Outcome("I don't know where $saved is yet. Set your $saved location in Commander's settings.", kind = Kind.FAILED)
            c.place != null -> geocode(c.place)
            else -> here()
        }) ?: return@background fallback()
        val f = if (prefs.tempUnit == "f" || (prefs.tempUnit == "auto" && Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "KY", "PW", "FM", "MH"))) "fahrenheit" else "celsius"
        val body = Net.get("https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
            "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,snowfall_sum" +
            "&timezone=auto&forecast_days=16&temperature_unit=$f") ?: return@background fallback()
        val j = JSONObject(body)
        val d = j.getJSONObject("daily")
        val i = c.dayOffset.coerceAtMost(d.getJSONArray("time").length() - 1)
        val hi = d.getJSONArray("temperature_2m_max").getDouble(i).roundToInt()
        val lo = d.getJSONArray("temperature_2m_min").getDouble(i).roundToInt()
        val code = d.getJSONArray("weather_code").getInt(i)
        val rain = d.getJSONArray("precipitation_probability_max").optInt(i, -1)
        val snow = d.getJSONArray("snowfall_sum").optDouble(i, 0.0)
        val where = place.name?.let { if (it == "home" || it == "work") " at $it" else " in $it" } ?: ""
        val deg = "°"
        if (c.week) {
            // The week ahead: the range of highs, and which days rain is likely.
            val days = (1..7).filter { it < d.getJSONArray("time").length() }
            val highs = days.map { d.getJSONArray("temperature_2m_max").getDouble(it).roundToInt() }
            val wet = days.filter { d.getJSONArray("precipitation_probability_max").optInt(it, 0) >= 50 }
                .map { LocalDate.now().plusDays(it.toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()) }
            val rainText = when { wet.isEmpty() -> "little chance of rain"; wet.size == 1 -> "rain likely on ${wet[0]}"
                else -> "rain likely on " + wet.dropLast(1).joinToString(", ") + " and " + wet.last() }
            return@background Outcome("The week ahead$where: highs from ${highs.min()}$deg to ${highs.max()}$deg, $rainText.", kind = Kind.ANSWER)
        }
        val summary = "$day${if (c.dayOffset == 0) "" else where}: ${wmo(code)}, high $hi$deg, low $lo$deg" + (if (rain > 0) ", $rain% chance of rain" else "") + "."
        val now = if (c.dayOffset == 0) j.optJSONObject("current")?.let { "It's ${it.getDouble("temperature_2m").roundToInt()}$deg and ${wmo(it.getInt("weather_code"))}$where right now. " } ?: "" else ""
        val answer = when (c.question) {
            WeatherQuestion.RAIN -> if (rain >= 40 || code in 51..67 || code in 80..82 || code >= 95) "Yes, rain is likely $day ($rain% chance)$where. " else "Rain is unlikely $day$where${if (rain >= 0) " ($rain% chance)" else ""}. "
            WeatherQuestion.SNOW -> if (snow > 0 || code in 71..77 || code in 85..86) "Yes, snow is expected $day$where. " else "No snow expected $day$where. "
            WeatherQuestion.HOT, WeatherQuestion.COLD -> ""
            WeatherQuestion.GENERAL -> ""
        }
        Outcome(answer + now + summary.replaceFirstChar(Char::uppercase), kind = Kind.ANSWER)
    }
}
