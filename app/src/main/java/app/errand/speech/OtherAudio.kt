package app.errand.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Quietens other audio (music, podcasts) while Commander is speaking, then lets it carry on.
 *
 * - "pause": asks for transient audio focus, so well-behaved players pause and resume afterwards.
 * - "duck": asks players to lower themselves (Android lowers them to roughly a fifth). When replies go out
 *   over the Bluetooth call path, the music volume itself is also turned down to a tenth and put back after,
 *   which the speech isn't affected by. (Without Bluetooth, speech and music share one volume, so that part
 *   is skipped.)
 * - "off": leaves other audio alone.
 */
object OtherAudio {
    private const val TAG = "Errand"
    private const val RELEASE_DELAY_MS = 1200L

    private val main = Handler(Looper.getMainLooper())
    private var request: AudioFocusRequest? = null
    private var savedMusicVolume = -1
    private var loweredTo = -1
    private val release = Runnable { releaseNow() }

    private lateinit var app: Context
    private fun audio() = app.getSystemService(AudioManager::class.java)

    fun init(context: Context) { app = context.applicationContext }

    /** Called just before speaking. [mode] is "pause", "duck" or "off". */
    fun hold(mode: String, overBluetooth: Boolean) {
        if (!::app.isInitialized) return
        main.removeCallbacks(release)
        if (mode == "off" || request != null) return
        val am = audio()
        val attrs = AudioAttributes.Builder()
            .setUsage(if (overBluetooth) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val gain = if (mode == "pause") AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        val req = AudioFocusRequest.Builder(gain).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { } .build()
        runCatching { am.requestAudioFocus(req) }.onFailure { Log.w(TAG, "audio focus request failed", it) }
        request = req
        if (mode == "duck" && overBluetooth && am.isMusicActive) {
            val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val target = (now / 10).coerceAtLeast(1)
            if (target < now) {
                savedMusicVolume = now; loweredTo = target
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
            }
        }
    }

    /** Called when speech ends; gives other audio back shortly after, unless more speech follows. */
    fun releaseSoon() {
        main.removeCallbacks(release)
        main.postDelayed(release, RELEASE_DELAY_MS)
    }

    private fun releaseNow() {
        val am = if (::app.isInitialized) audio() else return
        if (savedMusicVolume >= 0) {
            // Only put the volume back if nobody changed it in the meantime.
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == loweredTo)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0) }
            savedMusicVolume = -1; loweredTo = -1
        }
        request?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        request = null
    }
}
