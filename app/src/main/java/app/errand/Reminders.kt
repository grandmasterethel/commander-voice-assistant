package app.errand

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

/** Errand's own reminders: a notification at the chosen time, kept across reboots. */
object Reminders {
    private const val KEY = "reminders_json"
    private const val CHANNEL = "reminders"

    private fun load(context: Context): MutableList<JSONObject> {
        val arr = JSONArray(PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()
    }

    private fun save(context: Context, list: List<JSONObject>) =
        PreferenceManager.getDefaultSharedPreferences(context).edit { putString(KEY, JSONArray(list).toString()) }

    fun schedule(context: Context, text: String, atMillis: Long) {
        val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val list = load(context).filter { it.getLong("at") > System.currentTimeMillis() }.toMutableList()
        list += JSONObject().put("id", id).put("text", text).put("at", atMillis)
        save(context, list)
        arm(context, id, text, atMillis)
    }

    private fun arm(context: Context, id: Int, text: String, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, id,
            Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** After a reboot, alarms are gone; set them again. */
    fun rearm(context: Context) {
        val now = System.currentTimeMillis()
        val list = load(context)
        list.filter { it.getLong("at") > now }.forEach { arm(context, it.getInt("id"), it.getString("text"), it.getLong("at")) }
        save(context, list.filter { it.getLong("at") > now })
    }

    fun fire(context: Context, id: Int, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        runCatching {
            nm.notify(1000 + id % 100000, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Reminder")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .build())
        }
        save(context, load(context).filter { it.getInt("id") != id })
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.fire(context, intent.getIntExtra("id", 0), intent.getStringExtra("text") ?: "Reminder")
    }
}
