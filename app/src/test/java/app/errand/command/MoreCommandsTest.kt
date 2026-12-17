package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

/** Conversions, chance, notifications, travel time, place reminders, several commands at once, routines. */
class MoreCommandsTest {
    private val now = LocalDateTime.of(2026, 12, 12, 14, 0)
    private val p = CommandParser(wakePhrase = "hey commander", clock = { now },
        routines = mapOf("Good morning" to listOf("what's the weather", "what's on today"), "leaving work" to listOf("how long to get home and play music")))
    private fun parse(s: String) = p.parse(s)
    private fun all(s: String) = p.parseAll(s)

    @Before fun us() = Locale.setDefault(Locale.US)

    // ---- units ----
    // "What song is this?" goes to the song recognition app.
    @Test fun identifySong() {
        for (q in listOf("what song is this", "what's this song?", "what song is playing", "what's the name of this song", "who sings this",
            "shazam this", "identify this song", "what is this song called")) assertEquals(q, IdentifySong, parse(q))
    }
    @Test fun songQuestionsThatAreNot() {
        assertTrue(parse("what is a song") !is IdentifySong); assertTrue(parse("play this song again") !is IdentifySong)
    }

    // Podcasts are their own kind of request, for the podcast app.
    @Test fun podcastEpisode() = assertEquals(Command.PlayMedia("radiolab", MediaFocus.PODCAST), parse("play the latest episode of radiolab"))
    @Test fun podcastNamed() = assertEquals(Command.PlayMedia("radiolab", MediaFocus.PODCAST), parse("play the radiolab podcast"))
    @Test fun podcastCalled() = assertEquals(Command.PlayMedia("the daily", MediaFocus.PODCAST, "pocket casts"), parse("play the podcast the daily on pocket casts"))
    @Test fun podcastResume() = assertEquals(Command.PlayMedia("", MediaFocus.PODCAST), parse("resume my podcast"))
    @Test fun podcastAny() = assertEquals(Command.PlayMedia("", MediaFocus.PODCAST), parse("play a podcast"))
    @Test fun musicStaysMusic() = assertEquals(Command.PlayMedia("radiohead", MediaFocus.ANY), parse("play radiohead"))

    @Test fun milesToKm() = assertEquals(Convert(5.0, "mile", "kilometre"), parse("convert 5 miles to kilometers"))
    @Test fun whatsInKm() = assertEquals(Convert(10.0, "mile", "kilometre"), parse("what's 10 miles in km"))
    @Test fun cupsInLitre() = assertEquals(Convert(1.0, "litre", "cup"), parse("how many cups in a litre"))
    @Test fun ouncesInPounds() = assertEquals(Convert(2.0, "pound", "ounce"), parse("how many ounces are in 2 pounds"))
    @Test fun wordsNumber() = assertEquals(Convert(20.0, "kilogram", "pound"), parse("twenty kilograms in pounds"))
    @Test fun tempFtoC() = assertEquals(Convert(100.0, "fahrenheit", "celsius"), parse("what's 100 fahrenheit in celsius"))
    @Test fun degreesToF() = assertEquals(Convert(30.0, "celsius", "fahrenheit"), parse("30 degrees in fahrenheit"))
    @Test fun degreesCelsius() = assertEquals(Convert(30.0, "celsius", "fahrenheit"), parse("30 degrees celsius to fahrenheit"))
    @Test fun speed() = assertEquals(Convert(70.0, "mph", "kph"), parse("70 mph in km/h"))
    @Test fun secondsInDay() = assertEquals(Convert(1.0, "day", "second"), parse("how many seconds in a day"))
    @Test fun feetInMile() = assertEquals(Convert(1.0, "mile", "foot"), parse("how many feet are in a mile"))
    @Test fun half() = assertEquals(Convert(0.5, "gallon", "litre"), parse("half a gallon in litres"))
    @Test fun mismatchedKinds() = assertTrue(parse("5 miles in kilograms") !is Convert)
    @Test fun calcStillCalc() = assertTrue(parse("what's 5 plus 3") is Calculate)

    @Test fun convertMath() {
        val r = Units.convert(5.0, Units.unit("mile")!!, Units.unit("kilometre")!!)!!
        assertEquals("8.047", Units.format(r))
        assertEquals("37.78", Units.format(Units.convert(100.0, Units.unit("fahrenheit")!!, Units.unit("celsius")!!)!!))
        assertEquals("86,400", Units.format(86400.0))
        assertEquals("1 mile", Units.describe(1.0, Units.unit("mile")!!))
        assertEquals("5 miglia", Units.describe(5.0, Units.unit("mile")!!, "it"))
        assertEquals("8,047 kilómetros", Units.describe(8.04672, Units.unit("kilometre")!!, "es"))
        assertEquals("1,5 kilomètre", Units.describe(1.5, Units.unit("kilometre")!!, "fr"))
        assertEquals("86\u00A0400", Units.format(86400.0, "fr"))
        assertEquals("86.400", Units.format(86400.0, "it"))
        for (lang in listOf("fr", "it", "es", "de", "nl", "pt", "sv")) for (key in Units.keys()) assertTrue("$lang $key", UnitNames.of(key, lang) != null)
    }

    // ---- currency ----
    @Test fun dollarsToEuros() = assertEquals(ConvertCurrency(50.0, "USD", "EUR"), parse("50 dollars in euros"))
    @Test fun symbol() = assertEquals(ConvertCurrency(20.0, "USD", "GBP"), parse("what's \$20 in pounds"))
    @Test fun poundsCurrency() = assertEquals(ConvertCurrency(100.0, "GBP", "EUR"), parse("convert 100 pounds to euros"))
    @Test fun poundsWeight() = assertEquals(Convert(100.0, "pound", "kilogram"), parse("convert 100 pounds to kilograms"))
    @Test fun codes() = assertEquals(ConvertCurrency(10.0, "CHF", "JPY"), parse("10 chf to jpy"))
    @Test fun howManyYen() = assertEquals(ConvertCurrency(1.0, "USD", "JPY"), parse("how many yen in a dollar"))
    @Test fun canadian() = assertEquals(ConvertCurrency(40.0, "CAD", "USD"), parse("40 canadian dollars in us dollars"))

    // ---- chance ----
    @Test fun coin() = assertEquals(FlipCoin, parse("flip a coin"))
    @Test fun headsTails() = assertEquals(FlipCoin, parse("heads or tails"))
    @Test fun die() = assertEquals(RollDice(1, 6), parse("roll a die"))
    @Test fun twoDice() = assertEquals(RollDice(2, 6), parse("roll two dice"))
    @Test fun d20() = assertEquals(RollDice(1, 20), parse("roll a d20"))
    @Test fun sided() = assertEquals(RollDice(1, 12), parse("roll a twelve sided die"))
    @Test fun randomNumber() = assertEquals(RandomNumber(1, 100), parse("pick a random number"))
    @Test fun randomRange() = assertEquals(RandomNumber(1, 10), parse("pick a number between one and ten"))
    @Test fun randomFrom() = assertEquals(RandomNumber(5, 50), parse("random number from 5 to 50"))

    // ---- notifications ----
    @Test fun readNotifs() = assertEquals(ReadNotifications(), parse("read my notifications"))
    @Test fun readMessages() = assertEquals(ReadNotifications(NotificationKind.MESSAGES), parse("read my messages"))
    @Test fun anyNew() = assertEquals(ReadNotifications(NotificationKind.MESSAGES), parse("do I have any new messages"))
    @Test fun appMessages() = assertEquals(ReadNotifications(NotificationKind.MESSAGES, app = "whatsapp"), parse("read my WhatsApp messages"))
    @Test fun onApp() = assertEquals(ReadNotifications(NotificationKind.MESSAGES, app = "signal"), parse("any new messages on Signal"))
    @Test fun fromPerson() = assertEquals(ReadNotifications(NotificationKind.MESSAGES, from = "sam"), parse("read my texts from Sam"))
    @Test fun textMessages() = assertEquals(ReadNotifications(NotificationKind.MESSAGES), parse("read my text messages"))
    @Test fun emails() = assertEquals(ReadNotifications(NotificationKind.EMAILS), parse("check my email"))
    @Test fun whoMessaged() = assertEquals(ReadNotifications(NotificationKind.MESSAGES), parse("who messaged me"))
    @Test fun textingStillTexts() = assertTrue(parse("text Sam I'm on my way") is Text)

    // ---- travel time ----
    @Test fun howLongWork() = assertEquals(TravelTime("work"), parse("how long to get to work"))
    @Test fun howLongHome() = assertEquals(TravelTime("home"), parse("how long will it take to get home"))
    @Test fun walk() = assertEquals(TravelTime("the station", TravelMode.WALK), parse("how long does it take to walk to the station"))
    @Test fun howFar() = assertEquals(TravelTime("Leeds"), parse("how far is Leeds"))
    @Test fun howFarAway() = assertEquals(TravelTime("the airport"), parse("how far away is the airport from here"))
    @Test fun commute() = assertEquals(TravelTime("work"), parse("how long is my commute"))
    @Test fun byBike() = assertEquals(TravelTime("the park", TravelMode.BIKE), parse("how long to get to the park by bike"))
    @Test fun eta() = assertEquals(TravelTime("London"), parse("what's my eta to London"))
    @Test fun trafficStillRoute() = assertTrue(parse("what's the traffic like to work") is RouteOverview)

    // ---- place reminders ----
    @Test fun whenHome() = assertEquals(PlaceReminder("Call mum", "home", false), parse("remind me to call mum when I get home"))
    @Test fun whenLeaveWork() = assertEquals(PlaceReminder("Buy milk", "work", true), parse("remind me to buy milk when I leave work"))
    @Test fun placeFirst() = assertEquals(PlaceReminder("Take the bins out", "home", false), parse("remind me when I'm home to take the bins out"))
    @Test fun office() = assertEquals(PlaceReminder("Print the tickets", "work", false), parse("remind me to print the tickets when I get to the office"))
    @Test fun leaveHere() = assertEquals(PlaceReminder("Grab your keys", "here", true), parse("remind me to grab my keys when I leave here"))
    @Test fun timeReminderStill() = assertTrue(parse("remind me to call mum at 5 pm") is Reminder)

    // ---- several commands ----
    @Test fun twoCommands() = assertEquals(listOf(Flashlight(true), SetTimer(300)), all("turn on the flashlight and set a timer for 5 minutes"))
    @Test fun andThen() = assertEquals(listOf(Navigate("home"), PlayMedia("", app = null)), all("take me home and then play some music"))
    @Test fun three() = assertEquals(listOf(TellTime(), Battery(), Volume(LevelChange.UP)), all("what time is it and what's my battery and turn the volume up"))
    @Test fun bandName() = assertEquals(listOf(PlayMedia("salt and pepper")), all("play salt and pepper"))
    @Test fun bandThenTimer() = assertEquals(listOf(PlayMedia("salt and pepper"), SetTimer(600)), all("play salt and pepper and set a timer for 10 minutes"))
    @Test fun reminderKeepsAnd() = assertEquals(1, all("remind me to call mum and dad at 5 pm").size)
    @Test fun reminderBodyNotSplit() = assertEquals(1, all("remind me to call mum and text dad tomorrow").size)
    @Test fun numberRange() = assertEquals(listOf(RandomNumber(1, 10)), all("pick a number between 1 and 10"))
    @Test fun placeName() = assertEquals(1, all("navigate to marks and spencer").size)
    @Test fun single() = assertEquals(listOf(TellTime()), all("what time is it"))

    // ---- routines ----
    @Test fun routine() = assertEquals(listOf(Weather(null, 0), Agenda(now.toLocalDate())), all("good morning"))
    @Test fun routineWithWake() = assertEquals(2, all("Hey commander, good morning!").size)
    @Test fun runRoutine() = assertEquals(2, all("run my good morning routine").size)
    @Test fun routineStepSplits() = assertEquals(listOf(TravelTime("home"), PlayMedia("", app = null)), all("leaving work"))
}
