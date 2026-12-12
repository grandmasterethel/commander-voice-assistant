package app.errand

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager

class Prefs(context: Context) {
    private val sp = PreferenceManager.getDefaultSharedPreferences(context)

    val musicApp get() = sp.getString(MUSIC_APP, "")!!
    val mapsApp get() = sp.getString(MAPS_APP, "")!!
    val clockApp get() = sp.getString(CLOCK_APP, "")!!
    val homeAddress get() = sp.getString(HOME_ADDRESS, "")!!.trim()
    val workAddress get() = sp.getString(WORK_ADDRESS, "")!!.trim()
    val recognizer get() = sp.getString(RECOGNIZER, "auto")!!
    val speak get() = sp.getBoolean(SPEAK, true)
    val ytmLookup get() = sp.getBoolean(YTM_LOOKUP, true)
    var wakeEnabled
        get() = sp.getBoolean(WAKE_ENABLED, false)
        set(v) = sp.edit { putBoolean(WAKE_ENABLED, v) }
    val wakePhrase get() = sp.getString(WAKE_PHRASE, DEFAULT_WAKE_PHRASE)!!.trim().lowercase().ifEmpty { DEFAULT_WAKE_PHRASE }
    val wakeRequirePause get() = sp.getBoolean(WAKE_REQUIRE_PAUSE, true)
    val wakeScreenOff get() = sp.getBoolean(WAKE_SCREEN_OFF, true)
    val buttonTrigger get() = sp.getString(BUTTON_TRIGGER, "off")!!

    companion object {
        const val MUSIC_APP = "music_app"
        const val MAPS_APP = "maps_app"
        const val CLOCK_APP = "clock_app"
        const val HOME_ADDRESS = "home_address"
        const val WORK_ADDRESS = "work_address"
        const val RECOGNIZER = "recognizer"
        const val SPEAK = "speak"
        const val YTM_LOOKUP = "ytm_lookup"
        const val WAKE_ENABLED = "wake_enabled"
        const val WAKE_PHRASE = "wake_phrase"
        const val WAKE_REQUIRE_PAUSE = "wake_require_pause"
        const val WAKE_SCREEN_OFF = "wake_screen_off"
        const val BUTTON_TRIGGER = "button_trigger"
        const val DEFAULT_WAKE_PHRASE = "hey computer"
    }
}
