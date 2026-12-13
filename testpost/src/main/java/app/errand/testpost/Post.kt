package app.errand.testpost

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
                val id = (System.nanoTime() % 100000).toInt()
                // A fake reply button, like real messaging apps have. It only logs what it receives.
                val replyPi = PendingIntent.getBroadcast(this, id,
                    Intent(this, ReplyReceiver::class.java).putExtra("id", id).putExtra("who", who),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val action = Notification.Action.Builder(null, "Reply", replyPi)
                    .addRemoteInput(RemoteInput.Builder(ReplyReceiver.KEY).setLabel("Reply").build())
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                    .build()
                b.setCategory(Notification.CATEGORY_MESSAGE)
                    .setStyle(Notification.MessagingStyle(me).addMessage(text, System.currentTimeMillis(), them))
                    .addAction(action)
                nm.notify(id, b.build())
                finish()
                return
            }
            "email" -> b.setCategory(Notification.CATEGORY_EMAIL).setContentTitle(who).setContentText(text)
            else -> b.setContentTitle(who).setContentText(text)
        }
        nm.notify((System.nanoTime() % 100000).toInt(), b.build())
        finish()
    }
}

/** Receives a "reply" from Commander: logs it and marks the notification as replied. Sends nothing. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY)
        android.util.Log.i("TestPost", "reply to ${intent.getStringExtra("who")}: $text")
        context.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("id", 0))
    }
    companion object { const val KEY = "reply_text" }
}
