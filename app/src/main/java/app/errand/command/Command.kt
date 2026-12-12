package app.errand.command

/** Everything the assistant knows how to do. The parser produces these; the executor carries them out. */
sealed interface Command {
    /** seconds == 0 means "open the clock's timer screen". */
    data class SetTimer(val seconds: Int, val label: String? = null) : Command
    /** hour == null means "open the clock's new-alarm screen". days uses java.util.Calendar day constants. */
    data class SetAlarm(val hour: Int?, val minute: Int?, val label: String? = null, val days: List<Int> = emptyList()) : Command
    data object ShowTimers : Command
    data object ShowAlarms : Command
    data object CancelTimer : Command
    data class CancelAlarm(val all: Boolean) : Command
    data object SnoozeAlarm : Command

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

    data class Navigate(val destination: String, val mode: TravelMode = TravelMode.DRIVE) : Command

    data object Dismiss : Command
    data class Unknown(val text: String) : Command
}

enum class MediaFocus { ANY, ARTIST, ALBUM, SONG, PLAYLIST }
enum class TransportAction { PLAY, PAUSE, NEXT, PREVIOUS }
enum class TravelMode { DRIVE, WALK, BIKE, TRANSIT }
