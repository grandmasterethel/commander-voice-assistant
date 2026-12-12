package app.errand.assistant

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import app.errand.speech.Listener
import app.errand.speech.VoskListener
import app.errand.wake.WakeBus

/**
 * Android requires a recognition service alongside an assistant, and other apps may route
 * speech requests to it once Errand is the assistant. Backed by the offline Vosk model.
 */
class VoskRecognitionService : RecognitionService() {
    private var listener: VoskListener? = null
    private var paused = false

    override fun onStartListening(recognizerIntent: Intent?, callback: Callback) {
        cleanup()
        WakeBus.pause(); paused = true
        listener = VoskListener(this, object : Listener.Callbacks {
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
        }).also { it.start() }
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
