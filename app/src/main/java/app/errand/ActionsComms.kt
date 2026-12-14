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

internal fun CommandExecutor.call(c: Command.Call): Outcome {
    val number = spokenNumber(c.who) ?: run {
        if (!has(Manifest.permission.READ_CONTACTS)) return Outcome("I need to see your contacts to call people by name.", permissions = listOf(Manifest.permission.READ_CONTACTS))
        val p = Fuzzy.best(c.who, people("phone")) { it.name } ?: return Outcome("I couldn't find ${c.who} in your contacts.", kind = Kind.FAILED)
        p.number!!
    }
    if (prefs.callDirect) {
        if (!has(Manifest.permission.CALL_PHONE)) return Outcome("Allow phone calls so I can dial for you.", permissions = listOf(Manifest.permission.CALL_PHONE))
        start(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))
    } else start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    return Outcome("Calling ${c.who}.", speak = false, closeNow = true)
}

internal fun CommandExecutor.text(c: Command.Text): Outcome {
    var who = c.who
    var body = c.body
    var number: String? = null
    val needsContacts = (who != null && spokenNumber(who) == null) || c.combined != null
    if (needsContacts && !has(Manifest.permission.READ_CONTACTS))
        return Outcome("I need to see your contacts to message people by name.", permissions = listOf(Manifest.permission.READ_CONTACTS))
    val contacts by lazy { people("phone") }
    if (c.combined != null) {
        // "Bob Smith see you soon": the longest run of leading words that names a contact, the rest is the message.
        val words = c.combined.split(' ')
        for (k in words.size downTo 1) {
            val name = words.take(k).joinToString(" ")
            val hit = contacts.firstOrNull { Fuzzy.score(name, it.name) >= 0.9 }
            if (hit != null) { who = hit.name; number = hit.number; body = words.drop(k).joinToString(" ").ifEmpty { null }; break }
        }
        if (who == null) { who = words.first(); body = words.drop(1).joinToString(" ").ifEmpty { null } }
    }
    if (number == null) {
        number = who?.let { spokenNumber(it) } ?: who?.let { w -> Fuzzy.best(w, contacts) { it.name } }?.also { who = it.name }?.number
            ?: return Outcome("I couldn't find ${who ?: "them"} in your contacts.", kind = Kind.FAILED)
    }
    val app = c.app ?: prefs.messagingApp
    val name = who ?: number
    // No message yet: ask for it, then open the prefilled message as usual.
    if (body.isNullOrBlank()) return Outcome("What's the message?", kind = Kind.ANSWER,
        ask = CommandExecutor.Ask.Dictate { text -> compose(app, number, name, text) })
    return compose(app, number, name, body)
}

/** With "Send messages for me" on: read the message back, and send it on yes. Otherwise open it prefilled. */
private fun CommandExecutor.compose(app: String, number: String, name: String, body: String): Outcome {
    if (!prefs.autoSend) return openMessage(app, number, name, body)
    return Outcome("I got \u201c$body\u201d. Send it to $name?", kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
        onYes = { sendMessage(app, number, name, body) },
        onNo = { Outcome("OK, I won't send it.") },
    ))
}

/**
 * Sends a confirmed message. SMS goes straight out (with the SMS permission). Signal and WhatsApp offer other apps no
 * way to send, so they're sent only as a reply to a notification from that person; failing that, the message
 * opens ready for the user to press send.
 */
private fun CommandExecutor.sendMessage(app: String, number: String, name: String, body: String): Outcome = when (app) {
    "signal" -> replyByNotification(SIGNAL, name, body)
        ?: openMessage(app, number, name, body, "Signal only lets me send a reply to a message from $name, so it's ready for you to press send.")
    "whatsapp" -> replyByNotification(WHATSAPP, name, body)
        ?: openMessage(app, number, name, body, "WhatsApp only lets me send a reply to a message from $name, so it's ready for you to press send.")
    else -> sendSms(number, name, body)
        ?: openMessage(app, number, name, body, if (has(Manifest.permission.SEND_SMS)) null
            else "To send texts for you, I need permission to send SMS. Your message is ready for you to press send.")
}

private const val SIGNAL = "org.thoughtcrime.securesms"
private const val WHATSAPP = "com.whatsapp"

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
        Outcome("Sent to $name.")
    } catch (e: Exception) {
        android.util.Log.w("Errand", "sms failed: $e")
        null
    }
}

/** Opens [app]'s compose screen for [number] with [body] filled in; the user presses send. */
private fun CommandExecutor.openMessage(app: String, number: String, name: String, body: String, note: String? = null): Outcome {
    val country = (context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.ifEmpty { null } ?: Locale.getDefault().country).uppercase()
    val e164 = PhoneNumberUtils.formatNumberToE164(number, country) ?: number
    val ready = note ?: "Your message to $name is ready. Tap send when it looks right."
    when (app) {
        "whatsapp" -> {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${e164.removePrefix("+")}&text=${Uri.encode(body)}")).setPackage(WHATSAPP)
            if (!start(i)) return Outcome("I couldn't open WhatsApp.", kind = Kind.FAILED)
        }
        "signal" -> {
            // Signal no longer handles SMS-style "compose to this number" requests and takes no prefilled text, so open
            // the chat with its own signal.me link and put the message on the clipboard to paste.
            copy(body)
            val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://signal.me/#p/$e164")).setPackage(SIGNAL)
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).setPackage(SIGNAL)
            return when {
                start(chat) -> Outcome(note?.let { "$it I've copied it, so paste it into the chat." }
                    ?: "Signal opens without the message filled in, so I've copied it. Paste it into the chat with $name and send.", closeNow = true)
                start(share) -> Outcome("Pick $name in Signal, then send. Your message is filled in.", closeNow = true)
                else -> Outcome("I couldn't open Signal.", kind = Kind.FAILED)
            }
        }
        else -> {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body)
            Telephony.Sms.getDefaultSmsPackage(context)?.let { i.setPackage(it) }
            if (!start(i) && !start(i.setPackage(null))) return Outcome("I couldn't find an app to send texts.", kind = Kind.FAILED)
        }
    }
    return if (note != null) Outcome(ready, closeNow = true) else Outcome(ready, speak = false, closeNow = true)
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
            if (!has(Manifest.permission.READ_CONTACTS)) return Outcome("I need to see your contacts to email people by name.", permissions = listOf(Manifest.permission.READ_CONTACTS))
            Fuzzy.best(who, people("email")) { it.name }?.email ?: return Outcome("I couldn't find an email address for $who.", kind = Kind.FAILED)
        }
    }
    val q = listOfNotNull(c.subject?.let { "subject=${Uri.encode(it)}" }, c.body?.let { "body=${Uri.encode(it)}" }).joinToString("&")
    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address" + if (q.isNotEmpty()) "?$q" else ""))
        .apply { c.subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }; c.body?.let { putExtra(Intent.EXTRA_TEXT, it) } }
    start(preferring(prefs.emailApp, i))
    return Outcome("Your email is ready to review.", speak = false, closeNow = true)
}
