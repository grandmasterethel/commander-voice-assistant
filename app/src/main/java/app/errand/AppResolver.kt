package app.errand

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore

/** Finds installed apps that can handle each kind of request. */
class AppResolver(private val context: Context) {
    data class App(val pkg: String, val label: String)

    private val pm = context.packageManager

    private fun handlers(intent: Intent): List<App> =
        pm.queryIntentActivities(intent, 0)
            .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }

    fun musicApps() = handlers(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH))
    fun mapsApps() = handlers(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=coffee")))
    fun clockApps() = handlers(Intent(AlarmClock.ACTION_SET_TIMER))

    fun isInstalled(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
    fun label(pkg: String): String? = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull()

    /** Spoken names the parser should recognise at the end of "play X on ___". */
    fun musicAppNames(): Set<String> = KNOWN_MUSIC.keys + musicApps().map { it.label.lowercase() }

    /** Package for a spoken music app name, or null if it isn't installed. */
    fun musicPackageFor(spoken: String): String? {
        val s = spoken.lowercase()
        KNOWN_MUSIC[s]?.let { if (isInstalled(it)) return it }
        return musicApps().firstOrNull { it.label.lowercase() == s }?.pkg
            ?: musicApps().firstOrNull { it.label.lowercase().contains(s) }?.pkg
    }

    companion object {
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        const val WAZE = "com.waze"
        const val FUTO_VOICE = "org.futo.voiceinput"

        val KNOWN_MUSIC = mapOf(
            "spotify" to "com.spotify.music",
            "youtube music" to "com.google.android.apps.youtube.music",
            "yt music" to "com.google.android.apps.youtube.music",
            "youtube" to "com.google.android.youtube",
            "pandora" to "com.pandora.android",
            "deezer" to "deezer.android.app",
            "tidal" to "com.aspiro.tidal",
            "amazon music" to "com.amazon.mp3",
            "soundcloud" to "com.soundcloud.android",
            "apple music" to "com.apple.android.music",
            "iheartradio" to "com.clearchannel.iheartradio.controller",
            "iheart" to "com.clearchannel.iheartradio.controller",
            "tunein" to "tunein.player",
            "plexamp" to "tv.plex.labs.plexamp",
            "plex" to "com.plexapp.android",
            "poweramp" to "com.maxmpz.audioplayer",
            "pocket casts" to "au.com.shiftyjelly.pocketcasts",
        )
    }
}
