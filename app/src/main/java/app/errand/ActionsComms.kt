package app.errand

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.Numbers
import java.util.Locale

// Calls, texts and email. Errand only ever opens a prefilled screen (or places a call when the
// user has allowed direct calling); it never sends anything by itself.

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
        ask = CommandExecutor.Ask.Dictate { text -> openMessage(app, number, name, text) })
    return openMessage(app, number, name, body)
}

/** Opens [app]'s compose screen for [number] with [body] filled in; the user presses send. */
private fun CommandExecutor.openMessage(app: String, number: String, name: String, body: String): Outcome {
    val intent = when (app) {
        "whatsapp" -> {
            val country = (context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.ifEmpty { null } ?: Locale.getDefault().country).uppercase()
            val e164 = PhoneNumberUtils.formatNumberToE164(number, country) ?: number
            Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${e164.removePrefix("+")}&text=${Uri.encode(body)}")).setPackage("com.whatsapp")
        }
        "signal" -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body).setPackage("org.thoughtcrime.securesms")
        else -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body).apply {
            Telephony.Sms.getDefaultSmsPackage(context)?.let { setPackage(it) }
        }
    }
    start(intent)
    return Outcome("Your message to $name is ready. Tap send when it looks right.", speak = false, closeNow = true)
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
