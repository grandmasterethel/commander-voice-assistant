package app.errand.keys

import android.content.Intent

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.errand.Launcher
import app.errand.Prefs

/**
 * Optional accessibility service that opens Errand from the volume keys (screen on only):
 * hold volume down, hold volume up, or press both together.
 */
class KeyTriggerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private var longFired = false
    private val held = mutableSetOf<Int>()
    private var comboFired = false
    private val longPress = Runnable { longFired = true; Launcher.launch(this) }

    override fun onServiceConnected() { prefs = Prefs(this); instance = this }

    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }


    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val am = getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_NORMAL) return false // leave calls alone

        when (val mode = prefs.buttonTrigger) {
            "vol_down_long", "vol_up_long" -> {
                val target = if (mode == "vol_down_long") KeyEvent.KEYCODE_VOLUME_DOWN else KeyEvent.KEYCODE_VOLUME_UP
                if (code != target) return false
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                        longFired = false
                        handler.postDelayed(longPress, LONG_PRESS_MS)
                    }
                    KeyEvent.ACTION_UP -> {
                        handler.removeCallbacks(longPress)
                        // We swallowed the key, so do the normal volume change for a short press.
                        if (!longFired) am.adjustSuggestedStreamVolume(
                            if (code == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                            AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI,
                        )
                    }
                }
                return true
            }
            "vol_both" -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    held += code
                    if (held.size == 2 && !comboFired) { comboFired = true; Launcher.launch(this) }
                } else {
                    held -= code
                    if (held.isEmpty()) comboFired = false
                }
                return false
            }
            else -> return false
        }
    }

    companion object {
        const val LONG_PRESS_MS = 600L
        /** Set while the accessibility service is on; used for screenshot and lock-screen commands. */
        @Volatile var instance: KeyTriggerService? = null
    }
}
