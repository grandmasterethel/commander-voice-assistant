package app.errand

import android.Manifest
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command

// Reminders at a street address, or at the address saved for a contact.

/** A contact's address, and the ways to write it for OpenStreetMap's search. */
private class Postal(val name: String, val queries: List<String>, val type: Int, val primary: Boolean)

/** "Remind me to drop off the keys when I get to 123 Fake Street" / "when I leave Sam's house". */
internal fun CommandExecutor.addressReminder(c: Command.AddressReminder): Outcome {
    placePermissions()?.let { return it }
    val who = c.who ?: return remindAt(c, listOf(c.place), null)
    val office = Regex(" (?:office|work)$").containsMatchIn(c.place)
    // Not one of the contacts: it may be a place's name ("Ronald's place"), as before.
    fun asPlace() = if (c.leaving) Outcome(tr(R.string.comms_i_couldn_t_find_in_your, who), kind = Kind.FAILED)
        else nearReminder(Command.NearReminder(c.text, c.place))
    if (!has(Manifest.permission.READ_CONTACTS)) return if (office) asPlace() // "the doctor's office" is rarely a contact
        else Outcome(tr(R.string.comms_i_need_to_see_your_contacts), permissions = listOf(Manifest.permission.READ_CONTACTS))

    val names = contactNames()
    val spoken = listOf(who, who.removeSuffix("s")).distinct().firstOrNull { Fuzzy.top(it, names) { n -> n }.isNotEmpty() } ?: return asPlace()
    val matches = Fuzzy.top(spoken, names) { it }.toSet()
    val people = postal().filter { it.name in matches && (it.type == StructuredPostal.TYPE_WORK) == office }
        .sortedWith(compareByDescending<Postal> { it.primary }.thenByDescending { it.type == StructuredPostal.TYPE_HOME })
        .distinctBy { it.name }
    return when {
        people.isEmpty() -> Outcome(tr(R.string.address_none_for, matches.singleOrNull() ?: spoken.replaceFirstChar { it.uppercase() }), kind = Kind.FAILED)
        people.size == 1 -> remindAt(c, people[0].queries, people[0].name)
        else -> choosePerson(spoken, people.map { Person(it.name, null, null) }) { p -> people.first { it.name == p.name }.let { remindAt(c, it.queries, it.name) } }
    }
}

/** Finds the address and sets the reminder, checking first if the map only has the street, or it's a long way off. */
private fun CommandExecutor.remindAt(c: Command.AddressReminder, queries: List<String>, name: String?): Outcome {
    if (!prefs.onlineLookups) return Outcome(tr(R.string.more_to_find_places_i_need_online), kind = Kind.FAILED)
    return background {
        val here = Places.current(context, maxAgeMs = 5 * 60_000L)
        val found = Places.address(queries, here) ?: return@background Outcome(tr(R.string.couldnt_find, name?.let { "$it, ${queries.first()}" } ?: c.place), kind = Kind.FAILED)
        val label = listOfNotNull(name, found.label).joinToString(", ")
        val away = here?.let { Places.distance(it, found.spot) }
        val question = when {
            !found.exact -> tr(R.string.address_only_street, label)
            away != null && away > Places.FAR_M -> tr(R.string.address_far, label, spokenDistance(away))
            else -> null
        } ?: return@background setAt(c, found.spot, label, here)
        Outcome(question, kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
            onYes = { setAt(c, found.spot, label, here) }, onNo = { Outcome(tr(R.string.address_not_set)) }))
    }
}

private fun CommandExecutor.setAt(c: Command.AddressReminder, spot: Places.Spot, label: String, here: Places.Spot?): Outcome {
    if (c.every) {
        PlaceWatch.addNear(context, c.text, PlaceWatch.Found("point", "${spot.lat},${spot.lon}", label, listOf(spot)), here ?: spot)
        return Outcome(tr(R.string.more_ok_i_ll_remind_you_every, label, c.text))
    }
    Reminders.schedulePlace(context, c.text, label, spot.lat, spot.lon, c.leaving, startsInside = here != null && Places.distance(here, spot) < 200)
    return Outcome(tr(R.string.more_ok_i_ll_remind_you_when_2, tr(if (c.leaving) R.string.address_leave else R.string.address_arrive, label), c.text))
}

private fun CommandExecutor.contactNames(): Set<String> {
    val out = LinkedHashSet<String>()
    context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)
        ?.use { q -> while (q.moveToNext()) q.getString(0)?.let { out += it } }
    return out
}

private fun CommandExecutor.postal(): List<Postal> {
    val out = ArrayList<Postal>()
    context.contentResolver.query(StructuredPostal.CONTENT_URI, arrayOf(StructuredPostal.DISPLAY_NAME_PRIMARY, StructuredPostal.FORMATTED_ADDRESS,
        StructuredPostal.STREET, StructuredPostal.CITY, StructuredPostal.POSTCODE, StructuredPostal.TYPE, StructuredPostal.IS_SUPER_PRIMARY), null, null, null)?.use { q ->
        while (q.moveToNext()) {
            val name = q.getString(0) ?: continue
            fun col(i: Int) = q.getString(i)?.replace(Regex("\\s*\\n\\s*"), ", ")?.trim().orEmpty()
            val queries = Places.waysToWrite(col(1), col(2), col(3), col(4))
            if (queries.isNotEmpty()) out += Postal(name, queries, q.getInt(5), q.getInt(6) != 0)
        }
    }
    return out
}
