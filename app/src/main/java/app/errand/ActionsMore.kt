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
    val from = Units.unit(c.from) ?: return Outcome(tr(R.string.more_i_don_t_know_that_unit), kind = Kind.FAILED)
    val to = Units.unit(c.to) ?: return Outcome(tr(R.string.more_i_don_t_know_that_unit), kind = Kind.FAILED)
    val v = Units.convert(c.amount, from, to) ?: return Outcome(tr(R.string.more_cant_convert, Units.plural(from, Lang.code), Units.plural(to, Lang.code)), kind = Kind.FAILED)
    return Outcome(tr(R.string.more_converted, Units.describe(c.amount, from, Lang.code), Units.describe(v, to, Lang.code)), kind = Kind.ANSWER)
}

internal fun CommandExecutor.convertCurrency(c: Command.ConvertCurrency): Outcome {
    if (prefs.privacy.offline) return Outcome(tr(R.string.more_exchange_rates_need_the_internet_and), kind = Kind.FAILED)
    val amount = c.amount.toBigDecimal().stripTrailingZeros().toPlainString()
    if (!prefs.onlineLookups) return webSearch("$amount ${c.from} to ${c.to}")
    return background {
        val body = Net.get("https://api.frankfurter.dev/v1/latest?amount=$amount&from=${c.from}&to=${c.to}")
            ?: return@background Outcome(tr(R.string.more_i_couldn_t_get_exchange_rates), kind = Kind.FAILED)
        val v = JSONObject(body).getJSONObject("rates").getDouble(c.to)
        Outcome(tr(R.string.more_money, Units.money(c.amount, c.from), Units.money(v, c.to)), kind = Kind.ANSWER)
    }
}

// ---------- Chance ----------

internal fun flipCoin() = Outcome(if (Random.nextBoolean()) tr(R.string.more_heads) else tr(R.string.more_tails), kind = Kind.ANSWER)

private fun article(n: Int) = if (n == 8 || n == 11 || n == 18 || n.toString().startsWith("8")) "an" else "a"

internal fun rollDice(c: Command.RollDice): Outcome {
    val rolls = List(c.count) { Random.nextInt(1, c.sides + 1) }
    val msg = if (rolls.size == 1) tr(R.string.more_you_rolled, article(rolls[0]), rolls[0])
    else tr(R.string.more_you_rolled_and_that_s_in, rolls.dropLast(1).joinToString(", "), rolls.last(), rolls.sum())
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
            return Outcome(tr(R.string.more_to_read_your_notifications_allow_notification), closeNow = true, kind = Kind.FAILED)
        }
        runCatching { NotificationListenerService.requestRebind(MediaListener.component(context)) }
        return Outcome(tr(R.string.more_i_m_still_connecting_to_your), kind = Kind.FAILED)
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

    val (none, one, many) = when (c.kind) {
        NotificationKind.ALL -> Triple(R.string.notif_none_all, R.string.notif_one_all, R.plurals.notif_many_all)
        NotificationKind.MESSAGES -> Triple(R.string.notif_none_messages, R.string.notif_one_messages, R.plurals.notif_many_messages)
        NotificationKind.EMAILS -> Triple(R.string.notif_none_emails, R.string.notif_one_emails, R.plurals.notif_many_emails)
    }
    fun title(t: String) = t.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    val scope = listOfNotNull(
        c.from?.let { f -> tr(R.string.scope_from, items.firstOrNull()?.who?.substringBefore(" " + tr(R.string.in_conversation, "").trim()) ?: title(f)) },
        c.app?.let { a -> tr(R.string.scope_on, items.firstOrNull()?.app ?: apps.installedLabel(a) ?: title(a)) },
    ).joinToString("")
    if (items.isEmpty()) return Outcome(tr(none, scope), kind = Kind.ANSWER)


    val shown = items.take(6)
    val head = if (items.size == 1) tr(one, scope) else Lang.context().resources.getQuantityString(many, items.size, items.size, scope) +
        if (items.size > shown.size) tr(R.string.more_here_are_the_latest, shown.size) else ""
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
        return if (who == null) "$text$end" else tr(if (quick) R.string.says_quick else R.string.says, who, "$text$end")
    }
    // Grouped by app, so the app's name is said once: "Signal: Sam says … Alex says …". Oldest first in quick mode.
    val body = if (quick) shown.sortedBy { it.time }.joinToString(" ") { line(it) }
        else shown.groupBy { it.app }.entries.joinToString(" ") { (app, group) -> "$app: " + group.joinToString(" ") { line(it) } }
    // Offer to reply to the newest message whose notification has a reply button.
    val target = shown.firstOrNull { it.reply != null && it.replyTo != null }
        ?: return Outcome("$head $body".trim(), kind = Kind.ANSWER)
    val conversations = shown.mapNotNull { it.replyTo }.distinct().size
    val question = when {
        conversations > 1 -> tr(R.string.more_do_you_wish_to_reply_to, target.replyTo)
        quick -> tr(R.string.more_wanna_reply)
        else -> tr(R.string.more_do_you_wish_to_reply)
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
    return Outcome(Lang.context().resources.getQuantityString(R.plurals.announce_messages, items.size, items.size, newest.app, from), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
        onYes = { Announcer.engaged(key); readOut("", items, quick = true, key = key) },
        onNo = {
            if (Announcer.declined(key) < 2) Outcome(tr(R.string.ok))
            else Outcome(tr(R.string.more_ok_shall_i_mute_for_minutes, from, Announcer.SNOOZE_MS / 60_000), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = {
                    val until = System.currentTimeMillis() + Announcer.SNOOZE_MS
                    Announcer.snooze(key, until)
                    Outcome(tr(R.string.more_ok_i_won_t_announce_messages, from, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(until))))
                },
                onNo = { Announcer.forgetDeclines(key); Outcome(tr(R.string.ok)) },
            ))
        },
    ))
}

/** "Do you wish to reply?" → yes → "What's the message?" → the message → "I got '…'. Would you like me to send it?" → yes → sent. */
private fun CommandExecutor.replyFlow(target: Item, key: String? = null): CommandExecutor.Ask = CommandExecutor.Ask.YesNo(
    onYes = {
        Outcome(tr(R.string.comms_what_s_the_message), kind = Kind.ANSWER, ask = CommandExecutor.Ask.Dictate { text ->
            Outcome(tr(R.string.more_i_got_would_you_like_me, text), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = { sendReply(target, text).also { if (key != null && it.kind != Kind.FAILED) Announcer.engaged(key) } },
                onNo = { Outcome(tr(R.string.comms_ok_i_won_t_send_it)) },
            ))
        })
    },
    onNo = { Outcome(tr(R.string.ok)) },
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
    return sendReply(target, text).takeIf { it.kind != Kind.FAILED }?.let { Outcome(tr(R.string.comms_sent_to, name)) }
}

/** Reply through the messaging app's own notification reply button, as Android Auto and watches do. */
private fun CommandExecutor.sendReply(target: Item, text: String): Outcome {
    val action = target.reply ?: return Outcome(tr(R.string.more_i_can_t_reply_to_that), kind = Kind.FAILED)
    val inputs = action.remoteInputs?.filter { it.allowFreeFormInput }.orEmpty()
    if (inputs.isEmpty()) return Outcome(tr(R.string.more_i_can_t_reply_to_that), kind = Kind.FAILED)
    val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
    val fill = Intent()
    RemoteInput.addResultsToIntent(inputs.toTypedArray(), fill, results)
    RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
    return try {
        action.actionIntent.send(context, 0, fill)
        android.util.Log.i("Errand", "reply sent via ${action.actionIntent.creatorPackage}")
        Outcome(tr(R.string.more_sent))
    } catch (e: PendingIntent.CanceledException) {
        Outcome(tr(R.string.more_that_message_is_gone_so_i), kind = Kind.FAILED)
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
    val app = apps.label(s.packageName) ?: tr(R.string.more_another_app) // apps without an icon are hidden from Commander
    val reply = replyAction(n)
    x.getParcelableArray(Notification.EXTRA_MESSAGES)?.let { arr ->
        // A message with no sender is one you sent (e.g. an earlier reply); don't read those back.
        val msgs = Notification.MessagingStyle.Message.getMessagesFromBundleArray(arr).filter { it.senderPerson != null }
        if (msgs.isNotEmpty()) {
            val convo = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            return msgs.takeLast(3).map { m ->
                val who = m.senderPerson?.name?.toString() ?: x.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                Item(app, listOfNotNull(who, convo?.takeIf { it != who }?.let { tr(R.string.in_conversation, it) }).joinToString(" ").ifEmpty { null },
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
    return Spoken.duration(mins * 60)
}

private fun distanceText(metres: Double): String {
    val miles = Locale.getDefault().country in milesCountries
    val v = if (miles) metres / 1609.344 else metres / 1000
    val n = if (v < 10) String.format(Locale.US, "%.1f", v).removeSuffix(".0") else v.roundToInt().toString()
    return Lang.context().resources.getQuantityString(if (miles) R.plurals.miles else R.plurals.kilometres, if (n == "1") 1 else 2, n)
}

private fun savedKey(dest: String) = when (dest.lowercase().removePrefix("my ").trim()) {
    "home", "house", "my place", "the house" -> "home"
    "work", "office", "the office", "job" -> "work"
    else -> null
}

internal fun CommandExecutor.travelTime(c: Command.TravelTime): Outcome {
    if (!prefs.onlineLookups || c.mode == TravelMode.TRANSIT) return routeOverview(c.destination)
    if (!has(Manifest.permission.ACCESS_COARSE_LOCATION))
        return Outcome(tr(R.string.more_to_work_out_the_journey_from), permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION))
    return background {
        val from = Places.current(context) ?: return@background Outcome(tr(R.string.more_i_couldn_t_tell_where_you), kind = Kind.FAILED)
        val key = savedKey(c.destination)
        val nearest = Regex("^(?:the |a )?(?:nearest|closest|local|nearby) (.+)$|^(?:the |a )?(.+?) (?:near me|nearby|near here)$", RegexOption.IGNORE_CASE)
            .find(c.destination)?.groupValues?.drop(1)?.first { it.isNotEmpty() }
        val to = if (key != null) Places.saved(context, key, allowLookup = true)
            ?: return@background Outcome(tr(R.string.more_i_don_t_know_where_is, key, key), kind = Kind.FAILED)
        else {
            (if (nearest != null) Places.nearest(nearest, from) else Places.geocode(c.destination, from))
                ?: return@background Outcome(tr(R.string.couldnt_find, c.destination), kind = Kind.FAILED)
        }
        val name = when {
            key == "home" -> tr(R.string.more_get_home)
            key == "work" -> tr(R.string.more_get_to_work)
            nearest != null -> tr(R.string.more_the_nearest, nearest) + (to.name?.let { ", $it," } ?: "")
            else -> tr(R.string.more_get_to) + (to.name ?: c.destination)
        }
        val profile = when (c.mode) { TravelMode.WALK -> "foot"; TravelMode.BIKE -> "bike"; else -> "car" }
        val r = Places.route(from, to, profile)
            ?: return@background Outcome(tr(R.string.more_i_couldn_t_find_a_route, to.name ?: c.destination), kind = Kind.FAILED)
        if (r.metres < 150) return@background Outcome(tr(R.string.more_you_re_already_there), kind = Kind.ANSWER)
        val how = tr(when (c.mode) { TravelMode.WALK -> R.string.on_foot; TravelMode.BIKE -> R.string.by_bike; else -> R.string.by_car })
        val traffic = if (c.mode == TravelMode.DRIVE || c.mode == TravelMode.TRANSIT) tr(R.string.more_that_doesn_t_include_traffic) else ""
        Outcome(tr(R.string.more_it_s_about_to, durationText(r.seconds), name, how, distanceText(r.metres), traffic), kind = Kind.ANSWER)
    }
}

// ---------- Place reminders ----------

/** Precise, all-the-time location and notifications, which every place reminder needs; null when all are granted. */
private fun CommandExecutor.placePermissions(): Outcome? = when {
    !has(Manifest.permission.ACCESS_FINE_LOCATION) -> Outcome(tr(R.string.more_to_remind_you_at_a_place),
        permissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> Outcome(tr(R.string.more_choose_allow_all_the_time_so),
        permissions = listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    !has(Manifest.permission.POST_NOTIFICATIONS) -> Outcome(tr(R.string.calendar_allow_notifications_so_i_can_remind), permissions = listOf(Manifest.permission.POST_NOTIFICATIONS))
    else -> null
}

/** "Remind me to buy eggs when I go to the supermarket": every time, until Done is tapped. */
internal fun CommandExecutor.nearReminder(c: Command.NearReminder): Outcome {
    placePermissions()?.let { return it }
    if (!prefs.onlineLookups) return Outcome(tr(R.string.more_to_find_places_i_need_online), kind = Kind.FAILED)
    return background {
        val here = Places.current(context, maxAgeMs = 5 * 60_000L) ?: return@background Outcome(tr(R.string.more_i_couldn_t_tell_where_you), kind = Kind.FAILED)
        val found = PlaceWatch.find(c.place, here) ?: return@background Outcome(tr(R.string.more_i_couldn_t_find_near_here, c.place), kind = Kind.FAILED)
        PlaceWatch.addNear(context, c.text, found, here)
        val where = if (found.mode == "point") found.label else "${found.label} (${found.points.size} nearby)"
        Outcome(tr(R.string.more_ok_i_ll_remind_you_every, where, c.text))
    }
}

/** "Remind me to start dinner when I'm an hour from home": each trip, until Done is tapped. */
internal fun CommandExecutor.approachReminder(c: Command.ApproachReminder): Outcome {
    placePermissions()?.let { return it }
    return background {
        val target = when (c.place) {
            "home", "work" -> Places.saved(context, c.place, allowLookup = prefs.onlineLookups)
                ?: return@background Outcome(tr(R.string.more_i_don_t_know_where_is_2, c.place, c.place), kind = Kind.FAILED)
            else -> if (!prefs.onlineLookups) return@background Outcome(tr(R.string.more_to_find_i_need_online_lookups, c.place), kind = Kind.FAILED)
                else Places.geocode(c.place, Places.current(context)) ?: return@background Outcome(tr(R.string.couldnt_find, c.place), kind = Kind.FAILED)
        }
        val here = Places.current(context, maxAgeMs = 5 * 60_000L)
        val already = here != null && PlaceWatch.travelSeconds(context, here, target) <= c.seconds
        PlaceWatch.addApproach(context, c.text, c.place, target, c.seconds, near = already)
        val span = Spoken.duration(c.seconds)
        Outcome(if (already) tr(R.string.more_you_re_already_within_of_so, span, c.place, c.text)
            else tr(R.string.more_ok_i_ll_remind_you_when, span, c.place, c.text))
    }
}

internal fun CommandExecutor.placeReminder(c: Command.PlaceReminder): Outcome {
    placePermissions()?.let { return it }
    return background {
        val here = Places.current(context, maxAgeMs = 2 * 60_000L)
        val spot = if (c.place == "here") here ?: return@background Outcome(tr(R.string.more_i_couldn_t_tell_where_you), kind = Kind.FAILED)
        else Places.saved(context, c.place, allowLookup = prefs.onlineLookups)
            ?: return@background Outcome(tr(R.string.more_i_don_t_know_where_is_2, c.place, c.place), kind = Kind.FAILED)
        val inside = here != null && Places.distance(here, spot) < 200
        Reminders.schedulePlace(context, c.text, c.place, spot.lat, spot.lon, c.leaving, inside)
        val whenText = when (c.place) {
            "home" -> if (c.leaving) tr(R.string.more_leave_home) else tr(R.string.more_arrive_home)
            "work" -> if (c.leaving) tr(R.string.more_leave_work) else tr(R.string.more_arrive_work)
            else -> if (c.leaving) tr(R.string.more_leave_here) else tr(R.string.more_get_back_here)
        }
        Outcome(tr(R.string.more_ok_i_ll_remind_you_when_2, whenText, c.text))
    }
}
