package app.errand.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Feeds the microphone to a Vosk [Recognizer], like Vosk's own SpeechService, but with a software [gain] and a
 * choice of [source]. Some devices (an Echo Show on LineageOS, without Amazon's microphone processing) record speech
 * far too quietly for recognition. Logs the input level about once a second: numbers only, no audio is kept.
 *
 * Calls the listener on the main thread. [cancel] stops without results; [stop] delivers the final result.
 * Always call [cancel] or [stop] before [shutdown] and before closing the recognizer.
 */
class MicService(
    private val recognizer: Recognizer,
    private val sampleRate: Int = 16000,
    private val gain: Float = 1f,
    private val source: Int = MediaRecorder.AudioSource.VOICE_RECOGNITION,
) {
    private val main = Handler(Looper.getMainLooper())
    private val bufferSize = (sampleRate * 0.2).toInt() // 200 ms
    private var thread: Worker? = null
    @SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
    private val record = AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize * 2).also {
        if (it.state == AudioRecord.STATE_UNINITIALIZED) { it.release(); throw java.io.IOException("Couldn't open the microphone") }
    }

    /** Starts listening; [timeoutMs] -1 listens until stopped. */
    fun startListening(listener: RecognitionListener, timeoutMs: Int = -1): Boolean {
        if (thread != null) return false
        thread = Worker(listener, timeoutMs).also { it.start() }
        return true
    }

    fun stop() = finishThread(final = true)
    fun cancel() = finishThread(final = false)
    fun shutdown() { cancel(); record.release() }

    private fun finishThread(final: Boolean) {
        val t = thread ?: return
        t.final = final
        t.interrupt()
        runCatching { t.join() }
        thread = null
    }

    private inner class Worker(private val listener: RecognitionListener, timeoutMs: Int) : Thread("MicService") {
        @Volatile var final = true
        private var remaining = if (timeoutMs == -1) -1 else timeoutMs * sampleRate / 1000

        override fun run() {
            try { record.startRecording() } catch (e: IllegalStateException) { main.post { listener.onError(e) }; return }
            if (record.recordingState == AudioRecord.RECORDSTATE_STOPPED) {
                record.stop(); main.post { listener.onError(java.io.IOException("Failed to start recording. Microphone might be already in use.")) }
                return
            }
            val buf = ShortArray(bufferSize)
            var levelSamples = 0; var sumSq = 0.0; var peak = 0
            while (!interrupted() && (remaining == -1 || remaining > 0)) {
                val n = record.read(buf, 0, buf.size)
                if (n < 0) { main.post { listener.onError(RuntimeException("error reading audio buffer")) }; break }
                for (i in 0 until n) {
                    val raw = buf[i].toInt()
                    val a = if (raw < 0) -raw else raw
                    if (a > peak) peak = a
                    sumSq += raw.toDouble() * raw
                    if (gain != 1f) buf[i] = (raw * gain).toInt().coerceIn(-32768, 32767).toShort()
                }
                levelSamples += n
                if (levelSamples >= sampleRate) {
                    val rms = sqrt(sumSq / levelSamples)
                    Log.d("Mic", "level rms %.0f dBFS, peak %.0f dBFS (before ×%.0f boost)".format(db(rms), db(peak.toDouble()), gain))
                    levelSamples = 0; sumSq = 0.0; peak = 0
                }
                if (recognizer.acceptWaveForm(buf, n)) {
                    val r = recognizer.result; main.post { listener.onResult(r) }
                } else {
                    val p = recognizer.partialResult; main.post { listener.onPartialResult(p) }
                }
                if (remaining != -1) remaining -= n
            }
            record.stop()
            when {
                remaining != -1 && remaining <= 0 -> main.post { listener.onTimeout() }
                final -> { val r = recognizer.finalResult; main.post { listener.onFinalResult(r) } }
            }
        }

        private fun db(v: Double) = if (v <= 0) -96.0 else 20 * log10(v / 32768)
    }
}
