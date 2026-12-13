package app.errand.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** The short sounds used instead of spoken replies: a bright “bing” for done, a falling “uh-oh” for failed. Synthesised, so there are no audio files. */
object Earcons {
    private const val RATE = 44100
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null

    /** True while a sound is playing. */
    val playing get() = track != null

    private class Note(val startMs: Int, val lengthMs: Int, val hz: Double, val endHz: Double = hz, val decay: Double, val gain: Double, val overtone: Double)

    /** Two quick rising bell notes (B5 → E6). */
    private val success by lazy {
        render(listOf(
            Note(0, 90, 987.8, decay = 30.0, gain = 0.32, overtone = 0.25),
            Note(70, 420, 1318.5, decay = 7.0, gain = 0.38, overtone = 0.25),
        ))
    }

    /** Two soft falling notes (G4 → slides down from E4), like “uh-oh”. */
    private val failure by lazy {
        render(listOf(
            Note(0, 160, 392.0, decay = 6.0, gain = 0.42, overtone = 0.35),
            Note(210, 330, 329.6, endHz = 300.0, decay = 4.5, gain = 0.42, overtone = 0.35),
        ))
    }

    fun success() = play(success)
    fun failure() = play(failure)

    fun stop() {
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    private fun play(pcm: ShortArray) {
        stop()
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(if (BtAudio.active) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        t.write(pcm, 0, pcm.size)
        t.play()
        track = t
        val ms = pcm.size * 1000L / RATE
        main.postDelayed({ if (track === t) stop() }, ms + 300)
    }

    private fun render(notes: List<Note>): ShortArray {
        val total = notes.maxOf { it.startMs + it.lengthMs } * RATE / 1000
        val mix = DoubleArray(total)
        for (n in notes) {
            val start = n.startMs * RATE / 1000
            val len = n.lengthMs * RATE / 1000
            var phase = 0.0
            for (i in 0 until len) {
                val t = i.toDouble() / RATE
                val progress = i.toDouble() / len
                val hz = n.hz + (n.endHz - n.hz) * progress
                phase += 2 * PI * hz / RATE
                val attack = min(1.0, t / 0.006)
                val release = min(1.0, (len - i).toDouble() / (RATE * 0.02))
                val env = attack * release * exp(-n.decay * t)
                val v = sin(phase) + n.overtone * sin(2 * phase)
                mix[start + i] += n.gain * env * v / (1 + n.overtone)
            }
        }
        return ShortArray(total) { (mix[it].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort() }
    }
}
