package app.errand.wake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.errand.Notifications
import app.errand.Prefs

/** Android forbids starting a microphone service at boot; offer a one-tap restart unless the assistant service already did it. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { app.errand.Reminders.rearm(context); app.errand.PlaceWatch.rearm(context); app.errand.watch.WatchLinkService.update(context); return }
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        app.errand.Reminders.rearm(context)
        app.errand.PlaceWatch.rearm(context)
        app.errand.watch.WatchLinkService.update(context)
        if (!Prefs(context).wakeEnabled) return
        val appContext = context.applicationContext
        val pending = goAsync()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!WakeWordService.running) Notifications.postResume(appContext)
            pending.finish()
        }, 5000)
    }
}
