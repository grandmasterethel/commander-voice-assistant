package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Requests with an extra detail (a place, a day, a device, a person) that Commander used to drop, answering a
 * different question with confidence ("what time is it in London" → the local time). Each must keep the detail,
 * or fall through to Unknown (Home Assistant or a search) instead.
 */
class DroppedDetailsTest {
    // Saturday 12 December 2026, 2 pm
    private val p = CommandParser(wakePhrase = "hey google", clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) })
    private fun parse(s: String) = p.parse(s)
    private fun d(day: Int, month: Int = 12, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test fun dateTomorrow() = assertEquals(TellDate(d(13)), parse("what's the date tomorrow"))
    @Test fun dateNextFriday() = assertEquals(TellDate(d(18)), parse("what's the date next friday"))
    @Test fun dateInDays() = assertEquals(TellDate(d(15)), parse("what's the date in three days"))
    @Test fun dayYesterday() = assertEquals(TellDate(d(11)), parse("what day was yesterday"))
    @Test fun dateInPlace() = assertEquals(TellDate(place = "sydney"), parse("what day is it in sydney"))
    @Test fun timeOnCoast() = assertEquals(TellTime("the east coast"), parse("what's the time on the east coast"))
    @Test fun eastCoastZone() = assertEquals("America/New_York", TimeZones.zoneFor("the east coast")?.id)

    @Test fun batteryOtherDevice() = assertEquals(Battery("headphones"), parse("what's the battery on my headphones"))
    @Test fun batteryWatch() = assertEquals(Battery("watch"), parse("how much battery does my watch have"))
    @Test fun charging() = assertEquals(Battery(), parse("is my phone charging"))

    @Test fun alarmTomorrowMorning() = assertEquals(SetAlarm(6, 30, day = d(13)), parse("set an alarm for 6:30 tomorrow"))
    @Test fun alarmTomorrowAfternoon() = assertEquals(SetAlarm(17, 0, day = d(13)), parse("alarm at 5 tomorrow afternoon"))
    @Test fun alarmOnMonday() = assertEquals(SetAlarm(6, 30, day = d(14)), parse("set an alarm for 6:30 on monday"))
    @Test fun cancelAlarmAtTime() = assertEquals(CancelAlarm(false, 7, 0), parse("cancel my 7 am alarm"))
    @Test fun timerUntil() = assertEquals(SetTimer(3600), parse("set a timer until 3 pm"))

    @Test fun weatherWeek() = assertEquals(Weather("london", 0, week = true), parse("what's the weather in london next week"))
    @Test fun weatherPast() = assertEquals(-1, (parse("what was the weather yesterday") as Weather).dayOffset)
    @Test fun weatherRoom() = assertTrue(parse("what's the temperature in the bedroom") is Unknown)
    @Test fun weatherGarden() = assertTrue(parse("is it cold in the garden") is Unknown)
    @Test fun weatherAtWork() = assertEquals("work", (parse("what's the weather like at work") as Weather).place)
    @Test fun uvIsNotCalendar() = assertTrue(parse("what's the uv index tomorrow") is Unknown)

    @Test fun nextMeetingWith() = assertEquals(NextEvent(false, "ted"), parse("what's my next meeting with ted"))
    @Test fun nextAppointmentTomorrow() = assertEquals(Agenda(d(13)), parse("when is my next appointment tomorrow"))
    @Test fun eventLength() = assertEquals(CreateEvent("Meeting", LocalDateTime.of(2026, 12, 13, 15, 0), true, 120),
        parse("schedule a meeting tomorrow at 3 pm for 2 hours"))

    @Test fun repeatingReminder() = assertEquals(Reminder("Take the bins out", LocalDateTime.of(2026, 12, 15, 19, 0), "every tuesday"),
        parse("remind me to take the bins out every tuesday at 7 pm"))
    @Test fun reminderNextWeek() = assertEquals(Reminder("Call the bank", LocalDateTime.of(2026, 12, 19, 9, 0)), parse("remind me next week to call the bank"))
    @Test fun remindersForTomorrow() = assertEquals(ListReminders, parse("what are my reminders for tomorrow"))
    @Test fun addToList() = assertEquals(Note("Eggs", "Shopping list"), parse("add eggs to my shopping list"))

    @Test fun previousSong() = assertEquals(Transport(TransportAction.PREVIOUS), parse("go back to the previous song"))
    @Test fun songAgain() = assertEquals(Transport(TransportAction.PREVIOUS), parse("play this song again"))
    @Test fun tvVolumeIsNotPhone() = assertTrue(parse("turn up the volume on the tv") is Unknown)
    @Test fun muteRinger() = assertEquals(Ringer(RingerMode.SILENT), parse("mute the ringer"))

    @Test fun avoidMotorways() = assertEquals(Navigate("home", avoid = "h"), parse("navigate home avoiding motorways"))
    @Test fun avoidTolls() = assertEquals(Navigate("the airport", avoid = "t"), parse("directions to the airport avoiding tolls"))
    @Test fun via() = assertEquals(Navigate("london", via = "oxford"), parse("navigate to london via oxford"))
    @Test fun inTraffic() = assertEquals(TravelTime("london"), parse("how long does it take to drive to london in traffic"))

    @Test fun callOnSpeaker() = assertEquals(Call("ted"), parse("call ted on speaker"))
    @Test fun callMobile() = assertEquals(Call("ted"), parse("call ted's mobile"))
    @Test fun callAtWork() = assertEquals(Call("mum"), parse("call mum at work"))
    @Test fun messageOnSignal() = assertEquals(Text("ted", "i'll be there at 5", app = "signal"), parse("message ted on signal i'll be there at 5"))
    @Test fun emailSubject() = assertEquals(Email("ted", "Hello", null), parse("send an email to ted with subject hello"))
    @Test fun anotherWord() = assertEquals(Define("happy", synonyms = true), parse("what's another word for happy"))
    @Test fun bothToggles() = assertEquals(listOf(Toggle(PhoneSetting.BLUETOOTH, true), Toggle(PhoneSetting.WIFI, true)), p.parseAll("turn on bluetooth and wifi"))
}
