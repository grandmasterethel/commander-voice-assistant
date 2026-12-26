package app.errand

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.location.LocationManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.StopwatchAction
import app.errand.command.TravelMode
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A remembered fact said back: "my" → "your" in English; other languages quote it as it was said. */
private fun youSaid(fact: String) = if (Lang.code.startsWith("en")) Memories.toYou(fact) else fact

// ---------- Lists on Nextcloud and in Tasks.org ----------

private fun CommandExecutor.listTarget(title: String): NextcloudLists.Target? =
    NextcloudLists.target(title, "x", prefs.shoppingList, prefs.todoList, prefs.ncFeatures, prefs.notesApp == Prefs.NC_NOTES)
        ?.takeIf { it !is NextcloudLists.Target.NewNote }

private fun listName(t: NextcloudLists.Target, said: String) = when (t) {
    is NextcloudLists.Target.Pantry -> t.name
    is NextcloudLists.Target.Shopping -> t.name
    is NextcloudLists.Target.Task -> t.name
    is NextcloudLists.Target.NoteItem -> t.title
    is NextcloudLists.Target.NewNote -> t.title
}.ifEmpty { said }

private fun failed(e: Exception) = if (e is Nextcloud.Refused) Outcome(tr(R.string.nc_refused), kind = Kind.FAILED)
    else Outcome(tr(R.string.nc_unreachable), kind = Kind.FAILED).also { android.util.Log.w("Errand", "Nextcloud list: $e") }

/** A list's name and open items, said or counted. */
internal fun readOut(name: String, open: List<String>, countOnly: Boolean): Outcome {
    val items = Lang.context().resources.getQuantityString(R.plurals.items, open.size, open.size)
    return Outcome(when {
        open.isEmpty() -> tr(R.string.list_empty, name)
        countOnly -> tr(R.string.list_count, name, items)
        else -> tr(R.string.list_read, name, items, someOf(open))
    }, kind = Kind.ANSWER)
}

/** The first dozen of [items], and how many more there are. */
internal fun someOf(items: List<String>): String = items.take(12).let { shown ->
    if (items.size > shown.size) tr(R.string.list_and_more, shown.joinToString(", "), items.size - shown.size) else Spoken.list(shown)
}

/** Nextcloud's part of a request about a list, off the main thread already. */
internal fun CommandExecutor.onNextcloud(title: String, work: (Nextcloud.Account, NextcloudLists.Target, String) -> Outcome): Outcome {
    val a = prefs.ncAccount ?: return Outcome(tr(if (TasksOrg.allowed(context)) R.string.list_not_found else R.string.list_needs_nextcloud, title), kind = Kind.FAILED)
    val t = listTarget(title) ?: return Outcome(tr(R.string.list_not_found, title), kind = Kind.FAILED)
    return try { work(a, t, listName(t, title)) } catch (e: Exception) { failed(e) }
}

/** Whether Nextcloud has the list called [title] (not just a note that could be one). */
internal fun CommandExecutor.keptOnNextcloud(title: String) =
    prefs.ncAccount != null && listTarget(title).let { it != null && it !is NextcloudLists.Target.NoteItem }

internal fun CommandExecutor.readList(c: Command.ReadList): Outcome {
    fun nextcloud() = onNextcloud(c.title) { a, t, name -> readOut(name, NextcloudItems.items(a, t).filter { !it.done }.map { it.name }, c.countOnly) }
    return readTasks(c, keptOnNextcloud(c.title), ::nextcloud) ?: background(::nextcloud)
}

internal fun CommandExecutor.listItemDone(c: Command.ListItemDone): Outcome {
    fun nextcloud() = onNextcloud(c.title) { a, t, name ->
        val item = NextcloudItems.match(c.item, NextcloudItems.items(a, t).filter { !it.done })
        when {
            item == null -> onAnotherList(c) ?: Outcome(tr(R.string.list_no_item, c.item.lowercase(), name), kind = Kind.FAILED)
            c.remove -> { NextcloudItems.remove(a, t, item); Outcome(tr(R.string.list_removed, item.name, name)) }
            else -> { NextcloudItems.tick(a, t, item); Outcome(tr(R.string.list_ticked, item.name, name)) }
        }
    }
    return taskDone(c, keptOnNextcloud(c.title), ::nextcloud) ?: background(::nextcloud)
}

// ---------- Stopwatch ----------

private const val STOPWATCH_KEY = "stopwatch_start"
private const val STOPWATCH_NOTIFICATION = 77_001

internal fun CommandExecutor.stopwatch(c: Command.Stopwatch): Outcome {
    val sp = PreferenceManager.getDefaultSharedPreferences(context)
    val started = sp.getLong(STOPWATCH_KEY, 0L)
    val nm = context.getSystemService(NotificationManager::class.java)
    fun elapsed() = Spoken.duration(((System.currentTimeMillis() - started) / 1000).toInt().coerceAtLeast(0))
    return when (c.action) {
        StopwatchAction.START -> {
            if (started > 0) return Outcome(tr(R.string.stopwatch_already, elapsed()), kind = Kind.ANSWER)
            val now = System.currentTimeMillis()
            sp.edit { putLong(STOPWATCH_KEY, now) }
            Notifications.ensureChannels(context)
            val open = PendingIntent.getActivity(context, 0, Intent(context, AssistActivity::class.java)
                .putExtra("text", "stop the stopwatch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching {
                nm.notify(STOPWATCH_NOTIFICATION, Notification.Builder(context, Notifications.CHANNEL_WAKE)
                    .setSmallIcon(R.drawable.ic_mic).setContentTitle(tr(R.string.stopwatch_title))
                    .setWhen(now).setShowWhen(true).setUsesChronometer(true).setOngoing(true)
                    .setCategory(Notification.CATEGORY_STOPWATCH)
                    .addAction(Notification.Action.Builder(null, tr(R.string.stopwatch_stop), open).build())
                    .build())
            }
            Outcome(tr(R.string.stopwatch_started))
        }
        StopwatchAction.CHECK -> if (started == 0L) Outcome(tr(R.string.stopwatch_none), kind = Kind.FAILED)
            else Outcome(tr(R.string.stopwatch_running, elapsed()), kind = Kind.ANSWER)
        StopwatchAction.STOP -> {
            if (started == 0L) return Outcome(tr(R.string.stopwatch_none), kind = Kind.FAILED)
            val said = elapsed()
            sp.edit { remove(STOPWATCH_KEY) }
            nm.cancel(STOPWATCH_NOTIFICATION)
            Outcome(tr(R.string.stopwatch_stopped, said), kind = Kind.ANSWER)
        }
    }
}

// ---------- Taxis and ride apps ----------

/**
 * "Call me a cab": opens the ride app (named in the request, chosen in settings, or the first installed). Uber and
 * Lyft take the destination, found on the map, so the ride is ready to confirm; the others open for it to be typed in.
 * Nothing is booked: the app asks the user to confirm, with the price.
 */
internal fun CommandExecutor.rideHail(c: Command.RideHail): Outcome {
    val installed = AppResolver.RIDE.keys.filter { apps.isInstalled(it) }
    val named = c.app?.let { w -> AppResolver.RIDE.entries.firstOrNull { it.value == w }?.key }
    val pkg = when {
        named != null -> named.takeIf { apps.isInstalled(it) }
            ?: return Outcome(tr(R.string.ride_app_not_installed, apps.label(named) ?: c.app.replaceFirstChar { it.uppercase() }), kind = Kind.FAILED)
        prefs.rideApp.isNotEmpty() && apps.isInstalled(prefs.rideApp) -> prefs.rideApp
        else -> installed.firstOrNull() ?: return Outcome(tr(R.string.ride_no_app), kind = Kind.FAILED)
    }
    val name = apps.label(pkg) ?: pkg
    val dest = c.destination?.let { d ->
        when (d.lowercase()) {
            "home", "my house", "my home", "the house" -> prefs.homeAddress.ifEmpty { null }
            "work", "my work", "the office", "my office", "my job" -> prefs.workAddress.ifEmpty { null }
            else -> d
        }
    }
    val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ?: return Outcome(tr(R.string.ride_no_app), kind = Kind.FAILED)
    if (dest == null) {
        start(launch)
        return Outcome(if (c.destination != null) tr(R.string.ride_opening_set_dest, name, c.destination) else tr(R.string.ride_opening, name), speak = false, closeNow = true)
    }
    if ((pkg != AppResolver.UBER && pkg != AppResolver.LYFT) || !prefs.onlineLookups) {
        start(launch)
        return Outcome(tr(R.string.ride_opening_set_dest, name, c.destination ?: dest), speak = false, closeNow = true)
    }
    return background {
        val here = if (has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION))
            Places.current(context, maxAgeMs = 5 * 60_000L, timeoutMs = 4_000L) else null
        val spot = runCatching { Places.geocode(dest, here) }.getOrNull()
        val link = spot?.let { rideLink(pkg, it, dest) }
        if (link != null && handled(link)) start(link) else start(launch)
        Outcome(
            if (link != null) tr(R.string.ride_to, name, c.destination ?: dest) else tr(R.string.ride_opening_set_dest, name, c.destination ?: dest),
            speak = false, closeNow = true,
        )
    }
}

/** Uber's and Lyft's own links for a ride from where the phone is to [to]. */
private fun rideLink(pkg: String, to: Places.Spot, label: String): Intent? {
    fun e(s: String): String = Uri.encode(s)
    val uri = when (pkg) {
        AppResolver.UBER -> "uber://?action=setPickup&pickup=my_location&dropoff[latitude]=${to.lat}&dropoff[longitude]=${to.lon}" +
            "&dropoff[nickname]=${e(label)}&dropoff[formatted_address]=${e(label)}"
        AppResolver.LYFT -> "lyft://ridetype?id=lyft&destination[latitude]=${to.lat}&destination[longitude]=${to.lon}"
        else -> return null
    }
    return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

// ---------- Parking ----------

private const val PARK_KEY = "parking"

internal fun spokenDistance(m: Float): String = if (m < 1000) tr(R.string.distance_m, ((m / 10).toInt() * 10).coerceAtLeast(10))
    else tr(R.string.distance_km, String.format(Lang.speechLocale, "%.1f", m / 1000))

internal fun CommandExecutor.parking(c: Command.Parking): Outcome {
    val fine = Manifest.permission.ACCESS_FINE_LOCATION
    if (!has(fine)) return Outcome(tr(R.string.parking_needs_location), permissions = listOf(fine, Manifest.permission.ACCESS_COARSE_LOCATION), kind = Kind.FAILED)
    val sp = PreferenceManager.getDefaultSharedPreferences(context)
    if (c.save) return background {
        val here = Places.current(context, maxAgeMs = 60_000L, timeoutMs = 15_000L)
            ?: return@background Outcome(tr(R.string.parking_no_location), kind = Kind.FAILED)
        sp.edit { putString(PARK_KEY, JSONObject().put("lat", here.lat).put("lon", here.lon).put("time", System.currentTimeMillis()).put("note", c.note ?: "").toString()) }
        Outcome(if (c.note.isNullOrBlank()) tr(R.string.parking_saved) else tr(R.string.parking_saved_note, c.note))
    }
    val saved = sp.getString(PARK_KEY, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?: return Outcome(tr(R.string.parking_none), kind = Kind.FAILED)
    val car = Places.Spot(saved.getDouble("lat"), saved.getDouble("lon"), null)
    val ago = Spoken.duration(((System.currentTimeMillis() - saved.getLong("time")) / 60_000L * 60).toInt().coerceAtLeast(60))
    val note = saved.optString("note")
    if (c.go) return execute(Command.Navigate("${car.lat},${car.lon}", TravelMode.WALK))
    return background {
        val here = Places.current(context, maxAgeMs = 2 * 60_000L, timeoutMs = 8_000L)
        val where = here?.let { spokenDistance(Places.distance(it, car)) }
        val text = when {
            where != null && note.isNotBlank() -> tr(R.string.parking_where_note, where, note, ago)
            where != null -> tr(R.string.parking_where, where, ago)
            note.isNotBlank() -> tr(R.string.parking_where_note_only, note, ago)
            else -> tr(R.string.parking_ago, ago)
        }
        // The spot on the map, in the chosen maps app.
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${car.lat},${car.lon}?q=${car.lat},${car.lon}(${Uri.encode(tr(R.string.parking_label))})"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        prefs.mapsApp.ifEmpty { null }?.let { pkg -> if (apps.isInstalled(pkg)) i.setPackage(pkg) }
        Outcome(text, kind = Kind.ANSWER, afterClose = { runCatching { context.startActivity(i) } })
    }
}

// ---------- Days until ----------

private fun longDate(d: LocalDate) = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Lang.speechLocale))
    .replace(Regex(",? ${d.year}$"), "").replace(Regex(" ${d.year}$"), "")

/** A holiday's name in Commander's language (string holiday_[key]). */
private fun holidayName(key: String): String {
    val id = when (key) {
        "christmas_eve" -> R.string.holiday_christmas_eve
        "christmas" -> R.string.holiday_christmas
        "boxing_day" -> R.string.holiday_boxing_day
        "new_years_eve" -> R.string.holiday_new_years_eve
        "new_year" -> R.string.holiday_new_year
        "halloween" -> R.string.holiday_halloween
        "valentines" -> R.string.holiday_valentines
        "st_patricks" -> R.string.holiday_st_patricks
        "april_fools" -> R.string.holiday_april_fools
        "groundhog" -> R.string.holiday_groundhog
        "earth_day" -> R.string.holiday_earth_day
        "juneteenth" -> R.string.holiday_juneteenth
        "independence" -> R.string.holiday_independence
        "veterans" -> R.string.holiday_veterans
        "bonfire" -> R.string.holiday_bonfire
        "easter" -> R.string.holiday_easter
        "good_friday" -> R.string.holiday_good_friday
        "easter_monday" -> R.string.holiday_easter_monday
        "thanksgiving" -> R.string.holiday_thanksgiving
        "black_friday" -> R.string.holiday_black_friday
        "mothers_day" -> R.string.holiday_mothers_day
        "fathers_day" -> R.string.holiday_fathers_day
        "memorial_day" -> R.string.holiday_memorial_day
        "labor_day" -> R.string.holiday_labor_day
        "mlk" -> R.string.holiday_mlk
        "presidents" -> R.string.holiday_presidents
        "columbus" -> R.string.holiday_columbus
        else -> return key.replace('_', ' ')
    }
    return tr(id)
}

internal fun CommandExecutor.daysUntil(c: Command.DaysUntil, today: LocalDate = LocalDate.now()): Outcome {
    val days = (c.date.toEpochDay() - today.toEpochDay()).toInt()
    val res = Lang.context().resources
    fun span(n: Int): String {
        val abs = kotlin.math.abs(n)
        if (!c.weeks || abs < 7) return res.getQuantityString(R.plurals.days, abs, abs)
        val w = abs / 7; val d = abs % 7
        return res.getQuantityString(R.plurals.weeks, w, w) + if (d > 0) " " + tr(R.string.and_word) + " " + res.getQuantityString(R.plurals.days, d, d) else ""
    }
    val name = (if (c.name.startsWith("@")) holidayName(c.name.removePrefix("@")) else c.name).replaceFirstChar { it.uppercase() }
    val date = longDate(c.date) + if (c.date.year != today.year) " ${c.date.year}" else ""
    return Outcome(when {
        days == 0 -> tr(R.string.days_today, name)
        days == 1 -> tr(R.string.days_tomorrow, name, date)
        days == -1 -> tr(R.string.days_yesterday, name, date)
        days > 0 -> tr(R.string.days_until, name, date, span(days))
        else -> tr(R.string.days_since, name, date, span(days))
    }, kind = Kind.ANSWER)
}

// ---------- Sunrise and sunset ----------

private fun CommandExecutor.whereAmI(): Places.Spot? {
    val loc = if (!has(Manifest.permission.ACCESS_COARSE_LOCATION)) null else try {
        val lm = context.getSystemService(LocationManager::class.java)
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: SecurityException) { null }
    if (loc != null) return Places.Spot(loc.latitude, loc.longitude)
    return Places.saved(context, "home", allowLookup = prefs.onlineLookups)
}

internal fun CommandExecutor.sun(c: Command.Sun): Outcome = background {
    val here = whereAmI() ?: return@background Outcome(tr(R.string.sun_no_location), kind = Kind.FAILED)
    val t = SunTimes.time(c.date, here.lat, here.lon, c.rise)
        ?: return@background Outcome(tr(if (c.rise) R.string.sun_no_rise else R.string.sun_no_set, Spoken.day(c.date)), kind = Kind.ANSWER)
    val clock = Spoken.clock(t.hour, t.minute)
    val day = Spoken.day(c.date)
    val until = Duration.between(ZonedDateTime.now(t.zone), t).seconds
    val left = if (until in 60..(12 * 3600)) " " + tr(R.string.sun_in, Spoken.duration((until / 60 * 60).toInt())) else ""
    Outcome(tr(if (c.rise) R.string.sun_rise else R.string.sun_set, clock, day) + left, kind = Kind.ANSWER)
}

// ---------- Spelling ----------

internal fun spelled(word: String): String = word.trim().split(Regex("\\s+")).joinToString(", ") { w ->
    w.filter { it.isLetterOrDigit() || it == '\'' || it == '-' }.map { ch ->
        when (ch) { '\'' -> tr(R.string.spell_apostrophe); '-' -> tr(R.string.spell_hyphen); else -> ch.uppercaseChar().toString() }
    }.joinToString(" ")
}

internal fun CommandExecutor.spell(c: Command.Spell): Outcome =
    Outcome(tr(R.string.spell_answer, c.word, spelled(c.word)), kind = Kind.ANSWER)

// ---------- Remembering ----------

internal fun CommandExecutor.remember(c: Command.Remember): Outcome {
    Memories.add(context, c.fact)
    return Outcome(tr(R.string.memory_saved, youSaid(c.fact)))
}

internal fun CommandExecutor.recall(c: Command.Recall): Outcome {
    val m = Memories.best(c.question, Memories.all(context)) { it.text } ?: return execute(c.otherwise)
    return Outcome(tr(R.string.memory_answer, youSaid(m.text).replaceFirstChar { it.uppercase() }), kind = Kind.ANSWER)
}

internal fun CommandExecutor.forget(c: Command.Forget): Outcome {
    val all = Memories.all(context)
    if (c.all) {
        if (all.isEmpty()) return Outcome(tr(R.string.memory_none), kind = Kind.ANSWER)
        return Outcome(tr(R.string.memory_forget_all_q, all.size), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
            onYes = { Memories.clear(context); Outcome(tr(R.string.memory_forgot_all)) },
            onNo = { Outcome(tr(R.string.memory_kept)) },
        ))
    }
    val m = Memories.best(c.what, all) { it.text } ?: return Outcome(tr(R.string.memory_forget_unknown, youSaid(c.what)), kind = Kind.FAILED)
    Memories.remove(context, m)
    return Outcome(tr(R.string.memory_forgot, youSaid(m.text)))
}

internal fun CommandExecutor.listMemories(): Outcome {
    val all = Memories.all(context)
    if (all.isEmpty()) return Outcome(tr(R.string.memory_none), kind = Kind.ANSWER)
    return Outcome(tr(R.string.memory_list, Spoken.list(all.takeLast(10).map { youSaid(it.text) })), kind = Kind.ANSWER)
}

// ---------- Translating ----------

/** MyMemory's free translation service (no account; about 5,000 characters a day for each phone). */
internal fun CommandExecutor.translate(c: Command.Translate): Outcome {
    if (!prefs.onlineLookups) return Outcome(tr(R.string.translate_offline), kind = Kind.FAILED)
    val from = Lang.code.substringBefore('-')
    val language = Locale.forLanguageTag(c.language).getDisplayLanguage(Lang.speechLocale).replaceFirstChar { it.uppercase() }
    if (from == c.language.substringBefore('-')) return Outcome(tr(R.string.translate_answer, c.text, language, c.text), kind = Kind.ANSWER)
    return background {
        val body = Net.get("https://api.mymemory.translated.net/get?q=${Uri.encode(c.text)}&langpair=$from|${c.language}", readTimeoutMs = 8000)
        val text = body?.let { b -> runCatching { JSONObject(b).getJSONObject("responseData").getString("translatedText") }.getOrNull() }
            ?.takeIf { it.isNotBlank() && !it.startsWith("MYMEMORY WARNING", true) && !it.startsWith("QUERY LENGTH", true) }
            ?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString() }
            ?: return@background Outcome(tr(R.string.translate_failed), kind = Kind.FAILED)
        Outcome(tr(R.string.translate_answer, c.text, language, text), kind = Kind.ANSWER)
    }
}

// ---------- What's playing on this phone ----------

/** "Title" or "Title" by "Artist" of a session that's playing on this phone; null if none (or no notification access). */
internal fun CommandExecutor.playingHere(): Pair<String, String?>? = runCatching {
    if (!MediaListener.enabled(context)) return null
    val msm = context.getSystemService(MediaSessionManager::class.java)
    val sessions: List<MediaController> = msm.getActiveSessions(MediaListener.component(context))
    val c = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: return null
    val md = c.metadata ?: return null
    val title = md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
    val artist = (md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
        ?.takeIf { it.isNotBlank() }
    title to artist
}.getOrNull()

// ---------- A reminder's place on the way ----------

/**
 * Before navigation starts: if a "remind me at CVS" place is just off the route, asks whether to add it as a stop.
 * Null when there's nothing on the way (or it couldn't be checked), so navigation goes ahead as asked.
 */
internal fun CommandExecutor.stopOnTheWay(c: Command.Navigate, dest: String, go: (Command.Navigate) -> Outcome): Outcome? {
    val here = Places.current(context, maxAgeMs = 3 * 60_000L, timeoutMs = 5_000L) ?: return null
    val target = Regex("^(-?\\d+(?:\\.\\d+)?),\\s*(-?\\d+(?:\\.\\d+)?)$").find(dest)?.let { Places.Spot(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }
        ?: Places.geocode(dest, here) ?: return null
    val profile = when (c.mode) { TravelMode.WALK -> "foot"; TravelMode.BIKE -> "bike"; else -> "car" }
    val line = Places.routeLine(here, target, profile) ?: return null
    val found = PlaceWatch.onTheWay(context, line, maxOff = if (profile == "car") 400.0 else 150.0) ?: return null
    val label = found.reminder.optString("label")
    val text = found.reminder.optString("text")
    val stop = "${found.spot.lat},${found.spot.lon}"
    return Outcome(tr(R.string.route_stop_question, text.replaceFirstChar { it.lowercase() }, label, spokenDistance(found.offRoute.toFloat())),
        kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(onYes = { go(c.copy(via = stop)) }, onNo = { go(c) }))
}
