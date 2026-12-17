package app.errand.wake

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.errand.speech.MicHub
import app.errand.speech.Unigram
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * The other wake word engine: sherpa-onnx's keyword spotter, a tiny model (bundled in assets/kws) trained to spot
 * chosen phrases rather than recognise all speech. Listens through [MicHub] and calls [onHeard] (on the main thread,
 * with when the phrase ended) each time it hears the phrase.
 */
class KwsSpotter(private val context: Context, private val phrase: String, private val sensitivity: String,
                 private val onFailed: (Exception) -> Unit, private val onHeard: (endAt: Long) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private var thread: Thread? = null
    private val queue = LinkedBlockingQueue<Pair<ShortArray, Long>>()
    private val consumer = MicHub.Consumer { chunk, endAt -> queue.offer(chunk to endAt) }

    /** Loads the model off the main thread, then listens; [onFailed] if it can't. The microphone must already be held. */
    fun start() {
        running = true
        MicHub.subscribe(consumer)
        thread = Thread({
            val spotter = try { spotter(context, phrase, sensitivity) } catch (e: Exception) {
                Log.w(TAG, "keyword spotter didn't load: $e")
                main.post { if (running) onFailed(e) }
                return@Thread
            }
            queue.clear() // audio from before it was ready
            loop(spotter)
        }, "WakeKws").also { it.start() }
    }

    fun stop() {
        running = false
        MicHub.unsubscribe(consumer)
        thread?.let { it.interrupt(); runCatching { it.join(1000) } }
        thread = null
        queue.clear()
    }

    private fun loop(spotter: KeywordSpotter) {
        val stream = spotter.createStream("")
        try {
            while (running) {
                val (chunk, endAt) = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                stream.acceptWaveform(FloatArray(chunk.size) { chunk[it] / 32768f }, MicHub.RATE)
                while (running && spotter.isReady(stream)) {
                    spotter.decode(stream)
                    val hit = spotter.getResult(stream).keyword
                    if (hit.isNotEmpty()) {
                        Log.i(TAG, "heard \"$hit\"")
                        spotter.reset(stream)
                        main.post { if (running) onHeard(endAt) }
                    }
                }
            }
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            Log.w(TAG, "keyword spotter stopped: $e")
        } finally {
            stream.release()
        }
    }

    companion object {
        private const val TAG = "WakeWord"
        private val FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt", "bpe.model")
        private val lock = Any()
        private var loaded: KeywordSpotter? = null
        private var loadedKey: String? = null

        /** How sure the spotter must be: stricter for "low" sensitivity. */
        fun threshold(sensitivity: String) = when (sensitivity) { "low" -> 0.35f; "high" -> 0.18f; else -> 0.25f }

        /** The keywords-file line for [phrase]: its pieces, then "@" and a label. Null if it can't be spelt. */
        fun keywordLine(tokenizer: Unigram, phrase: String): String? {
            val pieces = tokenizer.encode(phrase)
            if (pieces.isEmpty()) return null
            return pieces.joinToString(" ") + " @" + phrase.trim().replace(Regex("\\s+"), "_")
        }

        /** The model files, copied out of the APK once (sherpa-onnx reads the keywords from a real file). */
        private fun dir(context: Context): File {
            val d = File(context.filesDir, "kws")
            val stamp = File(d, "version")
            val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
            if (stamp.takeIf { it.exists() }?.readText() != version) {
                d.mkdirs()
                for (f in FILES) context.assets.open("kws/$f").use { input -> File(d, f).outputStream().use { input.copyTo(it) } }
                stamp.writeText(version)
            }
            return d
        }

        /** One spotter is kept loaded; it's rebuilt when the phrase or sensitivity changes. */
        fun spotter(context: Context, phrase: String, sensitivity: String): KeywordSpotter = synchronized(lock) {
            val key = "$phrase|$sensitivity"
            loaded?.takeIf { loadedKey == key }?.let { return it }
            loaded?.release(); loaded = null; loadedKey = null
            val d = dir(context)
            val line = keywordLine(Unigram(File(d, "bpe.model").readBytes()), phrase)
                ?: throw IllegalArgumentException("The wake phrase \"$phrase\" can't be used with this engine")
            File(d, "keywords.txt").writeText(line + "\n")
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = MicHub.RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = File(d, "encoder.onnx").path, decoder = File(d, "decoder.onnx").path, joiner = File(d, "joiner.onnx").path),
                    tokens = File(d, "tokens.txt").path, numThreads = 1),
                keywordsFile = File(d, "keywords.txt").path,
                keywordsThreshold = threshold(sensitivity),
                keywordsScore = 1.0f,
            )
            Log.i(TAG, "keyword spotter for \"$phrase\": $line")
            KeywordSpotter(null, config).also { loaded = it; loadedKey = key }
        }
    }
}
