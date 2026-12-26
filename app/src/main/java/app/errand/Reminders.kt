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
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Commander's own reminders: a notification at the chosen time, or on arriving at / leaving a place
 * (Android's proximity alerts, no Google services needed). Kept across reboots.
 */
object Reminders {
    private const val KEY = "reminders_json"
    private const val CHANNEL = "reminders"

    private fun load(context: Context): MutableList<JSONObject> {
        val arr = JSONArray(PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()
    }

    private fun save(context: Context, list: List<JSONObject>) =
        PreferenceManager.getDefaultSharedPreferences(context).edit { putString(KEY, JSONArray(list).toString()) }

    private const val RADIUS_M = 200f
    private const val ACTION_PLACE = "app.errand.PLACE_REMINDER"

    private fun isPlace(o: JSONObject) = o.has("lat")
    private fun live(o: JSONObject) = isPlace(o) || o.getLong("at") > System.currentTimeMillis()

    fun schedule(context: Context, text: String, atMillis: Long) {
        val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val list = load(context).filter(::live).toMutableList()
        list += JSONObject().put("id", id).put("text", text).put("at", atMillis)
        save(context, list)
        arm(context, id, text, atMillis)
    }

    private fun arm(context: Context, id: Int, text: String, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, id,
            Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /**
     * Remind on arriving at ([leaving] false) or leaving a place. [startsInside]: the phone is there already,
     * so an arrival only counts after leaving first.
     */
    fun schedulePlace(context: Context, text: String, place: String, lat: Double, lon: Double, leaving: Boolean, startsInside: Boolean) {
        val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val list = load(context).filter(::live).toMutableList()
        list += JSONObject().put("id", id).put("text", text).put("place", place).put("lat", lat).put("lon", lon)
            .put("leaving", leaving).put("armed", leaving || !startsInside)
        save(context, list)
        armPlace(context, id, lat, lon)
    }

    /** One-off arrivals at an address (not home, work or here), in the form [PlaceWatch.onTheWay] looks at. */
    fun addresses(context: Context): List<JSONObject> = load(context)
        .filter { isPlace(it) && !it.optBoolean("leaving") && it.optString("place") !in setOf("home", "work", "here") }
        .map { JSONObject().put("type", "near").put("mode", "point").put("text", it.getString("text")).put("label", it.getString("place"))
            .put("points", JSONArray().put(JSONArray().put(it.getDouble("lat")).put(it.getDouble("lon")))) }

    private fun placeIntent(context: Context, id: Int) = PendingIntent.getBroadcast(context, id,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_PLACE).putExtra("id", id),
        // Mutable: Android adds whether the phone is entering or leaving.
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun armPlace(context: Context, id: Int, lat: Double, lon: Double) {
        try {
            context.getSystemService(LocationManager::class.java).addProximityAlert(lat, lon, RADIUS_M, -1, placeIntent(context, id))
        } catch (e: SecurityException) {
            android.util.Log.w("Errand", "place reminder needs location permission: $e")
        }
    }

    /** Android says the phone entered or left a reminder's area. */
    fun onPlace(context: Context, id: Int, entering: Boolean) {
        val list = load(context)
        val r = list.firstOrNull { it.getInt("id") == id } ?: run {
            runCatching { context.getSystemService(LocationManager::class.java).removeProximityAlert(placeIntent(context, id)) }
            return
        }
        val leaving = r.getBoolean("leaving")
        when {
            leaving && !entering -> done(context, r, id)
            !leaving && entering && r.optBoolean("armed", true) -> done(context, r, id)
            !leaving && !entering -> { r.put("armed", true); save(context, list) }
        }
    }

    private fun done(context: Context, r: JSONObject, id: Int) {
        runCatching { context.getSystemService(LocationManager::class.java).removeProximityAlert(placeIntent(context, id)) }
        fire(context, id, r.getString("text"))
    }

    // ---------- Listing, editing and cancelling ----------

    /** One reminder of any kind, for the Reminders screen and "what are my reminders". */
    class Entry(val id: Int, val text: String, val at: Long?, val place: String?, val leaving: Boolean, val repeating: Boolean) {
        val timed get() = at != null
    }

    /** Every reminder still to come: timed ones by time, then place ones, then repeating place reminders. */
    fun entries(context: Context): List<Entry> {
        val mine = load(context).filter(::live).map { o ->
            if (isPlace(o)) Entry(o.getInt("id"), o.getString("text"), null, o.optString("place"), o.optBoolean("leaving"), false)
            else Entry(o.getInt("id"), o.getString("text"), o.getLong("at"), null, false, false)
        }
        val repeating = PlaceWatch.all(context).map { o -> Entry(o.getInt("id"), o.getString("text"), null, PlaceWatch.describe(o).substringBeforeLast(": "), false, true) }
        return mine.filter { it.timed }.sortedBy { it.at } + mine.filter { !it.timed } + repeating
    }

    /** "Today at 5:00 pm", "When you get home", "Each time you're at a supermarket". */
    fun whenText(context: Context, e: Entry): String = when {
        e.repeating -> tr(R.string.reminders_each_time_you_re) + e.place
        e.at != null -> {
            val t = java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
            tr(R.string.at_time, dayText(t.toLocalDate()).replaceFirstChar { it.uppercase() }, Spoken.clock(t.hour, t.minute))
        }
        e.leaving -> tr(R.string.reminders_when_you_leave, e.place)
        else -> when (e.place) { "home" -> tr(R.string.reminders_when_you_get_home); "here" -> tr(R.string.reminders_when_you_get_back_here); else -> tr(R.string.reminders_when_you_get_to, e.place) }
    }

    fun cancel(context: Context, e: Entry) {
        if (e.repeating) { PlaceWatch.remove(context, e.id); return }
        val list = load(context)
        val r = list.firstOrNull { it.getInt("id") == e.id } ?: return
        if (isPlace(r)) runCatching { context.getSystemService(LocationManager::class.java).removeProximityAlert(placeIntent(context, e.id)) }
        else PendingIntent.getBroadcast(context, e.id, Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let {
            context.getSystemService(AlarmManager::class.java).cancel(it); it.cancel()
        }
        save(context, list.filter { it.getInt("id") != e.id })
    }

    /** New wording, and for a timed reminder optionally a new time. */
    fun edit(context: Context, e: Entry, text: String, at: Long? = null) {
        if (e.repeating) { PlaceWatch.rename(context, e.id, text); return }
        val list = load(context)
        val r = list.firstOrNull { it.getInt("id") == e.id } ?: return
        r.put("text", text)
        if (at != null && !isPlace(r)) r.put("at", at)
        save(context, list)
        if (!isPlace(r)) arm(context, e.id, text, r.getLong("at"))
    }

    /** After a reboot or an app update, alarms and proximity alerts are gone; set them again. */
    fun rearm(context: Context) {
        val now = System.currentTimeMillis()
        val list = load(context).filter(::live)
        list.forEach {
            if (isPlace(it)) armPlace(context, it.getInt("id"), it.getDouble("lat"), it.getDouble("lon"))
            else if (it.getLong("at") > now) arm(context, it.getInt("id"), it.getString("text"), it.getLong("at"))
        }
        save(context, list)
    }

    const val ACTION_DONE = "app.errand.REMINDER_DONE"
    const val ACTION_SNOOZE = "app.errand.REMINDER_SNOOZE"
    const val DEFAULT_SNOOZE_S = 600
    private const val LAST = "last_reminder"
    /** How long after going off "done" or "remind me later" still apply to a reminder. */
    private const val LAST_VALID_MS = 6 * 3600_000L

    class Fired(val id: Int, val text: String)

    private fun notificationId(id: Int) = 1000 + id % 100000

    private fun action(context: Context, id: Int, text: String, label: String, act: String, seconds: Int = 0, code: Int) =
        Notification.Action.Builder(null, label, PendingIntent.getBroadcast(context, id * 4 + code,
            Intent(context, ReminderReceiver::class.java).setAction(act).putExtra("id", id).putExtra("text", text).putExtra("seconds", seconds),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()

    /**
     * Reads a reminder aloud if the setting asks for it, turning the volume up first if needed and back down after.
     * [finish] is called when done (the receiver keeps the app alive until then).
     */
    fun speak(context: Context, text: String, finish: () -> Unit) {
        val prefs = Prefs(context)
        val am = context.getSystemService(android.media.AudioManager::class.java)
        val wanted = when (prefs.speakReminders) {
            "always" -> true
            "bluetooth" -> Announcer.connectedNames(context).let { on ->
                prefs.announceDevices.let { chosen -> if (chosen.isEmpty()) on.isNotEmpty() else on.any { it in chosen } }
            }
            else -> false
        }
        // Not during a call, and not over a Commander conversation.
        if (!wanted || am.mode != android.media.AudioManager.MODE_NORMAL || AssistActivity.showing) { finish(); return }
        val stream = android.media.AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream)
        val before = am.getStreamVolume(stream)
        val floor = when (prefs.reminderVolume) { "most" -> (max * 3 + 3) / 4; "half" -> (max + 1) / 2; else -> 0 }
        val raised = floor > before && runCatching { am.setStreamVolume(stream, floor, 0) }.isSuccess
        app.errand.speech.Speaker.init(context, Privacy.ttsEngine(context, prefs.privacy))
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var ended = false
        val end = {
            if (!ended) {
                ended = true
                // Put the volume back, unless someone changed it meanwhile.
                if (raised && am.getStreamVolume(stream) == floor) runCatching { am.setStreamVolume(stream, before, 0) }
                finish()
            }
        }
        main.postDelayed(end, 9_000) // a broadcast may only run for ~10 s
        app.errand.speech.Speaker.say("Reminder: $text") { main.postDelayed(end, 300) }
    }

    fun fire(context: Context, id: Int, text: String, finish: () -> Unit = {}) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        runCatching {
            nm.notify(notificationId(id), Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Reminder")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .addAction(action(context, id, text, "Done", ACTION_DONE, code = 1))
                .addAction(action(context, id, text, "10 min", ACTION_SNOOZE, 600, code = 2))
                .addAction(action(context, id, text, "1 hour", ACTION_SNOOZE, 3600, code = 3))
                .build())
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(LAST, JSONObject().put("id", id).put("text", text).put("at", System.currentTimeMillis()).toString())
        }
        save(context, load(context).filter { it.getInt("id") != id })
        speak(context, text, finish)
    }

    /** The reminder that went off most recently, if it's recent and not yet done or snoozed. */
    fun last(context: Context): Fired? {
        val o = PreferenceManager.getDefaultSharedPreferences(context).getString(LAST, null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        if (System.currentTimeMillis() - o.optLong("at") > LAST_VALID_MS) return null
        return Fired(o.getInt("id"), o.getString("text"))
    }

    private fun clearLast(context: Context, id: Int) {
        if (last(context)?.id == id) PreferenceManager.getDefaultSharedPreferences(context).edit { remove(LAST) }
        context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
    }

    fun markDone(context: Context, id: Int) = clearLast(context, id)

    fun snooze(context: Context, id: Int, text: String, seconds: Int) {
        clearLast(context, id)
        schedule(context, text, System.currentTimeMillis() + seconds * 1000L)
    }

    fun spokenDuration(seconds: Int): String {
        val m = seconds / 60
        return when {
            m < 60 -> if (m == 1) "a minute" else "$m minutes"
            m % 60 == 0 -> (m / 60).let { h -> if (h == 1) "an hour" else "$h hours" }
            else -> tr(R.string.reminders_hours_and_minutes, m / 60, m % 60)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        when (intent.action) {
            Reminders.ACTION_DONE -> { Reminders.markDone(context, id); return }
            Reminders.ACTION_SNOOZE -> {
                Reminders.snooze(context, id, intent.getStringExtra("text") ?: "Reminder", intent.getIntExtra("seconds", Reminders.DEFAULT_SNOOZE_S))
                return
            }
        }
        if (intent.action == "app.errand.PLACE_REMINDER") {
            if (intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) {
                // Keep the app alive long enough to read the reminder aloud, if it goes off.
                val pending = goAsync()
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { pending.finish() } }, 9_500)
                Reminders.onPlace(context, id, intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false))
            }
            return
        }
        val pending = goAsync()
        Reminders.fire(context, id, intent.getStringExtra("text") ?: "Reminder") { runCatching { pending.finish() } }
    }
}
