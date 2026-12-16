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
    private var prefs: app.errand.Prefs? = null
    private var appContext: Context? = null
    /** Bumped for each utterance, so a downloaded voice finishing an old one doesn't end the new one. */
    private var utterance = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** True from asking to speak until the speech has finished. */
    @Volatile var speaking = false
        private set

    /** [enginePkg]: a specific TTS engine (e.g. a non-Google one in No Google mode), or null for the default. */
    fun init(context: Context, enginePkg: String? = null) {
        OtherAudio.init(context)
        prefs = app.errand.Prefs(context.applicationContext)
        appContext = context.applicationContext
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
            override fun onDone(id: String?) { finished() }
            override fun onStop(id: String?, interrupted: Boolean) { finished() }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { finished() }
            override fun onError(id: String?, errorCode: Int) { finished() }
        })
        queued?.let { systemSay(it) }
        queued = null
    }

    private var onDone: (() -> Unit)? = null

    private fun finished() {
        speaking = false; OtherAudio.speaking(false); OtherAudio.release("speech")
        onDone?.let { cb -> onDone = null; android.os.Handler(android.os.Looper.getMainLooper()).post(cb) }
    }

    /** Speaks [text], then calls [done] (on the main thread) when it has finished or was cut off. */
    fun say(text: String, done: () -> Unit) {
        onDone?.invoke()
        onDone = done
        say(text)
    }

    /** The downloaded voice chosen in settings, if it's there. */
    private fun voice(): ExtraModels.Model? {
        val ctx = appContext ?: return null
        return ExtraModels.voiceById(prefs?.voice ?: return null)?.takeIf { ExtraModels.installed(ctx, it) }
    }

    fun say(text: String) {
        speaking = true
        val id = ++utterance
        // Over a Bluetooth car kit, replies go out on the call audio path so the car plays them.
        val usage = if (BtAudio.active) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT
        val v = voice()
        if (v != null) {
            tts?.stop()
            appContext?.let { OtherAudio.acquire(it, "speech") }; OtherAudio.speaking(true)
            SherpaVoice.speak(appContext!!, v, text, usage) { ok ->
                main.post {
                    if (id != utterance) return@post // a newer utterance has taken over
                    if (ok) finished() else systemSay(text) // the voice failed: use the phone's
                }
            }
            return
        }
        systemSay(text)
    }

    private fun systemSay(text: String) {
        if (!ready) { queued = text; return }
        appContext?.let { OtherAudio.acquire(it, "speech") }; OtherAudio.speaking(true)
        tts?.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(if (BtAudio.active) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "errand") != TextToSpeech.SUCCESS) finished()
    }

    fun stop() { queued = null; utterance++; SherpaVoice.stop(); tts?.stop(); finished() }
}
