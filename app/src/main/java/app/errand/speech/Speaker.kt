package app.errand.speech

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale

/** App-wide text-to-speech, so a reply keeps playing after the assistant card closes. */
object Speaker : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var queued: String? = null

    fun init(context: Context) {
        if (tts == null) tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        tts?.language = Locale.getDefault()
        tts?.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        queued?.let { say(it) }
        queued = null
    }

    fun say(text: String) {
        if (!ready) { queued = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "errand")
    }

    fun stop() { queued = null; tts?.stop() }
}
