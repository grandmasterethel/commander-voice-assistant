package app.errand

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.NotificationKind
import app.errand.command.TravelMode
import app.errand.command.Units
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

// ---------- Conversions ----------

internal fun CommandExecutor.convert(c: Command.Convert): Outcome {
    val from = Units.unit(c.from) ?: return Outcome("I don't know that unit.", kind = Kind.FAILED)
    val to = Units.unit(c.to) ?: return Outcome("I don't know that unit.", kind = Kind.FAILED)
    val v = Units.convert(c.amount, from, to) ?: return Outcome("I can't convert ${from.plural} to ${to.plural}.", kind = Kind.FAILED)
    return Outcome("${Units.describe(c.amount, from)} is ${Units.describe(v, to)}.", kind = Kind.ANSWER)
}

internal fun CommandExecutor.convertCurrency(c: Command.ConvertCurrency): Outcome {
    if (prefs.privacy.offline) return Outcome("Exchange rates need the internet, and Commander is in offline mode.", kind = Kind.FAILED)
    val amount = c.amount.toBigDecimal().stripTrailingZeros().toPlainString()
    if (!prefs.onlineLookups) return webSearch("$amount ${c.from} to ${c.to}")
    return background {
        val body = Net.get("https://api.frankfurter.dev/v1/latest?amount=$amount&from=${c.from}&to=${c.to}")
            ?: return@background Outcome("I couldn't get exchange rates right now.", kind = Kind.FAILED)
        val v = JSONObject(body).getJSONObject("rates").getDouble(c.to)
        Outcome("${Units.money(c.amount, c.from)} is about ${Units.money(v, c.to)}.", kind = Kind.ANSWER)
    }
}

// ---------- Chance ----------

internal fun flipCoin() = Outcome(if (Random.nextBoolean()) "Heads." else "Tails.", kind = Kind.ANSWER)

private fun article(n: Int) = if (n == 8 || n == 11 || n == 18 || n.toString().startsWith("8")) "an" else "a"

internal fun rollDice(c: Command.RollDice): Outcome {
    val rolls = List(c.count) { Random.nextInt(1, c.sides + 1) }
    val msg = if (rolls.size == 1) "You rolled ${article(rolls[0])} ${rolls[0]}."
    else "You rolled ${rolls.dropLast(1).joinToString(", ")} and ${rolls.last()}. That's ${rolls.sum()} in total."
    return Outcome(msg, kind = Kind.ANSWER)
}

internal fun randomNumber(c: Command.RandomNumber) = Outcome("${Random.nextInt(c.min, c.max + 1)}.", kind = Kind.ANSWER)

// ---------- Reading notifications ----------

/** [reply]: the notification's own reply button, if it has one; [replyTo] is who a reply goes to. */
private class Item(val app: String, val who: String?, val text: String, val time: Long,
    val reply: Notification.Action? = null, val replyTo: String? = null)

internal fun CommandExecutor.readNotifications(c: Command.ReadNotifications): Outcome {
    val listener = MediaListener.instance
    if (listener == null) {
        if (!MediaListener.enabled(context)) {
            runCatching { start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            return Outcome("To read your notifications, allow notification access for Commander, then ask again.", closeNow = true, kind = Kind.FAILED)
        }
        runCatching { NotificationListenerService.requestRebind(MediaListener.component(context)) }
        return Outcome("I'm still connecting to your notifications. Ask again in a moment.", kind = Kind.FAILED)
    }
    val all = runCatching { listener.activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
    val emailPkgs = apps.emailApps().map { it.pkg }.toSet()
    val skip = setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_CALL, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_SYSTEM)
    val groupsWithChildren = all.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.map { it.groupKey }.toSet()

    fun isMessage(s: StatusBarNotification) = s.notification.category == Notification.CATEGORY_MESSAGE ||
        s.notification.extras.containsKey(Notification.EXTRA_MESSAGES)
    fun isEmail(s: StatusBarNotification) = s.notification.category == Notification.CATEGORY_EMAIL || s.packageName in emailPkgs

    val wanted = all.filter { s ->
        val n = s.notification
        s.packageName != context.packageName &&
            n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) == 0 &&
            n.category !in skip &&
            !(n.flags and Notification.FLAG_GROUP_SUMMARY != 0 && s.groupKey in groupsWithChildren) &&
            when (c.kind) {
                NotificationKind.ALL -> true
                NotificationKind.MESSAGES -> isMessage(s)
                NotificationKind.EMAILS -> isEmail(s)
            }
    }

    val items = wanted.flatMap { s -> itemsOf(s) }
        .filter { i -> c.app == null || Fuzzy.score(c.app, i.app) >= 0.75 }
        // "from Home Assistant" can mean the app as much as a person.
        .filter { i -> c.from == null || (i.who != null && Fuzzy.score(c.from, i.who) >= 0.7) || Fuzzy.score(c.from, i.app) >= 0.75 }
        .sortedByDescending { it.time }

    val noun = when (c.kind) { NotificationKind.ALL -> "notification"; NotificationKind.MESSAGES -> "message"; NotificationKind.EMAILS -> "email" }
    fun title(t: String) = t.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    val scope = listOfNotNull(
        c.from?.let { f -> " from " + (items.firstOrNull()?.who?.substringBefore(" in ") ?: title(f)) },
        c.app?.let { a -> " on " + (items.firstOrNull()?.app ?: apps.installedLabel(a) ?: title(a)) },
    ).joinToString("")
    if (items.isEmpty()) return Outcome("You don't have any new ${noun}s$scope.", kind = Kind.ANSWER)


    val shown = items.take(6)
    val head = if (items.size == 1) "One $noun$scope." else "${items.size} ${noun}s$scope." +
        if (items.size > shown.size) " Here are the latest ${shown.size}." else ""
    return readOut(head, shown)
}

/** Read [shown] (newest first) aloud after [head], then offer to reply to the newest message that can take one. */
/**
 * Reads [shown] out. [quick] (announced messages): "Sam says: … Wanna reply?" without the app's name, and a reply
 * keeps the conversation going ([key] is its notification, see [Announcer.engaged]).
 */
private fun CommandExecutor.readOut(head: String, shown: List<Item>, quick: Boolean = false, key: String? = null): Outcome {
    fun line(i: Item): String {
        val text = i.text.replace(Regex("\\s+"), " ").trim().let { if (it.length > 180) it.take(177).trimEnd() + "…" else it }
        val end = if (text.endsWith('.') || text.endsWith('!') || text.endsWith('?') || text.endsWith('…')) "" else "."
        val who = if (quick) i.who ?: i.replyTo else i.who
        return if (who == null) "$text$end" else if (quick) "$who says: $text$end" else "$who says, $text$end"
    }
    // Grouped by app, so the app's name is said once: "Signal: Sam says … Alex says …". Oldest first in quick mode.
    val body = if (quick) shown.sortedBy { it.time }.joinToString(" ") { line(it) }
        else shown.groupBy { it.app }.entries.joinToString(" ") { (app, group) -> "$app: " + group.joinToString(" ") { line(it) } }
    // Offer to reply to the newest message whose notification has a reply button.
    val target = shown.firstOrNull { it.reply != null && it.replyTo != null }
        ?: return Outcome("$head $body".trim(), kind = Kind.ANSWER)
    val conversations = shown.mapNotNull { it.replyTo }.distinct().size
    val question = when {
        conversations > 1 -> "Do you wish to reply to ${target.replyTo}?"
        quick -> "Wanna reply?"
        else -> "Do you wish to reply?"
    }
    return Outcome("$head $body $question".trim(), kind = Kind.ANSWER, ask = replyFlow(target, key))
}

/**
 * A message just arrived while connected to a chosen Bluetooth device (see [Announcer]):
 * "Signal message from Sam. Read it?" → yes → "Sam says: … Wanna reply?" … Once you've listened, Sam's next messages
 * (for [Announcer.CHAT_MS]) skip the question. Two "no"s in a row offer to mute Sam for [Announcer.SNOOZE_MS].
 * [since]: only messages newer than this are read.
 */
internal fun CommandExecutor.announceMessage(key: String, since: Long): Outcome {
    val gone = Outcome("", speak = false, closeNow = true)
    val s = runCatching { MediaListener.instance?.activeNotifications?.firstOrNull { it.key == key } }.getOrNull() ?: return gone
    if (s.packageName in HomeAssistant.APP_PACKAGES) return Announcer.alertText(s.notification)?.let { Outcome(it, kind = Kind.ANSWER) } ?: gone
    val items = itemsOf(s).filter { it.time > since }.ifEmpty { itemsOf(s).takeLast(1) }.sortedByDescending { it.time }
    val newest = items.firstOrNull() ?: return gone
    if (Announcer.chatting(key)) { Announcer.engaged(key); return readOut("", items, quick = true, key = key) }
    val from = newest.replyTo ?: newest.who ?: newest.app
    val what = if (items.size == 1) "${newest.app} message" else "${items.size} ${newest.app} messages"
    return Outcome("$what from $from. Read ${if (items.size == 1) "it" else "them"}?", kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
        onYes = { Announcer.engaged(key); readOut("", items, quick = true, key = key) },
        onNo = {
            if (Announcer.declined(key) < 2) Outcome("OK.")
            else Outcome("OK. Shall I mute $from for ${Announcer.SNOOZE_MS / 60_000} minutes?", kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = {
                    val until = System.currentTimeMillis() + Announcer.SNOOZE_MS
                    Announcer.snooze(key, until)
                    Outcome("OK, I won't announce messages from $from until ${android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(until))}.")
                },
                onNo = { Announcer.forgetDeclines(key); Outcome("OK.") },
            ))
        },
    ))
}

/** "Do you wish to reply?" → yes → "What's the message?" → the message → "I got '…'. Would you like me to send it?" → yes → sent. */
private fun CommandExecutor.replyFlow(target: Item, key: String? = null): CommandExecutor.Ask = CommandExecutor.Ask.YesNo(
    onYes = {
        Outcome("What's the message?", kind = Kind.ANSWER, ask = CommandExecutor.Ask.Dictate { text ->
            Outcome("I got \u201c$text\u201d. Would you like me to send it?", kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = { sendReply(target, text).also { if (key != null && it.kind != Kind.FAILED) Announcer.engaged(key) } },
                onNo = { Outcome("OK, I won't send it.") },
            ))
        })
    },
    onNo = { Outcome("OK.") },
)

/**
 * Sends [text] by replying to [pkg]'s notification from [name] (a one-to-one conversation, not a group), or null if
 * there's no such notification with a reply button. Used to send Signal and WhatsApp messages.
 */
internal fun CommandExecutor.replyByNotification(pkg: String, name: String, text: String): Outcome? {
    val listener = MediaListener.instance ?: return null
    val items = runCatching { listener.activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
        .filter { it.packageName == pkg }.flatMap { itemsOf(it) }.filter { it.reply != null && it.replyTo != null }
    val target = items.maxByOrNull { Fuzzy.score(name, it.replyTo!!) }?.takeIf { Fuzzy.score(name, it.replyTo!!) >= 0.85 } ?: return null
    return sendReply(target, text).takeIf { it.kind != Kind.FAILED }?.let { Outcome("Sent to $name.") }
}

/** Reply through the messaging app's own notification reply button, as Android Auto and watches do. */
private fun CommandExecutor.sendReply(target: Item, text: String): Outcome {
    val action = target.reply ?: return Outcome("I can't reply to that message.", kind = Kind.FAILED)
    val inputs = action.remoteInputs?.filter { it.allowFreeFormInput }.orEmpty()
    if (inputs.isEmpty()) return Outcome("I can't reply to that message.", kind = Kind.FAILED)
    val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
    val fill = Intent()
    RemoteInput.addResultsToIntent(inputs.toTypedArray(), fill, results)
    RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
    return try {
        action.actionIntent.send(context, 0, fill)
        android.util.Log.i("Errand", "reply sent via ${action.actionIntent.creatorPackage}")
        Outcome("Sent.")
    } catch (e: PendingIntent.CanceledException) {
        Outcome("That message is gone, so I couldn't reply to it.", kind = Kind.FAILED)
    }
}

private fun replyAction(n: Notification): Notification.Action? {
    fun ok(a: Notification.Action) = a.remoteInputs?.any { it.allowFreeFormInput } == true
    val all = n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions
    return all.firstOrNull { ok(it) && it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: all.firstOrNull(::ok)
}

private fun CommandExecutor.itemsOf(s: StatusBarNotification): List<Item> {
    val n = s.notification
    val x = n.extras
    val app = apps.label(s.packageName) ?: "Another app" // apps without an icon are hidden from Commander
    val reply = replyAction(n)
    x.getParcelableArray(Notification.EXTRA_MESSAGES)?.let { arr ->
        // A message with no sender is one you sent (e.g. an earlier reply); don't read those back.
        val msgs = Notification.MessagingStyle.Message.getMessagesFromBundleArray(arr).filter { it.senderPerson != null }
        if (msgs.isNotEmpty()) {
            val convo = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            return msgs.takeLast(3).map { m ->
                val who = m.senderPerson?.name?.toString() ?: x.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                Item(app, listOfNotNull(who, convo?.takeIf { it != who }?.let { "in $it" }).joinToString(" ").ifEmpty { null },
                    m.text?.toString().orEmpty(), m.timestamp, reply, convo ?: who)
            }.filter { it.text.isNotBlank() }
        }
    }
    val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
    val text = (x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()
    if (title.isNullOrEmpty() && text.isNullOrEmpty()) return emptyList()
    return listOf(
        if (n.category == Notification.CATEGORY_MESSAGE) Item(app, title, text.orEmpty(), s.postTime, reply, title)
        else if (n.category == Notification.CATEGORY_EMAIL) Item(app, title, text.orEmpty(), s.postTime)
        else Item(app, null, listOfNotNull(title, text).joinToString(". "), s.postTime),
    )
}

// ---------- Travel time ----------

private val milesCountries = setOf("US", "GB", "LR", "MM")

private fun durationText(seconds: Double): String {
    val mins = (seconds / 60).roundToInt().coerceAtLeast(1)
    if (mins < 60) return "$mins minute${if (mins == 1) "" else "s"}"
    val h = mins / 60; val m = mins % 60
    return "$h hour${if (h == 1) "" else "s"}" + if (m > 0) " $m minute${if (m == 1) "" else "s"}" else ""
}

private fun distanceText(metres: Double): String {
    val miles = Locale.getDefault().country in milesCountries
    val v = if (miles) metres / 1609.344 else metres / 1000
    val n = if (v < 10) String.format(Locale.US, "%.1f", v).removeSuffix(".0") else v.roundToInt().toString()
    return "$n ${if (miles) (if (n == "1") "mile" else "miles") else (if (n == "1") "kilometre" else "kilometres")}"
}

private fun savedKey(dest: String) = when (dest.lowercase().removePrefix("my ").trim()) {
    "home", "house", "my place", "the house" -> "home"
    "work", "office", "the office", "job" -> "work"
    else -> null
}

internal fun CommandExecutor.travelTime(c: Command.TravelTime): Outcome {
    if (!prefs.onlineLookups || c.mode == TravelMode.TRANSIT) return routeOverview(c.destination)
    if (!has(Manifest.permission.ACCESS_COARSE_LOCATION))
        return Outcome("To work out the journey from here I need your location.", permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION))
    return background {
        val from = Places.current(context) ?: return@background Outcome("I couldn't tell where you are right now.", kind = Kind.FAILED)
        val key = savedKey(c.destination)
        val nearest = Regex("^(?:the |a )?(?:nearest|closest|local|nearby) (.+)$|^(?:the |a )?(.+?) (?:near me|nearby|near here)$", RegexOption.IGNORE_CASE)
            .find(c.destination)?.groupValues?.drop(1)?.first { it.isNotEmpty() }
        val to = if (key != null) Places.saved(context, key, allowLookup = true)
            ?: return@background Outcome("I don't know where $key is yet. Add your $key address in Commander's settings.", kind = Kind.FAILED)
        else {
            (if (nearest != null) Places.nearest(nearest, from) else Places.geocode(c.destination, from))
                ?: return@background Outcome("I couldn't find ${c.destination}.", kind = Kind.FAILED)
        }
        val name = when {
            key == "home" -> "get home"
            key == "work" -> "get to work"
            nearest != null -> "the nearest $nearest" + (to.name?.let { ", $it," } ?: "")
            else -> "get to " + (to.name ?: c.destination)
        }
        val profile = when (c.mode) { TravelMode.WALK -> "foot"; TravelMode.BIKE -> "bike"; else -> "car" }
        val r = Places.route(from, to, profile)
            ?: return@background Outcome("I couldn't find a route to ${to.name ?: c.destination}.", kind = Kind.FAILED)
        if (r.metres < 150) return@background Outcome("You're already there.", kind = Kind.ANSWER)
        val how = when (c.mode) { TravelMode.WALK -> "on foot"; TravelMode.BIKE -> "by bike"; else -> "by car" }
        val traffic = if (c.mode == TravelMode.DRIVE || c.mode == TravelMode.TRANSIT) " That doesn't include traffic." else ""
        Outcome("It's about ${durationText(r.seconds)} to $name $how, ${distanceText(r.metres)}.$traffic", kind = Kind.ANSWER)
    }
}

// ---------- Place reminders ----------

/** Precise, all-the-time location and notifications, which every place reminder needs; null when all are granted. */
private fun CommandExecutor.placePermissions(): Outcome? = when {
    !has(Manifest.permission.ACCESS_FINE_LOCATION) -> Outcome("To remind you at a place I need your precise location.",
        permissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> Outcome("Choose “Allow all the time” so I can notice when you get there.",
        permissions = listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    !has(Manifest.permission.POST_NOTIFICATIONS) -> Outcome("Allow notifications so I can remind you.", permissions = listOf(Manifest.permission.POST_NOTIFICATIONS))
    else -> null
}

/** "Remind me to buy eggs when I go to the supermarket": every time, until Done is tapped. */
internal fun CommandExecutor.nearReminder(c: Command.NearReminder): Outcome {
    placePermissions()?.let { return it }
    if (!prefs.onlineLookups) return Outcome("To find places I need online lookups, which are off at this privacy level.", kind = Kind.FAILED)
    return background {
        val here = Places.current(context, maxAgeMs = 5 * 60_000L) ?: return@background Outcome("I couldn't tell where you are right now.", kind = Kind.FAILED)
        val found = PlaceWatch.find(c.place, here) ?: return@background Outcome("I couldn't find ${c.place} near here.", kind = Kind.FAILED)
        PlaceWatch.addNear(context, c.text, found, here)
        val where = if (found.mode == "point") found.label else "${found.label} (${found.points.size} nearby)"
        Outcome("OK, I'll remind you every time you're at $where: ${c.text}. Tap Done on the reminder to stop it.")
    }
}

/** "Remind me to start dinner when I'm an hour from home": each trip, until Done is tapped. */
internal fun CommandExecutor.approachReminder(c: Command.ApproachReminder): Outcome {
    placePermissions()?.let { return it }
    return background {
        val target = when (c.place) {
            "home", "work" -> Places.saved(context, c.place, allowLookup = prefs.onlineLookups)
                ?: return@background Outcome("I don't know where ${c.place} is yet. In Commander's settings, set your ${c.place} location.", kind = Kind.FAILED)
            else -> if (!prefs.onlineLookups) return@background Outcome("To find ${c.place} I need online lookups, which are off at this privacy level.", kind = Kind.FAILED)
                else Places.geocode(c.place, Places.current(context)) ?: return@background Outcome("I couldn't find ${c.place}.", kind = Kind.FAILED)
        }
        val here = Places.current(context, maxAgeMs = 5 * 60_000L)
        val already = here != null && PlaceWatch.travelSeconds(context, here, target) <= c.seconds
        PlaceWatch.addApproach(context, c.text, c.place, target, c.seconds, near = already)
        val span = app.errand.command.Durations.describe(c.seconds)
        Outcome(if (already) "You're already within $span of ${c.place}, so I'll remind you next time you're on your way back: ${c.text}."
            else "OK, I'll remind you when you're about $span from ${c.place}: ${c.text}. It repeats each trip until you tap Done.")
    }
}

internal fun CommandExecutor.placeReminder(c: Command.PlaceReminder): Outcome {
    placePermissions()?.let { return it }
    return background {
        val here = Places.current(context, maxAgeMs = 2 * 60_000L)
        val spot = if (c.place == "here") here ?: return@background Outcome("I couldn't tell where you are right now.", kind = Kind.FAILED)
        else Places.saved(context, c.place, allowLookup = prefs.onlineLookups)
            ?: return@background Outcome("I don't know where ${c.place} is yet. In Commander's settings, set your ${c.place} location.", kind = Kind.FAILED)
        val inside = here != null && Places.distance(here, spot) < 200
        Reminders.schedulePlace(context, c.text, c.place, spot.lat, spot.lon, c.leaving, inside)
        val whenText = when (c.place) {
            "home" -> if (c.leaving) "leave home" else "get home"
            "work" -> if (c.leaving) "leave work" else "get to work"
            else -> if (c.leaving) "leave here" else "get back here"
        }
        Outcome("OK, I'll remind you when you $whenText: ${c.text}.")
    }
}
