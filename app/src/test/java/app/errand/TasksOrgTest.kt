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
}
