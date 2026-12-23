package app.errand

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager

class Prefs(context: Context) {
    private val sp = PreferenceManager.getDefaultSharedPreferences(context)

    init {
        // “Speak replies” used to be an on/off switch.
        if (!sp.contains(REPLY_STYLE) && sp.contains(SPEAK))
            sp.edit { putString(REPLY_STYLE, if (sp.getBoolean(SPEAK, true)) "spoken" else "silent") }
        // The default wake phrase was “hey computer” before the app was renamed; the settings screen may have saved it.
        if (!sp.getBoolean(WAKE_DEFAULT_MOVED, false))
            sp.edit { if (sp.getString(WAKE_PHRASE, null) == "hey computer") putString(WAKE_PHRASE, DEFAULT_WAKE_PHRASE); putBoolean(WAKE_DEFAULT_MOVED, true) }
        // One "Text messages" choice (sms / whatsapp / signal) became an SMS app plus a messenger.
        if (sp.contains(MESSAGING_APP)) sp.edit {
            when (sp.getString(MESSAGING_APP, "sms")) {
                "signal" -> putString(MESSENGER_APP, "org.thoughtcrime.securesms")
                "whatsapp" -> putString(MESSENGER_APP, "com.whatsapp")
            }
            remove(MESSAGING_APP)
        }
    }

    val musicApp get() = sp.getString(MUSIC_APP, "")!!
    /** Podcasts go here, never to [musicApp]; empty: the first podcast app installed. */
    val podcastApp get() = sp.getString(PODCAST_APP, "")!!
    /** "What song is this?" opens this; empty: the first one installed. */
    val songIdApp get() = sp.getString(SONG_ID_APP, "")!!
    val rideApp get() = sp.getString(RIDE_APP, "")!!
    val mapsApp get() = sp.getString(MAPS_APP, "")!!
    val clockApp get() = sp.getString(CLOCK_APP, "")!!
    val homeAddress get() = sp.getString(HOME_ADDRESS, "")!!.trim()
    val workAddress get() = sp.getString(WORK_ADDRESS, "")!!.trim()
    /** The offline build carries English Kroko, so that's its default; the full app starts with the phone's recognizer. */
    /** "vosk" (removed in 1.2) reads as "auto": the phone's recognizer, then a downloaded Kroko. */
    val recognizer get() = sp.getString(RECOGNIZER, if (BuildConfig.OFFLINE) app.errand.speech.ExtraModels.KROKO_001 else "auto")!!
        .let { if (it == "vosk") "auto" else it }
    /** spoken (read replies aloud), sounds (a bing or an uh-oh; answers to questions are still read out), or silent. */
    val replyStyle get() = sp.getString(REPLY_STYLE, "spoken")!!
    val ytmLookup get() = sp.getBoolean(YTM_LOOKUP, true) && !privacy.offline
    /** The offline build is always OFFLINE, whatever the setting says. */
    val privacy: Privacy get() = if (BuildConfig.OFFLINE) Privacy.OFFLINE else Privacy.from(sp.getString(PRIVACY, "standard"))
    val fallbackSearch get() = sp.getBoolean(FALLBACK_SEARCH, true) && !privacy.offline
    val callDirect get() = sp.getBoolean(CALL_DIRECT, false)
    val autoSend get() = sp.getBoolean(AUTO_SEND, false)
    /** The assistant card fills the screen with large text. */
    var cardFull
        get() = sp.getBoolean(CARD_FULL, false)
        set(v) = sp.edit { putBoolean(CARD_FULL, v) }
    /** Silence (ms) that ends what you're saying, or null for the recognizer's own default. */
    /** Software boost for the microphone, for devices that record speech too quietly. */
    val micGain: Float get() = sp.getString(MIC_BOOST, "1")!!.toFloatOrNull() ?: 1f
    /** Which recording source Commander's own recognizer (and the wake word) uses. */
    val micSource: Int get() = when (sp.getString(MIC_SOURCE, "voice")) {
        "mic" -> android.media.MediaRecorder.AudioSource.MIC
        "unprocessed" -> android.media.MediaRecorder.AudioSource.UNPROCESSED
        else -> android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION
    }
    val endPauseMs: Int? get() = when (sp.getString(END_PAUSE, "normal")) {
        "short" -> 600
        "long" -> 1500
        "longer" -> 2500
        else -> null
    }
    val browserApp get() = sp.getString(BROWSER_APP, "")!!
    val searchEngine get() = sp.getString(SEARCH_ENGINE, "google")!!
    val videoApp get() = sp.getString(VIDEO_APP, "")!!
    val cameraApp get() = sp.getString(CAMERA_APP, "")!!
    val calendarApp get() = sp.getString(CALENDAR_APP, "")!!
    /** Add events by voice (read back, then saved on "yes") instead of opening the calendar app. */
    val addEventsDirectly get() = sp.getBoolean(ADD_EVENTS_DIRECTLY, false)
    val eventCalendar get() = sp.getString(EVENT_CALENDAR, "")!!
    val emailApp get() = sp.getString(EMAIL_APP, "")!!
    val notesApp get() = sp.getString(NOTES_APP, "")!!
    /** Package of the app for texts; empty means the phone's default SMS app. */
    val smsApp get() = sp.getString(SMS_APP, "")!!
    /** Package of the chat app for "message Bob"; empty means texts (SMS). */
    val messengerApp get() = sp.getString(MESSENGER_APP, "")!!
    val galleryApp get() = sp.getString(GALLERY_APP, "")!!
    val onlineLookups get() = sp.getBoolean(ONLINE_LOOKUPS, true) && !privacy.offline
    val tempUnit get() = sp.getString(TEMP_UNIT, "auto")!!
    val btAudio get() = sp.getBoolean(BT_AUDIO, true)
    /** Home Assistant: the server's address(es), tried in order, and a long-lived access token. */
    val haAddresses: List<String> get() = listOf(sp.getString(HA_URL, "")!!, sp.getString(HA_URL2, "")!!).filter { it.isNotBlank() }
    val haToken get() = sp.getString(HA_TOKEN, "")!!
    /** The user's Nextcloud (an app password from its login flow), off with the offline build or privacy level. */
    val ncAccount: Nextcloud.Account? get() {
        if (BuildConfig.OFFLINE || privacy.offline) return null
        val server = sp.getString(NC_URL, "")!!; val login = sp.getString(NC_LOGIN, "")!!
        val password = sp.getString(NC_PASSWORD, "")!!; val id = sp.getString(NC_USER_ID, "")!!
        return if (server.isBlank() || login.isBlank() || password.isBlank()) null else Nextcloud.Account(server, login, password, id.ifEmpty { login })
    }
    val ncConnected get() = ncAccount != null
    /** What the server offered when last asked (lists and Notes). */
    val ncFeatures get() = Nextcloud.Features.fromJson(sp.getString(NC_FEATURES, null))
    /** Where shopping and to-do items go: "" (the notes app), "pantry:<id>" (Pantry), "sl:<list id>" (Shopping List) or "dav:<href>" (a task list). */
    val shoppingList get() = sp.getString(SHOPPING_LIST, "")!!
    val todoList get() = sp.getString(TODO_LIST, "")!!
    /** Not in the offline build or at the Offline privacy level, which promise no network requests. */
    val haConnected get() = !BuildConfig.OFFLINE && !privacy.offline && haAddresses.isNotEmpty() && haToken.isNotBlank()
    /** Requests Commander doesn't recognise go to Home Assistant's Assist. */
    val haVoice get() = haConnected && sp.getBoolean(HA_VOICE, true)
    /** Home Assistant app notifications are read out, like announced messages. */
    val haAlerts get() = haConnected && sp.getBoolean(HA_ALERTS, true)
    /** What happens to music and other audio while Commander speaks: "duck", "pause" or "off". */
    val otherAudio get() = sp.getString(OTHER_AUDIO, "duck")!!
    /** Commander's voice: "system" (the phone's text-to-speech) or a downloaded voice's id (see speech.Voices). */
    val voice get() = sp.getString(VOICE, "system")!!
    /** Read reminders aloud when they go off: "off", "bluetooth" (in the car / with headphones) or "always". */
    val speakReminders get() = sp.getString(SPEAK_REMINDERS, "off")!!
    /** Make sure a spoken reminder is audible: "leave", "half" or "most" (of full volume) at least. */
    val reminderVolume get() = sp.getString(REMINDER_VOLUME, "half")!!
    /** Bluetooth device names; while one is connected, new messages are announced. */
    var announceDevices: Set<String>
        get() = sp.getStringSet(ANNOUNCE_DEVICES, emptySet())!!
        set(v) = sp.edit { putStringSet(ANNOUNCE_DEVICES, v) }
    /** Lines like "good morning: what's the weather; what's on today". */
    val routines: Map<String, List<String>> get() = parseRoutines(sp.getString(ROUTINES, DEFAULT_ROUTINES)!!)
    var wakeEnabled
        get() = sp.getBoolean(WAKE_ENABLED, false)
        set(v) = sp.edit { putBoolean(WAKE_ENABLED, v) }
    val wakePhrase get() = sp.getString(WAKE_PHRASE, DEFAULT_WAKE_PHRASE)!!.trim().lowercase().ifEmpty { DEFAULT_WAKE_PHRASE }
    val wakeScreenOff get() = sp.getBoolean(WAKE_SCREEN_OFF, true)
    /** When the wake word is listened for: "always", "charging", "bluetooth" or "either" (charging or a chosen device). */
    val wakeWhen get() = sp.getString(WAKE_WHEN, "always")!!
    /** Bluetooth device names for [wakeWhen] "bluetooth"/"either". */
    var wakeDevices: Set<String>
        get() = sp.getStringSet(WAKE_DEVICES, emptySet())!!
        set(v) = sp.edit { putStringSet(WAKE_DEVICES, v) }
    /** The one Bluetooth device allowed to give Commander requests from the watch app; empty: none, and the link is off. */
    val watchAddress get() = sp.getString(WATCH_ADDRESS, "")!!
    val watchName get() = sp.getString(WATCH_NAME, "")!!
    fun chooseWatch(address: String, name: String) = sp.edit { putString(WATCH_ADDRESS, address); putString(WATCH_NAME, name) }
    val wakeSensitivity get() = sp.getString(WAKE_SENSITIVITY, "normal")!!
    val buttonTrigger get() = sp.getString(BUTTON_TRIGGER, "off")!!

    companion object {
        const val MUSIC_APP = "music_app"
        const val WATCH_ADDRESS = "watch_address"
        const val WATCH_NAME = "watch_name"
        const val PODCAST_APP = "podcast_app"
        const val SONG_ID_APP = "song_id_app"
        const val RIDE_APP = "ride_app"
        const val MAPS_APP = "maps_app"
        const val CLOCK_APP = "clock_app"
        const val HOME_ADDRESS = "home_address"
        const val WORK_ADDRESS = "work_address"
        const val RECOGNIZER = "recognizer"
        const val SPEAK = "speak"
        const val REPLY_STYLE = "reply_style"
        const val YTM_LOOKUP = "ytm_lookup"
        const val FALLBACK_SEARCH = "fallback_search"
        const val PRIVACY = "privacy"
        const val CALL_DIRECT = "call_direct"
        const val AUTO_SEND = "auto_send"
        const val CARD_FULL = "card_full"
        const val END_PAUSE = "end_pause"
        const val MIC_BOOST = "mic_boost"
        const val MIC_SOURCE = "mic_source"
        const val BROWSER_APP = "browser_app"
        const val SEARCH_ENGINE = "search_engine"
        const val VIDEO_APP = "video_app"
        const val CAMERA_APP = "camera_app"
        const val CALENDAR_APP = "calendar_app"
        const val ADD_EVENTS_DIRECTLY = "add_events_directly"
        const val EVENT_CALENDAR = "event_calendar"
        const val EMAIL_APP = "email_app"
        const val NOTES_APP = "notes_app"
        private const val MESSAGING_APP = "messaging_app"
        const val SMS_APP = "sms_app"
        const val MESSENGER_APP = "messenger_app"
        const val GALLERY_APP = "gallery_app"
        const val ONLINE_LOOKUPS = "online_lookups"
        const val TEMP_UNIT = "temp_unit"
        const val BT_AUDIO = "bt_audio"
        const val OTHER_AUDIO = "other_audio"
        const val HOME_ASSISTANT = "home_assistant"
        const val NC_URL = "nc_url"
        const val NC_LOGIN = "nc_login"
        const val NC_PASSWORD = "nc_password"
        const val NC_USER_ID = "nc_user_id"
        const val NC_FEATURES = "nc_features"
        const val NEXTCLOUD = "nextcloud"
        const val SHOPPING_LIST = "shopping_list"
        const val TODO_LIST = "todo_list"
        /** The notes app value for Nextcloud Notes (not a package). */
        const val NC_NOTES = "nextcloud:notes"
        const val HA_URL = "ha_url"
        const val HA_URL2 = "ha_url2"
        const val HA_TOKEN = "ha_token"
        const val HA_VOICE = "ha_voice"
        const val HA_ALERTS = "ha_alerts"
        const val VOICE = "voice"
        const val SPEAK_REMINDERS = "speak_reminders"
        const val REMINDER_VOLUME = "reminder_volume"
        const val ANNOUNCE_DEVICES = "announce_devices"
        const val ROUTINES = "routines"
        const val DEFAULT_ROUTINES = "good morning: what's the weather; what's on today"

        fun parseRoutines(text: String): Map<String, List<String>> = text.lines().mapNotNull { line ->
            val name = line.substringBefore(':', "").trim()
            val steps = line.substringAfter(':', "").split(';').map { it.trim() }.filter { it.isNotEmpty() }
            if (name.isEmpty() || steps.isEmpty()) null else name to steps
        }.toMap()
        const val WAKE_ENABLED = "wake_enabled"
        const val WAKE_WHEN = "wake_when"
        const val WAKE_DEVICES = "wake_devices"
        const val WAKE_PHRASE = "wake_phrase"
        private const val WAKE_DEFAULT_MOVED = "wake_default_moved"
        const val WAKE_SCREEN_OFF = "wake_screen_off"
        const val WAKE_SENSITIVITY = "wake_sensitivity"
        const val BUTTON_TRIGGER = "button_trigger"
        const val DEFAULT_WAKE_PHRASE = "hey commander"
    }
}
