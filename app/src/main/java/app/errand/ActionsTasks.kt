package app.errand

import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.TaskDay
import java.time.LocalDate

// Lists and tasks in the Tasks.org app. The callers fall back to Nextcloud and the notes app.

private fun CommandExecutor.askForTasks() = Outcome(tr(R.string.tasks_allow), kind = Kind.FAILED, permissions = TasksOrg.PERMISSIONS)

private fun notFound(title: String) = Outcome(tr(R.string.list_not_found, title), kind = Kind.FAILED)

/** Blocking work with Tasks.org; anything it refuses becomes a spoken reply. */
private fun CommandExecutor.withTasks(work: () -> Outcome) = background { tasksOr(work) }
private fun tasksOr(work: () -> Outcome): Outcome = try { work() } catch (e: Exception) {
    android.util.Log.w("Errand", "Tasks.org: $e")
    Outcome(tr(R.string.tasks_failed), kind = Kind.FAILED)
}

/**
 * The Tasks.org list for [title]: the one chosen in settings, else one of that name. [use] runs off the main thread;
 * [otherwise] does too, when there's no such list. Null: Tasks.org has no part in this, so carry on without it.
 * [elsewhere]: the list is known to be kept somewhere else.
 */
private fun CommandExecutor.tasksList(title: String, elsewhere: Boolean, use: (TasksOrg.TaskList) -> Outcome, otherwise: () -> Outcome): Outcome? {
    val id = TasksOrg.chosen(title, prefs.shoppingList, prefs.todoList)
    if (id == null && elsewhere || !TasksOrg.installed(context)) return null
    if (!TasksOrg.allowed(context)) return if (id != null) askForTasks() else null
    return background {
        var list: TasksOrg.TaskList? = null
        val problem = runCatching {
            val all = TasksOrg.lists(context)
            list = if (id != null) all.firstOrNull { it.id == id } else TasksOrg.named(title, all)
        }.exceptionOrNull()
        val found = list
        when {
            found != null -> tasksOr { use(found) }
            problem != null && id != null -> tasksOr { throw problem }
            id != null -> notFound(title)
            else -> otherwise()
        }
    }
}

/** "Add call the plumber to my to-do list"; [otherwise] when Tasks.org has no such list. */
internal fun CommandExecutor.addTask(title: String, text: String, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(title, elsewhere, { list ->
        if (TasksOrg.open(context, list.id).any { it.title.equals(text, ignoreCase = true) }) Outcome(tr(R.string.nc_already_on, text, list.name))
        else { TasksOrg.add(context, list.id, text); Outcome(tr(R.string.nc_added_to, text, list.name)) }
    }, otherwise)

internal fun CommandExecutor.readTasks(c: Command.ReadList, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(c.title, elsewhere, { list -> readOut(list.name, TasksOrg.open(context, list.id).map { it.title }, c.countOnly) }, otherwise)

internal fun CommandExecutor.taskDone(c: Command.ListItemDone, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(c.title, elsewhere, { list ->
        val task = TasksOrg.open(context, list.id).pick(c.item)
        when {
            task == null -> taskOnAnyList(c) ?: Outcome(tr(R.string.list_no_item, c.item.lowercase(), list.name), kind = Kind.FAILED)
            !c.remove -> { TasksOrg.complete(context, task); Outcome(tr(R.string.list_ticked, task.title, list.name)) }
            // Deleting takes the subtasks too, and can't be undone.
            task.children > 0 -> tr(R.string.tasks_delete_subtasks, task.title).let { q -> Outcome(q, kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = { withTasks { TasksOrg.delete(context, task); Outcome(tr(R.string.list_removed, task.title, list.name)) } },
                onNo = { Outcome(tr(R.string.assist_act_ok_never_mind)) })) }
            else -> { TasksOrg.delete(context, task); Outcome(tr(R.string.list_removed, task.title, list.name)) }
        }
    }, { taskOnAnyList(c) ?: otherwise() })

private fun List<TasksOrg.Task>.pick(said: String): TasksOrg.Task? =
    NextcloudItems.match(said, map { NextcloudItems.Item(it.id.toString(), it.title, false) })?.let { hit -> firstOrNull { it.id.toString() == hit.key } }

/**
 * "Mark call the plumber as done" names no list, which is taken as the shopping list: look on the others too.
 * Only to tick something off, and the reply says which list it was on. Blocking.
 */
internal fun CommandExecutor.taskOnAnyList(c: Command.ListItemDone): Outcome? {
    if (c.remove || Nextcloud.kind(c.title) != Nextcloud.Kind.SHOPPING || !TasksOrg.allowed(context)) return null
    return runCatching {
        val task = TasksOrg.open(context, null).filter { !it.readOnly }.pick(c.item) ?: return null
        val list = TasksOrg.lists(context).firstOrNull { it.id == task.listId }?.name.orEmpty()
        TasksOrg.complete(context, task)
        Outcome(tr(R.string.list_ticked, task.title, list))
    }.onFailure { android.util.Log.w("Errand", "Tasks.org: $it") }.getOrNull()
}

/** "What's due today?", "what's overdue?" */
internal fun CommandExecutor.tasksDue(c: Command.TasksDue): Outcome {
    if (!TasksOrg.installed(context)) return Outcome(tr(R.string.tasks_needed), kind = Kind.FAILED)
    if (!TasksOrg.allowed(context)) return askForTasks()
    val today = LocalDate.now()
    fun titles(d: TasksOrg.Due) = TasksOrg.due(context, d).map { it.title }
    fun late() = titles(TasksOrg.Due(overdue = true))
    return withTasks {
        val said = when (c.day) {
            TaskDay.TODAY -> {
                val late = TasksOrg.due(context, TasksOrg.Due(overdue = true))
                // Something due at nine this morning is both: say it once, as overdue.
                val now = TasksOrg.due(context, TasksOrg.Due(today, today.plusDays(1))).filter { t -> late.none { it.id == t.id } }
                listOfNotNull(
                    if (now.isNotEmpty()) tr(R.string.tasks_today, someOf(now.map { it.title })) else if (late.isEmpty()) tr(R.string.tasks_none_today) else null,
                    if (late.isNotEmpty()) tr(R.string.tasks_overdue, someOf(late.map { it.title })) else null,
                ).joinToString(" ")
            }
            TaskDay.TOMORROW -> titles(TasksOrg.Due(today.plusDays(1), today.plusDays(2)))
                .let { if (it.isEmpty()) tr(R.string.tasks_none_tomorrow) else tr(R.string.tasks_tomorrow, someOf(it)) }
            TaskDay.WEEK -> titles(TasksOrg.Due(today, today.plusDays(7)))
                .let { if (it.isEmpty()) tr(R.string.tasks_none_week) else tr(R.string.tasks_week, someOf(it)) }
            TaskDay.OVERDUE -> late().let { if (it.isEmpty()) tr(R.string.tasks_none_overdue) else tr(R.string.tasks_overdue, someOf(it)) }
        }
        Outcome(said, kind = Kind.ANSWER)
    }
}
