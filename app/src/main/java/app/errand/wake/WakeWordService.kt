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
import app.errand.speech.VoskModel
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import app.errand.speech.MicService
import app.errand.speech.MicHub

/**
 * Keeps the microphone open and listens for the wake phrase with Vosk, restricted to a tiny
 * grammar (the phrase or "unknown"), then opens the assistant.
 */
class WakeWordService : Service(), WakeBus.Client {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private var recognizer: Recognizer? = null
    private var speech: MicService? = null
    private var phrase = Prefs.DEFAULT_WAKE_PHRASE
    private var mic: Pair<Float, Int>? = null
    /** Which engine is listening: "vosk" or "kws" (sherpa-onnx keyword spotter), plus its sensitivity. */
    private var engine: Pair<String, String>? = null
    private var kws: KwsSpotter? = null
    private var kwsMicHeld = false
    private var screenOn = true
    /** Bumped on every stop, so results Vosk posts after a session has stopped are ignored. */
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
            startForeground(Notifications.ID_WAKE, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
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
        val newEngine = prefs.wakeEngine to prefs.wakeSensitivity
        if (newPhrase != phrase || newMic != mic || newEngine != engine) { phrase = newPhrase; mic = newMic; engine = newEngine; stopSpotting() }
        waitingShown = null
        conditionsChanged() // settings may have changed
        loadModel()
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

    private var loadAttempts = 0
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

    /** Shared storage can be slow to come up after boot: retry the model for a few minutes before giving up. */
    private fun loadModel() {
        if (prefs.wakeEngine == "kws") { startSpotting(); return } // bundled in the APK: nothing to wait for
        VoskModel.load(this, { loadAttempts = 0; startSpotting() }, { msg ->
            if (++loadAttempts <= 10) {
                android.util.Log.w("WakeWord", "model not ready ($msg); retrying")
                handler.postDelayed({ if (running) loadModel() }, 20_000)
            } else stopSelf()
        })
    }

    private fun shouldListen() = !WakeBus.paused && (screenOn || prefs.wakeScreenOff) && conditionsMet()

    private fun startSpotting() {
        if (speech != null || kws != null || !shouldListen()) return
        if (prefs.wakeEngine == "kws") startKws() else startVosk()
    }

    /** The keyword spotter: if it can't start (say, a phrase it can't spell), Vosk listens instead. */
    private fun startKws() {
        try {
            MicHub.acquire(prefs.micGain, prefs.micSource); kwsMicHeld = true
            val id = session
            kws = KwsSpotter(this, phrase, prefs.wakeSensitivity, onFailed = { e ->
                if (id == session) { Log.w(TAG, "keyword spotter failed ($e); using Vosk"); stopSpotting(); startVosk() }
            }) { endAt ->
                if (id == session && kws != null) { Log.i(TAG, "keyword spotter heard the phrase: open"); heardEndAt = endAt; trigger() }
            }.also { it.start() }
        } catch (e: Exception) {
            Log.w(TAG, "keyword spotter failed ($e); using Vosk")
            kws = null
            if (kwsMicHeld) { kwsMicHeld = false; MicHub.release() }
            startVosk()
        }
    }

    private fun startVosk() {
        if (speech != null || !shouldListen()) return
        VoskModel.load(this, { model ->
            if (speech != null || !shouldListen()) return@load
            try {
                val grammar = JSONArray(WakeGrammar.phrases(phrase)).toString()
                val r = synchronized(VoskModel.lock) { Recognizer(model, 16000f, grammar) }.also { recognizer = it }
                r.setWords(true) // per-word confidence in full results
                speech = MicService(r, 16000, prefs.micGain, prefs.micSource, name = "wake").also { it.startListening(Session(session)) }
            } catch (e: Exception) {
                stopSpotting()
                handler.postDelayed({ startSpotting() }, 5000)
            }
        }, { })
    }

    private fun stopSpotting() {
        session++
        kws?.stop(); kws = null
        if (kwsMicHeld) { kwsMicHeld = false; MicHub.release() }
        // cancel() stops and waits for Vosk's audio thread; shutdown() alone only releases the microphone, and
        // closing the recognizer while that thread still feeds it crashes the app inside Kaldi.
        speech?.let { it.cancel(); it.shutdown() }; speech = null
        recognizer?.let { r -> synchronized(VoskModel.lock) { r.close() } }; recognizer = null
    }

    /** Partial results carry no confidence: used only when "Pause after the wake phrase" is off. */
    private fun heardPartial(json: String?): Boolean {
        val text = json?.let { runCatching { JSONObject(it).optString("partial") }.getOrNull() } ?: return false
        return " $text ".contains(" $phrase ")
    }

    /** A full result counts only if the phrase's words were each heard with enough confidence. */
    private fun heard(json: String?): Boolean {
        val o = json?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return false
        val text = o.optString("text")
        if (text.isEmpty()) return false
        val list = o.optJSONArray("result") ?: return false
        val words = (0 until list.length()).map { list.getJSONObject(it).let { w -> w.optString("word") to w.optDouble("conf", 0.0) } }
        val conf = WakeGrammar.match(words, phrase)
        // When the phrase ended in the audio: the command starts there, even if this result came after it.
        heardEndAt = WakeGrammar.endIndex(words, phrase)?.let { i -> speech?.timeAt(list.getJSONObject(i).optDouble("end")) }
        val need = WakeGrammar.threshold(prefs.wakeSensitivity)
        if (conf != null) Log.i(TAG, "heard \"$text\", phrase confidence %.2f, need %.2f: %s".format(conf, need, if (conf >= need) "open" else "ignored"))
        return conf != null && conf >= need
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

    /** Vosk's callbacks for one listening session; they do nothing once that session has stopped. */
    private inner class Session(private val id: Int) : RecognitionListener {
        private val live get() = id == session && speech != null
        override fun onPartialResult(hypothesis: String?) { if (live && !prefs.wakeRequirePause && heardPartial(hypothesis)) trigger() }
        override fun onResult(hypothesis: String?) { if (live && heard(hypothesis)) trigger() }
        override fun onFinalResult(hypothesis: String?) { if (live && heard(hypothesis)) trigger() }
        override fun onError(exception: Exception?) { if (live) { stopSpotting(); handler.postDelayed({ startSpotting() }, 3000) } }
        override fun onTimeout() { if (live) { stopSpotting(); startSpotting() } }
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
