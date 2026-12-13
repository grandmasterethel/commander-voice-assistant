package app.errand

import android.Manifest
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

internal fun CommandExecutor.timeText(t: LocalDateTime): String =
    DateFormat.getTimeFormat(context).format(Date(t.millis()))

/** "today", "tomorrow", "on Friday", "on December 18". */
internal fun dayText(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (val diff = d.toEpochDay() - today.toEpochDay()) {
    0L -> "today"
    1L -> "tomorrow"
    in 2..6 -> "on " + d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    else -> "on " + d.format(DateTimeFormatter.ofPattern("MMMM d", Locale.getDefault()))
}

internal fun CommandExecutor.createEvent(c: Command.CreateEvent): Outcome {
    val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
    c.title?.let { i.putExtra(CalendarContract.Events.TITLE, it) }
    c.start?.let { s ->
        if (c.hasTime) {
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s.millis())
            i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, s.plusHours(1).millis())
        } else {
            i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s.toLocalDate().atStartOfDay().millis())
        }
    }
    start(preferring(prefs.calendarApp, i))
    return Outcome("Here's the event. Tap Save to add it.", speak = false, closeNow = true)
}

internal fun CommandExecutor.showCalendar(c: Command.ShowCalendar): Outcome {
    val at = (c.date ?: LocalDate.now()).atTime(9, 0).millis()
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").let { ContentUris.appendId(it, at) }.build()
    start(preferring(prefs.calendarApp, Intent(Intent.ACTION_VIEW, uri)))
    return Outcome("Here's your calendar.", speak = false, closeNow = true)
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
            out += Event(cur.getString(0)?.ifBlank { null } ?: "Untitled event", begin, allDay, cur.getString(3)?.ifBlank { null })
        }
    }
    return out.distinctBy { it.title to it.begin }
}

private val calendarPermission = listOf(Manifest.permission.READ_CALENDAR)

internal fun CommandExecutor.agenda(c: Command.Agenda): Outcome {
    if (!has(Manifest.permission.READ_CALENDAR)) return Outcome("I need calendar access to read your schedule.", permissions = calendarPermission)
    val list = events(c.date.atStartOfDay(), c.date.plusDays(1).atStartOfDay()).filter { it.allDay || it.begin.toLocalDate() == c.date }
    val day = dayText(c.date)
    if (list.isEmpty()) return Outcome("Nothing on your calendar ${day}.", kind = Kind.ANSWER)
    val items = list.take(5).map { if (it.allDay) "${it.title} (all day)" else "${it.title} at ${timeText(it.begin)}" }
    val joined = if (items.size == 1) items[0] else items.dropLast(1).joinToString(", ") + ", and " + items.last()
    val more = if (list.size > 5) " and ${list.size - 5} more" else ""
    return Outcome("${day.replaceFirstChar(Char::uppercase)} you have ${list.size} ${if (list.size == 1) "event" else "events"}: $joined$more.", kind = Kind.ANSWER)
}

internal fun CommandExecutor.nextEvent(c: Command.NextEvent): Outcome {
    if (!has(Manifest.permission.READ_CALENDAR)) return Outcome("I need calendar access to check your schedule.", permissions = calendarPermission)
    val now = LocalDateTime.now()
    val e = events(now, now.plusDays(60)).firstOrNull { !it.allDay && it.begin >= now.minusMinutes(5) }
        ?: return Outcome("You don't have anything coming up in the next two months.", kind = Kind.ANSWER)
    val whenText = "${dayText(e.begin.toLocalDate())} at ${timeText(e.begin)}"
    return if (c.askWhere) Outcome(e.location?.let { "${e.title} is at $it, $whenText." } ?: "${e.title} ($whenText) doesn't have a location.", kind = Kind.ANSWER)
    else Outcome("Your next event is ${e.title}, $whenText" + (e.location?.let { ", at $it" } ?: "") + ".", kind = Kind.ANSWER)
}

internal fun CommandExecutor.reminder(c: Command.Reminder): Outcome {
    val at = c.at ?: return Outcome("When should I remind you? For example, “remind me to ${c.text.lowercase()} at 5 pm”.", kind = Kind.FAILED)
    if (at <= LocalDateTime.now()) return Outcome("That time has already passed.", kind = Kind.FAILED)
    if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS))
        return Outcome("Allow notifications so I can remind you.", permissions = listOf(Manifest.permission.POST_NOTIFICATIONS))
    Reminders.schedule(context, c.text, at.millis())
    return Outcome("OK, I'll remind you ${dayText(at.toLocalDate())} at ${timeText(at)}: ${c.text}.")
}

internal fun CommandExecutor.note(c: Command.Note): Outcome {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, c.text)
    c.title?.let { i.putExtra(Intent.EXTRA_SUBJECT, it).putExtra(Intent.EXTRA_TITLE, it) }
    if (prefs.notesApp.isNotEmpty() && Intent(i).setPackage(prefs.notesApp).resolveActivity(context.packageManager) != null) {
        start(i.setPackage(prefs.notesApp))
    } else start(Intent.createChooser(i, "Save note with"))
    return Outcome(if (c.title != null && c.text.isEmpty()) "Starting your ${c.title} list." else "Here's your note.", speak = false, closeNow = true)
}

internal fun CommandExecutor.uriFor(s: String): Uri = Uri.parse(s)
