package app.errand.watch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log

/**
 * Rings until it's stopped, or for five minutes. The sound and vibration are made here and not by the notification,
 * because Wear OS keeps notifications quiet while the watch is off the wrist: an alarm must ring on the charger too.
 */
class RingService : Service() {
    private var player: MediaPlayer? = null
    private var light: PowerManager.WakeLock? = null
    private val main = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Two going off together ring as one, with both names.
        intent?.getStringExtra("name")?.let { n -> ringing = (ringing.orEmpty().split("\n") + n).filter { it.isNotEmpty() }.distinct().joinToString("\n") }
        val note = notification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED) else startForeground(ID, note)
        if (ringing == null) { stopSelf(); return START_NOT_STICKY }
        main.removeCallbacks(giveUp); main.postDelayed(giveUp, RING_MS)
        if (light == null) begin()
        return START_NOT_STICKY
    }

    private fun begin() {
        Log.i("Errand", "ringing: $ringing")
        @Suppress("DEPRECATION") // the only way to light the screen when the system won't bring RingActivity up
        light = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "commander:ring").apply { acquire(RING_MS) }
        val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 300, 500, 900), 0), alarm)
        val sound = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getValidRingtoneUri(this) ?: return
        player = MediaPlayer().apply {
            runCatching { setAudioAttributes(alarm); setDataSource(this@RingService, sound); isLooping = true; prepare(); start() }
                .onFailure { Log.w("Errand", "no alarm sound, vibrating only: $it") }
        }
    }

    private fun notification(): Notification {
        val say = Texts(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, say(R.string.rings_channel), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        val screen = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getBroadcast(this, 0, Intent(this, RingReceiver::class.java).setAction(Rings.STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(ringing.orEmpty())
            .setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(screen, true).setContentIntent(screen).setDeleteIntent(stop)
            .addAction(Notification.Action.Builder(null, say(R.string.stop), stop).build()).build()
    }

    override fun onDestroy() {
        super.onDestroy()
        ringing = null
        main.removeCallbacks(giveUp)
        getSystemService(Vibrator::class.java).cancel()
        player?.let { p -> runCatching { p.stop() }; p.release() }
        light?.let { if (it.isHeld) it.release() }
        onStopped?.invoke()
    }

    companion object {
        /** What's ringing now, a name on each line; null: nothing. */
        @Volatile var ringing: String? = null; private set
        /** Tells [RingActivity] to close. */
        var onStopped: (() -> Unit)? = null
        private const val CHANNEL = "ringing"
        private const val ID = 1
        private const val RING_MS = 5 * 60_000L

        fun start(c: Context, name: String) { c.startForegroundService(Intent(c, RingService::class.java).putExtra("name", name)) }
        fun stop(c: Context) { c.stopService(Intent(c, RingService::class.java)) }
    }
}
