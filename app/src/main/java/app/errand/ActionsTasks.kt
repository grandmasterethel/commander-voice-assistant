package app.errand

import app.errand.CommandExecutor.Outcome
import app.errand.command.Command
import app.errand.command.TaskDay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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

/** "Add call the plumber to my to-do list (for Friday)"; [otherwise] when Tasks.org has no such list. */
internal fun CommandExecutor.addTask(c: Command.Note, title: String, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(title, elsewhere, { list ->
        val there = TasksOrg.open(context, list.id).firstOrNull { it.title.equals(c.text, ignoreCase = true) }
        when {
            there == null -> { TasksOrg.add(context, list.id, c.text, c.due, c.dueHasTime); added(c, list.name) }
            c.due == null -> Outcome(tr(R.string.nc_already_on, c.text, list.name))
            // Already on the list: it's the date that's new.
            else -> { TasksOrg.setDue(context, there, c.due, c.dueHasTime); added(c, list.name) }
        }
    }, otherwise)

/** "Added pay rent to To-do, due on Friday." */
internal fun CommandExecutor.added(c: Command.Note, list: String) = Outcome(when {
    c.due == null -> tr(R.string.nc_added_to, c.text, list)
    c.dueHasTime -> tr(R.string.tasks_added_due_at, c.text, list, dayText(c.due.toLocalDate()), timeText(c.due))
    else -> tr(R.string.tasks_added_due, c.text, list, dayText(c.due.toLocalDate()))
})

/** For lists and notes that can't hold a date: it's written after the text instead ("Pay rent (Dec 25, 2026)"). */
internal fun CommandExecutor.dateInText(c: Command.Note): Command.Note {
    val due = c.due ?: return c
    val day = due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Lang.speechLocale))
    return c.copy(text = "${c.text} ($day${if (c.dueHasTime) ", " + timeText(due) else ""})", due = null, dueHasTime = false)
}

internal fun CommandExecutor.readTasks(c: Command.ReadList, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(c.title, elsewhere, { list -> readOut(list.name, TasksOrg.open(context, list.id).map { it.title }, c.countOnly) }, otherwise)

internal fun CommandExecutor.taskDone(c: Command.ListItemDone, elsewhere: Boolean, otherwise: () -> Outcome): Outcome? =
    tasksList(c.title, elsewhere, { list ->
        val task = TasksOrg.open(context, list.id).pick(c.item)
        when {
            task == null -> onAnotherList(c) ?: Outcome(tr(R.string.list_no_item, c.item.lowercase(), list.name), kind = Kind.FAILED)
            !c.remove -> { TasksOrg.complete(context, task); Outcome(tr(R.string.list_ticked, task.title, list.name)) }
            // Deleting takes the subtasks too, and can't be undone.
            task.children > 0 -> tr(R.string.tasks_delete_subtasks, task.title).let { q -> Outcome(q, kind = Kind.ANSWER, ask = CommandExecutor.Ask.YesNo(
                onYes = { withTasks { TasksOrg.delete(context, task); Outcome(tr(R.string.list_removed, task.title, list.name)) } },
                onNo = { Outcome(tr(R.string.assist_act_ok_never_mind)) })) }
            else -> { TasksOrg.delete(context, task); Outcome(tr(R.string.list_removed, task.title, list.name)) }
        }
    }, { onAnotherList(c) ?: otherwise() })

private fun List<TasksOrg.Task>.pick(said: String): TasksOrg.Task? =
    NextcloudItems.match(said, map { NextcloudItems.Item(it.id.toString(), it.title, false) })?.let { hit -> firstOrNull { it.id.toString() == hit.key } }

/**
 * "Mark call the plumber as done" names no list, which is taken as the shopping list: look on the others too, in
 * Tasks.org and then the to-do list on Nextcloud. Only to tick something off, and the reply says which list it was on.
 * Blocking.
 */
internal fun CommandExecutor.onAnotherList(c: Command.ListItemDone): Outcome? {
    if (c.remove || Nextcloud.kind(c.title) != Nextcloud.Kind.SHOPPING) return null
    return runCatching { inTasks(c) }.onFailure { android.util.Log.w("Errand", "Tasks.org: $it") }.getOrNull()
        ?: runCatching { onNextcloudTodo(c) }.onFailure { android.util.Log.w("Errand", "Nextcloud: $it") }.getOrNull()
}

private fun CommandExecutor.inTasks(c: Command.ListItemDone): Outcome? {
    if (!TasksOrg.allowed(context)) return null
    val task = TasksOrg.open(context, null).filter { !it.readOnly }.pick(c.item) ?: return null
    val list = TasksOrg.lists(context).firstOrNull { it.id == task.listId }?.name.orEmpty()
    TasksOrg.complete(context, task)
    return Outcome(tr(R.string.list_ticked, task.title, list))
}

private fun CommandExecutor.onNextcloudTodo(c: Command.ListItemDone): Outcome? {
    val a = prefs.ncAccount ?: return null
    val list = NextcloudLists.decode(prefs.todoList, prefs.ncFeatures) as? NextcloudLists.Target.Task ?: return null
    val item = NextcloudItems.match(c.item, NextcloudItems.items(a, list).filter { !it.done }) ?: return null
    NextcloudItems.tick(a, list, item)
    return Outcome(tr(R.string.list_ticked, item.name, list.name))
}

/** "What's due today?", "what's overdue?", "what's on my to-do list for tomorrow?" */
internal fun CommandExecutor.tasksDue(c: Command.TasksDue): Outcome {
    if (c.list != null) {
        fun nextcloud() = onNextcloud(c.list) { a, t, name ->
            val open = NextcloudItems.items(a, t).filter { !it.done }
            if (t is NextcloudLists.Target.Task) dueReply(c) { d -> NextcloudItems.due(open, d) }
            // Shopping lists and notes have no dates: the whole list.
            else readOut(name, open.map { it.name }, false)
        }
        return tasksList(c.list, keptOnNextcloud(c.list), { list -> dueReply(c) { d -> TasksOrg.due(context, d, list.id) } }, ::nextcloud)
            ?: background(::nextcloud)
    }
    if (!TasksOrg.installed(context)) return Outcome(tr(R.string.tasks_needed), kind = Kind.FAILED)
    if (!TasksOrg.allowed(context)) return askForTasks()
    return withTasks { dueReply(c) { TasksOrg.due(context, it) } }
}

/** The reply to [c], from the open tasks that [find] gets. Blocking. */
private fun dueReply(c: Command.TasksDue, find: (TasksOrg.Due) -> List<TasksOrg.Task>): Outcome {
    val today = LocalDate.now()
    fun on(from: LocalDate, days: Long = 1) = find(TasksOrg.Due(from, from.plusDays(days)))
    fun say(tasks: List<TasksOrg.Task>, some: Int, none: Int) = if (tasks.isEmpty()) tr(none) else tr(some, someOf(tasks.map { it.title }))
    val said = when (c.day) {
        TaskDay.TODAY -> {
            val late = find(TasksOrg.Due(overdue = true))
            // Something due at nine this morning is both: say it once, as overdue.
            val now = on(today).filter { t -> late.none { it.id == t.id } }
            listOfNotNull(
                if (now.isNotEmpty() || late.isEmpty()) say(now, R.string.tasks_today, R.string.tasks_none_today) else null,
                if (late.isNotEmpty()) say(late, R.string.tasks_overdue, R.string.tasks_none_overdue) else null,
            ).joinToString(" ")
        }
        TaskDay.TOMORROW -> say(on(today.plusDays(1)), R.string.tasks_tomorrow, R.string.tasks_none_tomorrow)
        TaskDay.WEEK -> say(on(today, 7), R.string.tasks_week, R.string.tasks_none_week)
        TaskDay.OVERDUE -> say(find(TasksOrg.Due(overdue = true)), R.string.tasks_overdue, R.string.tasks_none_overdue)
        TaskDay.DATE -> (c.date ?: today).let { day ->
            val tasks = on(day)
            if (tasks.isEmpty()) tr(R.string.tasks_none_day, dayText(day)) else tr(R.string.tasks_day, dayText(day), someOf(tasks.map { it.title }))
        }
    }
    return Outcome(said, kind = Kind.ANSWER)
}
