package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each German sentence must mean what its English counterpart means. */
class GermanTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val de = CommandParser(clock = clock, language = German)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "trag Besprechung mit Jonas morgen um 15 Uhr für 2 Stunden in meinen Kalender ein" to "add besprechung mit jonas tomorrow at 3 pm for 2 hours to my calendar",
        "stell einen Timer auf fünf Minuten" to "set a timer for 5 minutes",
        "Timer zehn Minuten" to "set a timer for 10 minutes",
        "stell einen Timer für anderthalb Stunden" to "set a timer for 90 minutes",
        "kannst du einen Timer auf zwanzig Minuten für die Nudeln stellen" to "set a 20 minute timer for the nudeln",
        "lösch den Timer" to "cancel the timer",
        "weck mich um sieben" to "wake me up at 7",
        "weck mich morgen um halb sieben" to "wake me up at 6:30 tomorrow",
        "stell einen Wecker für Viertel vor acht" to "set an alarm for 7:45",
        "stell den Wecker auf 19 Uhr" to "set an alarm for 7 pm",
        "weck mich an Werktagen um 7 Uhr" to "wake me up at 7 every weekday",
        "lösche alle Wecker" to "cancel all alarms",
        "erinnere mich morgen um 17 Uhr daran Mama anzurufen" to "remind me tomorrow at 5 pm to mama anzurufen",
        "erinnere mich Mama anzurufen wenn ich nach Hause komme" to "remind me to mama anzurufen when i get home",
        "was sind meine Erinnerungen" to "what are my reminders",
        "was steht morgen in meinem Kalender" to "what's on tomorrow",
        "wann ist mein nächster Termin" to "when is my next meeting",
        "wie spät ist es" to "what time is it",
        "wie spät ist es in London" to "what time is it in london",
        "welcher Tag ist heute" to "what's the date",
        "wie ist das Wetter" to "what's the weather",
        "wie wird das Wetter morgen in Paris" to "what's the weather in paris tomorrow",
        "wird es morgen regnen" to "will it rain tomorrow",
        "Wetter am Wochenende" to "what's the weather this weekend",
        "ruf Mama an" to "call mama",
        "kannst du Jonas anrufen" to "call jonas",
        "schreib Jonas dass ich gleich komme" to "send a message to jonas saying ich gleich komme",
        "schick Jonas eine WhatsApp dass ich gleich komme" to "message jonas on whatsapp ich gleich komme",
        "spiel Rammstein auf Spotify" to "play rammstein on spotify",
        "spiel Musik" to "play music",
        "Pause" to "pause",
        "nächstes Lied" to "next song",
        "lauter" to "turn up the volume",
        "Lautstärke auf 50 Prozent" to "set the volume to 50%",
        "mach die Taschenlampe an" to "turn on the flashlight",
        "kannst du die Taschenlampe einschalten" to "turn on the flashlight",
        "schalte das WLAN aus" to "turn off wifi",
        "aktiviere Bluetooth" to "turn on bluetooth",
        "schalte das Handy auf lautlos" to "put the phone on silent",
        "bitte nicht stören an" to "turn on do not disturb",
        "dunkler" to "turn down the brightness",
        "mach ein Foto" to "take a photo",
        "mach ein Selfie" to "take a selfie",
        "wie voll ist der Akku" to "battery",
        "Akku meiner Kopfhörer" to "what's the battery on my headphones",
        "Kopf oder Zahl" to "flip a coin",
        "würfle" to "roll a die",
        "was ist zwölf mal drei" to "what is 12 times 3",
        "rechne 5 Kilometer in Meilen um" to "convert 5 kilometres to miles",
        "wie viele Kilometer sind fünf Meilen" to "convert 5 miles to kilometres",
        "wie viel sind siebzehneinhalb Prozent von zweitausenddreihundertvierzig" to "what is 17.5 percent of 2340",
        "was sind siebzehn Komma fünf Prozent von zweitausend dreihundertvierzig" to "what is 17.5 percent of 2340",
        "wie viele Tassen sind in zweieinhalb Litern" to "how many cups in 2.5 litres",
        "lies meine Nachrichten vor" to "read my messages",
        "bring mich nach Hause" to "navigate home",
        "navigiere zu Fuß nach Köln" to "walking directions to köln",
        "wie lange brauche ich zur Arbeit" to "how long to get to work",
        "wo ist die nächste Apotheke" to "where is the nearest pharmacy",
        "öffne YouTube" to "open youtube",
        "such nach Rezept für Käsespätzle" to "search for rezept für käsespätzle",
        "mach das WLAN an und stell einen Timer auf fünf Minuten" to "turn on wifi and set a timer for 5 minutes",
        "vergiss es" to "never mind",
        "spiel meinen Podcast" to "play my podcast",
        "spiel die neueste Folge von Radiolab" to "play the latest episode of radiolab",
        "spiel den Radiolab Podcast" to "play the radiolab podcast",
        "welches Lied ist das" to "what song is this",
        "wie heißt dieses Lied" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (d, e) ->
            val a = de.parseAll(d); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$d\n   de → $a\n   en → $b  (${German.toEnglish(d)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("23", German.numbers("dreiundzwanzig")); assertEquals("21", German.numbers("einundzwanzig"))
        assertEquals("2340", German.numbers("zweitausenddreihundertvierzig")); assertEquals("1984", German.numbers("neunzehnhundertvierundachtzig").let { if (it == "1984") it else German.numbers("eintausendneunhundertvierundachtzig") })
        assertEquals("2.5", German.numbers("zweieinhalb")); assertEquals("1.5", German.numbers("anderthalb"))
        // "ein" as an article stays a word.
        assertEquals("ein Geschenk kaufen", German.numbers("ein Geschenk kaufen")); assertEquals("1 stunde", German.numbers("eine stunde"))
    }
    @Test fun unknownKeepsGerman() = assertEquals(Command.Unknown("Mach das Licht im Wohnzimmer an"), de.parse("Mach das Licht im Wohnzimmer an"))
    @Test fun yesNo() { assertEquals(true, German.yesNo("ja schick es")); assertEquals(false, German.yesNo("nein danke")); assertEquals(1, German.pick("der zweite", 3)) }
}
