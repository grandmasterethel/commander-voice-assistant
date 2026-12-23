package app.errand.watch

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** The watch's own speech recognition, for when the phone can't listen. Asked to stay on the watch where it can. */
class WatchEars(private val context: Context, private val tag: String, private val cb: Callbacks) : RecognitionListener {
    interface Callbacks {
        fun onReady()
        fun onPartial(text: String)
        /** Empty: nothing was understood. */
        fun onHeard(alternatives: List<String>)
    }

    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false

    /** False if the watch has no speech recognition. */
    fun start(): Boolean {
        onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) return false
        listen()
        return true
    }

    private fun listen() {
        recognizer?.destroy()
        val r = if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(this)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
    }

    fun stop() { recognizer?.destroy(); recognizer = null }

    private fun texts(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
    override fun onReadyForSpeech(params: Bundle?) = cb.onReady()
    override fun onPartialResults(b: Bundle?) { texts(b).firstOrNull()?.let(cb::onPartial) }
    override fun onResults(b: Bundle?) { stop(); cb.onHeard(texts(b)) }
    override fun onError(error: Int) {
        // On-device recognition can exist without this language: then the watch's normal recognizer has a go.
        if (onDevice && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isRecognitionAvailable(context) &&
            (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) { onDevice = false; listen(); return }
        stop(); cb.onHeard(emptyList())
    }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}
}
