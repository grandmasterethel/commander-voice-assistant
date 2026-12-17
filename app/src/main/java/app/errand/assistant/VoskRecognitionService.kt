package app.errand.assistant

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import app.errand.Lang
import app.errand.Prefs
import app.errand.speech.ExtraModels
import app.errand.speech.Listener
import app.errand.speech.SherpaListener
import app.errand.wake.WakeBus

/**
 * Android requires a recognition service alongside an assistant, and other apps may route speech requests to it once
 * Commander is the assistant. Backed by Commander's own downloaded recognizer (Kroko) in its language; without one it
 * reports that the language isn't available.
 *
 * The name is from when this used Vosk. It stays: Android remembers this class by name as the assistant's recognizer,
 * and renaming it could unset Commander as the assistant on phones that already chose it.
 */
class VoskRecognitionService : RecognitionService() {
    private var listener: SherpaListener? = null
    private var paused = false

    override fun onStartListening(recognizerIntent: Intent?, callback: Callback) {
        cleanup()
        Lang.init(this)
        val model = ExtraModels.ownFor(this, Prefs(this).recognizer, Lang.code)
        if (model == null) { runCatching { callback.error(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) }; return }
        WakeBus.pause(); paused = true
        listener = SherpaListener(this, object : Listener.Callbacks {
            override fun onReady() { runCatching { callback.readyForSpeech(Bundle()); callback.beginningOfSpeech() } }
            override fun onPartial(text: String) { runCatching { callback.partialResults(bundle(text)) } }
            override fun onResults(alternatives: List<String>) {
                runCatching { callback.endOfSpeech(); callback.results(bundle(*alternatives.toTypedArray())) }
                cleanup()
            }
            override fun onError(message: String, tryNext: Boolean) {
                runCatching { callback.error(if (tryNext) SpeechRecognizer.ERROR_CLIENT else SpeechRecognizer.ERROR_NO_MATCH) }
                cleanup()
            }
        }, model).also { it.start() }
    }

    private fun bundle(vararg texts: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*texts))
    }

    override fun onStopListening(callback: Callback?) {}
    override fun onCancel(callback: Callback?) = cleanup()
    override fun onDestroy() { cleanup(); super.onDestroy() }

    private fun cleanup() {
        listener?.destroy(); listener = null
        if (paused) { paused = false; WakeBus.resume() }
    }
}
