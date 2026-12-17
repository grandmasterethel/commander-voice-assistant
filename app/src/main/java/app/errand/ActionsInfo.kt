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
    if (place == null) return Outcome(tr(R.string.info_it_s, timeText(LocalDateTime.now())), kind = Kind.ANSWER)
    val name = app.errand.command.TimeZones.spoken(place)
    fun answer(zone: java.time.ZoneId, label: String): Outcome {
        val there = java.time.ZonedDateTime.now(zone)
        val day = when (java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), there.toLocalDate())) {
            1L -> " " + tr(R.string.day_tomorrow); -1L -> " " + tr(R.string.day_yesterday); else -> ""
        }
        return Outcome(tr(R.string.info_in_it_s, label, timeText(there.toLocalDateTime()), day), kind = Kind.ANSWER)
    }
    app.errand.command.TimeZones.zoneFor(place)?.let { return answer(it, name) }
    if (!prefs.onlineLookups) return Outcome(tr(R.string.info_i_don_t_know_the_time, name), kind = Kind.FAILED)
    return background {
        val body = Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=${Lang.code}&name=${Uri.encode(place)}")
        val r = body?.let { runCatching { JSONObject(it).optJSONArray("results")?.optJSONObject(0) }.getOrNull() }
        val zone = r?.optString("timezone")?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
        if (zone == null) Outcome(tr(R.string.info_i_don_t_know_the_time, name), kind = Kind.FAILED)
        else answer(zone, r.optString("name").ifEmpty { name })
    }
}

internal fun CommandExecutor.tellDate(c: Command.TellDate = Command.TellDate()): Outcome {
    val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Lang.speechLocale)
    if (c.place != null) {
        val zone = app.errand.command.TimeZones.zoneFor(c.place)
            ?: return Outcome(tr(R.string.info_i_don_t_know_the_time, app.errand.command.TimeZones.spoken(c.place)), kind = Kind.FAILED)
        val there = java.time.ZonedDateTime.now(zone).toLocalDate()
        return Outcome(tr(R.string.info_in_it_s_2, app.errand.command.TimeZones.spoken(c.place), there.format(full)), kind = Kind.ANSWER)
    }
    val d = c.date ?: return Outcome(tr(R.string.info_today_is, LocalDate.now().format(full)), kind = Kind.ANSWER)
    val text = d.format(full)
    return Outcome(when (d) {
        LocalDate.now().plusDays(1) -> tr(R.string.info_tomorrow_is, text)
        LocalDate.now().minusDays(1) -> tr(R.string.info_yesterday_was, text)
        else -> if (d.isBefore(LocalDate.now())) tr(R.string.info_that_was, text) else tr(R.string.info_that_is, text)
    }, kind = Kind.ANSWER)
}

internal fun CommandExecutor.battery(other: String? = null): Outcome {
    val bm = context.getSystemService(BatteryManager::class.java)
    val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val status = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = bm.isCharging || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val left = if (charging) runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L) else -1L
    val tail = when {
        charging && left > 0 -> tr(R.string.info_charging_full_in_about, Spoken.duration(((left / 60000) * 60).toInt().coerceAtLeast(60)))
        charging -> tr(R.string.info_charging)
        else -> ""
    }
    if (other != null) return Outcome(tr(R.string.info_i_can_only_check_this_phone, other, pct, tail), kind = Kind.ANSWER)
    return Outcome(tr(R.string.info_battery_is_at_percent, pct, tail), kind = Kind.ANSWER)
}

internal fun CommandExecutor.calculate(c: Command.Calculate): Outcome {
    val v = runCatching { Calc.eval(c.expression) }.getOrNull() ?: return Outcome(tr(R.string.info_i_couldn_t_work_that_out), kind = Kind.FAILED)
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
    return Outcome(tr(R.string.apps_opening, Uri.parse(url).host?.removePrefix("www.") ?: url), speak = false, closeNow = true)
}

internal fun CommandExecutor.webSearch(query: String): Outcome {
    val engine = prefs.searchEngine
    if (engine == "google" && prefs.browserApp.isEmpty() && !prefs.privacy.noGoogle) {
        val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        if (i.resolveActivity(context.packageManager) != null) {
            start(i); return Outcome(tr(R.string.apps_searching_for, query), speak = false, closeNow = true)
        }
    }
    openUrl((engines[engine] ?: engines.getValue("google")) + Uri.encode(query))
    return Outcome(tr(R.string.apps_searching_for, query), speak = false, closeNow = true)
}

internal fun CommandExecutor.imageSearch(query: String): Outcome {
    val url = when (prefs.searchEngine) {
        "duckduckgo" -> "https://duckduckgo.com/?ia=images&iax=images&q="
        "bing" -> "https://www.bing.com/images/search?q="
        "brave" -> "https://search.brave.com/images?q="
        else -> "https://www.google.com/search?tbm=isch&q="
    } + Uri.encode(query)
    openUrl(url)
    return Outcome(tr(R.string.info_here_are_pictures_of, query), speak = false, closeNow = true)
}

// ---------- Dictionary ----------

internal fun CommandExecutor.define(c: Command.Define): Outcome {
    val fallback = { webSearch(if (c.synonyms) tr(R.string.info_synonyms_for, c.word) else "define ${c.word}") }
    if (prefs.privacy.offline) return Outcome(tr(R.string.info_looking_up_words_needs_the_internet), kind = Kind.FAILED)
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
            Outcome(tr(R.string.info_synonyms_for_2, c.word, syn.take(6).joinToString(", ")), kind = Kind.ANSWER)
        } else {
            val m = meanings.getJSONObject(0)
            val def = m.getJSONArray("definitions").getJSONObject(0).getString("definition")
            Outcome("${entry.optString("word", c.word).replaceFirstChar(Char::uppercase)}, ${m.optString("partOfSpeech")}: $def", kind = Kind.ANSWER)
        }
    }
}

// ---------- Weather (Open-Meteo, no account needed) ----------

private fun wmo(code: Int) = when (code) {
    0 -> tr(R.string.wx_clear); 1 -> tr(R.string.info_mostly_clear); 2 -> tr(R.string.info_partly_cloudy); 3 -> tr(R.string.wx_overcast)
    45, 48 -> tr(R.string.wx_foggy); 51, 53, 55 -> tr(R.string.wx_drizzly); 56, 57 -> tr(R.string.info_freezing_drizzle)
    61 -> tr(R.string.info_light_rain); 63 -> tr(R.string.wx_rain); 65 -> tr(R.string.info_heavy_rain); 66, 67 -> tr(R.string.info_freezing_rain)
    71 -> tr(R.string.info_light_snow); 73 -> tr(R.string.wx_snow); 75 -> tr(R.string.info_heavy_snow); 77 -> tr(R.string.info_snow_grains)
    80, 81 -> tr(R.string.info_rain_showers); 82 -> tr(R.string.info_heavy_showers); 85, 86 -> tr(R.string.info_snow_showers)
    95 -> tr(R.string.wx_thunderstorms); 96, 99 -> tr(R.string.info_thunderstorms_with_hail); else -> tr(R.string.info_mixed_conditions)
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
    val body = Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=${Lang.code}&name=${Uri.encode(name)}") ?: return null
    val r = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
    return Place(r.getDouble("latitude"), r.getDouble("longitude"), r.optString("name", name))
}

internal fun CommandExecutor.weather(c: Command.Weather): Outcome {
    val date = LocalDate.now().plusDays(c.dayOffset.coerceAtLeast(0).toLong())
    val day = dayText(date)
    // The day as a heading: "Today", "Friday", "December 18".
    val dayName = when (c.dayOffset) { 0 -> tr(R.string.day_today); 1 -> tr(R.string.day_tomorrow)
        in 2..6 -> Spoken.weekday(date.dayOfWeek); else -> date.format(java.time.format.DateTimeFormatter.ofPattern(tr(R.string.day_date_pattern), Lang.speechLocale)) }
    val fallback = { webSearch(listOfNotNull(tr(R.string.wx_search), c.place, dayName.takeIf { c.dayOffset > 0 }).joinToString(" ")) }
    if (prefs.privacy.offline) return Outcome(tr(R.string.info_weather_needs_the_internet_and_commander), kind = Kind.FAILED)
    if (c.dayOffset < 0) return Outcome(tr(R.string.info_i_can_only_tell_you_the), kind = Kind.FAILED)
    if (!prefs.onlineLookups) return fallback()
    if (c.place == null && !has(Manifest.permission.ACCESS_COARSE_LOCATION) && !hasSavedHome())
        return Outcome(tr(R.string.info_to_tell_you_the_local_weather), permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION))
    return background {
        val saved = c.place?.lowercase()?.let { p ->
            when (p) { "home", "my house", "the house" -> "home"; "work", "the office", "my office", "my work" -> "work"; else -> null }
        }
        val place = (when {
            saved != null -> Places.saved(context, saved, allowLookup = prefs.onlineLookups)?.let { Place(it.lat, it.lon, saved) }
                ?: return@background Outcome(tr(R.string.info_i_don_t_know_where_is, saved, saved), kind = Kind.FAILED)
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
        val where = place.name?.let { when (it) { "home" -> tr(R.string.wx_at_home); "work" -> tr(R.string.wx_at_work); else -> tr(R.string.wx_in_place, it) } } ?: ""
        val deg = "°"
        if (c.week) {
            // The week ahead: the range of highs, and which days rain is likely.
            val days = (1..7).filter { it < d.getJSONArray("time").length() }
            val highs = days.map { d.getJSONArray("temperature_2m_max").getDouble(it).roundToInt() }
            val wet = days.filter { d.getJSONArray("precipitation_probability_max").optInt(it, 0) >= 50 }
                .map { Spoken.weekday(LocalDate.now().plusDays(it.toLong()).dayOfWeek) }
            val rainText = if (wet.isEmpty()) tr(R.string.info_little_chance_of_rain) else tr(R.string.info_rain_likely_on, Spoken.list(wet))
            return@background Outcome(tr(R.string.info_the_week_ahead_highs_from_to, where, highs.min(), deg, highs.max(), deg, rainText), kind = Kind.ANSWER)
        }
        val summary = tr(R.string.wx_summary, dayName + (if (c.dayOffset == 0) "" else where), wmo(code), "$hi$deg", "$lo$deg") + (if (rain > 0) tr(R.string.info_chance_of_rain, rain) else "") + "."
        val now = if (c.dayOffset == 0) j.optJSONObject("current")?.let { tr(R.string.info_it_s_and_right_now, it.getDouble("temperature_2m").roundToInt(), deg, wmo(it.getInt("weather_code")), where) } ?: "" else ""
        val answer = when (c.question) {
            WeatherQuestion.RAIN -> if (rain >= 40 || code in 51..67 || code in 80..82 || code >= 95) tr(R.string.info_yes_rain_is_likely_chance, day, rain, where) else tr(R.string.info_rain_is_unlikely, day, where, if (rain >= 0) tr(R.string.wx_chance_paren, rain) else "")
            WeatherQuestion.SNOW -> if (snow > 0 || code in 71..77 || code in 85..86) tr(R.string.info_yes_snow_is_expected, day, where) else tr(R.string.info_no_snow_expected, day, where)
            WeatherQuestion.HOT, WeatherQuestion.COLD -> ""
            WeatherQuestion.GENERAL -> ""
        }
        Outcome(answer + now + summary.replaceFirstChar(Char::uppercase), kind = Kind.ANSWER)
    }
}
