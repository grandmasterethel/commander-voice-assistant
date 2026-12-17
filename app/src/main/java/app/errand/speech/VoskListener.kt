package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import org.json.JSONObject
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener

/** Fully offline recognition with the bundled Vosk model. */
class VoskListener(
    private val context: Context,
    private val cb: Listener.Callbacks,
    /** Silence that ends the utterance; null keeps Vosk's default (about half a second). */
    private val endPauseMs: Int? = null,
) : Listener, RecognitionListener {
    private var recognizer: Recognizer? = null
    private var service: MicService? = null
    private var done = false
    private var destroyed = false

    override fun start() {
        VoskModel.load(context, app.errand.Lang.code.takeIf { VoskModel.available(context, it) } ?: "en", { model ->
            if (destroyed) return@load
            try {
                val r = synchronized(VoskModel.lock) { Recognizer(model, 16000f) }.also { recognizer = it }
                // Wait up to 5 s for speech to start, end after the chosen silence, and stop at 30 s regardless.
                endPauseMs?.let { r.setEndpointerDelays(5f, it / 1000f, 30f) }
                val prefs = app.errand.Prefs(context)
                // Start from just after the wake word, so the first words aren't lost while this was set up.
                service = MicService(r, 16000, prefs.micGain, prefs.micSource, MicHub.takeWakeReplay(), name = "command").also { it.startListening(this, 10_000) }
                cb.onReady()
            } catch (e: Exception) {
                cb.onError(tr(R.string.vosk_liste_offline_recognizer_failed, e.message), true)
            }
        }, { msg -> cb.onError(msg, true) })
    }

    private fun text(json: String?, key: String) = json?.let { runCatching { JSONObject(it).optString(key) }.getOrNull() }.orEmpty().trim()

    override fun onPartialResult(hypothesis: String?) { text(hypothesis, "partial").takeIf { it.isNotEmpty() }?.let(cb::onPartial) }
    override fun onResult(hypothesis: String?) = finish(text(hypothesis, "text"))
    override fun onFinalResult(hypothesis: String?) = finish(text(hypothesis, "text"))

    private fun finish(t: String) {
        if (done || t.isEmpty()) return
        done = true
        service?.stop()
        cb.onResults(listOf(t))
    }

    override fun onError(exception: Exception?) { if (!done) { done = true; cb.onError(tr(R.string.vosk_liste_offline_recognizer_error, exception?.message), true) } }
    override fun onTimeout() { if (!done) { done = true; cb.onError(tr(R.string.futo_liste_i_didn_t_catch_that), false) } }

    override fun destroy() {
        destroyed = true
        // cancel() stops and waits for Vosk's audio thread; shutdown() alone only releases the microphone, and
        // closing the recognizer while that thread still feeds it crashes the app inside Kaldi.
        service?.cancel(); service?.shutdown(); service = null
        recognizer?.let { r -> synchronized(VoskModel.lock) { r.close() } }; recognizer = null
    }
}
