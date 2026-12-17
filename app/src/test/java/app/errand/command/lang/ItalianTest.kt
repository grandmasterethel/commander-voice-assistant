package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each Italian sentence must mean what its English counterpart means. */
class ItalianTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val fr = CommandParser(clock = clock, language = Italian)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "aggiungi riunione con Marco domani alle 15 per 2 ore al calendario" to "add riunione con marco tomorrow at 3 pm for 2 hours to my calendar",
        "imposta un timer di cinque minuti" to "set a timer for 5 minutes",
        "timer dieci minuti" to "set a timer for 10 minutes",
        "metti un timer di un'ora e mezza" to "set a timer for 90 minutes",
        "imposta un timer di venti minuti per la pasta" to "set a 20 minute timer for the pasta",
        "annulla il timer" to "cancel the timer",
        "svegliami alle sette" to "wake me up at 7",
        "svegliami alle 6 e 30 domani" to "wake me up at 6:30 tomorrow",
        "imposta una sveglia alle 7 del mattino" to "set an alarm for 7 am",
        "metti la sveglia alle 19" to "set an alarm for 7 pm",
        "cancella tutte le sveglie" to "cancel all alarms",
        "ricordami di chiamare la mamma domani alle 17" to "remind me to chiamare la mamma tomorrow at 5 pm",
        "ricordami domani alle 17 di chiamare la mamma" to "remind me tomorrow at 5 pm to chiamare la mamma",
        "ricordami tra 10 minuti di spegnere il forno" to "remind me in 10 minutes to spegnere il forno",
        "ricordami di dare da mangiare al gatto quando arrivo a casa" to "remind me to dare da mangiare al gatto when i get home",
        "quali sono i miei promemoria" to "what are my reminders",
        "cosa ho domani" to "what's on tomorrow",
        "qual è il mio prossimo appuntamento" to "when is my next meeting",
        "che ore sono" to "what time is it",
        "che ore sono a Londra" to "what time is it in london",
        "che giorno è oggi" to "what's the date",
        "che giorno è domani" to "what's the date tomorrow",
        "che tempo fa" to "what's the weather",
        "che tempo farà domani a Parigi" to "what's the weather in paris tomorrow",
        "pioverà domani" to "will it rain tomorrow",
        "meteo per il fine settimana" to "what's the weather this weekend",
        "chiama la mamma" to "call la mamma",
        "chiama Marco in vivavoce" to "call marco on speaker",
        "manda un messaggio a Marco per dirgli che arrivo" to "send a message to marco saying arrivo",
        "manda un messaggio a Marco su WhatsApp che arrivo" to "message marco on whatsapp arrivo",
        "di' a Marco che sono in ritardo" to "send a message to marco saying sono in ritardo",
        "metti Vasco Rossi su Spotify" to "play vasco rossi on spotify",
        "metti un po' di musica" to "play music",
        "pausa" to "pause",
        "prossima canzone" to "next song",
        "alza il volume" to "turn up the volume",
        "metti il volume al 50 per cento" to "set the volume to 50%",
        "accendi la torcia" to "turn on the flashlight",
        "spegni il wifi" to "turn off wifi",
        "attiva il bluetooth" to "turn on bluetooth",
        "metti il telefono in modalità silenziosa" to "put the phone on silent",
        "attiva la modalità non disturbare" to "turn on do not disturb",
        "abbassa la luminosità" to "turn down the brightness",
        "scatta una foto" to "take a photo",
        "fai un selfie" to "take a selfie",
        "livello della batteria" to "battery",
        "batteria delle cuffie" to "what's the battery on my headphones",
        "testa o croce" to "flip a coin",
        "lancia un dado" to "roll a die",
        "quanto fa dodici per tre" to "what is 12 times 3",
        "converti 5 chilometri in miglia" to "convert 5 kilometres to miles",
        "quanti chilometri sono cinque miglia" to "convert 5 miles to kilometres",
        "quanto fa il diciassette e mezzo per cento di duemilatrecentoquaranta" to "what is 17.5 percent of 2340",
        "quanto fa diciassette virgola cinque per cento di duemila trecentoquaranta" to "what is 17.5 percent of 2340",
        "quanto fanno cinque miglia in chilometri" to "convert 5 miles to kilometres",
        "leggi i miei messaggi" to "read my messages",
        "portami a casa" to "navigate home",
        "indicazioni per Bologna a piedi" to "walking directions to bologna",
        "quanto ci metto per andare al lavoro" to "how long to get to work",
        "dov'è la farmacia più vicina" to "where is the nearest pharmacy",
        "apri YouTube" to "open youtube",
        "cerca ricetta della carbonara" to "search for ricetta della carbonara",
        "accendi il wifi e imposta un timer di cinque minuti" to "turn on wifi and set a timer for 5 minutes",
        "lascia stare" to "never mind",
        "metti il mio podcast" to "play my podcast",
        "riproduci l'ultimo episodio di Radiolab" to "play the latest episode of radiolab",
        "metti il podcast Radiolab" to "play the radiolab podcast",
        "che canzone è questa" to "what song is this",
        "come si chiama questa canzone" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (f, e) ->
            val a = fr.parseAll(f); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$f\n   it → $a\n   en → $b  (${Italian.toEnglish(f)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("23", Italian.numbers("ventitré")); assertEquals("21", Italian.numbers("ventuno")); assertEquals("240", Italian.numbers("duecentoquaranta"))
        assertEquals("1984", Italian.numbers("millenovecentottantaquattro")); assertEquals("7 e 30", Italian.numbers("sette e trenta"))
    }
    @Test fun unknownKeepsItalian() = assertEquals(Command.Unknown("Accendi la luce del soggiorno"), fr.parse("Accendi la luce del soggiorno"))
    @Test fun yesNo() { assertEquals(true, Italian.yesNo("sì mandalo")); assertEquals(false, Italian.yesNo("no grazie")); assertEquals(1, Italian.pick("il secondo", 3)) }
}
