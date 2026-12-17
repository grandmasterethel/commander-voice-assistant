package app.errand.command

import app.errand.command.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Fixed "now": Saturday 12 December 2026, 14:00. */
class ExtendedCommandsTest {
    private val now = LocalDateTime.of(2026, 12, 12, 14, 0)
    private val p = CommandParser(wakePhrase = "hey google", clock = { now })
    private fun parse(s: String) = p.parse(s)
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m)

    // ---- phone controls ----
    @Test fun flashOn() = assertEquals(Flashlight(true), parse("Turn on my flashlight"))
    @Test fun flashOff() = assertEquals(Flashlight(false), parse("turn the flashlight off"))
    @Test fun torch() = assertEquals(Flashlight(true), parse("torch on"))
    @Test fun wifiOff() = assertEquals(Toggle(PhoneSetting.WIFI, false), parse("Turn off Wi-Fi"))
    @Test fun bluetoothOn() = assertEquals(Toggle(PhoneSetting.BLUETOOTH, true), parse("turn bluetooth on"))
    @Test fun nfc() = assertEquals(Toggle(PhoneSetting.NFC, true), parse("turn on NFC"))
    @Test fun enableAirplane() = assertEquals(Toggle(PhoneSetting.AIRPLANE, true), parse("enable airplane mode"))
    @Test fun dnd() = assertEquals(Toggle(PhoneSetting.DO_NOT_DISTURB, true), parse("turn on do not disturb"))
    @Test fun volUp() = assertEquals(Volume(LevelChange.UP), parse("increase the volume"))
    @Test fun volDown() = assertEquals(Volume(LevelChange.DOWN), parse("turn the volume down"))
    @Test fun volSet() = assertEquals(Volume(LevelChange.SET, 40), parse("set volume to 40%"))
    @Test fun volSetWords() = assertEquals(Volume(LevelChange.SET, 50), parse("set the volume to five"))
    @Test fun volMute() = assertEquals(Volume(LevelChange.MUTE), parse("mute the volume"))
    @Test fun muteBare() = assertEquals(Volume(LevelChange.MUTE), parse("mute"))
    @Test fun louder() = assertEquals(Volume(LevelChange.UP), parse("turn it up"))
    @Test fun ringVol() = assertEquals(Volume(LevelChange.MAX, stream = AudioStream.RING), parse("set ringer volume to max"))
    @Test fun alarmVol() = assertEquals(Volume(LevelChange.DOWN, stream = AudioStream.ALARM), parse("lower the alarm volume"))
    @Test fun brightUp() = assertEquals(Brightness(LevelChange.UP), parse("Increase brightness"))
    @Test fun brightDown() = assertEquals(Brightness(LevelChange.DOWN), parse("decrease the brightness"))
    @Test fun brightSet() = assertEquals(Brightness(LevelChange.SET, 70), parse("set brightness to 70 percent"))
    @Test fun brightMax() = assertEquals(Brightness(LevelChange.MAX), parse("turn the brightness all the way up"))
    @Test fun autoBright() = assertEquals(Brightness(LevelChange.AUTO_OFF), parse("turn off adaptive brightness"))
    @Test fun vibrate() = assertEquals(Ringer(RingerMode.VIBRATE), parse("put my phone on vibrate"))
    @Test fun silent() = assertEquals(Ringer(RingerMode.SILENT), parse("put the phone on silent"))
    @Test fun selfie() = assertEquals(TakePhoto(selfie = true), parse("Take a selfie"))
    @Test fun picture() = assertEquals(TakePhoto(selfie = false), parse("take a picture"))
    @Test fun video() = assertEquals(TakePhoto(selfie = false, video = true), parse("record a video"))
    @Test fun screenshot() = assertEquals(Screenshot, parse("take a screenshot"))
    @Test fun lock() = assertEquals(LockScreen, parse("lock the phone"))
    @Test fun findPhone() = assertEquals(FindPhone, parse("find my phone"))
    @Test fun battery() = assertEquals(Battery(), parse("how much battery do I have left"))

    // ---- info ----
    @Test fun time() = assertEquals(TellTime(), parse("what time is it"))
    @Test fun date() = assertEquals(TellDate(), parse("what's the date today"))
    @Test fun math() = assertEquals(Calculate("15 * 37", "what's 15 times 37"), parse("what's 15 times 37"))
    @Test fun spokenMath() {
        fun expr(s: String) = (parse(s) as Calculate).expression
        assertEquals("17.5 %of 2340", expr("what's seventeen and a half percent of two thousand three hundred and forty"))
        assertEquals("17.5 %of 2340", expr("what's seventeen point five percent of two thousand three hundred and forty"))
        assertEquals("2005 * 2", expr("what is two thousand and five times two"))
        assertEquals("5000 + 3000", expr("what's five thousand and three thousand"))
        assertEquals("2003340 / 10", expr("what's two million three thousand three hundred and forty divided by ten"))
        assertEquals("0.5 * 8", expr("what's point five times eight"))
        assertEquals("12 + 13", expr("what's twelve and thirteen"))
    }
    @Test fun percentOf() { val c = parse("what is 2.65 percent of 2,045") as Calculate; assertEquals(54.1925, Calc.eval(c.expression), 1e-9) }
    @Test fun sqrt() { val c = parse("square root of 144") as Calculate; assertEquals(12.0, Calc.eval(c.expression), 0.0) }
    @Test fun squared() { val c = parse("what's 12 squared") as Calculate; assertEquals(144.0, Calc.eval(c.expression), 0.0) }
    @Test fun divide() { val c = parse("what is 100 divided by 8") as Calculate; assertEquals("12.5", Calc.format(Calc.eval(c.expression))) }
    @Test fun precedence() = assertEquals(14.0, Calc.eval("2 + 3 * 4"), 0.0)
    @Test fun weather() = assertEquals(Weather(null, 0), parse("what's the weather"))
    @Test fun weatherTomorrow() = assertEquals(Weather(null, 1), parse("what's the weather tomorrow"))
    @Test fun weatherPlace() = assertEquals(Weather("london", 0), parse("what's the weather in London"))
    @Test fun weatherPlaceDay() = assertEquals(Weather("paris", 1), parse("weather in Paris tomorrow"))
    @Test fun umbrella() = assertEquals(Weather(null, 0, WeatherQuestion.RAIN), parse("do I need an umbrella today"))
    @Test fun willItRain() = assertEquals(Weather(null, 1, WeatherQuestion.RAIN), parse("will it rain tomorrow"))
    @Test fun snowFriday() = assertEquals(Weather(null, 6, WeatherQuestion.SNOW), parse("is it going to snow on friday"))
    @Test fun define() = assertEquals(Define("serendipity"), parse("define serendipity"))
    @Test fun whatDoesMean() = assertEquals(Define("ubiquitous"), parse("what does ubiquitous mean"))
    @Test fun synonyms() = assertEquals(Define("happy", synonyms = true), parse("synonyms for happy"))
    @Test fun search() = assertEquals(WebSearch("pizza recipes"), parse("search for pizza recipes"))
    @Test fun google() = assertEquals(WebSearch("how tall is mount everest"), parse("google how tall is mount everest"))
    @Test fun images() = assertEquals(ImageSearch("otters"), parse("show me pictures of otters"))
    @Test fun unknownQuestion() = assertTrue(parse("who is the president of france") is Unknown)

    // ---- communication (parse only) ----
    @Test fun call() = assertEquals(Call("mom"), parse("call mom"))
    @Test fun callMobile() = assertEquals(Call("Jane Smith"), parse("call Jane Smith on her mobile"))
    @Test fun callNumber() = assertEquals(Call("555 123 4567"), parse("call 555 123 4567"))
    @Test fun giveCall() = assertEquals(Call("dad"), parse("give dad a call"))
    @Test fun textSaying() = assertEquals(Text("Sam", "I'm running late", app = "sms"), parse("text Sam saying I'm running late"))
    @Test fun textCombined() = assertEquals(Text(null, null, combined = "Sam I'm running late", app = "sms"), parse("text Sam I'm running late"))
    @Test fun sendText() = assertEquals(Text("Alex", "on my way", app = "sms"), parse("send a text to Alex saying on my way"))
    @Test fun whatsapp() = assertEquals(Text("Alex", "on my way", app = "whatsapp"), parse("send a message to Alex saying on my way on WhatsApp"))
    @Test fun sendXAText() = assertEquals(Text("mom", "happy birthday", app = "sms"), parse("send mom a text saying happy birthday"))
    // No message given: the executor asks "What's the message?".
    @Test fun sendMessageToNoBody() = assertEquals(Text(null, null, combined = "Bob"), parse("send message to Bob"))
    @Test fun messageToNoBody() = assertEquals(Text(null, null, combined = "Bob"), parse("message to Bob"))
    @Test fun sendSignalMessageTo() = assertEquals(Text(null, null, combined = "Bob", app = "signal"), parse("send a Signal message to Bob"))
    @Test fun signalMessageTo() = assertEquals(Text(null, null, combined = "Bob", app = "signal"), parse("Signal message to Bob"))
    @Test fun sendSmsTo() = assertEquals(Text(null, null, combined = "Bob", app = "sms"), parse("send SMS to Bob"))
    @Test fun sendXAWhatsApp() = assertEquals(Text("Bob", null, app = "whatsapp"), parse("send Bob a WhatsApp message"))
    @Test fun spokenAppWinsOverKind() = assertEquals(Text("Alex", "hi", app = "whatsapp"), parse("send a Signal message to Alex saying hi on WhatsApp"))
    // "text"/"SMS" go to the SMS app; a plain "message" goes to the chosen messenger (app null); named apps win.
    @Test fun messageGoesToMessenger() = assertEquals(Text("Alex", "on my way"), parse("message Alex saying on my way"))
    @Test fun sendAMessage() = assertEquals(Text("Alex", "hi"), parse("send a message to Alex saying hi"))
    @Test fun sendXAMessage() = assertEquals(Text("mom", null), parse("send mom a message"))
    @Test fun textMessageIsSms() = assertEquals(Text(null, null, combined = "Bob", app = "sms"), parse("send a text message to Bob"))
    @Test fun telegramMessage() = assertEquals(Text(null, null, combined = "Bob", app = "telegram"), parse("send a Telegram message to Bob"))
    @Test fun facebookMessengerSuffix() = assertEquals(Text("Bob", "hi", app = "messenger"), parse("message Bob saying hi on Facebook Messenger"))
    @Test fun onMessengerSuffix() = assertEquals(Text("Bob", "hi", app = "messenger"), parse("send a message to Bob saying hi on Messenger"))
    @Test fun instagramMessage() = assertEquals(Text("Sam", null, app = "instagram"), parse("send Sam an Instagram message"))
    @Test fun kikTo() = assertEquals(Text(null, null, combined = "Sam", app = "kik"), parse("send a kik to Sam"))
    @Test fun email() = assertEquals(Email("Jo", "Dinner", null), parse("email Jo about dinner"))
    @Test fun emailBody() = assertEquals(Email("Jo", "Dinner", "See you at 8"), parse("send an email to Jo subject dinner message see you at 8"))

    // ---- calendar, reminders, notes ----
    @Test fun event() = assertEquals(CreateEvent("Dentist appointment", at(13, 15), true), parse("add dentist appointment tomorrow at 3 pm"))
    @Test fun eventMeeting() = assertEquals(CreateEvent("Meeting with Sarah", at(18, 10), true), parse("schedule a meeting with Sarah on Friday at 10 am"))
    @Test fun eventAllDay() = assertEquals(CreateEvent("Mom's birthday", LocalDateTime.of(2026, 12, 20, 9, 0), false), parse("create an event called mom's birthday on December 20th"))
    @Test fun eventBareHour() = assertEquals(CreateEvent("Lunch with Bob", at(14, 12), true), parse("create a calendar event lunch with Bob on monday at 12"))
    @Test fun eventEmpty() = assertEquals(CreateEvent(null, null, false), parse("create a calendar event"))
    @Test fun agenda() = assertEquals(Agenda(now.toLocalDate()), parse("what's on my calendar today"))
    @Test fun agendaTomorrow() = assertEquals(Agenda(now.toLocalDate().plusDays(1)), parse("what do I have tomorrow"))
    @Test fun showCal() = assertEquals(ShowCalendar(null), parse("show me my calendar"))
    @Test fun nextMeeting() = assertEquals(NextEvent(false), parse("when's my next meeting"))
    @Test fun whereMeeting() = assertEquals(NextEvent(true), parse("where's my next meeting"))
    @Test fun reminderAt() = assertEquals(Reminder("Call the bank", at(12, 17)), parse("remind me to call the bank at 5 pm"))
    @Test fun reminderMorning() = assertEquals(Reminder("Water the plants", at(13, 9)), parse("remind me tomorrow morning to water the plants"))
    @Test fun reminderNoTime() = assertEquals(Reminder("Buy milk", null), parse("remind me to buy milk"))
    @Test fun reminderTonight() = assertEquals(Reminder("Take out the trash", at(12, 20)), parse("remind me to take out the trash tonight"))
    // "remind me in <duration>" stays a labelled timer, as before.
    @Test fun reminderHours() = assertEquals(SetTimer(7200, "check my email"), parse("remind me in 2 hours to check my email"))
    @Test fun reminderAtLater() = assertEquals(Reminder("Check your email", at(12, 16)), parse("remind me to check my email at 4 pm"))
    @Test fun note() = assertEquals(Note("Buy more coffee"), parse("note to self buy more coffee"))
    @Test fun noteColon() = assertEquals(Note("Pick up dry cleaning"), parse("take a note: pick up dry cleaning"))
    @Test fun list() = assertEquals(Note("", title = "Shopping list"), parse("start a shopping list"))

    // ---- maps ----
    @Test fun mapOf() = assertEquals(ShowMap("Paris"), parse("show me a map of Paris"))
    @Test fun whereIs() = assertEquals(ShowMap("the Eiffel Tower"), parse("where is the Eiffel Tower"))
    @Test fun nearest() = assertEquals(ShowMap("gas station near me"), parse("nearest gas station"))
    @Test fun nearMe() = assertEquals(ShowMap("coffee near me"), parse("coffee near me"))
    @Test fun findNearby() = assertEquals(ShowMap("restaurants near me"), parse("find restaurants nearby"))
    @Test fun howFar() = assertEquals(TravelTime("Boston"), parse("how far is Boston"))
    @Test fun traffic() = assertEquals(RouteOverview("work"), parse("what's the traffic like to work"))
    @Test fun navigateStill() = assertTrue(parse("navigate to the library") is Navigate)

    // ---- apps, web, video ----
    @Test fun openApp() = assertEquals(OpenApp("Calculator"), parse("open Calculator"))
    @Test fun openSettings() = assertEquals(OpenApp("wifi settings"), parse("open wifi settings"))
    @Test fun website() = assertEquals(OpenWebsite("https://wikipedia.org"), parse("go to wikipedia.org"))
    @Test fun websiteDot() = assertEquals(OpenWebsite("https://example.com"), parse("go to example dot com"))
    @Test fun videos() = assertEquals(PlayVideo("cats"), parse("play videos of cats"))
    @Test fun onYoutube() = assertEquals(PlayVideo("cat videos"), parse("play cat videos on youtube"))
    @Test fun trailer() = assertEquals(PlayVideo("dune official trailer"), parse("show me the trailer for dune"))
    @Test fun myPhotos() = assertEquals(ShowPhotos("Paris"), parse("show me my pictures from Paris"))
    @Test fun allPhotos() = assertEquals(ShowPhotos(null), parse("show my photos"))
    @Test fun installApp() = assertEquals(StoreSearch("duolingo"), parse("install duolingo"))

    // ---- old commands still win ----
    @Test fun musicStill() = assertTrue(parse("play hey jude by the beatles") is PlayMedia)
    @Test fun timerStill() = assertEquals(SetTimer(300), parse("set a timer for 5 minutes"))
    @Test fun alarmStill() = assertTrue(parse("set an alarm for 7 am") is SetAlarm)
}
