package app.errand.speech

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Listening and replying through a Bluetooth car kit or headset (the hands-free profile), the way a phone
 * call does: the car's microphone hears you and replies come out of the car's speakers, even if the car
 * stereo is on the radio. Without this, Android uses the phone's own microphone and plays replies as media.
 *
 * With the Nearby devices permission it also uses Bluetooth voice recognition mode, which is what a car's
 * steering-wheel voice button expects, and which shows the car that the assistant is listening.
 */
object BtAudio {
    private const val TAG = "Errand"
    private val main = Handler(Looper.getMainLooper())

    private var headset: BluetoothHeadset? = null
    private var vrDevice: BluetoothDevice? = null
    private var routed = false
    private var waiting: Runnable? = null
    private var listener: AudioManager.OnCommunicationDeviceChangedListener? = null

    /**
     * Always the application's AudioManager: Android tracks setCommunicationDevice() per AudioManager
     * instance, so clearing through a different one (e.g. an activity's) would leave the route held.
     */
    private fun audio(context: Context): AudioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    /** True while listening and replies go over Bluetooth; speech and sounds then use the call audio path. */
    @Volatile var active = false
        private set

    /** Start connecting to the headset profile early, so it's ready when needed. */
    fun init(context: Context) {
        if (headset != null || !canConnect(context)) return
        val bm = context.getSystemService(BluetoothManager::class.java) ?: return
        runCatching {
            bm.adapter?.getProfileProxy(context.applicationContext, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { headset = proxy as BluetoothHeadset }
                override fun onServiceDisconnected(profile: Int) { headset = null }
            }, BluetoothProfile.HEADSET)
        }
    }

    private fun canConnect(context: Context) =
        app.errand.Compat.granted(context, Manifest.permission.BLUETOOTH_CONNECT)

    // Routing to a headset needs Android 12's communication-device API; on Android 11 the device's own microphone is used.
    private fun device(am: AudioManager): AudioDeviceInfo? = if (Build.VERSION.SDK_INT < 31) null else am.availableCommunicationDevices.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }

    /** Whether a Bluetooth car kit or headset with a microphone is connected. */
    fun available(context: Context) = device(audio(context)) != null

    /**
     * Route the microphone and replies to Bluetooth, then call [ready] (true if it worked). Gives up after a few
     * seconds and carries on with the phone's own microphone.
     */
    @android.annotation.SuppressLint("MissingPermission") // checked by canConnect(); failures are caught
    fun start(context: Context, ready: (Boolean) -> Unit) {
        val am = audio(context)
        if (active) { ready(true); return }
        if (Build.VERSION.SDK_INT < 31) { ready(false); return }
        val target = device(am) ?: run { ready(false); return }
        init(context)

        // Voice recognition mode on the hands-free link, if we may (needs Nearby devices permission).
        val hs = headset
        if (hs != null && canConnect(context)) runCatching {
            hs.connectedDevices.firstOrNull()?.let { d -> if (hs.startVoiceRecognition(d)) vrDevice = d }
        }.onFailure { Log.w(TAG, "bluetooth voice recognition: $it") }

        var finished = false
        fun finish(ok: Boolean) {
            if (finished) return
            finished = true
            waiting?.let(main::removeCallbacks); waiting = null
            listener?.let { runCatching { am.removeOnCommunicationDeviceChangedListener(it) } }; listener = null
            active = ok
            Log.i(TAG, "bluetooth audio: ${if (ok) "on" else "not available"}")
            if (!ok) release(context)
            // The car needs a moment after the link opens before audio flows both ways.
            main.postDelayed({ ready(ok) }, if (ok) 400 else 0)
        }

        val l = AudioManager.OnCommunicationDeviceChangedListener { d -> if (d?.id == target.id) main.post { finish(true) } }
        listener = l
        am.addOnCommunicationDeviceChangedListener(context.mainExecutor, l)
        routed = am.setCommunicationDevice(target)
        if (!routed && vrDevice == null) { finish(false); return }
        if (am.communicationDevice?.id == target.id && routed) main.postDelayed({ finish(true) }, 600)
        waiting = Runnable { finish(am.communicationDevice?.id == target.id || vrDevice != null) }.also { main.postDelayed(it, 3000) }
    }

    /** Hand the audio back (so music returns to the car stereo) once any reply has finished playing. */
    fun releaseWhenQuiet(context: Context) {
        val app = context.applicationContext
        val started = System.currentTimeMillis()
        fun check() {
            if ((Speaker.speaking || Earcons.playing) && System.currentTimeMillis() - started < 60_000) main.postDelayed(::check, 250)
            else main.postDelayed({ release(app) }, 300)
        }
        check()
    }

    @android.annotation.SuppressLint("MissingPermission") // only stops what start() began, and failures are caught
    fun release(context: Context) {
        waiting?.let(main::removeCallbacks); waiting = null
        if (Build.VERSION.SDK_INT < 31) { active = false; return }
        val am = audio(context)
        listener?.let { runCatching { am.removeOnCommunicationDeviceChangedListener(it) } }; listener = null
        vrDevice?.let { d -> runCatching { headset?.stopVoiceRecognition(d) } }; vrDevice = null
        if (routed) runCatching { am.clearCommunicationDevice() }
        routed = false
        active = false
        Log.i(TAG, "bluetooth audio: released")
    }
}
