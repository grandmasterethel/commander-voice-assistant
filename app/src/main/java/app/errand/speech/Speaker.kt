package app.errand.speech

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** App-wide text-to-speech, so a reply keeps playing after the assistant card closes. */
object Speaker : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var queued: String? = null

    private var engine: String? = null

    /** True from asking to speak until the speech has finished. */
    @Volatile var speaking = false
        private set

    /** [enginePkg]: a specific TTS engine (e.g. a non-Google one in No Google mode), or null for the default. */
    fun init(context: Context, enginePkg: String? = null) {
        if (tts != null && engine == enginePkg) return
        tts?.shutdown(); ready = false
        engine = enginePkg
        tts = if (enginePkg != null) TextToSpeech(context.applicationContext, this, enginePkg) else TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        tts?.language = Locale.getDefault()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { speaking = true }
            override fun onDone(id: String?) { speaking = false }
            override fun onStop(id: String?, interrupted: Boolean) { speaking = false }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { speaking = false }
            override fun onError(id: String?, errorCode: Int) { speaking = false }
        })
        queued?.let { say(it) }
        queued = null
    }

    fun say(text: String) {
        speaking = true
        if (!ready) { queued = text; return }
        // Over a Bluetooth car kit, replies go out on the call audio path so the car plays them.
        tts?.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(if (BtAudio.active) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "errand") != TextToSpeech.SUCCESS) speaking = false
    }

    fun stop() { queued = null; tts?.stop(); speaking = false }
}
