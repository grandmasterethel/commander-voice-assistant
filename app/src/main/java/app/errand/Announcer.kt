package app.errand

import android.app.Notification
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Offers to read new messages aloud while a chosen Bluetooth device (say, the car) is connected:
 * "New message from Sam. Shall I read it?". Fed by [MediaListener].
 */
object Announcer {
    const val EXTRA_KEY = "announce_key"
    const val EXTRA_SINCE = "announce_since"

    private val main = Handler(Looper.getMainLooper())
    /** Newest message time already announced (or skipped), per notification. */
    private val seen = HashMap<String, Long>()
    private var pending: Runnable? = null
    private var pendingKey: String? = null
    private var pendingSince = 0L

    private val btTypes = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
    )

    /** Names of the Bluetooth audio devices connected right now. */
    fun connectedNames(context: Context): Set<String> =
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type in btTypes }.map { it.productName.toString() }.filter { it.isNotBlank() }.toSet()

    private fun newestMessageTime(n: Notification, fallback: Long): Long {
        val arr = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return fallback
        return Notification.MessagingStyle.Message.getMessagesFromBundleArray(arr)
            .filter { it.senderPerson != null } // not your own replies
            .maxOfOrNull { it.timestamp } ?: 0L
    }

    fun onPosted(context: Context, sbn: StatusBarNotification) {
        val n = sbn.notification
        val isMessage = n.category == Notification.CATEGORY_MESSAGE || n.extras.containsKey(Notification.EXTRA_MESSAGES)
        if (!isMessage || sbn.packageName == context.packageName) return
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return

        val newest = newestMessageTime(n, sbn.postTime)
        val before = seen[sbn.key] ?: 0L
        if (newest <= before) return // an update to something already announced, or our own reply
        seen[sbn.key] = newest
        if (System.currentTimeMillis() - newest > 2 * 60_000L) return // old message re-posted

        val prefs = Prefs(context)
        val wanted = prefs.announceDevices
        if (wanted.isEmpty()) return
        val connected = connectedNames(context)
        if (connected.none { it in wanted }) return
        val am = context.getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_NORMAL) return // on a call
        if (AssistActivity.showing) return // already talking to Commander

        // Several messages in a burst: announce once, after it settles, and read them all.
        val since = if (pending != null && pendingKey == sbn.key) pendingSince else if (before == 0L) newest - 1 else before
        pending?.let(main::removeCallbacks)
        val app = context.applicationContext
        pendingKey = sbn.key; pendingSince = since
        pending = Runnable {
            pending = null; pendingKey = null
            Log.i("Errand", "announcing a new message")
            Launcher.launch(app, Bundle().apply { putString(EXTRA_KEY, sbn.key); putLong(EXTRA_SINCE, since) })
        }.also { main.postDelayed(it, 1500) }
    }
}
