package app.errand.watch

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Timers and alarms set on the watch itself. Kept in the app's own storage and set again after a restart. */
object Rings {
    /** [at]: when it rings. Repeating alarms have [days]; [hour] is -1 for a timer. */
    class Ring(val id: Int, val name: String, val at: Long, val hour: Int, val minute: Int, val days: List<Int>) {
        val timer get() = hour < 0
        fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("at", at).put("hour", hour).put("minute", minute).put("days", JSONArray(days))
    }

    private fun store(c: Context) = c.getSharedPreferences("rings", Context.MODE_PRIVATE)

    @Synchronized fun all(c: Context): List<Ring> = JSONArray(store(c).getString("all", "[]")).let { a ->
        List(a.length()) { i ->
            val o = a.getJSONObject(i); val d = o.getJSONArray("days")
            Ring(o.getInt("id"), o.getString("name"), o.getLong("at"), o.getInt("hour"), o.getInt("minute"), List(d.length()) { d.getInt(it) })
        }
    }

    @Synchronized private fun save(c: Context, list: List<Ring>) =
        store(c).edit().putString("all", JSONArray(list.map { it.json() }).toString()).apply()

    @Synchronized private fun nextId(c: Context) = (store(c).getInt("next", 0) + 1).also { store(c).edit().putInt("next", it).apply() }

    fun addTimer(c: Context, name: String, seconds: Int) = add(c, Ring(nextId(c), name, System.currentTimeMillis() + seconds * 1000L, -1, 0, emptyList()))

    /** Null: the day asked for has passed. */
    fun addAlarm(c: Context, name: String, hour: Int, minute: Int, days: List<Int>, day: LocalDate?): LocalDateTime? {
        val next = nextRing(LocalDateTime.now(), hour, minute, days, day) ?: return null
        add(c, Ring(nextId(c), name, millis(next), hour, minute, days))
        return next
    }

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun add(c: Context, r: Ring) { synchronized(this) { save(c, all(c) + r) }; arm(c, r) }

    /** Alarms: the one at [hour]:[minute], [everything], or else just the next. Timers: all of them. */
    fun cancel(c: Context, timers: Boolean, hour: Int? = null, minute: Int? = null, everything: Boolean = false): Boolean {
        val mine = all(c).filter { it.timer == timers }.sortedBy { it.at }
        val gone = when {
            timers || everything -> mine
            hour != null -> mine.filter { it.hour == hour && it.minute == (minute ?: 0) }
            else -> mine.take(1)
        }
        gone.forEach { alarms(c).cancel(intent(c, it.id)) }
        val ids = gone.map { it.id }.toSet()
        synchronized(this) { save(c, all(c).filter { it.id !in ids }) }
        return gone.isNotEmpty()
    }

    private fun alarms(c: Context) = c.getSystemService(AlarmManager::class.java)
    private fun intent(c: Context, id: Int) = PendingIntent.getBroadcast(c, id, Intent(c, RingReceiver::class.java).setAction(RING).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun arm(c: Context, r: Ring) {
        val show = PendingIntent.getActivity(c, 0, Intent(c, WatchActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT < 31 || alarms(c).canScheduleExactAlarms()) alarms(c).setAlarmClock(AlarmManager.AlarmClockInfo(r.at, show), intent(c, r.id))
        else alarms(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, intent(c, r.id))
    }

    /** After a restart, a change of clock, or Android stopping the app: alarms keep their time of day, timers their moment. */
    fun rearm(c: Context) {
        val now = LocalDateTime.now()
        val list = all(c).map { r ->
            // One that should have rung while the watch was off is left as it is, to ring now.
            if (r.timer || r.days.isEmpty() && r.at < System.currentTimeMillis()) r
            else Ring(r.id, r.name, millis(
                if (r.days.isNotEmpty()) nextRing(now, r.hour, r.minute, r.days)!!
                else sameClockTime(now, LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.at), ZoneId.systemDefault()), r.hour, r.minute),
            ), r.hour, r.minute, r.days)
        }
        synchronized(this) { save(c, list) }
        list.forEach { arm(c, it) }
    }

    /** [id] is due: show it, and set a repeating alarm for its next day. */
    fun ring(c: Context, id: Int) {
        val r = all(c).firstOrNull { it.id == id } ?: return
        val next = if (r.days.isEmpty()) null
            else Ring(r.id, r.name, millis(nextRing(LocalDateTime.now(), r.hour, r.minute, r.days)!!), r.hour, r.minute, r.days)
        synchronized(this) { save(c, all(c).filter { it.id != id } + listOfNotNull(next)) }
        next?.let { arm(c, it) }
        RingService.start(c, r.name)
    }

    const val RING = "app.errand.watch.RING"
    const val STOP = "app.errand.watch.STOP"
}

class RingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        when (intent.action) {
            Rings.RING -> Rings.ring(context, id)
            Rings.STOP -> RingService.stop(context)
            else -> Rings.rearm(context)
        }
    }
}
