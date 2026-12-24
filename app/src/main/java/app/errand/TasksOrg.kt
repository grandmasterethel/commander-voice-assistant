package app.errand

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Lists kept in the Tasks.org app, through its own interface for other apps (Tasks.org 15.12 and later, "v0": see
 * CONTENT_PROVIDER.md in its source). Everything stays on the phone, so this works in the offline build too; Tasks.org
 * does any syncing. The calls block, and may have to start Tasks.org: never make them on the main thread.
 */
object TasksOrg {
    const val READ = "org.tasks.permission.READ_TASKS"
    const val WRITE = "org.tasks.permission.WRITE_TASKS"
    val PERMISSIONS = listOf(READ, WRITE)

    private const val AUTHORITY = "org.tasks.api"
    private const val BASE = "content://$AUTHORITY/v0"
    /** How a Tasks.org list is written in the "Shopping list" and "To-do list" settings: this and its id. */
    private const val PREFIX = "tasks:"

    data class TaskList(val id: Long, val name: String, val readOnly: Boolean = false) {
        val pref get() = "$PREFIX$id"
    }
    data class Task(val id: Long, val title: String, val listId: Long, val children: Int = 0, val readOnly: Boolean = false)

    /** Which open tasks: [from] and [to] are the first day and the day after the last (null: any). */
    data class Due(val from: LocalDate? = null, val to: LocalDate? = null, val overdue: Boolean = false)

    fun installed(context: Context) = context.packageManager.resolveContentProvider(AUTHORITY, 0) != null

    /** Installed, and the user has let Commander read and change tasks. */
    fun allowed(context: Context) = PERMISSIONS.all { Compat.granted(context, it) } && installed(context)

    fun isTasks(pref: String) = pref.startsWith(PREFIX)

    /** The id of the Tasks.org list chosen in settings for the list called [title], or null. */
    fun chosen(title: String, shoppingPref: String, todoPref: String): Long? = when (Nextcloud.kind(title)) {
        Nextcloud.Kind.SHOPPING -> shoppingPref
        Nextcloud.Kind.TODO -> todoPref
        null -> ""
    }.takeIf(::isTasks)?.removePrefix(PREFIX)?.toLongOrNull()

    /** The list called [title] among [lists]; one that can be changed comes first. */
    fun named(title: String, lists: List<TaskList>): TaskList? =
        lists.filter { Nextcloud.sameName(it.name, title) }.minByOrNull { it.readOnly }

    // ---------- Tasks.org's interface ----------

    fun lists(context: Context): List<TaskList> = query(context, uri("lists", "limit" to "1000"), "_id", "title", "access") {
        TaskList(it.getLong(0), it.getString(1), it.getString(2) == "read_only")
    }

    fun open(context: Context, listId: Long?): List<Task> =
        tasks(context, listOfNotNull(listId?.let { "list_id" to "$it" }))

    fun due(context: Context, d: Due, listId: Long? = null): List<Task> = tasks(context, listOfNotNull(
        listId?.let { "list_id" to "$it" },
        d.from?.let { "due_after" to "$it" }, d.to?.let { "due_before" to "$it" },
        if (d.overdue) "overdue" to "1" else null, "sort" to "due"))

    private fun tasks(context: Context, filter: List<Pair<String, String>>): List<Task> =
        query(context, uri("tasks", *filter.toTypedArray(), "completed" to "0", "limit" to "1000"),
            "_id", "title", "list_id", "child_count", "is_read_only") {
            Task(it.getLong(0), it.getString(1), it.getLong(2), it.getInt(3), it.getInt(4) == 1)
        }

    /** [due]: with a time of day when [timed], and then Tasks.org also reminds the user at that time. */
    fun add(context: Context, listId: Long, title: String, due: LocalDateTime? = null, timed: Boolean = false) {
        val made = context.contentResolver.insert(uri("tasks"), ContentValues().apply {
            put("title", title); put("list_id", listId); due?.let { putDue(it, timed) }
        }) ?: error("Tasks.org didn't answer")
        if (due != null && timed) remindWhenDue(context, ContentUris.parseId(made))
    }

    /** Changes when [task] is due. */
    fun setDue(context: Context, task: Task, due: LocalDateTime, timed: Boolean) {
        check(context.contentResolver.update(ContentUris.withAppendedId(uri("tasks"), task.id), ContentValues().apply { putDue(due, timed) }, null, null) > 0) { "The task is gone" }
        if (timed) remindWhenDue(context, task.id)
    }

    /** Dates go as text in the phone's time zone, which Tasks.org reads as a day or a day and time. */
    private fun ContentValues.putDue(due: LocalDateTime, timed: Boolean) {
        put("due_date", if (timed) due.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)) else due.toLocalDate().toString())
        put("due_all_day", if (timed) 0 else 1)
    }

    /** New tasks have no reminder unless asked for. Without one the task is still there, so a failure isn't one for the user. */
    private fun remindWhenDue(context: Context, id: Long) {
        runCatching { context.contentResolver.insert(uri("reminders"), ContentValues().apply {
            put("task_id", id); put("type", "relative_due"); put("offset_ms", 0L)
        }) }.onFailure { android.util.Log.w("Errand", "Tasks.org reminder: $it") }
    }

    /** Completes [task]; a repeating one moves to its next date. */
    fun complete(context: Context, task: Task) {
        val n = context.contentResolver.update(ContentUris.withAppendedId(uri("tasks"), task.id),
            ContentValues().apply { put("completed_at", System.currentTimeMillis()) }, null, null)
        check(n > 0) { "The task is gone" }
    }

    /** Deletes [task] and its subtasks. */
    fun delete(context: Context, task: Task) {
        check(context.contentResolver.delete(ContentUris.withAppendedId(uri("tasks"), task.id), null, null) > 0) { "The task is gone" }
    }

    private fun uri(path: String, vararg params: Pair<String, String>): Uri = Uri.parse("$BASE/$path").buildUpon()
        .apply { params.forEach { (k, v) -> appendQueryParameter(k, v) } }.build()

    private fun <T> query(context: Context, uri: Uri, vararg columns: String, row: (android.database.Cursor) -> T): List<T> {
        val c = context.contentResolver.query(uri, columns, null, null, null) ?: error("Tasks.org didn't answer")
        return c.use {
            // Read by position below, so make sure the columns are the ones asked for.
            check(it.columnNames.toList() == columns.toList()) { "Tasks.org's columns have changed" }
            buildList { while (it.moveToNext()) add(row(it)) }
        }
    }

    // ---------- For the settings screen ----------

    private const val SAVED = "tasks_org_lists"

    /** The lists when last asked, so the settings can show them at once. */
    fun saved(context: Context): List<TaskList> = runCatching {
        val a = JSONArray(PreferenceManager.getDefaultSharedPreferences(context).getString(SAVED, "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { TaskList(it.getLong("id"), it.getString("name")) }
    }.getOrDefault(emptyList())

    /** Asks Tasks.org for the lists that can be added to, off the main thread; [done] gets null if that failed. */
    fun refresh(context: Context, done: (List<TaskList>?) -> Unit) {
        val app = context.applicationContext
        Thread {
            val found = runCatching { lists(app).filter { !it.readOnly } }
                .onFailure { android.util.Log.w("Errand", "Tasks.org: $it") }.getOrNull()
            if (found != null) PreferenceManager.getDefaultSharedPreferences(app).edit {
                putString(SAVED, JSONArray(found.map { JSONObject().put("id", it.id).put("name", it.name) }).toString())
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(found) }
        }.start()
    }
}
