package app.errand.wake

import app.errand.tr

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import app.errand.Launcher
import app.errand.MainActivity
import app.errand.Notifications
import app.errand.Prefs
import app.errand.R
import app.errand.speech.MicHub

/**
 * Keeps the microphone open and listens for the wake phrase with sherpa-onnx's keyword spotter (a small model bundled
 * in the app), then opens the assistant.
 */
class WakeWordService : Service(), WakeBus.Client {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private var phrase = Prefs.DEFAULT_WAKE_PHRASE
    private var mic: Pair<Float, Int>? = null
    /** The sensitivity the spotter was built with. */
    private var sensitivity: String? = null
    private var kws: KwsSpotter? = null
    private var kwsMicHeld = false
    private var screenOn = true
    /** Bumped on every stop, so a phrase the spotter reports after a session has stopped is ignored. */
    private var session = 0

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            if (shouldListen()) startSpotting() else stopSpotting()
        }
    }
    private var charging = false
    private var waitingShown: Boolean? = null

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            charging = i.action == Intent.ACTION_POWER_CONNECTED
            conditionsChanged()
        }
    }
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = conditionsChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = conditionsChanged()
    }

    private fun isCharging(): Boolean {
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        return b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    /** The "When to listen" setting allows listening right now. */
    private fun conditionsMet(): Boolean {
        val bt by lazy { prefs.wakeDevices.let { want -> want.isNotEmpty() && app.errand.Announcer.connectedNames(this).any { it in want } } }
        return when (prefs.wakeWhen) {
            "charging" -> charging
            "bluetooth" -> bt
            "either" -> charging || bt
            else -> true
        }
    }

    private fun conditionsChanged() {
        handler.post {
            if (!running) return@post
            val met = conditionsMet()
            if (waitingShown != !met) {
                waitingShown = !met
                getSystemService(android.app.NotificationManager::class.java).notify(Notifications.ID_WAKE, notification())
            }
            if (shouldListen()) startSpotting() else stopSpotting()
        }
    }

    private val safetyResume = Runnable { if (!WakeBus.paused) startSpotting() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        Notifications.ensureChannels(this)
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(screenReceiver, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
        charging = isCharging()
        registerReceiver(powerReceiver, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) })
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(deviceCallback, handler)
        WakeBus.client = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.wakeEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            // Android 10 has no microphone type, and lets any foreground service listen.
            if (Build.VERSION.SDK_INT >= 30) startForeground(Notifications.ID_WAKE, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(Notifications.ID_WAKE, notification())
        } catch (e: Exception) {
            // Started from the background without an exemption: ask the user for a tap instead.
            Notifications.postResume(this)
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        Notifications.cancelResume(this)
        val newPhrase = prefs.wakePhrase
        val newMic = prefs.micGain to prefs.micSource
        val newSensitivity = prefs.wakeSensitivity
        if (newPhrase != phrase || newMic != mic || newSensitivity != sensitivity) { phrase = newPhrase; mic = newMic; sensitivity = newSensitivity; stopSpotting() }
        waitingShown = null
        conditionsChanged() // settings may have changed
        startSpotting()
        return START_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, Notifications.CHANNEL_WAKE)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(if (conditionsMet()) tr(R.string.wake_word__listening_for, prefs.wakePhrase) else waitingText())
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, tr(R.string.wake_word__turn_off), stop).build())
            .setOngoing(true)
            .build()
    }

    private fun waitingText() = when (prefs.wakeWhen) {
        "charging" -> tr(R.string.wake_word__wake_word_waiting_until_the_phone)
        "bluetooth" -> tr(R.string.wake_word__wake_word_waiting_for, prefs.wakeDevices.joinToString(tr(R.string.word_or)).ifEmpty { tr(R.string.a_chosen_bt_device) })
        else -> tr(R.string.wake_word__wake_word_waiting_for_charging_or, prefs.wakeDevices.joinToString(tr(R.string.word_or)).ifEmpty { tr(R.string.a_chosen_device) })
    }

    private var heardEndAt: Long? = null

    /**
     * Turns the screen on (and ends a screensaver/doze), so the card can come to the front: on a smart display the
     * screen is usually dozing when the wake word is heard.
     */
    @Suppress("DEPRECATION") // the only way for a service to light the screen
    private fun wakeScreen() = runCatching {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isInteractive) return@runCatching
        pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "commander:wake")
            .acquire(5_000)
    }

    private fun shouldListen() = !WakeBus.paused && (screenOn || prefs.wakeScreenOff) && conditionsMet()

    private var failures = 0

    private fun startSpotting() {
        if (kws != null || !shouldListen()) return
        try {
            MicHub.acquire(prefs.micGain, prefs.micSource); kwsMicHeld = true
            val id = session
            kws = KwsSpotter(this, phrase, prefs.wakeSensitivity, onFailed = { e ->
                if (id == session) { Log.w(TAG, "keyword spotter failed ($e)"); retryLater() }
            }) { endAt ->
                if (id == session && kws != null) { Log.i(TAG, "keyword spotter heard the phrase: open"); failures = 0; heardEndAt = endAt; trigger() }
            }.also { it.start() }
        } catch (e: Exception) {
            Log.w(TAG, "keyword spotter failed ($e)")
            retryLater()
        }
    }

    /** The microphone may be busy (a call, another app): try again a little later, a few times. */
    private fun retryLater() {
        stopSpotting()
        if (++failures <= 10) handler.postDelayed({ if (running) startSpotting() }, 5000L * failures) else stopSelf()
    }

    private fun stopSpotting() {
        session++
        kws?.stop(); kws = null
        if (kwsMicHeld) { kwsMicHeld = false; MicHub.release() }
    }

    private fun trigger() {
        MicHub.markWake(heardEndAt ?: android.os.SystemClock.elapsedRealtime())
        heardEndAt = null
        stopSpotting()
        wakeScreen()
        Launcher.launch(this)
        // If nothing claims the microphone (the card didn't open), start listening again.
        handler.removeCallbacks(safetyResume)
        handler.postDelayed(safetyResume, 8000)
    }

    override fun pauseListening() { handler.removeCallbacks(safetyResume); stopSpotting() }
    override fun resumeListening() { startSpotting() }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        stopSpotting()
        if (WakeBus.client === this) WakeBus.client = null
        unregisterReceiver(screenReceiver)
        unregisterReceiver(powerReceiver)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(deviceCallback)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.errand.STOP_WAKE"
        private const val TAG = "WakeWord"
        @Volatile var running = false

        fun start(context: Context) { context.startForegroundService(Intent(context, WakeWordService::class.java)) }
        fun stop(context: Context) { context.stopService(Intent(context, WakeWordService::class.java)) }
    }
}
