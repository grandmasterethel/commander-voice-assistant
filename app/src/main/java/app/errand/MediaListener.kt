package app.errand

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Empty notification listener. Granting Errand notification access lets it reach music apps'
 * active media sessions, which can start a song directly when the app's search screen won't.
 */
class MediaListener : NotificationListenerService() {
    companion object {
        fun component(context: Context) = ComponentName(context, MediaListener::class.java)
        fun enabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it) == component(context) }
        }
    }
}
