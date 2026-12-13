package app.errand

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Notification listener. Granting Commander notification access lets it reach music apps'
 * active media sessions (to start a song directly when the app's search screen won't), and
 * read notifications and messages aloud when asked.
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() { instance = this }
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification) {
        runCatching { Announcer.onPosted(this, sbn) }.onFailure { android.util.Log.w("Errand", "announce: $it") }
    }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    companion object {
        /** Set while Android has the listener connected; used to read notifications aloud. */
        @Volatile var instance: MediaListener? = null

        fun component(context: Context) = ComponentName(context, MediaListener::class.java)
        fun enabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it) == component(context) }
        }
    }
}
