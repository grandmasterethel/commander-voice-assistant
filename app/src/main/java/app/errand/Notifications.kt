package app.errand

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.errand.wake.WakeWordService

object Notifications {
    const val CHANNEL_WAKE = "wake"
    const val CHANNEL_ALERTS = "alerts"
    const val ID_WAKE = 1
    const val ID_RESUME = 2
    const val ID_TAP_TO_TALK = 3
    const val ID_SMS_FAILED = 4

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_WAKE, tr(R.string.notificati_wake_word_listening), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, tr(R.string.notificati_commander_alerts), NotificationManager.IMPORTANCE_HIGH))
    }

    /** Android won't let the microphone service start in the background (e.g. after a reboot); a tap on this restarts it. */
    fun postResume(context: Context) {
        ensureChannels(context)
        val pi = PendingIntent.getForegroundService(context, 0, Intent(context, WakeWordService::class.java), PendingIntent.FLAG_IMMUTABLE)
        notify(context, ID_RESUME, Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(tr(R.string.notificati_wake_word_is_paused))
            .setContentText(tr(R.string.notificati_tap_to_start_listening_again))
            .setContentIntent(pi).setAutoCancel(true).build())
    }

    /** Fallback when Errand isn't the default assistant and Android blocks opening the card from the background. */
    fun postTapToTalk(context: Context) {
        ensureChannels(context)
        val pi = PendingIntent.getActivity(context, 0, Intent(context, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        notify(context, ID_TAP_TO_TALK, Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(tr(R.string.notificati_tap_to_talk))
            .setContentText(tr(R.string.notificati_make_commander_your_default_assistant_to))
            .setTimeoutAfter(15_000)
            .setContentIntent(pi).setAutoCancel(true).build())
    }

    /** A text Commander sent didn't go out: tap to open it in the messaging app and send it by hand. */
    fun postSmsFailed(context: Context, name: String, number: String, body: String) {
        ensureChannels(context)
        val compose = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:$number")).putExtra("sms_body", body)
        val tap = PendingIntent.getActivity(context, number.hashCode(), compose, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notify(context, ID_SMS_FAILED, Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(tr(R.string.notificati_your_message_to_wasn_t_sent, name.ifEmpty { number }))
            .setContentText(tr(R.string.notificati_tap_to_open_it_and_send))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build())
    }

    fun cancelTapToTalk(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID_TAP_TO_TALK)
    fun cancelResume(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID_RESUME)

    private fun notify(context: Context, id: Int, n: Notification) =
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
}
