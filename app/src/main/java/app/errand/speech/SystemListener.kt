package app.errand.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.errand.AppResolver
import java.util.Locale

/** Android's SpeechRecognizer: the phone's on-device recognizer, or an installed recognition service. */
class SystemListener(
    private val context: Context,
    private val create: () -> SpeechRecognizer,
    private val cb: Listener.Callbacks,
) : Listener, RecognitionListener {
    private var recognizer: SpeechRecognizer? = null

    override fun start() {
        val r = create().also { recognizer = it }
        r.setRecognitionListener(this)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        })
    }

    override fun destroy() { recognizer?.destroy(); recognizer = null }

    override fun onReadyForSpeech(params: Bundle?) = cb.onReady()
    override fun onPartialResults(partial: Bundle?) {
        partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotBlank()) cb.onPartial(it) }
    }
    override fun onResults(results: Bundle?) {
        val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
        if (alts.isEmpty()) cb.onError("I didn't catch that.", false) else cb.onResults(alts)
    }
    override fun onError(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> cb.onError("I didn't catch that.", false)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> cb.onError("Microphone permission is needed.", false)
            else -> cb.onError("Speech service error $error", true)
        }
    }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        /** Recognizers to try, best first: on-device, then Google's service, then any other installed service. */
        fun factories(context: Context): List<() -> SpeechRecognizer> {
            val list = mutableListOf<() -> SpeechRecognizer>()
            if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                list += { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
            }
            val skip = setOf(context.packageName, AppResolver.FUTO_VOICE)
            val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
                .filter { it.packageName !in skip }
                .sortedBy {
                    when (it.packageName) { "com.google.android.googlequicksearchbox" -> 0; "com.google.android.tts" -> 1; else -> 2 }
                }
            services.forEach { comp -> list += { SpeechRecognizer.createSpeechRecognizer(context, comp) } }
            return list
        }
    }
}
