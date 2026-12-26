package app.errand

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.KeyEvent
import app.errand.command.Command
import app.errand.command.Durations
import app.errand.command.MediaFocus
import app.errand.command.TimeOfDay
import app.errand.command.TransportAction
import app.errand.command.TravelMode
import java.util.Calendar

/** What a reply amounts to, for the success and failure sounds. */
enum class Kind { DONE, ANSWER, FAILED }

/** Carries out a parsed command by handing it to the right app. */
class CommandExecutor(internal val context: Context, internal val prefs: Prefs, internal val apps: AppResolver) {
    internal val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** [closeNow]: another app is coming to the front, so the assistant card should go away immediately. */
    data class Outcome(
        val message: String,
        val speak: Boolean = true,
        val closeNow: Boolean = false,
        /** Started shortly after the first request, for apps that drop back-to-back requests. */
        val followUp: Intent? = null,
        /** Work that finishes later (a lookup, waiting for music to start); call the argument with the final outcome. */
        val deferred: ((done: (Outcome) -> Unit) -> Unit)? = null,
        /** Runtime permissions to request; the command is retried once they're granted. */
        val permissions: List<String> = emptyList(),
        /** Runs after the assistant card has closed (e.g. a screenshot of what's underneath). */
        val afterClose: (() -> Unit)? = null,
        /** Whether this did what was asked, answered a question, or failed; picks the sound in “Sounds” reply mode. */
        val kind: Kind = Kind.DONE,
        /** A question for the user: the assistant listens again for the answer instead of closing. */
        val ask: Ask? = null,
    )

    /** What a follow-up answer is for. */
    sealed interface Ask {
        /** A yes/no question. */
        class YesNo(val onYes: () -> Outcome, val onNo: () -> Outcome) : Ask
        /** Free speech (a message to send), cued by the success sound. */
        class Dictate(val onText: (String) -> Outcome) : Ask
        /** One of [options] (contact names), by name or position ("the second one"). */
        class Choose(val options: List<String>, val onPick: (Int) -> Outcome) : Ask
    }

    /** Run off the main thread, then deliver the outcome on it. */
    internal fun background(work: () -> Outcome): Outcome = Outcome(tr(R.string.command_ex_one_moment), speak = false, deferred = { done ->
        Thread { val o = runCatching(work).getOrElse { Outcome(tr(R.string.command_ex_sorry_that_didn_t_work), kind = Kind.FAILED) }; main.post { done(o) } }.start()
    })

    private val closed = Outcome("", speak = false, closeNow = true)

    fun execute(c: Command): Outcome = try {
        when (c) {
            is Command.SetTimer -> setTimer(c)
            is Command.SetAlarm -> setAlarm(c)
            Command.ShowTimers -> { start(clock(AlarmClock.ACTION_SHOW_TIMERS)); Outcome(tr(R.string.command_ex_here_are_your_timers), false, true) }
            Command.ShowAlarms -> { start(clock(AlarmClock.ACTION_SHOW_ALARMS)); Outcome(tr(R.string.command_ex_here_are_your_alarms), false, true) }
            Command.CancelTimer -> {
                // The clock intent API can only dismiss a ringing timer, so also open the list for running ones.
                runCatching { start(clock(AlarmClock.ACTION_DISMISS_TIMER)) }
                Outcome(tr(R.string.command_ex_here_are_your_timers), speak = false, closeNow = true,
                    followUp = clock(AlarmClock.ACTION_SHOW_TIMERS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            is Command.CancelAlarm -> if (c.hour != null && c.minute != null) {
                // One alarm by its time: the clock app finds it (or shows the list if it can't).
                start(clock(AlarmClock.ACTION_DISMISS_ALARM)
                    .putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
                    .putExtra(AlarmClock.EXTRA_HOUR, c.hour).putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
                    .putExtra(AlarmClock.EXTRA_IS_PM, c.hour >= 12))
                val time = Spoken.clock(c.hour, c.minute)
                Outcome(tr(R.string.command_ex_turning_off_your_alarm, time), false, true)
            } else {
                start(clock(AlarmClock.ACTION_DISMISS_ALARM).putExtra(
                    AlarmClock.EXTRA_ALARM_SEARCH_MODE,
                    if (c.all) AlarmClock.ALARM_SEARCH_MODE_ALL else AlarmClock.ALARM_SEARCH_MODE_NEXT,
                ))
                Outcome(if (c.all) tr(R.string.command_ex_turning_off_your_alarms) else tr(R.string.command_ex_turning_off_your_next_alarm), false, true)
            }
            Command.IdentifySong -> identifySong()
            Command.SnoozeAlarm -> { start(clock(AlarmClock.ACTION_SNOOZE_ALARM)); Outcome(tr(R.string.command_ex_snoozed)) }
            is Command.PlayMedia -> play(c)
            is Command.Transport -> transport(c.action)
            is Command.Navigate -> navigate(c)
            is Command.RouteOverview -> routeOverview(c.destination)
            is Command.ShowMap -> showMap(c.query)
            is Command.Call -> call(c)
            is Command.Text -> text(c)
            is Command.Email -> email(c)
            is Command.CreateEvent -> createEvent(c)
            is Command.ShowCalendar -> showCalendar(c)
            is Command.Agenda -> agenda(c)
            is Command.NextEvent -> nextEvent(c)
            is Command.Reminder -> reminder(c)
            is Command.Note -> note(c)
            is Command.TellTime -> tellTime(c.place)
            is Command.TellDate -> tellDate(c)
            is Command.Battery -> battery(c.other)
            is Command.Calculate -> calculate(c)
            is Command.Weather -> weather(c)
            is Command.Define -> define(c)
            is Command.WebSearch -> webSearch(c.query)
            is Command.ImageSearch -> imageSearch(c.query)
            is Command.OpenApp -> openApp(c.name)
            is Command.OpenWebsite -> openUrl(c.url)
            is Command.PlayVideo -> playVideo(c.query)
            is Command.ShowPhotos -> showPhotos(c)
            is Command.StoreSearch -> storeSearch(c.query)
            is Command.TakePhoto -> takePhoto(c)
            is Command.Flashlight -> flashlight(c.on)
            is Command.Toggle -> toggle(c)
            is Command.Brightness -> brightness(c)
            is Command.Volume -> volume(c)
            is Command.Ringer -> ringer(c)
            Command.Screenshot -> screenshot()
            Command.LockScreen -> lockScreen()
            Command.FindPhone -> Outcome(if (prefs.privacy.noGoogle)
                tr(R.string.command_ex_commander_can_t_find_a_lost)
                else tr(R.string.command_ex_to_find_a_lost_phone_open), kind = Kind.ANSWER)
            is Command.Convert -> convert(c)
            is Command.ConvertCurrency -> convertCurrency(c)
            Command.FlipCoin -> flipCoin()
            is Command.RollDice -> rollDice(c)
            is Command.RandomNumber -> randomNumber(c)
            is Command.ReadNotifications -> readNotifications(c)
            is Command.TravelTime -> travelTime(c)
            is Command.PlaceReminder -> placeReminder(c)
            Command.ListReminders -> Reminders.entries(context).let { all ->
                if (all.isEmpty()) Outcome(tr(R.string.command_ex_you_don_t_have_any_reminders), kind = Kind.ANSWER)
                else Outcome((if (all.size == 1) tr(R.string.command_ex_you_have_one_reminder) else tr(R.string.command_ex_you_have_reminders, all.size)) +
                    all.take(5).joinToString("; ") { "${Reminders.whenText(context, it).replaceFirstChar { c -> c.lowercase() }}, ${it.text.lowercase()}" } +
                    (if (all.size > 5) tr(R.string.command_ex_and_more_they_re_all_in, all.size - 5) else "."), kind = Kind.ANSWER)
            }
            Command.ReminderDone -> Reminders.last(context)?.let { r ->
                Reminders.markDone(context, r.id); Outcome(tr(R.string.command_ex_done, r.text))
            } ?: Outcome(tr(R.string.command_ex_there_s_no_reminder_to_mark), kind = Kind.FAILED)
            is Command.SnoozeReminder -> Reminders.last(context)?.let { r ->
                val secs = c.seconds ?: Reminders.DEFAULT_SNOOZE_S
                Reminders.snooze(context, r.id, r.text, secs)
                Outcome(tr(R.string.command_ex_ok_i_ll_remind_you_again, Reminders.spokenDuration(secs)))
            } ?: Outcome(tr(R.string.command_ex_there_s_no_reminder_to_snooze), kind = Kind.FAILED)
            is Command.NearReminder -> nearReminder(c)
            is Command.AddressReminder -> addressReminder(c)
            is Command.ApproachReminder -> approachReminder(c)
            is Command.ReadList -> readList(c)
            is Command.ListItemDone -> listItemDone(c)
            is Command.TasksDue -> tasksDue(c)
            is Command.Stopwatch -> stopwatch(c)
            is Command.Parking -> parking(c)
            is Command.RideHail -> rideHail(c)
            is Command.DaysUntil -> daysUntil(c)
            is Command.Sun -> sun(c)
            is Command.Spell -> spell(c)
            is Command.Remember -> remember(c)
            is Command.Recall -> recall(c)
            is Command.Forget -> forget(c)
            Command.ListMemories -> listMemories()
            is Command.Translate -> translate(c)
            Command.Dismiss -> closed
            is Command.Unknown -> if (prefs.haVoice) homeAssistant(c.text) { unknown(c.text) } else unknown(c.text)
        }
    } catch (e: ActivityNotFoundException) {
        Outcome(tr(R.string.command_ex_i_couldn_t_find_an_app), kind = Kind.FAILED)
    }

    private fun unknown(text: String) = if (prefs.fallbackSearch && text.split(' ').size >= 2) webSearch(text)
        else Outcome(tr(R.string.command_ex_sorry_i_can_t_do_that), kind = Kind.FAILED)

    /** Asks Home Assistant; if it doesn't understand (or can't be reached and it wasn't clearly for the house), [otherwise]. */
    private fun homeAssistant(text: String, otherwise: () -> Outcome) = Outcome(tr(R.string.command_ex_one_moment), speak = false, deferred = { done ->
        Thread {
            val reply = runCatching { HomeAssistant.ask(prefs, text) }.getOrElse { HomeAssistant.Reply.Failed("") }
            main.post {
                done(when (reply) {
                    is HomeAssistant.Reply.Said -> Outcome(reply.speech, kind = if (reply.answer) Kind.ANSWER else Kind.DONE)
                    is HomeAssistant.Reply.Refused -> Outcome(reply.speech, kind = Kind.FAILED)
                    is HomeAssistant.Reply.Failed -> if (HomeAssistant.soundsLikeHome(text))
                        Outcome(reply.why.ifEmpty { tr(R.string.command_ex_i_couldn_t_reach_home_assistant) }, kind = Kind.FAILED) else otherwise()
                    HomeAssistant.Reply.NotUnderstood -> otherwise()
                })
            }
        }.start()
    })

    /** Opens [i]; false (instead of crashing) when no installed app handles it. */
    internal fun start(i: Intent): Boolean = try {
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: android.content.ActivityNotFoundException) {
        android.util.Log.w("Errand", "no app for $i"); false
    }

    /** Send [i] to [pkg] if that app can handle it, otherwise to whatever handles it by default. */
    internal fun preferring(pkg: String, i: Intent): Intent {
        if (pkg.isNotEmpty() && Intent(i).setPackage(pkg).resolveActivity(context.packageManager) != null) i.setPackage(pkg)
        return i
    }

    /** True if an app other than an app store ("find an app for this link") would handle [i]. */
    internal fun handled(i: Intent): Boolean {
        if (i.`package` != null) return i.resolveActivity(context.packageManager) != null
        return context.packageManager.queryIntentActivities(i, 0).any { it.activityInfo.packageName !in APP_STORES }
    }

    internal fun has(permission: String) = Compat.granted(context, permission)

    /** Clock intent, sent to the chosen clock app when it can handle it. */
    private fun clock(action: String): Intent {
        val i = Intent(action)
        prefs.clockApp.takeIf { it.isNotEmpty() }?.let { pkg ->
            if (Intent(action).setPackage(pkg).resolveActivity(context.packageManager) != null) i.setPackage(pkg)
        }
        return i
    }

    private fun setTimer(c: Command.SetTimer): Outcome {
        if (c.seconds <= 0) {
            start(clock(AlarmClock.ACTION_SET_TIMER))
            return Outcome(tr(R.string.command_ex_how_long), speak = false, closeNow = true)
        }
        start(clock(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, c.seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .apply { c.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it.replaceFirstChar(Char::uppercase)) } })
        val what = c.label?.let { tr(R.string.named_timer, it.replaceFirstChar(Char::uppercase)) } ?: tr(R.string.timer)
        return Outcome(tr(R.string.command_ex_set_for, what, Spoken.duration(c.seconds)))
    }

    private fun setAlarm(c: Command.SetAlarm): Outcome {
        if (c.hour == null || c.minute == null) {
            start(clock(AlarmClock.ACTION_SET_ALARM))
            return Outcome(tr(R.string.command_ex_what_time), speak = false, closeNow = true)
        }
        val time0 = Spoken.clock(c.hour, c.minute)
        if (c.day != null) {
            // Clock apps only take a time (the next one) or repeating days, so check the next one is the day asked for.
            val now = java.time.LocalDateTime.now()
            var next = now.toLocalDate().atTime(c.hour, c.minute)
            if (!next.isAfter(now)) next = next.plusDays(1)
            if (next.toLocalDate() != c.day) {
                val dayName = Spoken.weekday(c.day.dayOfWeek)
                return Outcome(tr(R.string.command_ex_i_can_only_set_an_alarm, time0) +
                    tr(R.string.command_ex_say_set_an_alarm_for_every, time0, dayName), kind = Kind.FAILED)
            }
        }
        val i = clock(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        c.label?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it.replaceFirstChar(Char::uppercase)) }
        if (c.days.isNotEmpty()) i.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(c.days))
        start(i)
        val time = Spoken.clock(c.hour, c.minute)
        return Outcome(tr(R.string.command_ex_alarm_set_for, time, describeDays(c.days)))
    }

    private fun describeDays(days: List<Int>): String {
        val weekdays = listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
        fun name(d: Int) = Spoken.weekday(java.time.DayOfWeek.of(if (d == Calendar.SUNDAY) 7 else d - 1))
        return when {
            days.isEmpty() -> ""
            days.size == 7 -> tr(R.string.command_ex_every_day)
            days.sorted() == weekdays -> tr(R.string.command_ex_every_weekday)
            days.sorted() == listOf(Calendar.SUNDAY, Calendar.SATURDAY) -> tr(R.string.command_ex_every_weekend)
            else -> tr(R.string.every_day_name, Spoken.list(days.map { name(it) }))
        }
    }

    private fun play(c: Command.PlayMedia): Outcome {
        val podcast = c.focus == MediaFocus.PODCAST
        val pkg = if (c.app != null) {
            apps.musicPackageFor(c.app) ?: return Outcome(tr(R.string.app_not_installed, c.app.split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }), kind = Kind.FAILED)
        } else if (podcast) apps.podcastPackage(prefs.podcastApp, prefs.musicApp)
        else prefs.musicApp.ifEmpty { null }

        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, c.query)
        val focus = when {
            c.query.isEmpty() -> "vnd.android.cursor.item/*"
            c.focus == MediaFocus.SONG -> "vnd.android.cursor.item/audio"
            c.focus == MediaFocus.ARTIST -> MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE
            c.focus == MediaFocus.ALBUM -> MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE
            c.focus == MediaFocus.PLAYLIST -> MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE
            else -> null // unstructured search
        }
        focus?.let { i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, it) }
        c.artist?.let { i.putExtra(MediaStore.EXTRA_MEDIA_ARTIST, it) }
        c.album?.let { i.putExtra(MediaStore.EXTRA_MEDIA_ALBUM, it) }
        c.title?.let { i.putExtra(MediaStore.EXTRA_MEDIA_TITLE, it) }
        c.playlist?.let { i.putExtra("android.intent.extra.playlist", it) }
        pkg?.let { i.setPackage(it) }

        val appName = pkg?.let { apps.label(it) }
        val what = if (c.query.isNotEmpty()) c.query else if (podcast) tr(R.string.your_podcast) else tr(R.string.music)
        val playing = if (appName != null) tr(R.string.playing_on, what, appName) else tr(R.string.playing, what)

        fun viaIntent(): Outcome? {
            if (i.resolveActivity(context.packageManager) == null) {
                val launch = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                    ?: return Outcome(tr(R.string.command_ex_none_of_your_apps_accept_voice), kind = Kind.FAILED)
                start(launch)
                return Outcome(tr(R.string.command_ex_doesn_t_accept_voice_requests_so, appName))
            }
            start(i)
            return null
        }

        if (pkg == null) {
            return viaIntent() ?: Outcome(playing, speak = false, closeNow = true)
        }
        val extras = Bundle(i.extras ?: Bundle()).apply { remove(SearchManager.QUERY) }
        val direct: ((Boolean) -> Unit) -> Unit = { cb -> BrowserPlayer.play(context, pkg, c.query, extras, cb) }

        // Without Google, only for NewPipe: it asks YouTube for the song itself, so the lookup tells Google nothing more.
        if (!podcast && (pkg == YouTubeMusicLookup.NEWPIPE || (pkg == YouTubeMusicLookup.PACKAGE && !prefs.privacy.noGoogle)) && prefs.ytmLookup) {
            // YouTube Music autoplays watch links, but not search requests from other apps. NewPipe (no Google account
            // needed) opens the same links; set its "Preferred open action" to Background player to play hands-free.
            return Outcome(tr(R.string.finding, what), speak = false, deferred = { done ->
                Thread {
                    val url = YouTubeMusicLookup.watchUrl(c)?.let { if (pkg == YouTubeMusicLookup.NEWPIPE) YouTubeMusicLookup.forNewPipe(it) else it }
                    main.post {
                        if (url != null && runCatching {
                                start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))
                            }.isSuccess) done(closed)
                        else direct { ok -> done(if (ok) closed else viaIntent() ?: closed) }
                    }
                }.start()
            })
        }
        // Other apps: try the direct route first (starts playback in apps that otherwise only show search results).
        return Outcome(tr(R.string.starting, appName ?: tr(R.string.music)), speak = false, deferred = { done ->
            direct { ok -> done(if (ok) closed else viaIntent() ?: closed) }
        })
    }

    private fun transport(a: TransportAction): Outcome {
        val code = when (a) {
            TransportAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            TransportAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            TransportAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            TransportAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val am = context.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        val msg = when (a) {
            TransportAction.PLAY -> tr(R.string.command_ex_resuming)
            TransportAction.PAUSE -> tr(R.string.command_ex_paused)
            TransportAction.NEXT -> tr(R.string.command_ex_skipping)
            TransportAction.PREVIOUS -> tr(R.string.command_ex_going_back)
        }
        return Outcome(msg, speak = false, closeNow = true)
    }

    /** Hands the microphone to the song recognition app: the card closes at once so the app can listen. */
    /**
     * "What's playing?": the song this phone is playing, if it is; otherwise the song recognition app listens (music
     * from another device). At the Offline level, only this phone's own song.
     */
    private fun identifySong(): Outcome {
        playingHere()?.let { (title, artist) ->
            return Outcome(if (artist != null) tr(R.string.now_playing_by, title, artist) else tr(R.string.now_playing, title), kind = Kind.ANSWER)
        }
        if (prefs.privacy.offline) return Outcome(tr(R.string.now_playing_none), kind = Kind.FAILED)
        val pkg = apps.songIdPackage(prefs.songIdApp, prefs.privacy.noGoogle)
            ?: return Outcome(tr(R.string.song_id_no_app), kind = Kind.FAILED)
        val i = apps.songIdIntent(pkg) ?: return Outcome(tr(R.string.song_id_no_app), kind = Kind.FAILED)
        start(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return Outcome(tr(R.string.song_id_listening, apps.label(pkg) ?: pkg), speak = false, closeNow = true)
    }

    /**
     * Navigation, first checking (when there are "remind me at…" places, and lookups are allowed) whether one is
     * just off the route, to offer it as a stop.
     */
    private fun navigate(c: Command.Navigate): Outcome {
        val check = c.via == null && prefs.onlineLookups && has(android.Manifest.permission.ACCESS_FINE_LOCATION) &&
            PlaceWatch.stops(context).isNotEmpty()
        if (!check) return go(c)
        val dest = when (c.destination.lowercase()) {
            "home", "my house", "my home", "the house" -> prefs.homeAddress
            "work", "my work", "the office", "my office", "my job" -> prefs.workAddress
            else -> c.destination
        }
        if (dest.isEmpty()) return go(c)
        return background {
            // At most 8 seconds of checking: past that, navigation simply starts.
            val result = java.util.concurrent.atomic.AtomicReference<Outcome?>(null)
            val t = Thread { result.set(runCatching { stopOnTheWay(c, dest) { go(it) } }.getOrNull()) }.apply { start() }
            t.join(8_000)
            result.get() ?: go(c)
        }
    }

    private fun go(c: Command.Navigate): Outcome {
        val avoidNote = listOfNotNull(
            c.avoid?.let { tr(R.string.command_ex_what_to_avoid) }, c.via?.let { tr(R.string.command_ex_the_stop_in, c.via) },
        ).takeIf { it.isNotEmpty() }?.let { tr(R.string.command_ex_i_couldn_t_pass_on_add, it.joinToString(" or ")) } ?: ""
        val dest = when (c.destination.lowercase()) {
            "home", "my house", "my home", "the house" -> prefs.homeAddress.ifEmpty { "home" }
            "work", "my work", "the office", "my office", "my job" -> prefs.workAddress.ifEmpty { "work" }
            else -> c.destination
        }
        val chosen = prefs.mapsApp.ifEmpty { null }
        val enc = Uri.encode(dest)
        val useGoogle = (chosen == AppResolver.GOOGLE_MAPS || (chosen == null && !prefs.privacy.noGoogle)) && apps.isInstalled(AppResolver.GOOGLE_MAPS)
        // Vela Maps, chosen or (without Google) simply installed: it reads Google's links, so the travel mode and stop carry over.
        // A chosen Vela build (the store one or a side-by-side copy) gets Vela's links; otherwise the store one.
        val velaPkg = chosen?.takeIf { AppResolver.isVela(it) } ?: AppResolver.VELA
        val useVela = !useGoogle && (AppResolver.isVela(chosen) || (chosen == null && prefs.privacy.noGoogle)) && apps.isInstalled(velaPkg)
        val i = when {
            useVela && (c.mode == TravelMode.TRANSIT || c.via != null) -> {
                val mode = when (c.mode) { TravelMode.WALK -> "walking"; TravelMode.BIKE -> "bicycling"; TravelMode.TRANSIT -> "transit"; else -> "driving" }
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$enc&travelmode=$mode" +
                    (c.via?.let { "&waypoints=" + Uri.encode(it) } ?: ""))).setPackage(velaPkg)
            }
            useVela -> {
                val mode = when (c.mode) { TravelMode.WALK -> "w"; TravelMode.BIKE -> "b"; else -> "d" }
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc&mode=$mode")).setPackage(velaPkg)
            }
            useGoogle && c.mode == TravelMode.TRANSIT -> Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$enc&travelmode=transit")).setPackage(AppResolver.GOOGLE_MAPS)
            useGoogle && c.via != null -> {
                val mode = when (c.mode) { TravelMode.WALK -> "walking"; TravelMode.BIKE -> "bicycling"; else -> "driving" }
                val avoid = c.avoid?.let { a -> "&avoid=" + a.map { when (it) { 't' -> "tolls"; 'f' -> "ferries"; else -> "highways" } }.joinToString(",") } ?: ""
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$enc&waypoints=${Uri.encode(c.via)}&travelmode=$mode&dir_action=navigate$avoid"))
                    .setPackage(AppResolver.GOOGLE_MAPS)
            }
            useGoogle -> {
                val mode = when (c.mode) { TravelMode.WALK -> "w"; TravelMode.BIKE -> "b"; else -> "d" }
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc&mode=$mode" + (c.avoid?.let { "&avoid=$it" } ?: ""))).setPackage(AppResolver.GOOGLE_MAPS)
            }
            chosen == AppResolver.WAZE -> Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$enc&navigate=yes")).setPackage(AppResolver.WAZE)
            else -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")).apply { chosen?.let { setPackage(it) } }
        }
        val ok = handled(i)
        android.util.Log.i("Errand", "maps: chosen=${chosen ?: "-"} google=$useGoogle vela=$useVela${if (useVela) " ($velaPkg)" else ""} " +
            "stop=${c.via != null} opens=${if (ok) i.`package` ?: "any" else "web"}")
        if (ok) start(i)
        else {
            // No maps app at all: directions on the web.
            val mode = when (c.mode) { TravelMode.WALK -> "walking"; TravelMode.BIKE -> "bicycling"; TravelMode.TRANSIT -> "transit"; else -> "driving" }
            if (prefs.privacy.noGoogle) openUrl(webMapUrl(dest))
            else openUrl("https://www.google.com/maps/dir/?api=1&destination=$enc&travelmode=$mode")
        }
        val note = if ((dest == "home" && prefs.homeAddress.isEmpty()) || (dest == "work" && prefs.workAddress.isEmpty()))
            tr(R.string.command_ex_tip_save_your_address_in_commander, dest) else ""
        return Outcome(tr(R.string.command_ex_getting_directions_to, dest, note) + when {
            useGoogle -> ""
            // Vela takes the stop but not what to avoid (its route screen has the avoid switches).
            useVela -> c.avoid?.let { tr(R.string.command_ex_i_couldn_t_pass_on_add, tr(R.string.command_ex_what_to_avoid)) } ?: ""
            else -> avoidNote
        }, speak = false, closeNow = true)
    }

    companion object {
        val APP_STORES = setOf("com.android.vending", "org.fdroid.fdroid", "com.aurora.store", "com.machiav3lli.fdroid")
    }
}
