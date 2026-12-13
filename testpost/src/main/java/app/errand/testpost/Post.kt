package app.errand.testpost

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import android.os.Bundle

/** Posts one silent notification from intent extras, then closes. kind: message | email | other | clear. */
class Post : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nm = getSystemService(NotificationManager::class.java)
        // Silent channel: no sound, no vibration.
        nm.createNotificationChannel(NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false)
        })
        val kind = intent.getStringExtra("kind") ?: "other"
        if (kind == "clear") { nm.cancelAll(); finish(); return }
        val who = intent.getStringExtra("who") ?: "Sam"
        val text = intent.getStringExtra("text") ?: "Hello"
        val b = Notification.Builder(this, "test").setSmallIcon(android.R.drawable.stat_notify_chat)
        when (kind) {
            "message" -> {
                val me = Person.Builder().setName("Me").build()
                val them = Person.Builder().setName(who).build()
                b.setCategory(Notification.CATEGORY_MESSAGE)
                    .setStyle(Notification.MessagingStyle(me).addMessage(text, System.currentTimeMillis(), them))
            }
            "email" -> b.setCategory(Notification.CATEGORY_EMAIL).setContentTitle(who).setContentText(text)
            else -> b.setContentTitle(who).setContentText(text)
        }
        nm.notify((System.nanoTime() % 100000).toInt(), b.build())
        finish()
    }
}
