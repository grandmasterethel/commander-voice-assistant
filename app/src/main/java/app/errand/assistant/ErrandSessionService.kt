package app.errand.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import app.errand.AssistActivity

class ErrandSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = ErrandSession(this)
}

/** Has no UI of its own: it opens the assistant card (power-button hold, assist gesture, wake word). */
class ErrandSession(context: Context) : VoiceInteractionSession(context) {
    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        startAssistantActivity(Intent(context, AssistActivity::class.java).apply { args?.let(::putExtras) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hide()
    }
}
