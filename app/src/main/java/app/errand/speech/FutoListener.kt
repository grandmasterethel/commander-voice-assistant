package app.errand.speech

import app.errand.R
import app.errand.tr

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.result.ActivityResultLauncher
import app.errand.AppResolver

/** FUTO Voice Input (Whisper), through its "recognize speech" screen. */
class FutoListener(
    private val launcher: ActivityResultLauncher<Intent>,
    private val cb: Listener.Callbacks,
) : Listener {
    override fun start() {
        cb.onReady()
        launcher.launch(intent())
    }

    fun onActivityResult(resultCode: Int, data: Intent?) {
        val alts = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty().filter { it.isNotBlank() }
        when {
            resultCode == Activity.RESULT_OK && alts.isNotEmpty() -> cb.onResults(alts)
            resultCode == Activity.RESULT_CANCELED -> cb.onError(tr(R.string.futo_liste_cancelled), false)
            else -> cb.onError(tr(R.string.futo_liste_i_didn_t_catch_that), false)
        }
    }

    override fun destroy() {}

    companion object {
        fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .setPackage(AppResolver.FUTO_VOICE)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, app.errand.Lang.speechLocale.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PROMPT, tr(R.string.futo_liste_say_a_command))
    }
}
