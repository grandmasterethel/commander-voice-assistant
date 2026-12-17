package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime
import java.util.Calendar

class CommandParserTest {
    private var clock = LocalTime.of(14, 0)
    private val p = CommandParser(wakePhrase = "hey google", clock = { java.time.LocalDate.of(2026, 12, 12).atTime(clock) })
    private fun parse(s: String) = p.parse(s)

    // ---- timers ----
    @Test fun timerDigits() = assertEquals(SetTimer(300), parse("Set a timer for 5 minutes."))
    @Test fun timerWords() = assertEquals(SetTimer(1500), parse("set a timer for twenty five minutes"))
    @Test fun timerCompound() = assertEquals(SetTimer(5400), parse("timer for 1 hour and 30 minutes"))
    @Test fun timerHalfHour() = assertEquals(SetTimer(1800), parse("set a timer for half an hour"))
    @Test fun timerAndAHalf() = assertEquals(SetTimer(90), parse("set a timer for a minute and a half"))
    @Test fun timerHourAndAHalf() = assertEquals(SetTimer(5400), parse("set a timer for an hour and a half"))
    @Test fun timerHyphen() = assertEquals(SetTimer(600), parse("Set a 10-minute timer"))
    @Test fun timerSeconds() = assertEquals(SetTimer(90), parse("ninety second timer"))
    @Test fun timerBareNumber() = assertEquals(SetTimer(600), parse("set a timer for 10"))
    @Test fun timerLabelBefore() = assertEquals(SetTimer(600, "pasta"), parse("set a pasta timer for 10 minutes"))
    @Test fun timerLabelAfter() = assertEquals(SetTimer(720, "eggs"), parse("set a timer for 12 minutes called eggs"))
    @Test fun timerLabelFor() = assertEquals(SetTimer(1200, "pizza"), parse("set a timer for 20 minutes for the pizza"))
    @Test fun remindMe() = assertEquals(SetTimer(600, "check the oven"), parse("remind me in 10 minutes to check the oven"))
    @Test fun timerNoLength() = assertEquals(SetTimer(0), parse("set a timer"))
    @Test fun cancelTimer() = assertEquals(CancelTimer, parse("cancel the timer"))
    @Test fun stopTimer() = assertEquals(CancelTimer, parse("stop timer"))
    @Test fun showTimers() = assertEquals(ShowTimers, parse("how much time is left on my timer"))
    @Test fun politeTimer() = assertEquals(SetTimer(180), parse("Hey Google, can you please set a timer for three minutes thanks"))

    // ---- alarms ----
    @Test fun alarmAm() = assertEquals(SetAlarm(7, 30, null), parse("Set an alarm for 7:30 a.m."))
    @Test fun alarmPmWords() = assertEquals(SetAlarm(18, 15, null), parse("set an alarm for six fifteen pm"))
    @Test fun alarmBareHourNextOccurrenceEvening() { clock = LocalTime.of(14, 0); assertEquals(SetAlarm(19, 0, null), parse("alarm at 7")) }
    @Test fun alarmBareHourNextOccurrenceMorning() { clock = LocalTime.of(22, 0); assertEquals(SetAlarm(7, 0, null), parse("set alarm for 7")) }
    @Test fun alarmOclock() { clock = LocalTime.of(22, 0); assertEquals(SetAlarm(6, 0, null), parse("wake me up at six o'clock")) }
    @Test fun alarmMorning() = assertEquals(SetAlarm(6, 0, null), parse("wake me up at 6 in the morning"))
    @Test fun alarmSevenThirty() { clock = LocalTime.of(23, 0); assertEquals(SetAlarm(7, 30, null), parse("set an alarm for seven thirty")) }
    @Test fun alarmOhFive() { clock = LocalTime.of(23, 0); assertEquals(SetAlarm(6, 5, null), parse("alarm for six oh five")) }
    @Test fun alarmGlued() = assertEquals(SetAlarm(19, 30, null), parse("set an alarm for 730 pm"))
    @Test fun alarmHalfPast() { clock = LocalTime.of(23, 0); assertEquals(SetAlarm(6, 30, null), parse("set an alarm for half past six")) }
    @Test fun alarmQuarterTo() { clock = LocalTime.of(23, 0); assertEquals(SetAlarm(6, 45, null), parse("alarm at quarter to seven")) }
    @Test fun alarmNoon() = assertEquals(SetAlarm(12, 0, null), parse("set an alarm for noon"))
    @Test fun alarm24h() = assertEquals(SetAlarm(17, 45, null), parse("set an alarm for 17:45"))
    @Test fun alarmRelative() { clock = LocalTime.of(14, 10); assertEquals(SetAlarm(14, 30, null), parse("set an alarm for 20 minutes from now")) }
    @Test fun alarmIn() { clock = LocalTime.of(14, 10); assertEquals(SetAlarm(15, 40, null), parse("wake me up in an hour and a half")) }
    @Test fun alarmLabel() = assertEquals(SetAlarm(8, 0, "take medicine"), parse("set an alarm for 8 am called take medicine"))
    @Test fun alarmWeekdays() = assertEquals(
        SetAlarm(6, 30, null, listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)),
        parse("set an alarm for 6:30 am every weekday"))
    @Test fun alarmEveryMonday() = assertEquals(SetAlarm(9, 0, null, listOf(Calendar.MONDAY, Calendar.WEDNESDAY)), parse("alarm 9 am every monday and wednesday"))
    @Test fun alarmOneOffDay() = assertEquals(SetAlarm(9, 0, null, day = java.time.LocalDate.of(2026, 12, 18)), parse("set an alarm for 9 am on friday"))
    @Test fun alarmNoTime() = assertEquals(SetAlarm(null, null), parse("set an alarm"))
    @Test fun showAlarms() = assertEquals(ShowAlarms, parse("what alarms do I have"))
    @Test fun cancelAlarm() = assertEquals(CancelAlarm(false), parse("cancel my alarm"))
    @Test fun cancelAllAlarms() = assertEquals(CancelAlarm(true), parse("delete all alarms"))
    @Test fun snooze() = assertEquals(SnoozeAlarm, parse("snooze the alarm"))

    // ---- music ----
    @Test fun playArtistOnApp() = assertEquals(PlayMedia("Radiohead", app = "spotify"), parse("Play Radiohead on Spotify"))
    @Test fun playSongByArtist() = assertEquals(
        PlayMedia("Paranoid Android Radiohead", MediaFocus.SONG, artist = "Radiohead", title = "Paranoid Android"),
        parse("play Paranoid Android by Radiohead"))
    @Test fun playSongByArtistOnApp() = assertEquals(
        PlayMedia("Hey Jude The Beatles", MediaFocus.SONG, "youtube music", artist = "The Beatles", title = "Hey Jude"),
        parse("play the song Hey Jude by The Beatles on YouTube Music"))
    @Test fun playAlbum() = assertEquals(
        PlayMedia("Abbey Road The Beatles", MediaFocus.ALBUM, artist = "The Beatles", album = "Abbey Road"),
        parse("play the album Abbey Road by The Beatles"))
    @Test fun playPlaylist() = assertEquals(PlayMedia("workout", MediaFocus.PLAYLIST, playlist = "workout"), parse("listen to my workout playlist"))
    @Test fun playMusic() = assertEquals(PlayMedia(""), parse("play some music"))
    @Test fun playMusicOnPandora() = assertEquals(PlayMedia("", app = "pandora"), parse("play music on Pandora"))
    @Test fun playRadio() = assertEquals(PlayMedia("classic rock radio", app = "pandora"), parse("play classic rock radio on pandora"))
    @Test fun playNumbersKept() = assertEquals(PlayMedia("One Direction"), parse("play One Direction"))
    @Test fun playOnNotAnApp() = assertEquals(PlayMedia("Rain on Me"), parse("play Rain on Me"))
    @Test fun pause() = assertEquals(Transport(TransportAction.PAUSE), parse("pause the music"))
    @Test fun stop() = assertEquals(Transport(TransportAction.PAUSE), parse("stop"))
    @Test fun resume() = assertEquals(Transport(TransportAction.PLAY), parse("resume"))
    @Test fun playAlone() = assertEquals(Transport(TransportAction.PLAY), parse("play"))
    @Test fun skip() = assertEquals(Transport(TransportAction.NEXT), parse("skip this song"))
    @Test fun next() = assertEquals(Transport(TransportAction.NEXT), parse("next track"))
    @Test fun previous() = assertEquals(Transport(TransportAction.PREVIOUS), parse("previous song"))

    // ---- navigation ----
    @Test fun navigateTo() = assertEquals(Navigate("1600 Amphitheatre Parkway"), parse("navigate to 1600 Amphitheatre Parkway"))
    @Test fun takeMeHome() = assertEquals(Navigate("home"), parse("take me home"))
    @Test fun directionsToWork() = assertEquals(Navigate("work"), parse("directions to work"))
    @Test fun walking() = assertEquals(Navigate("the library", TravelMode.WALK), parse("how do I get to the library by foot"))
    @Test fun walkingDirections() = assertEquals(Navigate("Central Park", TravelMode.WALK), parse("get walking directions to Central Park"))
    @Test fun bike() = assertEquals(Navigate("the beach", TravelMode.BIKE), parse("take me to the beach by bike"))
    @Test fun transit() = assertEquals(Navigate("downtown", TravelMode.TRANSIT), parse("directions to downtown by bus"))

    // ---- other ----
    @Test fun dismiss() = assertEquals(Dismiss, parse("never mind"))
    @Test fun unknown() = assertEquals(Unknown("who is the president of france"), parse("who is the president of france"))
}
