package app.errand.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/**
 * Speaks with a downloaded voice ([ExtraModels.voices]) instead of the phone's text-to-speech. Audio is played as it's
 * made, sentence by sentence, so long replies start quickly. One utterance at a time; a new one cuts off the last.
 */
object SherpaVoice {
    private const val TAG = "Errand"
    private val lock = Any()
    private var tts: OfflineTts? = null
    private var loadedId: String? = null
    @Volatile private var generation = 0
    private var track: AudioTrack? = null

    private fun engine(context: Context, m: ExtraModels.Model): OfflineTts = synchronized(lock) {
        tts?.takeIf { loadedId == m.id }?.let { return it }
        tts?.release(); tts = null
        val d = ExtraModels.dir(context, m)
        val cfg = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = File(d, m.mainFile ?: "model.onnx").path, tokens = File(d, "tokens.txt").path,
                    dataDir = File(d, "espeak-ng-data").path),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)),
            maxNumSentences = 1,
        )
        OfflineTts(null, cfg).also { tts = it; loadedId = m.id }
    }

    /** Drops the loaded voice (before it's deleted). */
    fun forget(id: String) = synchronized(lock) { if (loadedId == id) { tts?.release(); tts = null; loadedId = null } }

    /**
     * Speaks [text] on a background thread. [usage] is the AudioAttributes usage (assistant, or the call path over a
     * car kit). [done] runs when it has finished, was stopped, or failed ([ok] false: fall back to the phone's voice).
     */
    fun speak(context: Context, m: ExtraModels.Model, text: String, usage: Int, done: (ok: Boolean) -> Unit) {
        stop()
        val mine = ++generation
        Thread({
            var ok = false
            var t: AudioTrack? = null
            try {
                val engine = engine(context.applicationContext, m)
                val rate = engine.sampleRate()
                val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
                val tr = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(format)
                    .setBufferSizeInBytes(maxOf(min, rate * 4 / 2)).setTransferMode(AudioTrack.MODE_STREAM).build()
                t = tr
                synchronized(lock) { if (mine == generation) track = tr }
                if (mine != generation) { ok = true; return@Thread }
                tr.play()
                var written = 0
                // One sentence at a time, so speech starts as soon as the first is ready. (Not generateWithCallback:
                // its native side looks up a typed invoke method that Kotlin lambdas don't have, and aborts the app.)
                for (sentence in sentences(text)) {
                    if (mine != generation) break
                    val audio = engine.generate(sentence, 0, 1.0f)
                    if (mine != generation) break
                    val samples = audio.samples
                    if (samples.isNotEmpty()) { tr.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING); written += samples.size }
                }
                if (mine == generation) {
                    // Let the end of the audio play out before saying we're done.
                    while (mine == generation && tr.playbackHeadPosition < written) Thread.sleep(50)
                }
                // No audio at all means the voice couldn't read the text: let the phone's voice say it instead.
                ok = written > 0 || mine != generation
                if (!ok) Log.w(TAG, "voice ${m.name} produced no audio")
            } catch (e: Throwable) {
                Log.e(TAG, "voice ${m.name} failed", e)
                ok = mine != generation // cut off, not broken
            } finally {
                synchronized(lock) { if (track === t) track = null }
                t?.let { runCatching { it.stop() }; it.release() }
                done(ok)
            }
        }, "Voice-${m.id}").start()
    }

    /** Splits a reply into sentences (keeping each one's punctuation), dropping empty bits. */
    internal fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+|\\n+")).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }

    fun stop() {
        generation++
        synchronized(lock) { track?.let { runCatching { it.pause(); it.flush() } } }
    }
}
