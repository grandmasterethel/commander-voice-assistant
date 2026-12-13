package app.errand

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/**
 * Privacy levels.
 *  - STANDARD: use whatever works best, Google services included.
 *  - NO_GOOGLE: never hand anything to Google apps or services unless the user picked that app themselves.
 *  - OFFLINE: Commander itself makes no network requests (also no Google). The "offline" build removes the
 *    INTERNET permission entirely, so this is enforced by Android, not just promised.
 */
enum class Privacy { STANDARD, NO_GOOGLE, OFFLINE;

    val noGoogle get() = this != STANDARD
    val offline get() = this == OFFLINE

    companion object {
        fun from(s: String?) = entries.firstOrNull { it.name.equals(s, true) } ?: STANDARD

        /** Google-made apps, including the Play Store and the Pixel's on-device intelligence services. */
        fun isGoogle(pkg: String?) = pkg != null && (pkg.startsWith("com.google.") || pkg == "com.android.vending")

        /** Pixel's on-device speech recognizer is Google's (Android System Intelligence). */
        fun onDeviceRecognizerIsGoogle(context: Context) =
            listOf("com.google.android.as", "com.google.android.tts", "com.google.android.googlequicksearchbox")
                .any { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

        /** The text-to-speech engine to use: the default one, unless that's Google's and another is installed. */
        fun ttsEngine(context: Context, level: Privacy): String? {
            if (!level.noGoogle) return null
            val engines = context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
                .map { it.serviceInfo.packageName }.distinct()
            return engines.firstOrNull { !isGoogle(it) }
        }

        /**
         * Set every default-app choice and switch to suit [level]. Returns a human-readable list of what
         * changed, for the confirmation dialog.
         */
        fun apply(context: Context, level: Privacy): List<String> {
            val sp = PreferenceManager.getDefaultSharedPreferences(context)
            val apps = AppResolver(context)
            val pm = context.packageManager
            val changes = mutableListOf<String>()

            fun setBool(key: String, value: Boolean, what: String) {
                if (sp.getBoolean(key, !value) != value || !sp.contains(key)) { sp.edit { putBoolean(key, value) }; changes += what }
            }
            fun setString(key: String, value: String, what: String) {
                if (sp.getString(key, null) != value) { sp.edit { putString(key, value) }; changes += what }
            }
            /** For "system default" app choices that would land on a Google app, pick a non-Google app instead. */
            fun avoidGoogle(key: String, title: String, candidates: List<AppResolver.App>, probe: Intent?) {
                val current = sp.getString(key, "") ?: ""
                val effective = current.ifEmpty { probe?.let { pm.resolveActivity(it, 0)?.activityInfo?.packageName }?.takeUnless { it == "android" } ?: "" }
                // With no way to probe the system default, assume it may be a Google app if one is installed.
                val needsChange = isGoogle(effective) || (probe == null && current.isEmpty() && candidates.any { isGoogle(it.pkg) })
                if (!needsChange) return
                val alt = candidates.firstOrNull { !isGoogle(it.pkg) }
                if (alt != null) setString(key, alt.pkg, "$title: ${alt.label}")
                else changes += "$title: only Google apps are installed. Install another app to replace it"
            }

            when (level) {
                STANDARD -> {
                    setBool(Prefs.ONLINE_LOOKUPS, true, "Weather and dictionary answers: on")
                    setBool(Prefs.FALLBACK_SEARCH, true, "Web search for unknown requests: on")
                    setBool(Prefs.YTM_LOOKUP, true, "YouTube Music song lookup: on")
                    setString(Prefs.RECOGNIZER, "auto", "Speech recognition: automatic")
                }
                NO_GOOGLE, OFFLINE -> {
                    avoidGoogle(Prefs.MUSIC_APP, "Music", apps.musicApps(), null)
                    avoidGoogle(Prefs.MAPS_APP, "Navigation", apps.mapsApps(), Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=x")))
                    avoidGoogle(Prefs.CLOCK_APP, "Timers and alarms", apps.clockApps(), Intent(android.provider.AlarmClock.ACTION_SET_TIMER))
                    avoidGoogle(Prefs.CAMERA_APP, "Camera", apps.cameraApps(), Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                    avoidGoogle(Prefs.GALLERY_APP, "Photos", apps.galleryApps(), null)
                    avoidGoogle(Prefs.VIDEO_APP, "Videos", apps.videoApps(), null)
                    avoidGoogle(Prefs.BROWSER_APP, "Web browser", apps.browserApps(), Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")))
                    avoidGoogle(Prefs.CALENDAR_APP, "Calendar", apps.calendarApps(), Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI))
                    avoidGoogle(Prefs.NOTES_APP, "Notes", apps.notesApps(), null)
                    avoidGoogle(Prefs.EMAIL_APP, "Email", apps.emailApps(), Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")))
                    if (sp.getString(Prefs.SEARCH_ENGINE, "google") == "google") setString(Prefs.SEARCH_ENGINE, "duckduckgo", "Search engine: DuckDuckGo")
                    setBool(Prefs.YTM_LOOKUP, false, "YouTube Music song lookup: off")
                    if (sp.getString(Prefs.RECOGNIZER, "auto") == "auto" && onDeviceRecognizerIsGoogle(context) &&
                        pm.resolveActivity(app.errand.speech.FutoListener.intent(), 0) == null) {
                        changes += "Speech recognition: Vosk, which is built in and offline (or install FUTO Voice Input for better accuracy)"
                    }
                    if (level == OFFLINE) {
                        setBool(Prefs.ONLINE_LOOKUPS, false, "Weather and dictionary answers: off (they need the internet)")
                        setBool(Prefs.FALLBACK_SEARCH, false, "Web search for unknown requests: off")
                    } else setBool(Prefs.ONLINE_LOOKUPS, true, "Weather and dictionary answers: on (open-meteo.com and dictionaryapi.dev, not Google)")
                    ttsEngine(context, level)?.let { changes += "Spoken replies: ${apps.label(it) ?: it}" }
                        ?: run { if (pm.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()) changes += "Spoken replies: only Google's voice is installed. Install another (e.g. RHVoice or eSpeak), or turn off Speak replies" }
                }
            }
            setString(Prefs.PRIVACY, level.name.lowercase(), when (level) {
                STANDARD -> "Privacy: Standard"; NO_GOOGLE -> "Privacy: No Google"; OFFLINE -> "Privacy: Offline"
            })
            return changes.distinct()
        }
    }
}
