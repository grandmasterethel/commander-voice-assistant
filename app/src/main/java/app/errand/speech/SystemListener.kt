package app.errand.speech

import app.errand.R
import app.errand.tr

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
    /** Silence that ends the utterance; null leaves it to the recognizer. Not every recognizer honours it. */
    private val endPauseMs: Int? = null,
) : Listener, RecognitionListener {
    private var recognizer: SpeechRecognizer? = null

    override fun start() {
        val r = create().also { recognizer = it }
        r.setRecognitionListener(this)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, app.errand.Lang.speechLocale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            endPauseMs?.let {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, it.toLong())
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, it.toLong())
            }
        })
    }

    override fun destroy() { recognizer?.destroy(); recognizer = null }

    override fun onReadyForSpeech(params: Bundle?) = cb.onReady()
    override fun onPartialResults(partial: Bundle?) {
        partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotBlank()) cb.onPartial(it) }
    }
    override fun onResults(results: Bundle?) {
        val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
        if (alts.isEmpty()) cb.onError(tr(R.string.futo_liste_i_didn_t_catch_that), false) else cb.onResults(alts)
    }
    override fun onError(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> cb.onError(tr(R.string.futo_liste_i_didn_t_catch_that), false)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> cb.onError(tr(R.string.system_lis_microphone_permission_is_needed), false)
            else -> cb.onError(tr(R.string.system_lis_speech_service_error, error), true)
        }
    }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        /** Recognizers to try, best first: on-device, then Google's service, then any other installed service. */
        /**
         * Recognizers to try, best first. NO_GOOGLE drops Google's recognizers (including Pixel's on-device one);
         * OFFLINE keeps only the on-device recognizer, which by definition never uploads audio.
         */
        fun factories(context: Context, privacy: app.errand.Privacy = app.errand.Privacy.STANDARD): List<() -> SpeechRecognizer> {
            val list = mutableListOf<() -> SpeechRecognizer>()
            val onDeviceAllowed = !privacy.noGoogle || !app.errand.Privacy.onDeviceRecognizerIsGoogle(context)
            if (onDeviceAllowed && android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                list += { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
            }
            val skip = setOf(context.packageName, AppResolver.FUTO_VOICE)
            val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
                .filter { it.packageName !in skip }
                .sortedBy {
                    when (it.packageName) { "com.google.android.googlequicksearchbox" -> 0; "com.google.android.tts" -> 1; else -> 2 }
                }
            // Other recognition services may send audio to a server, so offline mode never uses them.
            if (!privacy.offline) services.filter { !privacy.noGoogle || !app.errand.Privacy.isGoogle(it.packageName) }
                .forEach { comp -> list += { SpeechRecognizer.createSpeechRecognizer(context, comp) } }
            return list
        }
    }
}
