package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import app.errand.Prefs

/**
 * Keeps other audio (music, podcasts) quiet for the whole time you and Commander are talking: while the card is
 * open (listening, thinking, answering, follow-up questions) and while anything is spoken (replies, reminders).
 * Each part [acquire]s it with a tag and [release]s it; other audio comes back shortly after the last one lets go.
 *
 * - "pause": asks for transient audio focus, so players pause. A player that keeps going anyway (still playing a
 *   moment later, while Commander isn't speaking) gets a pause key press, and a play key press afterwards.
 * - "duck": asks players to lower themselves, and also turns the music volume down to a tenth whenever that can't
 *   quieten Commander's own voice: always over the Bluetooth call path (the car), otherwise while listening.
 *   The volume is put back afterwards, unless you changed it yourself in the meantime.
 * - "off": leaves other audio alone.
 *
 * Safe to call from any thread; the work happens on the main thread.
 */
object OtherAudio {
    private const val TAG = "Errand"
    private const val RELEASE_DELAY_MS = 1200L
    private const val PAUSE_CHECK_MS = 800L

    private val main = Handler(Looper.getMainLooper())
    private val holders = mutableSetOf<String>()
    private var request: AudioFocusRequest? = null
    private var requestedOverBt = false
    private var mode = "off"
    private var speaking = false
    private var savedMusicVolume = -1
    private var loweredTo = -1
    private var pausedByKey = false
    private val release = Runnable { releaseNow() }
    private val checkPaused = Runnable { pauseIfStillPlaying() }

    private lateinit var app: Context
    private fun audio() = app.getSystemService(AudioManager::class.java)

    private fun onMain(block: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block) }

    fun init(context: Context) { if (!::app.isInitialized) app = context.applicationContext }

    /** Starts (or keeps) other audio quiet on behalf of [tag], e.g. "card" or "speech". */
    fun acquire(context: Context, tag: String) {
        init(context)
        onMain {
            main.removeCallbacks(release)
            holders += tag
            if (request == null) {
                mode = runCatching { Prefs(app).otherAudio }.getOrDefault("duck")
                if (mode != "off") requestFocus(tag)
            }
            refresh()
        }
    }

    /** [tag] is done; other audio comes back shortly after the last holder lets go, unless someone acquires again. */
    fun release(tag: String) = onMain {
        holders -= tag
        if (holders.isEmpty()) { main.removeCallbacks(release); main.postDelayed(release, RELEASE_DELAY_MS) }
    }

    /** Commander's own voice started or stopped. */
    fun speaking(on: Boolean) = onMain { speaking = on; refresh() }

    /** Something changed (the Bluetooth call path opened or closed, listening started): re-apply the rules. */
    fun update() = onMain { refresh() }

    private fun requestFocus(why: String) {
        val overBt = BtAudio.active
        val attrs = AudioAttributes.Builder()
            .setUsage(if (overBt) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val gain = if (mode == "pause") AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        val req = AudioFocusRequest.Builder(gain).setAudioAttributes(attrs).setOnAudioFocusChangeListener { }.build()
        val result = runCatching { audio().requestAudioFocus(req) }.onFailure { Log.w(TAG, "audio focus request failed", it) }.getOrNull()
        Log.i(TAG, "other audio: $mode for $why, bt=$overBt (focus ${if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) "granted" else "refused"})")
        // Take the new focus before giving up the old, so nothing gets a moment at full volume in between.
        val old = request
        request = req; requestedOverBt = overBt
        old?.let { runCatching { audio().abandonAudioFocusRequest(it) } }
    }

    private fun refresh() {
        if (!::app.isInitialized || request == null) return
        if (requestedOverBt != BtAudio.active) requestFocus("bluetooth change")
        when (mode) {
            // Turning the music stream down would turn Commander down too, unless it speaks over the call path.
            "duck" -> if (BtAudio.active || !speaking) lowerMusic() else restoreMusic()
            "pause" -> if (!speaking) { main.removeCallbacks(checkPaused); main.postDelayed(checkPaused, PAUSE_CHECK_MS) }
        }
    }

    private fun lowerMusic() {
        if (savedMusicVolume >= 0) return
        val am = audio()
        if (!am.isMusicActive) return
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = (now / 10).coerceAtLeast(1)
        if (target >= now) return
        savedMusicVolume = now; loweredTo = target
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        Log.i(TAG, "other audio: music volume $now -> $target")
    }

    private fun restoreMusic() {
        if (savedMusicVolume < 0) return
        val am = audio()
        // Only put the volume back if nobody changed it in the meantime.
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == loweredTo)
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0) }
        savedMusicVolume = -1; loweredTo = -1
    }

    /** Pause mode: a player that kept going despite losing audio focus gets a pause key press. */
    private fun pauseIfStillPlaying() {
        if (request == null || mode != "pause" || speaking || pausedByKey) return
        val am = audio()
        if (!am.isMusicActive) return
        Log.i(TAG, "other audio: still playing after the focus request; pressing pause")
        mediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
        pausedByKey = true
    }

    private fun mediaKey(am: AudioManager, code: Int) = runCatching {
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    private fun releaseNow() {
        if (!::app.isInitialized || holders.isNotEmpty()) return
        main.removeCallbacks(checkPaused)
        val am = audio()
        restoreMusic()
        request?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        request = null
        if (pausedByKey) { pausedByKey = false; mediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY) }
        Log.i(TAG, "other audio: released")
    }
}
