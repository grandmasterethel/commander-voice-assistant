package app.errand.assistant

import android.service.voice.VoiceInteractionService
import app.errand.Notifications
import app.errand.Prefs
import app.errand.wake.WakeWordService

/** Bound by the system while Errand is the default digital assistant. */
class ErrandInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        instance = this
        // After a reboot this is the first chance to restart the wake word listener.
        if (Prefs(this).wakeEnabled && !WakeWordService.running) {
            runCatching { WakeWordService.start(this) }.onFailure { Notifications.postResume(this) }
        }
    }

    override fun onShutdown() {
        instance = null
        super.onShutdown()
    }

    companion object {
        @Volatile var instance: ErrandInteractionService? = null
    }
}
