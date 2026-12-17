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
 * Speaks with a downloaded voice ([Voices]) instead of the phone's text-to-speech. Audio is played as it's
 * made, sentence by sentence, so long replies start quickly. One utterance at a time; a new one cuts off the last.
 */
object SherpaVoice {
    private const val TAG = "Errand"
    private val lock = Any()
    private var tts: OfflineTts? = null
    private var loadedId: String? = null
    @Volatile private var generation = 0
    private var track: AudioTrack? = null

    private fun engine(v: Voices.Voice): OfflineTts = synchronized(lock) {
        tts?.takeIf { loadedId == v.id }?.let { return it }
        tts?.release(); tts = null
        val cfg = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = File(v.dir, v.model).path, tokens = File(v.dir, "tokens.txt").path,
                    dataDir = v.dataDir.path),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)),
            maxNumSentences = 1,
        )
        OfflineTts(null, cfg).also { tts = it; loadedId = v.id }
    }

    /** Drops the loaded voice (before it's deleted). */
    fun forget(id: String) = synchronized(lock) { if (loadedId == id) { tts?.release(); tts = null; loadedId = null } }

    /**
     * Speaks [text] on a background thread. [usage] is the AudioAttributes usage (assistant, or the call path over a
     * car kit). [done] runs when it has finished, was stopped, or failed ([ok] false: fall back to the phone's voice).
     */
    fun speak(v: Voices.Voice, text: String, usage: Int, done: (ok: Boolean) -> Unit) {
        stop()
        val mine = ++generation
        Thread({
            var ok = false
            var t: AudioTrack? = null
            try {
                val engine = engine(v)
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
                // Sentences are worked out on this thread while a second one plays them, so the next sentence is
                // ready while the current one is heard (writing straight to the track left only its half-second
                // buffer to work in: heavier voices paused between sentences).
                val queue = java.util.concurrent.LinkedBlockingQueue<FloatArray>()
                val end = FloatArray(0)
                var written = 0
                val player = Thread({
                    while (true) {
                        val samples = try { queue.take() } catch (e: InterruptedException) { break }
                        if (samples === end || mine != generation) break
                        tr.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING); written += samples.size
                    }
                }, "Voice-play").apply { start() }
                for (sentence in sentences(text)) {
                    if (mine != generation) break
                    val started = android.os.SystemClock.elapsedRealtime()
                    val audio = engine.generate(sentence, 0, 1.0f)
                    if (mine != generation) break
                    val samples = audio.samples
                    // How long a sentence takes to work out against how long it plays: above 1, the voice is too
                    // heavy for this phone and pauses mid-reply.
                    if (samples.isNotEmpty()) Log.i(TAG, "voice ${v.id}: %d ms of speech in %d ms".format(
                        samples.size * 1000L / rate, android.os.SystemClock.elapsedRealtime() - started))
                    if (samples.isNotEmpty()) queue.put(samples)
                }
                queue.put(end)
                while (player.isAlive) { if (mine != generation) { player.interrupt(); runCatching { tr.pause(); tr.flush() } }; player.join(50) }
                if (mine == generation) {
                    // Let the end of the audio play out before saying we're done.
                    while (mine == generation && tr.playbackHeadPosition < written) Thread.sleep(50)
                }
                // No audio at all means the voice couldn't read the text: let the phone's voice say it instead.
                ok = written > 0 || mine != generation
                if (!ok) Log.w(TAG, "voice ${v.name} produced no audio")
            } catch (e: Throwable) {
                Log.e(TAG, "voice ${v.name} failed", e)
                ok = mine != generation // cut off, not broken
            } finally {
                synchronized(lock) { if (track === t) track = null }
                t?.let { runCatching { it.stop() }; it.release() }
                done(ok)
            }
        }, "Voice-${v.id.take(20)}").start()
    }

    /** Splits a reply into sentences (keeping each one's punctuation), dropping empty bits. */
    internal fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+|\\n+")).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }

    fun stop() {
        generation++
        synchronized(lock) { track?.let { runCatching { it.pause(); it.flush() } } }
    }
}
