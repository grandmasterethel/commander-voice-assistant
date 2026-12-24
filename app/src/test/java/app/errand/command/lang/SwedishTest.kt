package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each Swedish sentence must mean what its English counterpart means. */
class SwedishTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val sv = CommandParser(clock = clock, language = Swedish)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "sätt en timer på fem minuter" to "set a timer for 5 minutes",
        "kan du sätta en timer på tjugo minuter för pastan" to "set a 20 minute timer for the pastan",
        "ställ en timer på en och en halv timme" to "set a timer for 90 minutes",
        "stäng av timern" to "cancel the timer",
        "väck mig klockan sju" to "wake me up at 7",
        "väck mig i morgon klockan halv sju" to "wake me up at 6:30 tomorrow",
        "ställ ett larm på kvart i åtta" to "set an alarm for 7:45",
        "väck mig fem i halv åtta" to "wake me up at 7:25",
        "väck mig klockan tjugoett och femton" to "wake me up at 21:15",
        "väck mig på vardagar klockan sju" to "wake me up at 7 every weekday",
        "ta bort alla larm" to "cancel all alarms",
        "påminn mig i morgon klockan fem om att ringa mamma" to "remind me tomorrow at 5 to ringa mamma",
        "påminn mig om att köpa mjölk när jag går till affären" to "remind me to köpa mjölk when i go to the supermarket",
        "vad har jag i kalendern i morgon" to "what's on tomorrow",
        "lägg till tandläkare i morgon klockan tre på eftermiddagen i min kalender" to "add tandläkare tomorrow at 3 pm to my calendar",
        "vad är klockan i Tokyo" to "what time is it in tokyo",
        "hur blir vädret i morgon i Göteborg" to "what's the weather in gothenburg tomorrow",
        "hur blir vädret i morgon i Malmö" to "what's the weather in malmö tomorrow",
        "kommer det att regna i morgon" to "will it rain tomorrow",
        "spela Radiohead på Spotify" to "play radiohead on spotify",
        "spela Hey Jude med Beatles" to "play hey jude by beatles",
        "sätt volymen på 40 procent" to "set the volume to 40%",
        "kan du slå på bluetooth" to "turn on bluetooth",
        "släck ficklampan" to "turn off the flashlight",
        "ta en selfie" to "take a selfie",
        "sätt telefonen på ljudlöst" to "put the phone on silent",
        "kan du ringa pappa" to "call pappa",
        "skicka ett sms till Sam att jag blir sen" to "send an sms message to sam saying jag blir sen",
        "skicka ett whatsapp till Alex att jag är på väg" to "send a whatsapp message to alex saying jag är på väg",
        "läs upp mina meddelanden" to "read my messages",
        "ta mig hem" to "navigate home",
        "hur tar jag mig till fots till stationen" to "navigate to stationen walking",
        "var ligger närmaste apotek" to "where is the nearest pharmacy",
        "vad är sjutton och en halv procent av tvåtusentrehundrafyrtio" to "what is 17.5 percent of 2340",
        "hur många koppar är det i två och en halv liter" to "how many cups in 2.5 litres",
        "hur många deciliter är det i en liter" to "how many decilitres in 1 litre",
        "vad är femtio dollar i kronor" to "convert 50 dollars to kronor",
        "välj ett tal mellan ett och tio" to "pick a number between 1 and 10",
        "sätt en timer på fem minuter och tänd ficklampan" to "set a timer for 5 minutes and turn on the flashlight",
        "hur lång tid tar det till jobbet" to "how long to get to work",
        "glöm det" to "never mind",
        "spela min podd" to "play my podcast",
        "spela senaste avsnittet av Radiolab" to "play the latest episode of radiolab",
        "spela podden Radiolab" to "play the radiolab podcast",
        "vilken låt är det här" to "what song is this",
        "vad heter den här låten" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (s, e) ->
            val a = sv.parseAll(s); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$s\n   sv → $a\n   en → $b  (${Swedish.toEnglish(s)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("23", Swedish.numbers("tjugotre")); assertEquals("21", Swedish.numbers("tjugoett"))
        assertEquals("2340", Swedish.numbers("tvåtusentrehundrafyrtio")); assertEquals("150", Swedish.numbers("etthundrafemtio"))
        assertEquals("2.5", Swedish.numbers("två och en halv"))
        // "en"/"ett" as an article stays a word.
        assertEquals("köpa en present", Swedish.numbers("köpa en present")); assertEquals("1 timme", Swedish.numbers("en timme"))
    }
    @Test fun listKeepsItsName() = assertEquals("[Note(text=Mjölk, title=Inköpslistan, due=null, dueHasTime=false)]", sv.parseAll("lägg till mjölk på inköpslistan").toString())
    @Test fun unknownKeepsSwedish() = assertEquals(Command.Unknown("Tänd lampan i vardagsrummet"), sv.parse("Tänd lampan i vardagsrummet"))
    @Test fun yesNo() { assertEquals(true, Swedish.yesNo("ja skicka det")); assertEquals(false, Swedish.yesNo("nej tack")); assertEquals(1, Swedish.pick("den andra", 3)) }
}
