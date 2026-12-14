package app.errand.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * One shared microphone for the wake word and Commander's own recognizer.
 *
 * Closing the microphone when the wake word is heard and opening it again for the command loses the first word or
 * two: opening the card, building a recognizer and restarting the audio path (far-field processing on an Echo Show)
 * takes a second or more on a slow device. Instead the hub keeps recording through the hand-over and keeps the last
 * few seconds, so the command recognizer can start from the moment the wake phrase ended.
 *
 * Users [acquire] and [release] it; it keeps recording for [GRACE_MS] after the last release, to bridge the gap
 * between the wake word letting go and the card taking over. Consumers are called on the hub's audio thread.
 */
object MicHub {
    const val RATE = 16000
    private const val CHUNK = RATE / 10 // 100 ms
    private const val KEEP_MS = 4000L
    private const val GRACE_MS = 4000L

    /** [endAt]: elapsed realtime when the chunk's last sample was recorded. */
    fun interface Consumer { fun onAudio(chunk: ShortArray, endAt: Long) }
    const val CHUNK_MS = 100L

    private class Chunk(val at: Long, val data: ShortArray)

    private val lock = Object()
    private var users = 0
    private var config: Pair<Float, Int>? = null
    private var record: AudioRecord? = null
    private var reader: Thread? = null
    private val ring = ArrayDeque<Chunk>()
    private val consumers = mutableListOf<Consumer>()
    private val timer = HandlerThread("MicHubTimer").apply { start() }
    private val handler = Handler(timer.looper)
    private val stopLater = Runnable { synchronized(lock) { if (users == 0) closeLocked() } }

    @Volatile private var wakeAt = 0L

    /** The wake phrase ended at [at] (elapsed realtime): the command that follows starts from there. */
    fun markWake(at: Long = SystemClock.elapsedRealtime()) { wakeAt = at }

    /**
     * Where the next command recognizer should start, once: shortly before the wake phrase was recognised (the
     * recognizer only reports it after a short silence), or null if it wasn't recent.
     */
    fun takeWakeReplay(): Long? {
        val at = wakeAt; wakeAt = 0L
        return if (at != 0L && SystemClock.elapsedRealtime() - at < 6000) at - 100 else null
    }

    /** Starts (or keeps) recording with [gain] and [source]. Throws if the microphone can't be opened. */
    @SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
    fun acquire(gain: Float, source: Int) = synchronized(lock) {
        handler.removeCallbacks(stopLater)
        users++
        if (record != null && config != gain to source) closeLocked()
        if (record == null) {
            val r = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, CHUNK * 2 * 4)
            if (r.state == AudioRecord.STATE_UNINITIALIZED) { r.release(); users--; throw java.io.IOException("Couldn't open the microphone") }
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                r.release(); users--; throw java.io.IOException("Failed to start recording. Microphone might be already in use.")
            }
            record = r; config = gain to source
            reader = Thread({ readLoop(r, gain) }, "MicHub").also { it.start() }
        }
    }

    fun release() = synchronized(lock) {
        if (users > 0) users--
        if (users == 0) { handler.removeCallbacks(stopLater); handler.postDelayed(stopLater, GRACE_MS) }
    }

    /** Stops recording now, e.g. when another app needs the microphone. */
    fun closeNow() = synchronized(lock) { users = 0; closeLocked() }

    /**
     * Adds [c]; if [replayFrom] (elapsed realtime) is given, first delivers the buffered audio from then on, so
     * speech that began before the consumer was ready isn't lost.
     */
    fun subscribe(c: Consumer, replayFrom: Long? = null) = synchronized(lock) {
        if (replayFrom != null) ring.filter { it.at > replayFrom }.forEach { c.onAudio(it.data, it.at) }
        consumers += c
    }

    fun unsubscribe(c: Consumer) = synchronized(lock) { consumers -= c }

    private fun closeLocked() {
        val r = record ?: return
        record = null; config = null
        reader?.interrupt()
        runCatching { r.stop() }
        runCatching { reader?.join(1000) }
        reader = null
        r.release()
        ring.clear()
        Log.i("Mic", "microphone closed")
    }

    private fun readLoop(r: AudioRecord, gain: Float) {
        var levelSamples = 0; var sumSq = 0.0; var peak = 0
        while (!Thread.currentThread().isInterrupted) {
            val buf = ShortArray(CHUNK)
            var got = 0
            while (got < CHUNK) {
                val n = r.read(buf, got, CHUNK - got)
                if (n <= 0) break
                got += n
            }
            if (got < CHUNK) {
                if (Thread.currentThread().isInterrupted || record !== r) return
                Log.w("Mic", "read failed"); SystemClock.sleep(50); continue
            }
            for (i in 0 until CHUNK) {
                val raw = buf[i].toInt()
                val a = if (raw < 0) -raw else raw
                if (a > peak) peak = a
                sumSq += raw.toDouble() * raw
                if (gain != 1f) buf[i] = (raw * gain).toInt().coerceIn(-32768, 32767).toShort()
            }
            levelSamples += CHUNK
            if (levelSamples >= RATE) {
                Log.d("Mic", "level rms %.0f dBFS, peak %.0f dBFS (before ×%.0f boost)".format(db(sqrt(sumSq / levelSamples)), db(peak.toDouble()), gain))
                levelSamples = 0; sumSq = 0.0; peak = 0
            }
            val now = SystemClock.elapsedRealtime()
            val targets = synchronized(lock) {
                if (record !== r) return
                ring.addLast(Chunk(now, buf))
                while (ring.isNotEmpty() && now - ring.first().at > KEEP_MS) ring.removeFirst()
                consumers.toList()
            }
            targets.forEach { it.onAudio(buf, now) }
        }
    }

    private fun db(v: Double) = if (v <= 0) -96.0 else 20 * log10(v / 32768)
}
