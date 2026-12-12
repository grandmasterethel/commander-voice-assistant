package app.errand

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.errand.assistant.ErrandInteractionService

/** Opens the assistant card from a background trigger (wake word, volume keys). */
object Launcher {
    fun launch(context: Context) {
        // As the default assistant, the system lets us show a session from anywhere, including the lock screen.
        ErrandInteractionService.instance?.let { it.showSession(Bundle(), 0); return }
        runCatching { context.startActivity(Intent(context, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        // Accessibility services may start activities from the background; other callers may be blocked, so offer a tap.
        if (context !is AccessibilityService) Notifications.postTapToTalk(context)
    }
}
