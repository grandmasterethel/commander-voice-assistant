package app.errand.speech

import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Feeds the shared microphone ([MicHub]) to a Vosk [Recognizer], like Vosk's own SpeechService, with a software
 * [gain] and a choice of [source]. [replayFrom] (elapsed realtime) starts from buffered audio, so words spoken while
 * this was being set up (right after the wake word) aren't lost.
 *
 * Calls the listener on the main thread. [cancel] stops without results; [stop] delivers the final result.
 * Always call [cancel] or [stop] before [shutdown] and before closing the recognizer.
 */
class MicService(
    private val recognizer: Recognizer,
    private val sampleRate: Int = MicHub.RATE,
    gain: Float = 1f,
    source: Int = MediaRecorder.AudioSource.VOICE_RECOGNITION,
    private val replayFrom: Long? = null,
    /** Names the audio thread ("MicService-wake"), so crash reports say which recognizer it was. */
    private val name: String = "listen",
) {
    private val main = Handler(Looper.getMainLooper())
    private var thread: Worker? = null
    private var released = false
    /** Elapsed realtime of the first sample this recognizer heard; Vosk's word times count from there. */
    @Volatile var startedAt = 0L
        private set

    /** Elapsed realtime of a time in Vosk's results ("end": seconds since this recognizer started). */
    fun timeAt(seconds: Double): Long? = startedAt.takeIf { it != 0L }?.let { it + (seconds * 1000).toLong() }

    init { MicHub.acquire(gain, source) } // throws if the microphone can't be opened

    /** Starts listening; [timeoutMs] -1 listens until stopped. */
    fun startListening(listener: RecognitionListener, timeoutMs: Int = -1): Boolean {
        if (thread != null || released) return false
        thread = Worker(listener, timeoutMs).also { it.start() }
        return true
    }

    fun stop() = finishThread(final = true)
    fun cancel() = finishThread(final = false)
    fun shutdown() { cancel(); if (!released) { released = true; MicHub.release() } }

    private fun finishThread(final: Boolean) {
        val t = thread ?: return
        t.final = final
        t.interrupt()
        runCatching { t.join() }
        thread = null
    }

    private inner class Worker(private val listener: RecognitionListener, timeoutMs: Int) : Thread("MicService-$name") {
        @Volatile var final = true
        private var remaining = if (timeoutMs == -1) -1 else timeoutMs * sampleRate / 1000
        private val queue = LinkedBlockingQueue<ShortArray>()
        private val consumer = MicHub.Consumer { chunk, endAt ->
            if (startedAt == 0L) startedAt = endAt - chunk.size * 1000L / sampleRate
            queue.offer(chunk)
        }

        override fun run() {
            MicHub.subscribe(consumer, replayFrom)
            try {
                while (!interrupted() && (remaining == -1 || remaining > 0)) {
                    val buf = try { queue.poll(500, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { break } ?: continue
                    synchronized(VoskModel.lock) {
                        if (recognizer.acceptWaveForm(buf, buf.size)) {
                            val r = recognizer.result; main.post { listener.onResult(r) }
                        } else {
                            val p = recognizer.partialResult; main.post { listener.onPartialResult(p) }
                        }
                    }
                    if (remaining != -1) remaining -= buf.size
                }
            } finally {
                MicHub.unsubscribe(consumer)
            }
            when {
                remaining != -1 && remaining <= 0 -> main.post { listener.onTimeout() }
                final -> { val r = synchronized(VoskModel.lock) { recognizer.finalResult }; main.post { listener.onFinalResult(r) } }
            }
        }
    }
}
