package app.errand

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.Numbers
import java.util.Locale

// Calls, texts and email. Commander opens a prefilled screen, places a call only when the user has allowed direct
// calling, and sends a message only when "Send messages for me" is on and the user has said yes to the read-back.

internal data class Person(val name: String, val number: String?, val email: String?)

private fun CommandExecutor.people(kind: String): List<Person> {
    val isPhone = kind == "phone"
    val uri = if (isPhone) CommonDataKinds.Phone.CONTENT_URI else CommonDataKinds.Email.CONTENT_URI
    val valueCol = if (isPhone) CommonDataKinds.Phone.NUMBER else CommonDataKinds.Email.ADDRESS
    val out = mutableListOf<Triple<Person, Boolean, Int>>()
    context.contentResolver.query(uri, arrayOf(CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY, valueCol,
        CommonDataKinds.Phone.IS_SUPER_PRIMARY, CommonDataKinds.Phone.TYPE), null, null, null)?.use { c ->
        while (c.moveToNext()) {
            val name = c.getString(0) ?: continue
            val v = c.getString(1) ?: continue
            out += Triple(if (isPhone) Person(name, v, null) else Person(name, null, v), c.getInt(2) == 1, c.getInt(3))
        }
    }
    // One entry per contact: primary first, then mobile.
    return out.sortedWith(compareByDescending<Triple<Person, Boolean, Int>> { it.second }
        .thenByDescending { it.third == CommonDataKinds.Phone.TYPE_MOBILE })
        .distinctBy { it.first.name }.map { it.first }
}

private fun spokenNumber(s: String): String? {
    val n = Numbers.normalize(s.lowercase()).replace(Regex("\\b(?:plus)\\b"), "+")
    if (Regex("[a-z]").containsMatchIn(n.replace(Regex("\\b(?:oh|o)\\b"), "0"))) return null
    val digits = n.replace(Regex("\\b(?:oh|o)\\b"), "0").replace(Regex("[^0-9+]"), "")
    return digits.takeIf { it.count(Char::isDigit) >= 3 }
}

/**
 * Several contacts match [spoken] equally ("Bob" with Bob Smith and Bob Jones): ask which, then carry on with [then].
 * Up to three are named; with more, the user is asked for the full name.
 */
internal fun choosePerson(spoken: String, matches: List<Person>, then: (Person) -> Outcome): Outcome {
    val names = matches.map { it.name }
    val question = if (matches.size <= 3) tr(R.string.comms_which_or, cap(spoken), names.dropLast(1).joinToString(", "), names.last())
        else tr(R.string.comms_i_found_contacts_called_which_one, matches.size, cap(spoken))
    return Outcome(question, kind = Kind.ANSWER, ask = CommandExecutor.Ask.Choose(names) { i -> then(matches[i]) })
}

private fun cap(s: String) = s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

internal fun CommandExecutor.call(c: Command.Call): Outcome {
    spokenNumber(c.who)?.let { return dial(it, c.who) }
    if (!has(Manifest.permission.READ_CONTACTS)) return Outcome(tr(R.string.comms_i_need_to_see_your_contacts), permissions = listOf(Manifest.permission.READ_CONTACTS))
    val matches = Fuzzy.top(c.who, people("phone")) { it.name }
    return when (matches.size) {
        0 -> Outcome(tr(R.string.comms_i_couldn_t_find_in_your, c.who), kind = Kind.FAILED)
        1 -> dial(matches[0].number!!, matches[0].name)
        else -> choosePerson(c.who, matches) { p -> dial(p.number!!, p.name) }
    }
}

private fun CommandExecutor.dial(number: String, name: String): Outcome {
    if (prefs.callDirect) {
        if (!has(Manifest.permission.CALL_PHONE)) return Outcome(tr(R.string.comms_allow_phone_calls_so_i_can), permissions = listOf(Manifest.permission.CALL_PHONE))
        start(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))
    } else start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    return Outcome(tr(R.string.comms_calling, name), speak = false, closeNow = true)
}

/** Where a message goes: the SMS app, or a chat app ([messenger] null for an "Other app" choice). */
private class Target(val pkg: String?, val label: String, val sms: Boolean, val messenger: Messengers.Messenger?) {
    val link get() = messenger?.link ?: Messengers.Link.SHARE
    /** SMS and apps that open a chat by phone number need the contact's number; the rest only need a name. */
    val needsNumber get() = sms || link != Messengers.Link.SHARE
}

/** "sms" → the SMS app; null → the chosen messenger (or SMS if none); a key → that chat app if installed. */
private fun CommandExecutor.target(app: String?): Target? {
    fun smsTarget() = Target(prefs.smsApp.ifEmpty { null } ?: Telephony.Sms.getDefaultSmsPackage(context), tr(R.string.comms_your_messages_app), true, null)
    return when (app) {
        "sms" -> smsTarget()
        null -> prefs.messengerApp.takeIf { it.isNotEmpty() && apps.isInstalled(it) }
            ?.let { p -> Target(p, Messengers.byPackage(p)?.label ?: apps.label(p) ?: tr(R.string.comms_the_app), false, Messengers.byPackage(p)) }
            ?: smsTarget()
        else -> Messengers.byKey(app)?.let { m -> Messengers.installedPackage(context, m, prefs.messengerApp)?.let { Target(it, m.label, false, m) } }
    }
}

internal fun CommandExecutor.text(c: Command.Text): Outcome {
    val target = target(c.app)
        ?: return Outcome(tr(R.string.app_not_installed, Messengers.byKey(c.app.orEmpty())?.label ?: tr(R.string.that_app)), kind = Kind.FAILED)
    var who = c.who
    var body = c.body
    val canSeeContacts = has(Manifest.permission.READ_CONTACTS)
    val needsContacts = target.needsNumber && ((who != null && spokenNumber(who) == null) || c.combined != null)
    if (needsContacts && !canSeeContacts)
        return Outcome(tr(R.string.comms_i_need_to_see_your_contacts_2), permissions = listOf(Manifest.permission.READ_CONTACTS))
    val contacts by lazy { if (canSeeContacts) people("phone") else emptyList() }
    var matches: List<Person> = emptyList()
    if (c.combined != null) {
        // "Bob Smith see you soon": the longest run of leading words that names a contact, the rest is the message.
        val words = c.combined.split(' ')
        for (k in words.size downTo 1) {
            val name = words.take(k).joinToString(" ")
            val hits = Fuzzy.top(name, contacts, 0.9) { it.name }
            if (hits.isNotEmpty()) { who = name; matches = hits; body = words.drop(k).joinToString(" ").ifEmpty { null }; break }
        }
        if (who == null) { who = words.first(); body = words.drop(1).joinToString(" ").ifEmpty { null } }
    } else if (who != null && spokenNumber(who) == null) matches = Fuzzy.top(who, contacts) { it.name }
    val spokenNum = who?.let { spokenNumber(it) }
    val message = body

    /** Carries on once the person is known (null: no contact match, e.g. a chat app that only needs a name). */
    fun proceed(p: Person?): Outcome {
        val number = spokenNum ?: p?.number
        if (number == null && target.needsNumber) return Outcome(tr(R.string.comms_i_couldn_t_find_in_your, who ?: tr(R.string.them)), kind = Kind.FAILED)
        val name = p?.name ?: who ?: number ?: tr(R.string.them)
        // No message yet: ask for it, then carry on as if it had been said.
        if (message.isNullOrBlank()) return Outcome(tr(R.string.comms_what_s_the_message), kind = Kind.ANSWER,
            ask = CommandExecutor.Ask.Dictate { text -> compose(target, number, name, text) })
        return compose(target, number, name, message)
    }
    if (spokenNum == null && matches.size > 1) return choosePerson(who!!, matches) { proceed(it) }
    return proceed(matches.firstOrNull())
}

/** With "Send messages for me" on: read the message back, and send it on yes. Otherwise open it ready to send. */
private fun CommandExecutor.compose(t: Target, number: String?, name: String, body: String): Outcome {
    if (!prefs.autoSend) return openMessage(t, number, name, body)
    return Outcome(tr(R.string.comms_i_got_send_it_to, body, name), kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
        onYes = { sendMessage(t, number, name, body) },
        onNo = { Outcome(tr(R.string.comms_ok_i_won_t_send_it)) },
    ))
}

/**
 * Sends a confirmed message. SMS goes straight out (with the SMS permission). Chat apps offer other apps no way to
 * send, so they're sent only as a reply to that person's notification; failing that, the message opens ready to send.
 */
private fun CommandExecutor.sendMessage(t: Target, number: String?, name: String, body: String): Outcome =
    if (t.sms) {
        number?.let { sendSms(it, name, body) } ?: openMessage(t, number, name, body,
            if (has(Manifest.permission.SEND_SMS)) null else tr(R.string.comms_to_send_texts_for_you_i))
    } else {
        t.pkg?.let { replyByNotification(it, name, body) }
            ?: openMessage(t, number, name, body, tr(R.string.comms_only_lets_me_send_a_reply, t.label, name))
    }

/** Sends an SMS from the default SIM. A failure later is reported by [SmsSentReceiver]. Null if it can't be sent. */
private fun CommandExecutor.sendSms(number: String, name: String, body: String): Outcome? {
    if (!has(Manifest.permission.SEND_SMS)) return null
    return try {
        val sms = context.getSystemService(SmsManager::class.java) ?: return null
        val parts = sms.divideMessage(body)
        val sent = PendingIntent.getBroadcast(context, number.hashCode(),
            Intent(context, SmsSentReceiver::class.java).putExtra(SmsSentReceiver.EXTRA_NAME, name)
                .putExtra(SmsSentReceiver.EXTRA_NUMBER, number).putExtra(SmsSentReceiver.EXTRA_BODY, body),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        sms.sendMultipartTextMessage(number, null, parts, ArrayList(parts.map { sent }), null)
        android.util.Log.i("Errand", "sms sent (${parts.size} part(s))")
        Outcome(tr(R.string.comms_sent_to, name))
    } catch (e: Exception) {
        android.util.Log.w("Errand", "sms failed: $e")
        null
    }
}

/**
 * Opens the message for the user to send, as far as the app allows: SMS and WhatsApp prefilled; Signal and Telegram
 * at the chat, with the message copied to paste; other chat apps through their share screen, where the user picks
 * the person. [note] (why it wasn't sent automatically) is said first.
 */
private fun CommandExecutor.openMessage(t: Target, number: String?, name: String, body: String, note: String? = null): Outcome {
    val country = (context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.ifEmpty { null } ?: Locale.getDefault().country).uppercase()
    val e164 = number?.let { PhoneNumberUtils.formatNumberToE164(it, country) ?: it }
    fun done(msg: String, quiet: Boolean = false) =
        if (note == null) Outcome(msg, speak = !quiet, closeNow = true) else Outcome("$note $msg", closeNow = true)
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).setPackage(t.pkg)
    fun shareOrCopy(): Outcome = when {
        start(share) -> done(tr(R.string.comms_pick_in_then_send_your_message, name, t.label))
        t.pkg != null && context.packageManager.getLaunchIntentForPackage(t.pkg)?.let { start(it) } == true ->
            { copy(body); done(tr(R.string.comms_i_ve_copied_your_message_find, name, t.label)) }
        else -> Outcome(tr(R.string.couldnt_open, t.label), kind = Kind.FAILED)
    }
    if (t.sms) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${number.orEmpty()}")).putExtra("sms_body", body)
        if (!start(Intent(i).setPackage(t.pkg)) && !start(i)) return Outcome(tr(R.string.comms_i_couldn_t_find_an_app), kind = Kind.FAILED)
        return done(tr(R.string.comms_your_message_to_is_ready_tap, name), quiet = true)
    }
    return when (t.link) {
        Messengers.Link.WHATSAPP -> {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${e164.orEmpty().removePrefix("+")}&text=${Uri.encode(body)}")).setPackage(t.pkg)
            if (start(i)) done(tr(R.string.comms_your_message_to_is_ready_tap, name), quiet = true) else shareOrCopy()
        }
        Messengers.Link.SIGNAL, Messengers.Link.TELEGRAM -> {
            val uri = if (t.link == Messengers.Link.SIGNAL) "https://signal.me/#p/$e164" else "tg://resolve?phone=${e164.orEmpty().removePrefix("+")}"
            if (start(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(t.pkg))) {
                copy(body)
                done(tr(R.string.comms_opens_without_the_message_filled_in, t.label, name))
            } else shareOrCopy()
        }
        Messengers.Link.SHARE -> shareOrCopy()
    }
}

private fun CommandExecutor.copy(text: String) {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(android.content.ClipData.newPlainText("Message", text))
}

internal fun CommandExecutor.email(c: Command.Email): Outcome {
    var address = ""
    val who = c.who
    if (who != null) {
        val spokenAddr = who.lowercase().replace(" at ", "@").replace(" dot ", ".").replace(" ", "")
        address = if (Regex("^[\\w.+-]+@[\\w-]+\\.[\\w.]+$").matches(spokenAddr)) spokenAddr else {
            if (!has(Manifest.permission.READ_CONTACTS)) return Outcome(tr(R.string.comms_i_need_to_see_your_contacts_3), permissions = listOf(Manifest.permission.READ_CONTACTS))
            val matches = Fuzzy.top(who, people("email")) { it.name }
            when (matches.size) {
                0 -> return Outcome(tr(R.string.comms_i_couldn_t_find_an_email, who), kind = Kind.FAILED)
                1 -> matches[0].email!!
                else -> return choosePerson(who, matches) { p -> email(c.copy(who = p.email)) }
            }
        }
    }
    val q = listOfNotNull(c.subject?.let { "subject=${Uri.encode(it)}" }, c.body?.let { "body=${Uri.encode(it)}" }).joinToString("&")
    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address" + if (q.isNotEmpty()) "?$q" else ""))
        .apply { c.subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }; c.body?.let { putExtra(Intent.EXTRA_TEXT, it) } }
    start(preferring(prefs.emailApp, i))
    return Outcome(tr(R.string.comms_your_email_is_ready_to_review), speak = false, closeNow = true)
}
