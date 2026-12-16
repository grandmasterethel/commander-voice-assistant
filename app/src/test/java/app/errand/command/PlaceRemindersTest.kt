package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class PlaceRemindersTest {
    private val p = CommandParser(wakePhrase = "hey commander", clock = { LocalDateTime.of(2026, 12, 13, 14, 0) })
    private fun parse(s: String) = p.parse(s)

    @Test fun textThenPlace() = assertEquals(NearReminder("Buy eggs", "supermarket"), parse("remind me to buy eggs when I go to the supermarket"))
    @Test fun placeThenText() = assertEquals(NearReminder("Buy eggs", "supermarket"), parse("remind me when I go to the supermarket to buy eggs"))
    @Test fun nearAChain() = assertEquals(NearReminder("Pick up your prescription", "cvs"), parse("remind me to pick up my prescription if I go near a CVS"))
    @Test fun ifFirst() = assertEquals(NearReminder("Get your prescription", "cvs"), parse("if I go near a CVS, remind me to get my prescription"))
    @Test fun whenImAt() = assertEquals(NearReminder("Return the books", "library on main street"), parse("remind me to return the books when I'm at the library on Main Street"))
    @Test fun whenIPass() = assertEquals(NearReminder("Buy stamps", "post office"), parse("remind me to buy stamps whenever I pass a post office"))

    @Test fun homeStaysOneOff() = assertEquals(PlaceReminder("Call mum", "home", false), parse("remind me to call mum when I get home"))
    @Test fun notAPlaceBed() = assertTrue(parse("remind me to take my pills when I go to bed") !is NearReminder)
    @Test fun notAPlaceFree() = assertTrue(parse("remind me to call Sam when I'm free") !is NearReminder)
    @Test fun timeReminderUnchanged() = assertTrue(parse("remind me to call Sam at 5 pm") is Reminder)

    @Test fun hourFromHome() = assertEquals(ApproachReminder("Start dinner", "home", 3600), parse("remind me to start dinner when I'm an hour away from home"))
    @Test fun minutesFromWork() = assertEquals(ApproachReminder("Text sam", "work", 1200), parse("remind me when I'm 20 minutes from the office to text Sam"))
    @Test fun withinHalfHour() = assertEquals(ApproachReminder("Preheat the oven", "home", 1800), parse("remind me to preheat the oven when I'm within half an hour of home"))
    @Test fun namedPlace() = assertEquals(ApproachReminder("Call the hotel", "the airport", 1800), parse("remind me to call the hotel when I'm 30 minutes from the airport"))

    // Phrasings from use in the car
    @Test fun whenHomeFirst() = assertEquals(PlaceReminder("Feed the cat", "home", false), parse("remind me when I get home to feed the cat"))
    @Test fun bareSetAReminder() = assertEquals(Reminder("", null), parse("set a reminder"))
    @Test fun bareRemindMe() = assertEquals(Reminder("", null), parse("remind me"))
    @Test fun setAReminderForTime() = assertEquals(Reminder("Call dave", LocalDateTime.of(2026, 12, 13, 17, 0)), parse("set a reminder for 5pm to call dave"))
    @Test fun setAReminderToThenTime() = assertEquals(Reminder("Call dave", LocalDateTime.of(2026, 12, 13, 17, 0)), parse("set a reminder to call dave at 5 pm"))

    // Answering a reminder that went off
    @Test fun done() = assertEquals(ReminderDone, parse("done"))
    @Test fun markItDone() = assertEquals(ReminderDone, parse("mark it as done"))
    @Test fun remindMeLater() = assertEquals(SnoozeReminder(null), parse("remind me later"))
    @Test fun later() = assertEquals(SnoozeReminder(null), parse("later"))
    @Test fun snoozeForAnHour() = assertEquals(SnoozeReminder(3600), parse("snooze it for an hour"))
    @Test fun remindMeAgainIn20() = assertEquals(SnoozeReminder(1200), parse("remind me again in 20 minutes"))
    @Test fun remindMeAboutItIn5() = assertEquals(SnoozeReminder(300), parse("remind me about it in 5 minutes"))
    @Test fun ordinaryReminderStillWorks() = assertEquals(Reminder("Call dave", LocalDateTime.of(2026, 12, 13, 15, 0)), parse("remind me at 3 pm to call dave"))
    @Test fun whatAreMyReminders() = assertEquals(ListReminders, parse("what are my reminders"))
    @Test fun showMyReminders() = assertEquals(ListReminders, parse("show me my reminders"))
}
