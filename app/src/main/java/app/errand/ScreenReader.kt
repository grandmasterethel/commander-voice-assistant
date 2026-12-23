package app.errand

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.view.accessibility.AccessibilityManager

/** What the card does differently for someone using TalkBack, or who asked Android for more time to act. */
object ScreenReader {
    /** Long enough to explore the card by touch. Each move starts it again. */
    private const val READING_MS = 60_000L

    private fun manager(context: Context) = context.getSystemService(AccessibilityManager::class.java)

    /** Touch exploration is on for screen readers, and not for other accessibility services such as password managers. */
    fun on(context: Context) = manager(context).run { isEnabled && isTouchExplorationEnabled }

    /** How long to keep something on screen that normally goes after [ms]: follows Android's "Time to take action" setting. */
    fun timeout(context: Context, ms: Long): Long {
        val asked = manager(context).getRecommendedTimeoutMillis(ms.toInt(),
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong()
        return maxOf(ms, asked, if (on(context)) READING_MS else 0L)
    }

    /** Whether the screen reader is talking right now, which the microphone would hear. */
    fun talking(context: Context) = context.getSystemService(AudioManager::class.java).activePlaybackConfigurations
        .any { it.audioAttributes.usage == AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY }
}
