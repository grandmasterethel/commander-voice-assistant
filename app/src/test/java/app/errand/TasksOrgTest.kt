package app.errand

import app.errand.command.Command
import app.errand.command.CommandParser
import app.errand.command.TaskDay
import app.errand.command.lang.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TasksOrgTest {
    private fun due(p: CommandParser, vararg cases: Pair<String, TaskDay>) = assertEquals("", cases.mapNotNull { (said, day) ->
        p.parse(said).takeIf { it != Command.TasksDue(day) }?.let { "$said → $it" } }.joinToString("\n"))
    private fun due(l: Language, today: List<String>, tomorrow: String, week: String, overdue: String) =
        due(CommandParser(emptyList(), "hey commander", language = l), *(today.map { it to TaskDay.TODAY } +
            listOf(tomorrow to TaskDay.TOMORROW, week to TaskDay.WEEK, overdue to TaskDay.OVERDUE)).toTypedArray())

    @Test fun whatsDue() = due(CommandParser(emptyList(), "hey commander"),
        "what's due today" to TaskDay.TODAY, "What's due?" to TaskDay.TODAY, "what is due tomorrow" to TaskDay.TOMORROW,
        "is anything due today" to TaskDay.TODAY, "do I have anything due this week" to TaskDay.WEEK,
        "what tasks do I have today" to TaskDay.TODAY, "what are my tasks for tomorrow" to TaskDay.TOMORROW,
        "which tasks are due this week" to TaskDay.WEEK, "what's overdue" to TaskDay.OVERDUE,
        "do I have any overdue tasks" to TaskDay.OVERDUE, "which tasks are overdue" to TaskDay.OVERDUE, "is anything overdue" to TaskDay.OVERDUE)

    @Test fun otherLanguages() {
        due(German, listOf("was ist heute fällig", "welche Aufgaben habe ich heute"), "was ist morgen fällig", "was ist diese Woche fällig", "was ist überfällig")
        due(French, listOf("quelles sont mes tâches pour aujourd'hui", "quelles tâches ai-je aujourd'hui"), "quelles sont mes tâches pour demain", "quelles sont mes tâches de cette semaine", "qu'est-ce qui est en retard")
        due(Italian, listOf("cosa scade oggi", "quali attività ho oggi"), "cosa scade domani", "cosa scade questa settimana", "cosa è in ritardo")
        due(Spanish, listOf("qué vence hoy", "qué tareas tengo para hoy"), "qué vence mañana", "qué vence esta semana", "qué tareas están atrasadas")
        due(Dutch, listOf("wat moet er vandaag af", "welke taken heb ik vandaag"), "wat moet er morgen af", "wat moet er deze week af", "wat is er te laat")
        due(Portuguese, listOf("o que vence hoje", "que tarefas tenho para hoje"), "o que vence amanhã", "o que vence esta semana", "o que está atrasado")
        due(Swedish, listOf("vad ska vara klart idag", "vilka uppgifter har jag idag"), "vad ska vara klart imorgon", "vad ska vara klart den här veckan", "vad är försenat")
    }

    @Test fun theListChosenInSettings() {
        assertEquals(7L, TasksOrg.chosen("To-do list", "", "tasks:7"))
        assertEquals(9L, TasksOrg.chosen("Einkaufsliste", "tasks:9", "tasks:7"))
        assertNull(TasksOrg.chosen("Shopping list", "", "tasks:7"))
        assertNull(TasksOrg.chosen("To-do list", "", "dav:/x"))
        assertNull(TasksOrg.chosen("Hardware list", "tasks:9", "tasks:7"))
        assertNull(NextcloudLists.decode("tasks:7", null))
    }

    @Test fun listsByName() {
        val lists = listOf(TasksOrg.TaskList(1, "Work", readOnly = true), TasksOrg.TaskList(2, "Hardware"), TasksOrg.TaskList(3, "Work"))
        assertEquals(2L, TasksOrg.named("Hardware list", lists)?.id)
        assertEquals("One that can be changed comes first", 3L, TasksOrg.named("Work list", lists)?.id)
        assertNull(TasksOrg.named("Garden list", lists))
    }

    // Wednesday
    private val now = java.time.LocalDateTime.of(2026, 12, 23, 14, 0)
    private fun note(text: String, list: String, day: Int, hour: Int? = null, month: Int = 12) =
        Command.Note(text, list, java.time.LocalDateTime.of(if (month < 12) 2027 else 2026, month, day, hour ?: 0, 0), hour != null)
    /** The date alone matters when no time was said. */
    private fun plain(c: Command) = if (c is Command.Note && !c.dueHasTime) c.copy(due = c.due?.toLocalDate()?.atStartOfDay()) else c
    private fun adds(l: Language?, vararg cases: Pair<String, Command.Note>) {
        val p = CommandParser(emptyList(), "hey commander", clock = { now }, language = l)
        assertEquals("", cases.mapNotNull { (said, want) -> plain(p.parse(said)).takeIf { it != want }?.let { "$said → $it (${l?.toEnglish(said)})" } }.joinToString("\n"))
    }

    @Test fun dueDates() = adds(null,
        "add pay rent to my to-do list for Friday" to note("Pay rent", "To-do list", 25),
        "add pay rent to my to-do list on the 1st" to note("Pay rent", "To-do list", 1, month = 1),
        "add call Anna to my work list due tomorrow at 5 pm" to note("Call Anna", "Work list", 24, 17),
        "add pay rent to my to-do list by December 30" to note("Pay rent", "To-do list", 30),
        "add pay rent due Friday to my to-do list" to note("Pay rent", "To-do list", 25),
        "add pay rent to my to-do list next week" to note("Pay rent", "To-do list", 30),
        "add pay rent to my to-do list today" to note("Pay rent", "To-do list", 23),
        // Not dates it's due by.
        "add call the plumber to my to-do list" to Command.Note("Call the plumber", "To-do list"),
        "add Friday's paper to my shopping list" to Command.Note("Friday's paper", "Shopping list"),
        "add book tomorrow's train to my to-do list" to Command.Note("Book tomorrow's train", "To-do list"))

    @Test fun aListsDay() {
        val p = CommandParser(emptyList(), "hey commander", clock = { now })
        fun check(l: String, vararg cases: Pair<String, Command>) = assertEquals("", cases.mapNotNull { (said, want) -> p.parse(said).takeIf { it != want }?.let { "$said → $it" } }.joinToString("\n"))
        val todo = "To-do list"
        check("en", "What's on my to-do list for tomorrow?" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "what's on my to-do list tomorrow" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "what is on my to-do list for today" to Command.TasksDue(TaskDay.TODAY, todo),
            "what's on my to-do list this week" to Command.TasksDue(TaskDay.WEEK, todo),
            "what's on my work list for Friday" to Command.TasksDue(TaskDay.DATE, "Work list", java.time.LocalDate.of(2026, 12, 25)),
            "what's on tomorrow's to-do list" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "what's overdue on my to-do list" to Command.TasksDue(TaskDay.OVERDUE, todo),
            "what's due tomorrow on my to-do list" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "do I have anything on my to-do list for tomorrow" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "read me my to-do list for tomorrow" to Command.TasksDue(TaskDay.TOMORROW, todo),
            "what's due on Friday" to Command.TasksDue(TaskDay.DATE, null, java.time.LocalDate.of(2026, 12, 25)),
            // As before.
            "what's on my to-do list" to Command.ReadList(todo),
            "what's due tomorrow" to Command.TasksDue(TaskDay.TOMORROW))
        assertEquals(true, p.parse("what's on my calendar tomorrow") is Command.ShowCalendar || p.parse("what's on my calendar tomorrow").toString().contains("Agenda"))
        assertEquals("the calendar still answers", p.parse("what's on my calendar tomorrow"), p.parse("what's on tomorrow"))
        for ((l, said, list) in listOf(Triple(German, "was steht auf meiner Aufgabenliste für morgen", "Aufgabenliste"), Triple(French, "qu'est-ce qu'il y a sur ma liste de tâches pour demain", "Liste de tâches"),
            Triple(Italian, "cosa c'è sulla lista delle cose da fare per domani", "Lista delle cose da fare"), Triple(Spanish, "qué hay en mi lista de tareas para mañana", "Lista de tareas"),
            Triple(Dutch, "wat staat er op mijn takenlijst voor morgen", "Takenlijst"), Triple(Portuguese, "o que tem na minha lista de tarefas para amanhã", "Lista de tarefas"),
            Triple(Swedish, "vad står på uppgiftslistan för imorgon", "Uppgiftslistan")))
            assertEquals(said, Command.TasksDue(TaskDay.TOMORROW, list), CommandParser(emptyList(), "hey commander", clock = { now }, language = l).parse(said))
    }

    @Test fun nextcloudDueDates() {
        fun item(name: String, due: String) = NextcloudItems.Item(name, name, false, extra = "BEGIN:VCALENDAR\r\nBEGIN:VTODO\r\nSUMMARY:$name\r\n$due\r\nEND:VTODO\r\nEND:VCALENDAR\r\n")
        val zone = java.time.ZoneId.systemDefault().id
        val items = listOf(item("none", "STATUS:NEEDS-ACTION"), item("friday", "DUE;VALUE=DATE:20261225"), item("late", "DUE;VALUE=DATE:20261220"),
            item("evening", "DUE;TZID=$zone:20261223T200000"), item("morning", "DUE;TZID=$zone:20261223T090000"))
        val today = now.toLocalDate()
        fun names(d: TasksOrg.Due) = NextcloudItems.due(items, d, now).map { it.title }
        assertEquals(listOf("morning", "evening"), names(TasksOrg.Due(today, today.plusDays(1))))
        assertEquals(listOf("late", "morning"), names(TasksOrg.Due(overdue = true)))
        assertEquals(listOf("morning", "evening", "friday"), names(TasksOrg.Due(today, today.plusDays(7))))
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 24, 22, 0, 0, 0, java.time.ZoneOffset.UTC).withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime(),
            NextcloudItems.dueOf(item("utc", "DUE:20261224T220000Z").extra)?.first)
    }

    @Test fun addMisheard() {
        adds(null,
            "and pay rent to my to-do list for tomorrow" to note("Pay rent", "To-do list", 24),
            "And call the plumber to my to-do list" to Command.Note("Call the plumber", "To-do list"),
            "hey commander and call the plumber to my to do list" to Command.Note("Call the plumber", "To do list"),
            "had milk to my shopping list" to Command.Note("Milk", "Shopping list"),
            "and nails to the hardware list" to Command.Note("Nails", "Hardware list"),
            "call the plumber to my to-do list" to Command.Note("Call the plumber", "To-do list"),
            "pay rent to my two do list" to Command.Note("Pay rent", "To-do list"),
            "put pay rent on my to-do list for tomorrow" to note("Pay rent", "To-do list", 24))
        // Everything else that starts with "and", or with a verb of its own, is as it was.
        val p = CommandParser(emptyList(), "hey commander", clock = { now })
        assertEquals(Command.Call("the plumber"), p.parse("and call the plumber"))
        assertEquals(Command.ReadList("Shopping list"), p.parse("and what's on my shopping list"))
        assertEquals(Command.ListItemDone("Milk", "Shopping list", true), p.parse("and take milk off my shopping list"))
        assertEquals(p.parse("remind me to add milk to my shopping list"), p.parse("and remind me to add milk to my shopping list"))
        assertEquals(2, p.parseAll("set a timer for 5 minutes and add milk to my shopping list").size)
        assertEquals(p.parseAll("set a timer for 5 minutes and add milk to my shopping list"), p.parseAll("set a timer for 5 minutes and and milk to my shopping list"))
    }

    @Test fun dueDatesInOtherLanguages() {
        adds(German, "setz Miete zahlen auf die Aufgabenliste für Freitag" to note("Miete zahlen", "Aufgabenliste", 25),
            "füge Miete zahlen zur Aufgabenliste für morgen hinzu" to note("Miete zahlen", "Aufgabenliste", 24),
            "füge Milch zur Einkaufsliste hinzu" to Command.Note("Milch", "Einkaufsliste"))
        adds(French, "ajoute payer le loyer à ma liste de tâches pour vendredi" to note("Payer le loyer", "Liste de tâches", 25),
            "ajoute payer le loyer à ma liste de tâches pour demain à 17 heures" to note("Payer le loyer", "Liste de tâches", 24, 17),
            "ajoute du lait à ma liste de courses" to Command.Note("Du lait", "Liste de courses"))
        adds(Italian, "aggiungi pagare l'affitto alla lista delle cose da fare per venerdì" to note("Pagare l'affitto", "Lista delle cose da fare", 25),
            "aggiungi pagare l'affitto alla lista delle cose da fare entro domani" to note("Pagare l'affitto", "Lista delle cose da fare", 24))
        adds(Spanish, "añade pagar el alquiler a la lista de tareas para el viernes" to note("Pagar el alquiler", "Lista de tareas", 25),
            "añade pagar el alquiler a la lista de tareas para mañana" to note("Pagar el alquiler", "Lista de tareas", 24))
        adds(Dutch, "zet huur betalen op de takenlijst voor vrijdag" to note("Huur betalen", "Takenlijst", 25),
            "zet huur betalen op mijn takenlijst voor morgen" to note("Huur betalen", "Takenlijst", 24))
        adds(Portuguese, "adiciona pagar a renda na lista de tarefas para sexta-feira" to note("Pagar a renda", "Lista de tarefas", 25),
            "adiciona pagar a renda na lista de tarefas para amanhã" to note("Pagar a renda", "Lista de tarefas", 24))
        adds(Swedish, "lägg till betala hyran på uppgiftslistan till fredag" to note("Betala hyran", "Uppgiftslistan", 25),
            "lägg till betala hyran på uppgiftslistan till imorgon" to note("Betala hyran", "Uppgiftslistan", 24))
    }

    @Test fun dueDatesOnNextcloud() {
        val at = java.time.ZonedDateTime.of(2026, 12, 25, 17, 0, 0, 0, java.time.ZoneOffset.UTC)
        assertEquals(true, "DUE;VALUE=DATE:20261225\r\n" in Nextcloud.vtodo("a", "Pay rent", at, at))
        assertEquals(true, "DUE:20261225T170000Z\r\n" in Nextcloud.vtodo("a", "Pay rent", at, at, timed = true))
        assertEquals(false, "DUE" in Nextcloud.vtodo("a", "Pay rent", at))
    }
}
