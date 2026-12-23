package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Recognition with a downloaded model ([ExtraModels]) through sherpa-onnx, fed from the shared microphone.
 *
 * - Streaming models (VoxNexus) show words as you speak, and notice for themselves when you've stopped.
 * - Whole-sentence models (Parakeet) hear everything first: the end of speech is judged here from the sound level,
 *   so steady loud noise can keep it listening, up to [MAX_OFFLINE_MS].
 */
class SherpaListener(
    private val context: Context,
    private val cb: Listener.Callbacks,
    private val model: ExtraModels.Model,
    /** Silence that ends the utterance; null for the normal pause. */
    endPauseMs: Int? = null,
    /** Sound from elsewhere (the watch), in 16 kHz pieces, instead of this device's microphone. */
    private val feed: LinkedBlockingQueue<ShortArray>? = null,
) : Listener {
    private val main = Handler(Looper.getMainLooper())
    private val endPause = endPauseMs ?: 900
    private var worker: Thread? = null
    private var micHeld = false
    @Volatile private var finished = false

    override fun start() {
        if (!ExtraModels.installed(context, model)) {
            cb.onError(tr(R.string.sherpa_lis_isn_t_downloaded_get_it_in, model.name), true); return
        }
        if (feed != null) {
            worker = Thread({ decode(feed) }, "Sherpa-${model.id}").also { it.start() }
            cb.onReady()
            return
        }
        val prefs = app.errand.Prefs(context)
        try {
            MicHub.acquire(prefs.micGain, prefs.micSource); micHeld = true
        } catch (e: Exception) {
            cb.onError(e.message ?: tr(R.string.sherpa_lis_couldn_t_open_the_microphone), true); return
        }
        val replay = MicHub.takeWakeReplay()
        worker = Thread({ run(replay) }, "Sherpa-${model.id}").also { it.start() }
        cb.onReady()
    }

    private fun run(replay: Long?) {
        val queue = LinkedBlockingQueue<ShortArray>()
        val consumer = MicHub.Consumer { chunk, _ -> queue.offer(chunk) }
        // Listen first, then load: what's said while the model loads waits in the queue.
        MicHub.subscribe(consumer, replay)
        try { decode(queue) } finally { MicHub.unsubscribe(consumer) }
    }

    private fun decode(queue: LinkedBlockingQueue<ShortArray>) {
        try {
            when (model.kind) {
                ExtraModels.Kind.STREAMING_TRANSDUCER -> streaming(queue)
                ExtraModels.Kind.OFFLINE_NEMO_CTC -> wholeSentence(queue)
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            Log.e("Errand", "${model.name} failed", e)
            fail("${model.name} failed: ${e.message}", true)
        }
    }

    private fun floats(s: ShortArray) = FloatArray(s.size) { s[it] / 32768f }

    private fun next(queue: LinkedBlockingQueue<ShortArray>): ShortArray? {
        if (Thread.currentThread().isInterrupted || finished) throw InterruptedException()
        return queue.poll(500, TimeUnit.MILLISECONDS)
    }

    private fun streaming(queue: LinkedBlockingQueue<ShortArray>) {
        val rec = online(context, model, endPause)
        val stream = rec.createStream()
        try {
            var heardMs = 0L
            var last = ""
            while (true) {
                val chunk = next(queue) ?: continue
                heardMs += chunk.size * 1000L / MicHub.RATE
                stream.acceptWaveform(floats(chunk), MicHub.RATE)
                while (rec.isReady(stream)) rec.decode(stream)
                val text = rec.getResult(stream).text.trim()
                if (text != last && text.isNotEmpty()) { last = text; main.post { if (!finished) cb.onPartial(text) } }
                if (rec.isEndpoint(stream) || heardMs >= MAX_STREAMING_MS) {
                    if (text.isEmpty() && heardMs < MAX_STREAMING_MS) { fail(tr(R.string.futo_liste_i_didn_t_catch_that), false); return }
                    // Flush the model's lookahead so the last word is complete.
                    stream.acceptWaveform(FloatArray(MicHub.RATE), MicHub.RATE)
                    stream.inputFinished()
                    while (rec.isReady(stream)) rec.decode(stream)
                    succeed(rec.getResult(stream).text.trim().ifEmpty { text }); return
                }
            }
        } finally { stream.release() }
    }

    private fun wholeSentence(queue: LinkedBlockingQueue<ShortArray>) {
        val audio = ArrayList<ShortArray>()
        var floor = -1.0
        var started = false
        var silenceMs = 0L
        var heardMs = 0L
        // Load while listening: the first time it takes a few seconds.
        val loader = Thread { runCatching { offline(context, model) } }.also { it.start() }
        while (true) {
            val chunk = next(queue) ?: continue
            audio += chunk
            val ms = chunk.size * 1000L / MicHub.RATE
            heardMs += ms
            val rms = sqrt(chunk.fold(0.0) { a, s -> a + s.toDouble() * s } / chunk.size)
            // The quietest recent level is the background; speech is clearly louder than it.
            floor = if (floor < 0) rms else minOf(rms, floor * 1.02 + 1)
            val speech = rms > maxOf(floor * 3, 350.0)
            if (speech) { started = true; silenceMs = 0 } else if (started) silenceMs += ms
            if (!started && heardMs >= NO_SPEECH_MS) { fail(tr(R.string.futo_liste_i_didn_t_catch_that), false); return }
            if (started && silenceMs >= endPause || heardMs >= MAX_OFFLINE_MS) break
        }
        main.post { if (!finished) cb.onPartial("…") }
        loader.join()
        val rec = offline(context, model)
        val all = ShortArray(audio.sumOf { it.size }).also { out -> var i = 0; audio.forEach { c -> c.copyInto(out, i); i += c.size } }
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(floats(all), MicHub.RATE)
            rec.decode(stream)
            val text = rec.getResult(stream).text.trim()
            if (text.isEmpty()) fail(tr(R.string.futo_liste_i_didn_t_catch_that), false) else succeed(text)
        } finally { stream.release() }
    }

    private fun succeed(text: String) = main.post { if (!finished) { finished = true; releaseMic(); cb.onResults(listOf(text)) } }
    private fun fail(msg: String, tryNext: Boolean) = main.post { if (!finished) { finished = true; releaseMic(); cb.onError(msg, tryNext) } }

    private fun releaseMic() { if (micHeld) { micHeld = false; MicHub.release() } }

    override fun destroy() {
        finished = true
        worker?.let { it.interrupt(); runCatching { it.join(3000) } }
        worker = null
        releaseMic()
    }

    companion object {
        private const val MAX_STREAMING_MS = 30_000L
        /** A whole-sentence model stops listening after this, even if it's still noisy. */
        const val MAX_OFFLINE_MS = 15_000L
        private const val NO_SPEECH_MS = 6_000L

        // One loaded model at a time: they're large.
        private val lock = Any()
        private var loadedId: String? = null
        private var onlineRec: OnlineRecognizer? = null
        private var offlineRec: OfflineRecognizer? = null
        private var loadedPause = 0

        private fun releaseLocked() {
            onlineRec?.release(); onlineRec = null
            offlineRec?.release(); offlineRec = null
            loadedId = null
        }

        /** Drops a loaded model (before it's deleted or replaced). */
        fun forget(id: String) = synchronized(lock) { if (loadedId == id) releaseLocked() }

        private fun threads() = Runtime.getRuntime().availableProcessors().coerceIn(1, 4).let { if (it > 2) it - 1 else it }

        fun online(context: Context, m: ExtraModels.Model, endPauseMs: Int): OnlineRecognizer = synchronized(lock) {
            onlineRec?.takeIf { loadedId == m.id && loadedPause == endPauseMs }?.let { return it }
            releaseLocked()
            // The offline build's English Kroko is read straight from the APK's assets; downloads from app storage.
            val assets = if (ExtraModels.bundled(context, m)) context.assets else null
            fun path(name: String) = if (assets != null) "${m.id}/$name" else File(ExtraModels.dir(context, m), name).path
            val cfg = OnlineRecognizerConfig(
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = path("encoder.onnx"), decoder = path("decoder.onnx"), joiner = path("joiner.onnx")),
                    tokens = path("tokens.txt"), numThreads = threads()),
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, NO_SPEECH_MS / 1000f, 0f),
                    rule2 = EndpointRule(true, endPauseMs / 1000f, 0f),
                    rule3 = EndpointRule(false, 0f, 20f)),
                enableEndpoint = true,
            )
            OnlineRecognizer(assets, cfg).also { onlineRec = it; loadedId = m.id; loadedPause = endPauseMs }
        }

        fun offline(context: Context, m: ExtraModels.Model): OfflineRecognizer = synchronized(lock) {
            offlineRec?.takeIf { loadedId == m.id }?.let { return it }
            releaseLocked()
            val d = ExtraModels.dir(context, m)
            val cfg = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    nemo = OfflineNemoEncDecCtcModelConfig(model = File(d, "model.int8.onnx").path),
                    tokens = File(d, "tokens.txt").path, numThreads = threads()),
            )
            OfflineRecognizer(null, cfg).also { offlineRec = it; loadedId = m.id }
        }
    }
}
