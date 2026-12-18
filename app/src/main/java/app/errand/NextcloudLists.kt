package app.errand

/**
 * Where "add milk to my shopping list" (and other notes and lists) goes when Nextcloud is connected. Decided without
 * the network, from the settings and the lists the server offered when last asked.
 */
object NextcloudLists {
    sealed interface Target {
        /** A Shopping List list. */
        data class Shopping(val id: Long, val name: String) : Target
        /** A Pantry checklist. */
        data class Pantry(val id: String, val name: String) : Target
        /** A CalDAV task list (Nextcloud Tasks). */
        data class Task(val href: String, val name: String) : Target
        /** Add "- item" to the Nextcloud note called [title] (or start it). */
        data class NoteItem(val title: String) : Target
        /** A new Nextcloud note, named [title] or after its first line. */
        data class NewNote(val title: String) : Target
    }

    /**
     * [title]: the list as said ("Shopping list", "Inköpslistan"), null for a plain note. [text]: what to add (empty:
     * "start a … list"). Null: not for Nextcloud, so the notes app gets it as before.
     */
    fun target(title: String?, text: String, shoppingPref: String, todoPref: String, features: Nextcloud.Features?, notesInNextcloud: Boolean): Target? {
        if (title == null) return if (notesInNextcloud && text.isNotBlank()) Target.NewNote("") else null
        if (text.isBlank()) return if (notesInNextcloud) Target.NewNote(title) else null
        val chosen = when (Nextcloud.kind(title)) {
            Nextcloud.Kind.SHOPPING -> decode(shoppingPref, features)
            Nextcloud.Kind.TODO -> decode(todoPref, features)
            null -> null
        }
        if (chosen != null) return chosen
        // A list named like one on the server: "add nails to the hardware list" → the "Hardware" list.
        features?.pantry?.firstOrNull { Nextcloud.sameName(it.name, title) }?.let { return Target.Pantry(it.id, it.name) }
        features?.shopping?.firstOrNull { Nextcloud.sameName(it.title, title) }?.let { return Target.Shopping(it.id, it.title) }
        features?.tasks?.firstOrNull { Nextcloud.sameName(it.name, title) }?.let { return Target.Task(it.href, it.name) }
        return if (notesInNextcloud) Target.NoteItem(title) else null
    }

    /** A "Shopping list" / "To-do list" setting's value as a target. */
    fun decode(pref: String, features: Nextcloud.Features?): Target? = when {
        pref.startsWith("sl:") -> pref.removePrefix("sl:").toLongOrNull()?.let { id ->
            Target.Shopping(id, features?.shopping?.firstOrNull { it.id == id }?.title ?: "")
        }
        pref.startsWith("pantry:") -> pref.removePrefix("pantry:").let { id ->
            Target.Pantry(id, features?.pantry?.firstOrNull { it.id == id }?.name ?: "")
        }
        pref.startsWith("dav:") -> pref.removePrefix("dav:").let { href ->
            Target.Task(href, features?.tasks?.firstOrNull { it.href == href }?.name ?: "")
        }
        else -> null
    }
}
