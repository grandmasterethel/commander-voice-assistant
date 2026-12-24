package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each Dutch sentence must mean what its English counterpart means. */
class DutchTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val nl = CommandParser(clock = clock, language = Dutch)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "zet een timer op vijf minuten" to "set a timer for 5 minutes",
        "kun je een timer van twintig minuten voor de pasta zetten" to "set a 20 minute timer for the pasta",
        "stel een timer in op anderhalf uur" to "set a timer for 90 minutes",
        "stop de timer" to "cancel the timer",
        "wek me om zeven uur" to "wake me up at 7",
        "maak me morgen om half zeven wakker" to "wake me up at 6:30 tomorrow",
        "zet de wekker op kwart voor acht" to "set an alarm for 7:45",
        "kun je me om zeven uur wekken" to "wake me up at 7",
        "wek me op werkdagen om zeven uur" to "wake me up at 7 every weekday",
        "verwijder alle wekkers" to "cancel all alarms",
        "herinner me morgen om vijf uur om mama te bellen" to "remind me tomorrow at 5 to mama te bellen",
        "herinner me om melk te kopen als ik naar de supermarkt ga" to "remind me to melk te kopen when i go to the supermarket",
        "wat staat er morgen in mijn agenda" to "what's on tomorrow",
        "zet tandarts morgen om drie uur 's middags in mijn agenda" to "add tandarts tomorrow at 3 pm to my calendar",
        "hoe laat is het in Tokio" to "what time is it in tokyo",
        "hoe wordt het weer morgen in Amsterdam" to "what's the weather in amsterdam tomorrow",
        "gaat het morgen regenen" to "will it rain tomorrow",
        "speel Radiohead op Spotify" to "play radiohead on spotify",
        "speel Hey Jude van de Beatles" to "play hey jude by beatles",
        "zet het volume op 40 procent" to "set the volume to 40%",
        "kun je bluetooth aanzetten" to "turn on bluetooth",
        "zaklamp uit" to "turn off the flashlight",
        "maak een selfie" to "take a selfie",
        "hoe vol is de batterij" to "battery",
        "bel mama" to "call mama",
        "stuur Sam een bericht dat ik later ben" to "send a message to sam saying ik later ben",
        "app Alex dat ik onderweg ben" to "send a whatsapp message to alex saying ik onderweg ben",
        "lees mijn berichten voor" to "read my messages",
        "breng me naar huis" to "navigate home",
        "hoe kom ik lopend naar het station" to "navigate to station walking",
        "waar is de dichtstbijzijnde apotheek" to "where is the nearest pharmacy",
        "wat is zeventieneneenhalf procent van tweeduizenddriehonderdveertig" to "what is 17.5 percent of 2340",
        "hoeveel kopjes zitten er in tweeënhalve liter" to "how many cups in 2.5 litres",
        "hoeveel is vijftig dollar in euro" to "convert 50 dollars to euros",
        "noem een getal tussen een en tien" to "pick a number between 1 and 10",
        "zet een timer op vijf minuten en zet de zaklamp aan" to "set a timer for 5 minutes and turn on the flashlight",
        "laat me video's van katten zien" to "show me videos of katten",
        "hoe lang doe ik erover naar mijn werk" to "how long to get to work",
        "laat maar" to "never mind",
        "speel mijn podcast" to "play my podcast",
        "speel de nieuwste aflevering van Radiolab" to "play the latest episode of radiolab",
        "speel de Radiolab podcast op AntennaPod" to "play the radiolab podcast on antennapod",
        "welk nummer is dit" to "what song is this",
        "wat is dit voor nummer" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (d, e) ->
            val a = nl.parseAll(d); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$d\n   nl → $a\n   en → $b  (${Dutch.toEnglish(d)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("23", Dutch.numbers("drieëntwintig")); assertEquals("21", Dutch.numbers("eenentwintig"))
        assertEquals("2340", Dutch.numbers("tweeduizenddriehonderdveertig"))
        assertEquals("2.5", Dutch.numbers("tweeënhalf")); assertEquals("1.5", Dutch.numbers("anderhalf"))
        // "een" as an article stays a word.
        assertEquals("een cadeau kopen", Dutch.numbers("een cadeau kopen")); assertEquals("1 uur", Dutch.numbers("een uur"))
    }
    @Test fun listKeepsItsName() = assertEquals("[Note(text=Melk, title=Boodschappenlijst, due=null, dueHasTime=false)]", nl.parseAll("zet melk op de boodschappenlijst").toString())
    @Test fun unknownKeepsDutch() = assertEquals(Command.Unknown("Doe het licht in de woonkamer aan"), nl.parse("Doe het licht in de woonkamer aan"))
    @Test fun yesNo() { assertEquals(true, Dutch.yesNo("ja stuur maar")); assertEquals(false, Dutch.yesNo("nee dank je")); assertEquals(1, Dutch.pick("de tweede", 3)) }
}
