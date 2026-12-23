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

    /** Apps that take voice music requests, plus NewPipe, which plays the YouTube Music lookup's links. */
    fun musicApps() = (handlers(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)) +
        listOfNotNull(if (isInstalled(YouTubeMusicLookup.NEWPIPE)) App(YouTubeMusicLookup.NEWPIPE, "NewPipe") else null))
        .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    /** Podcast apps that are installed, plus any app that takes voice requests (Spotify, YouTube Music… have podcasts too). */
    fun podcastApps() = (KNOWN_PODCAST.filter { isInstalled(it) }.mapNotNull { p -> label(p)?.let { App(p, it) } } + musicApps())
        .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }

    /** Where a podcast goes: the chosen podcast app, else the first podcast app installed, else the music app. */
    fun podcastPackage(chosen: String, music: String): String? =
        chosen.takeIf { it.isNotEmpty() && isInstalled(it) } ?: KNOWN_PODCAST.firstOrNull { isInstalled(it) } ?: music.ifEmpty { null }

    /** Song recognition apps that are installed (Google's app only when it has its song search). */
    /** Installed taxi and ride apps, in [RIDE]'s order. */
    fun rideApps() = RIDE.keys.filter { isInstalled(it) }.mapNotNull { p -> label(p)?.let { App(p, it) } }

    fun songIdApps() = SONG_ID.keys.filter { isInstalled(it) && songIdIntent(it) != null }.mapNotNull { p -> label(p)?.let { App(p, it) } }

    /**
     * How to start [pkg] listening: Shazam and Google's app have a link for it (Shazam's is the one its own shortcuts
     * use); the others open on their listening screen.
     */
    fun songIdIntent(pkg: String): Intent? {
        SONG_ID[pkg]?.let { action -> Intent(action).setPackage(pkg).takeIf { it.resolveActivity(pm) != null }?.let { return it } }
        if (pkg == GOOGLE_APP) return null // without its song search, Google's app can't help
        return pm.getLaunchIntentForPackage(pkg)
    }

    /** Where "what song is this?" goes: the chosen app, else the first installed (Google's last, and never without Google). */
    fun songIdPackage(chosen: String, noGoogle: Boolean): String? =
        chosen.takeIf { it.isNotEmpty() && isInstalled(it) && songIdIntent(it) != null }
            ?: SONG_ID.keys.firstOrNull { isInstalled(it) && !(noGoogle && it == GOOGLE_APP) && songIdIntent(it) != null }

    fun mapsApps() = handlers(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=coffee")))
    fun clockApps() = handlers(Intent(AlarmClock.ACTION_SET_TIMER))
    fun browserApps() = handlers(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE))
        .filter { it.pkg !in NOT_BROWSERS }
    fun cameraApps() = handlers(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    fun calendarApps() = handlers(Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI))
    fun emailApps() = handlers(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")))
    fun smsApps() = handlers(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
    /** Every app that accepts shared text: almost all of them, so only for "Other app…". */
    fun shareTargets() = handlers(Intent(Intent.ACTION_SEND).setType("text/plain"))
    /**
     * Notes apps. Android has no common notes intent that apps reliably support, so this keeps share targets that
     * handle Android 14's "create note" action, or whose name or package looks like a notes, list or journal app.
     */
    fun notesApps(): List<App> {
        val createNote = handlers(Intent(ACTION_CREATE_NOTE)).map { it.pkg }.toSet()
        return shareTargets().filter { it.pkg in createNote || NOTES_LIKE.containsMatchIn(it.label) || NOTES_LIKE.containsMatchIn(it.pkg) }
    }
    /**
     * Photo apps: those that call themselves the gallery, plus known ones that don't say so (Memories for Nextcloud,
     * Immich, Ente, Aves…). Commander only opens them, so any app can be chosen under "Other app…".
     */
    fun galleryApps() = (handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)) +
        (KNOWN_GALLERY + GOOGLE_PHOTOS).filter(::isInstalled).mapNotNull { p -> label(p)?.let { App(p, it) } })
        .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }

    /** Every app with an icon in the app drawer. */
    fun launcherApps() = handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
    fun videoApps() = (listOf(YOUTUBE, NEWPIPE, "app.revanced.android.youtube", "org.schabi.newpipe", "free.rm.skytube.oss", "com.github.libretube")
        .distinct().filter(::isInstalled).mapNotNull { p -> label(p)?.let { App(p, it) } })

    fun isInstalled(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
    /** The label of an installed app matching a spoken name ("whatsapp" -> "WhatsApp"), or null. */
    fun installedLabel(spoken: String): String? {
        val labels = pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() }
        return Fuzzy.best(spoken, labels, 0.8) { it }
    }

    fun label(pkg: String): String? = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull()

    /** Spoken names the parser should recognise at the end of "play X on ___". */
    fun musicAppNames(): Set<String> = KNOWN_MUSIC.keys + musicApps().map { it.label.lowercase() }

    /** Package for a spoken music app name, or null if it isn't installed. */
    fun musicPackageFor(spoken: String): String? {
        val s = spoken.lowercase()
        KNOWN_MUSIC[s]?.let { if (isInstalled(it)) return it }
        // No YouTube Music app (e.g. no Google services): NewPipe plays the same songs.
        if ((s == "newpipe" || s == "new pipe" || KNOWN_MUSIC[s] == YouTubeMusicLookup.PACKAGE) && isInstalled(YouTubeMusicLookup.NEWPIPE))
            return YouTubeMusicLookup.NEWPIPE
        return musicApps().firstOrNull { it.label.lowercase() == s }?.pkg
            ?: musicApps().firstOrNull { it.label.lowercase().contains(s) }?.pkg
    }

    companion object {
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        const val GOOGLE_PHOTOS = "com.google.android.apps.photos"
        const val YOUTUBE = "com.google.android.youtube"
        const val NEWPIPE = "org.schabi.newpipe"
        /** Apps that claim web links but aren't browsers. */
        val NOT_BROWSERS = setOf("com.google.android.youtube", "com.google.android.apps.maps", "com.google.android.apps.youtube.music")
        const val WAZE = "com.waze"
        /** Vela Maps (FOSS, no Google services): takes Google's navigation and directions links, with the travel mode. */
        const val VELA = "app.vela"
        /** Vela or one of its own builds side by side with it (app.vela.dev, app.vela.debug): all read the same links. */
        fun isVela(pkg: String?) = pkg != null && (pkg == VELA || pkg.startsWith("$VELA."))
        const val FUTO_VOICE = "org.futo.voiceinput"
        private const val ACTION_CREATE_NOTE = "android.intent.action.CREATE_NOTE"
        private val NOTES_LIKE = Regex(
            "note|keep(?!ass)|memo|journal|diary|to-?do|tasks?\\b|obsidian|joplin|markor|notion|logseq|orgzly|evernote|" +
                "jotter|quillpad|carnet|squid|nextcloud\\.notes|simplenote|ticktick|wunderlist|any\\.do",
            RegexOption.IGNORE_CASE,
        )

        val KNOWN_MUSIC = mapOf(
            "spotify" to "com.spotify.music",
            "newpipe" to "org.schabi.newpipe",
            "new pipe" to "org.schabi.newpipe",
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
            "antennapod" to "de.danoeh.antennapod",
            "antenna pod" to "de.danoeh.antennapod",
            "podcast addict" to "com.bambuna.podcastaddict",
            "castbox" to "fm.castbox.audiobook.radio.podcast",
        )

        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        /** Photo apps that don't declare themselves a gallery. */
        val KNOWN_GALLERY = listOf(
            "gallery.memories", "app.alextran.immich", "io.ente.photos", "io.ente.photos.fdroid", "deckers.thibault.aves",
            "deckers.thibault.aves.libre", "org.fossify.gallery", "com.simplemobiletools.gallery.pro", "org.lineageos.glimpse",
            "com.nextcloud.client",
        )
        /** Song recognition apps, in the order one is picked when none is chosen, and the action that starts listening. */
        /** Taxi and ride apps, by package, with the word a request names each by. */
        val RIDE = linkedMapOf(
            UBER to "uber", LYFT to "lyft",
            "com.waymo.carapp" to "waymo",
            "com.ridecharge.android.taximagic" to "curb",
            "ee.mtakso.client" to "bolt",
            "taxi.android.client" to "free now",
            "com.cabify.rider" to "cabify",
            "com.grabtaxi.passenger" to "grab",
            "com.didiglobal.passenger" to "didi",
            "com.olacabs.customer" to "ola",
            "com.careem.acma" to "careem",
        )
        const val UBER = "com.ubercab"
        const val LYFT = "me.lyft.android"

        val SONG_ID = linkedMapOf<String, String?>(
            "com.mrsep.musicrecognizer" to null, // Audile (open source)
            "com.shazam.android" to "com.shazam.android.intent.actions.START_TAGGING",
            "com.melodis.midomiMusicIdentifier.freemium" to null, // SoundHound
            "com.melodis.midomiMusicIdentifier" to null, // SoundHound ∞
            "com.musixmatch.android.lyrify" to null,
            GOOGLE_APP to "com.google.android.googlequicksearchbox.MUSIC_SEARCH",
        )

        /** Podcast apps, in the order one is picked when none is chosen: the open-source ones first. */
        val KNOWN_PODCAST = listOf(
            "de.danoeh.antennapod", "com.podverse.fdroid", "app.podcast.cosmos", "au.com.shiftyjelly.pocketcasts",
            "com.bambuna.podcastaddict", "fm.castbox.audiobook.radio.podcast", "com.podcast.podcasts", "com.google.android.apps.podcasts",
        )
    }
}
