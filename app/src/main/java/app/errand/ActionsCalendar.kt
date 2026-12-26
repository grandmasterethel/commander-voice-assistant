package app.errand

import android.Manifest
import app.errand.command.lang.Language
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.text.format.DateFormat
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

internal fun CommandExecutor.timeText(t: LocalDateTime): String = Spoken.clock(t.hour, t.minute)

/** "today", "tomorrow", "on Friday", "on December 18". */
internal fun dayText(d: LocalDate, today: LocalDate = LocalDate.now()): String = Spoken.day(d, today)

/** A calendar Commander may add events to: id and name ("Personal (nextcloud)"). */
internal data class WritableCalendar(val id: Long, val name: String, val local: Boolean)

/** Calendars that accept new events, synced ones first. Needs READ_CALENDAR. */
internal fun writableCalendars(context: android.content.Context): List<WritableCalendar> = runCatching {
    val cols = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE)
    context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, cols,
        "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1",
        null, null)?.use { cur ->
        buildList {
            while (cur.moveToNext()) {
                val local = cur.getString(3) == CalendarContract.ACCOUNT_TYPE_LOCAL
                add(WritableCalendar(cur.getLong(0), "${cur.getString(1)} (${cur.getString(2)})", local))
            }
        }
    }.orEmpty().sortedBy { it.local }
}.getOrDefault(emptyList())

/** Adds the event straight to the chosen calendar after a spoken yes, for hands-free devices. */
private fun CommandExecutor.addEventDirectly(c: Command.CreateEvent): Outcome {
    if (!has(Manifest.permission.WRITE_CALENDAR) || !has(Manifest.permission.READ_CALENDAR))
        return Outcome(tr(R.string.calendar_to_add_events_i_need_calendar),
            permissions = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    val start = c.start ?: return Outcome(tr(R.string.calendar_when_is_it_try_add_dentist), kind = Kind.FAILED)
    val title = c.title?.takeIf { it.isNotBlank() }
        ?: return Outcome(tr(R.string.calendar_what_s_the_event), kind = Kind.ANSWER,
            ask = CommandExecutor.Ask.Dictate { t -> addEventDirectly(c.copy(title = t.replaceFirstChar { it.uppercase() })) })
    val cals = writableCalendars(context)
    val cal = cals.firstOrNull { it.id.toString() == prefs.eventCalendar } ?: cals.firstOrNull()
        ?: return Outcome(tr(R.string.calendar_there_s_no_calendar_to_add), kind = Kind.FAILED)
    val day = dayText(start.toLocalDate())
    val whenText = if (c.hasTime) tr(R.string.at_time, day, timeText(start)) else day
    return Outcome(tr(R.string.calendar_add, title, whenText), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
        onYes = {
            val v = android.content.ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, cal.id)
                put(CalendarContract.Events.TITLE, title)
                if (c.hasTime) {
                    put(CalendarContract.Events.DTSTART, start.millis())
                    put(CalendarContract.Events.DTEND, start.plusMinutes((c.minutes ?: 60).toLong()).millis())
                    put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
                } else {
                    // All-day events are stored at UTC midnight.
                    val utc = start.toLocalDate().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
                    put(CalendarContract.Events.DTSTART, utc)
                    put(CalendarContract.Events.DTEND, utc + 86_400_000L)
                    put(CalendarContract.Events.ALL_DAY, 1)
                    put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                }
            }
            if (runCatching { context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) }.getOrNull() != null)
                Outcome(tr(R.string.calendar_added, title, whenText))
            else Outcome(tr(R.string.calendar_sorry_i_couldn_t_add_it), kind = Kind.FAILED)
        },
        onNo = { Outcome(tr(R.string.calendar_ok_i_didn_t_add_it)) },
    ))
}

internal fun CommandExecutor.createEvent(c: Command.CreateEvent): Outcome {
    if (prefs.addEventsDirectly) return addEventDirectly(c)
    val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
    c.title?.let { i.putExtra(CalendarContract.Events.TITLE, it) }
    c.start?.let { s ->
        if (c.hasTime) {
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s.millis())
            i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, s.plusMinutes((c.minutes ?: 60).toLong()).millis())
        } else {
            i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s.toLocalDate().atStartOfDay().millis())
        }
    }
    start(preferring(prefs.calendarApp, i))
    return Outcome(tr(R.string.calendar_here_s_the_event_tap_save), speak = false, closeNow = true)
}

internal fun CommandExecutor.showCalendar(c: Command.ShowCalendar): Outcome {
    val at = (c.date ?: LocalDate.now()).atTime(9, 0).millis()
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").let { ContentUris.appendId(it, at) }.build()
    start(preferring(prefs.calendarApp, Intent(Intent.ACTION_VIEW, uri)))
    return Outcome(tr(R.string.calendar_here_s_your_calendar), speak = false, closeNow = true)
}

private data class Event(val title: String, val begin: LocalDateTime, val allDay: Boolean, val location: String?)

private fun CommandExecutor.events(from: LocalDateTime, to: LocalDateTime): List<Event> {
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let {
        ContentUris.appendId(it, from.millis()); ContentUris.appendId(it, to.millis()); it.build()
    }
    val out = mutableListOf<Event>()
    context.contentResolver.query(uri, arrayOf(
        CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
    ), null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cur ->
        while (cur.moveToNext()) {
            if (cur.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
            val allDay = cur.getInt(2) == 1
            val begin = if (allDay) LocalDate.ofEpochDay(cur.getLong(1) / 86_400_000L).atStartOfDay()
                else LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(cur.getLong(1)), ZoneId.systemDefault())
            out += Event(cur.getString(0)?.ifBlank { null } ?: tr(R.string.calendar_untitled_event), begin, allDay, cur.getString(3)?.ifBlank { null })
        }
    }
    return out.distinctBy { it.title to it.begin }
}

private val calendarPermission = listOf(Manifest.permission.READ_CALENDAR)

internal fun CommandExecutor.agenda(c: Command.Agenda): Outcome {
    if (!has(Manifest.permission.READ_CALENDAR)) return Outcome(tr(R.string.calendar_i_need_calendar_access_to_read), permissions = calendarPermission)
    val list = events(c.date.atStartOfDay(), c.date.plusDays(1).atStartOfDay()).filter { it.allDay || it.begin.toLocalDate() == c.date }
    val day = dayText(c.date)
    if (list.isEmpty()) return Outcome(tr(R.string.calendar_nothing_on_your_calendar, day), kind = Kind.ANSWER)
    val items = list.take(5).map { if (it.allDay) tr(R.string.calendar_all_day, it.title) else tr(R.string.at_time, it.title, timeText(it.begin)) }
    val joined = Spoken.list(items)
    val more = if (list.size > 5) tr(R.string.and_n_more, list.size - 5) else ""
    val count = Lang.context().resources.getQuantityString(R.plurals.events, list.size, list.size)
    return Outcome(tr(R.string.calendar_you_have, day.replaceFirstChar(Char::uppercase), count, joined, more), kind = Kind.ANSWER)
}

internal fun CommandExecutor.nextEvent(c: Command.NextEvent): Outcome {
    if (!has(Manifest.permission.READ_CALENDAR)) return Outcome(tr(R.string.calendar_i_need_calendar_access_to_check), permissions = calendarPermission)
    val now = LocalDateTime.now()
    val e = events(now, now.plusDays(60)).firstOrNull { !it.allDay && it.begin >= now.minusMinutes(5) &&
        (c.with == null || Fuzzy.score(c.with, it.title) >= 0.75 || it.title.contains(c.with, ignoreCase = true)) }
        ?: return Outcome(if (c.with != null) tr(R.string.calendar_i_couldn_t_find_anything_with, c.with) else tr(R.string.calendar_you_don_t_have_anything_coming), kind = Kind.ANSWER)
    val whenText = tr(R.string.at_time, dayText(e.begin.toLocalDate()), timeText(e.begin))
    return if (c.askWhere) Outcome(e.location?.let { tr(R.string.event_is_at, e.title, it, whenText) } ?: tr(R.string.event_no_location, e.title, whenText), kind = Kind.ANSWER)
    else Outcome(tr(R.string.calendar_your_next_event_is, e.title, whenText) + (e.location?.let { tr(R.string.event_at_place, it) } ?: "") + ".", kind = Kind.ANSWER)
}

/** Re-reads "remind me …" built from a follow-up answer, so it gets the same handling as one sentence. */
private fun remindMe() = Language.forCode(Lang.code)?.remindMe ?: "remind me"

private fun CommandExecutor.reminderFrom(sentence: String, onFail: () -> Outcome): Outcome =
    when (val c = app.errand.command.CommandParser(language = app.errand.command.lang.Language.forCode(Lang.code)).parse(sentence)) {
        is Command.Reminder -> if (c.text.isEmpty()) onFail() else execute(c)
        is Command.PlaceReminder, is Command.NearReminder, is Command.AddressReminder, is Command.ApproachReminder -> execute(c)
        else -> onFail()
    }

internal fun CommandExecutor.reminder(c: Command.Reminder): Outcome {
    // "Set a reminder": ask what for, then treat the answer as if it followed "remind me".
    if (c.text.isEmpty()) return Outcome(tr(R.string.calendar_what_should_i_remind_you_about), kind = Kind.ANSWER,
        ask = CommandExecutor.Ask.Dictate { t ->
            reminderFrom("${remindMe()} ${t.trim()}") { Outcome(tr(R.string.calendar_sorry_i_didn_t_catch_that), kind = Kind.FAILED) }
        })
    // No time yet: ask when.
    val at = c.at ?: return Outcome(tr(R.string.calendar_when_should_i_remind_you), kind = Kind.ANSWER,
        ask = CommandExecutor.Ask.Dictate { t ->
            reminderFrom(Language.forCode(Lang.code)?.let { "${it.remindMe} ${c.text.lowercase()} ${t.trim()}" } ?: "remind me to ${c.text.lowercase()} ${t.trim()}") {
                Outcome(tr(R.string.calendar_sorry_i_didn_t_catch_when, c.text.lowercase()), kind = Kind.FAILED)
            }
        })
    if (at <= LocalDateTime.now()) return Outcome(tr(R.string.calendar_that_time_has_already_passed), kind = Kind.FAILED)
    if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS))
        return Outcome(tr(R.string.calendar_allow_notifications_so_i_can_remind), permissions = listOf(Manifest.permission.POST_NOTIFICATIONS))
    Reminders.schedule(context, c.text, at.millis())
    if (c.repeat != null) return Outcome(tr(R.string.calendar_i_can_t_repeat_reminders_yet, dayText(at.toLocalDate()), timeText(at), c.text))
    return Outcome(tr(R.string.calendar_ok_i_ll_remind_you_at, dayText(at.toLocalDate()), timeText(at), c.text))
}

internal fun CommandExecutor.note(c: Command.Note): Outcome {
    // Lists and notes on the user's Nextcloud or in Tasks.org, added without opening an app.
    val account = prefs.ncAccount
    val target = account?.let { NextcloudLists.target(c.title, c.text, prefs.shoppingList, prefs.todoList, prefs.ncFeatures, prefs.notesApp == Prefs.NC_NOTES) }
    fun withoutTasks() = if (account != null && target != null) toNextcloud(account, target, if (target is NextcloudLists.Target.Task) c else dateInText(c)) else noteInApp(dateInText(c))
    if (c.title != null && c.text.isNotBlank())
        addTask(c, c.title, elsewhere = target != null && target !is NextcloudLists.Target.NoteItem) { withoutTasks() }?.let { return it }
    return if (target != null) background { withoutTasks() } else noteInApp(dateInText(c))
}

private fun CommandExecutor.noteInApp(c: Command.Note): Outcome {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, c.text)
    c.title?.let { i.putExtra(Intent.EXTRA_SUBJECT, it).putExtra(Intent.EXTRA_TITLE, it) }
    if (prefs.notesApp.isNotEmpty() && Intent(i).setPackage(prefs.notesApp).resolveActivity(context.packageManager) != null) {
        start(i.setPackage(prefs.notesApp))
    } else start(Intent.createChooser(i, tr(R.string.calendar_save_note_with)))
    return Outcome(if (c.title != null && c.text.isEmpty()) tr(R.string.calendar_starting_your_list, c.title) else tr(R.string.calendar_here_s_your_note), speak = false, closeNow = true)
}

/** Blocking: runs in [CommandExecutor.background]. */
private fun CommandExecutor.toNextcloud(a: Nextcloud.Account, t: NextcloudLists.Target, c: Command.Note): CommandExecutor.Outcome {
    val listName = when (t) {
        is NextcloudLists.Target.Shopping -> t.name; is NextcloudLists.Target.Pantry -> t.name; is NextcloudLists.Target.Task -> t.name; else -> ""
    }
        .ifEmpty { c.title.orEmpty() }
    return try {
        when (t) {
            is NextcloudLists.Target.Shopping ->
                if (Nextcloud.addShopping(a, t.id, c.text) == Nextcloud.Added.ALREADY) CommandExecutor.Outcome(tr(R.string.nc_already_on, c.text, listName))
                else CommandExecutor.Outcome(tr(R.string.nc_added_to, c.text, listName))
            is NextcloudLists.Target.Pantry -> when (NextcloudItems.addPantry(a, t.id, c.text)) {
                NextcloudItems.PantryAdd.ALREADY -> CommandExecutor.Outcome(tr(R.string.nc_already_on, c.text, listName))
                NextcloudItems.PantryAdd.BACK -> CommandExecutor.Outcome(tr(R.string.nc_back_on, c.text, listName))
                NextcloudItems.PantryAdd.ADDED -> CommandExecutor.Outcome(tr(R.string.nc_added_to, c.text, listName))
            }
            is NextcloudLists.Target.Task -> { Nextcloud.addTask(a, t.href, c.text, c.due, c.dueHasTime); added(c, listName) }
            is NextcloudLists.Target.NoteItem -> { Nextcloud.appendToNote(a, t.title, c.text); CommandExecutor.Outcome(tr(R.string.nc_added_to, c.text, t.title)) }
            is NextcloudLists.Target.NewNote -> {
                Nextcloud.addNote(a, t.title, c.text)
                CommandExecutor.Outcome(if (t.title.isNotEmpty() && c.text.isEmpty()) tr(R.string.calendar_starting_your_list, t.title) else tr(R.string.nc_note_saved))
            }
        }
    } catch (e: Nextcloud.Refused) {
        CommandExecutor.Outcome(tr(R.string.nc_refused), kind = Kind.FAILED)
    } catch (e: Exception) {
        android.util.Log.w("Errand", "Nextcloud: $e")
        CommandExecutor.Outcome(tr(R.string.nc_unreachable), kind = Kind.FAILED)
    }
}

internal fun CommandExecutor.uriFor(s: String): Uri = Uri.parse(s)
