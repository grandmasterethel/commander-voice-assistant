package app.errand.command

/** Everything the assistant knows how to do. The parser produces these; the executor carries them out. */
sealed interface Command {
    /** seconds == 0 means "open the clock's timer screen". */
    data class SetTimer(val seconds: Int, val label: String? = null) : Command
    /** hour == null means "open the clock's new-alarm screen". days uses java.util.Calendar day constants. */
    /** [day]: a one-off day ("tomorrow", "on Saturday"); clock apps can only set the next occurrence of a time. */
    data class SetAlarm(val hour: Int?, val minute: Int?, val label: String? = null, val days: List<Int> = emptyList(), val day: java.time.LocalDate? = null) : Command
    data object ShowTimers : Command
    data object ShowAlarms : Command
    data object CancelTimer : Command
    /** [hour]/[minute]: "cancel my 7 am alarm". */
    data class CancelAlarm(val all: Boolean, val hour: Int? = null, val minute: Int? = null) : Command
    data object SnoozeAlarm : Command
    /** "What song is this?": opens the song recognition app (Shazam, SoundHound, Audile…) listening. */
    data object IdentifySong : Command

    data class PlayMedia(
        val query: String,
        val focus: MediaFocus = MediaFocus.ANY,
        /** Spoken app name ("spotify"), resolved to a package by the executor. */
        val app: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val title: String? = null,
        val playlist: String? = null,
    ) : Command
    data class Transport(val action: TransportAction) : Command

    /** [avoid]: Google Maps letters, "h" motorways, "t" tolls, "f" ferries. */
    data class Navigate(val destination: String, val mode: TravelMode = TravelMode.DRIVE, val avoid: String? = null, val via: String? = null) : Command

    data class RouteOverview(val destination: String) : Command
    data class ShowMap(val query: String) : Command

    // ---- Communication ----
    data class Call(val who: String) : Command
    /** Either who/body are known, or [combined] holds "name and body" for the executor to split using contacts. */
    data class Text(val who: String?, val body: String?, val combined: String? = null, val app: String? = null) : Command
    data class Email(val who: String?, val subject: String?, val body: String?) : Command

    // ---- Calendar, reminders, notes ----
    /** [start] null = open an empty new-event screen; [hasTime] false = all-day event. */
    data class CreateEvent(val title: String?, val start: java.time.LocalDateTime?, val hasTime: Boolean, val minutes: Int? = null) : Command
    data class ShowCalendar(val date: java.time.LocalDate? = null) : Command
    data class Agenda(val date: java.time.LocalDate) : Command
    /** [with]: "my next meeting with Ted", matched against event titles. */
    data class NextEvent(val askWhere: Boolean, val with: String? = null) : Command
    /** [repeat]: what was asked for ("every tuesday"), which Commander can't do yet; the first one is still set. */
    data class Reminder(val text: String, val at: java.time.LocalDateTime?, val repeat: String? = null) : Command
    /** [title]: the list it goes on, or null. [due]: when a to-do is due, with a time of day if [dueHasTime]. */
    data class Note(val text: String, val title: String? = null, val due: java.time.LocalDateTime? = null, val dueHasTime: Boolean = false) : Command

    // ---- Information ----
    /** [place]: "what time is it in London"; null for here. */
    data class TellTime(val place: String? = null) : Command
    /** [date]: "what's the date tomorrow"; [place]: "what day is it in Sydney". */
    data class TellDate(val date: java.time.LocalDate? = null, val place: String? = null) : Command
    /** [other]: another device was named ("my headphones"), which Commander can't check. */
    data class Battery(val other: String? = null) : Command
    data class Calculate(val expression: String, val spoken: String) : Command
    /** [dayOffset] -1: a past day (only forecasts are available). [week]: the week ahead. */
    data class Weather(val place: String?, val dayOffset: Int, val question: WeatherQuestion = WeatherQuestion.GENERAL, val week: Boolean = false) : Command
    data class Define(val word: String, val synonyms: Boolean = false) : Command
    data class WebSearch(val query: String) : Command
    data class ImageSearch(val query: String) : Command

    // ---- Apps, web, media ----
    data class OpenApp(val name: String) : Command
    data class OpenWebsite(val url: String) : Command
    data class PlayVideo(val query: String) : Command
    data class ShowPhotos(val query: String?) : Command
    data class StoreSearch(val query: String) : Command

    // ---- Phone controls ----
    data class TakePhoto(val selfie: Boolean, val video: Boolean = false) : Command
    data class Flashlight(val on: Boolean) : Command
    data class Toggle(val setting: PhoneSetting, val on: Boolean?) : Command
    data class Brightness(val change: LevelChange, val percent: Int? = null) : Command
    data class Volume(val change: LevelChange, val percent: Int? = null, val stream: AudioStream = AudioStream.MEDIA) : Command
    data class Ringer(val mode: RingerMode) : Command
    data object Screenshot : Command
    data object LockScreen : Command
    data object FindPhone : Command

    // ---- Conversions, chance, notifications, travel ----
    /** Units are keys of [Units]; e.g. Convert(5.0, "mile", "kilometre"). */
    data class Convert(val amount: Double, val from: String, val to: String) : Command
    /** ISO currency codes, e.g. ConvertCurrency(50.0, "USD", "EUR"). */
    data class ConvertCurrency(val amount: Double, val from: String, val to: String) : Command
    data object FlipCoin : Command
    data class RollDice(val count: Int = 1, val sides: Int = 6) : Command
    data class RandomNumber(val min: Int = 1, val max: Int = 100) : Command
    /** Read out notifications. [app] is a spoken app name; [from] a sender's name. */
    data class ReadNotifications(val kind: NotificationKind = NotificationKind.ALL, val app: String? = null, val from: String? = null) : Command
    /** Answer "how long to get to X" aloud. */
    data class TravelTime(val destination: String, val mode: TravelMode = TravelMode.DRIVE) : Command
    /** "Remind me to X when I get home"; [place] is "home", "work" or "here". */
    data class PlaceReminder(val text: String, val place: String, val leaving: Boolean) : Command
    /** Every time you're at or near [place] ("supermarket", "cvs", "the library on main street"), until dismissed. */
    data class NearReminder(val text: String, val place: String) : Command
    /**
     * Once, on arriving at (or [leaving]) a street address, or [who]'s home or work from the contacts ([place] is then
     * the words said: "sam's house"). [every]: "whenever I'm at…", each time until dismissed.
     */
    data class AddressReminder(val text: String, val place: String, val leaving: Boolean = false, val who: String? = null, val every: Boolean = false) : Command
    /** When you're within [seconds] of travel from [place] ("home", "work" or a named place), each trip, until dismissed. */
    data class ApproachReminder(val text: String, val place: String, val seconds: Int) : Command

    /** "What are my reminders?" */
    data object ListReminders : Command
    /** "Done": dismiss the reminder that last went off. */
    data object ReminderDone : Command
    /** "Remind me later" / "snooze it for an hour": the last reminder again after [seconds] (null: 10 minutes). */
    data class SnoozeReminder(val seconds: Int?) : Command

    // ---- Lists (on Nextcloud or in Tasks.org) ----
    /** "What's on my shopping list?": [title] as said ("Shopping list"). */
    data class ReadList(val title: String, val countOnly: Boolean = false) : Command
    /** "Cross milk off my shopping list" ([remove] false) or "take milk off…" ([remove] true). */
    data class ListItemDone(val item: String, val title: String, val remove: Boolean) : Command

    /**
     * "What's due today?", "what's overdue?": tasks in Tasks.org. [list]: "what's on my to-do list for tomorrow", that
     * list only, wherever it's kept. [date]: the day, for [TaskDay.DATE].
     */
    data class TasksDue(val day: TaskDay, val list: String? = null, val date: java.time.LocalDate? = null) : Command

    // ---- Small helpers ----
    data class Stopwatch(val action: StopwatchAction) : Command
    /** "Call me a cab", "get me an Uber to Times Square": [destination] as said (null: none given), [app] a ride app
     *  named in the request ("uber", "lyft"; null: the chosen one). */
    data class RideHail(val destination: String?, val app: String? = null) : Command
    /** [save]: "I parked here" ([note]: "on level 3"); otherwise "where did I park?" ([go]: "take me to my car"). */
    data class Parking(val save: Boolean, val note: String? = null, val go: Boolean = false) : Command
    /** "How many days until Christmas?" ([since]: "…since"); [name] as it should be said ("Christmas"). [weeks]: answer in weeks. */
    data class DaysUntil(val date: java.time.LocalDate, val name: String, val since: Boolean = false, val weeks: Boolean = false) : Command
    /** "When is sunset (tomorrow)?" */
    data class Sun(val rise: Boolean, val date: java.time.LocalDate) : Command
    data class Spell(val word: String) : Command
    /** "Remember that my locker is 42": [fact] as said. */
    data class Remember(val fact: String) : Command
    /** A question that something remembered may answer ("what's my locker number?"); otherwise handled as unknown. */
    data class Recall(val question: String, val otherwise: Command = Unknown(question)) : Command
    /** "Forget my locker number"; [all]: "forget everything you remember". */
    data class Forget(val what: String, val all: Boolean = false) : Command
    data object ListMemories : Command
    /** "How do you say thank you in Spanish?": [language] as an ISO code. */
    data class Translate(val text: String, val language: String) : Command

    data object Dismiss : Command
    data class Unknown(val text: String) : Command
}

/** [PODCAST] goes to the podcast app (Settings › Apps), never the music app; an empty query resumes it. */
enum class MediaFocus { ANY, ARTIST, ALBUM, SONG, PLAYLIST, PODCAST }
enum class TransportAction { PLAY, PAUSE, NEXT, PREVIOUS }
enum class StopwatchAction { START, STOP, CHECK }
enum class TravelMode { DRIVE, WALK, BIKE, TRANSIT }
enum class LevelChange { UP, DOWN, SET, MAX, MIN, MUTE, UNMUTE, AUTO_ON, AUTO_OFF }
enum class AudioStream { MEDIA, RING, ALARM, NOTIFICATION, CALL }
enum class RingerMode { SILENT, VIBRATE, NORMAL }
enum class PhoneSetting { WIFI, BLUETOOTH, NFC, AIRPLANE, LOCATION, MOBILE_DATA, HOTSPOT, BATTERY_SAVER, DO_NOT_DISTURB, DARK_MODE, AUTO_ROTATE }
enum class NotificationKind { ALL, MESSAGES, EMAILS }
enum class WeatherQuestion { GENERAL, RAIN, SNOW, HOT, COLD }

/** Which tasks "what's due…" asks about; [WEEK] is the next seven days. */
enum class TaskDay { TODAY, TOMORROW, WEEK, OVERDUE, DATE }
