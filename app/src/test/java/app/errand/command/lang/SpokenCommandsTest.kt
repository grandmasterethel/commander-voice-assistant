package app.errand.command.lang

import app.errand.command.Command.*
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Longer sentences, as said to the phone: several commands at once, halves, durations and titles. */
class SpokenCommandsTest {
    private val clock = { LocalDate.of(2026, 12, 17).atTime(14, 0) }
    private fun all(s: String, l: Language? = null) = CommandParser(clock = clock, language = l).parseAll(s)

    @Test fun english() {
        assertEquals(listOf(Weather("edinburgh", 1), TellTime("tokyo")), all("What's the weather like in Edinburgh tomorrow and what time is it in Tokyo?"))
        assertEquals(listOf(Convert(2.5, "litre", "cup")), all("How many cups are in two and a half litres?"))
        assertEquals(listOf(Flashlight(true), SetTimer(300)), all("Turn on the flashlight and set a timer for five minutes"))
    }

    @Test fun french() {
        assertEquals(listOf(Weather("lyon", 1), TellTime("new york")), all("Quel temps fera-t-il demain à Lyon et quelle heure est-il à New York", French))
        assertEquals(listOf(SetTimer(1200, "pâtes"), Flashlight(true)), all("Mets un minuteur de vingt minutes pour les pâtes et allume la lampe de poche", French))
        assertEquals(listOf(Convert(2.5, "litre", "cup")), all("Combien de tasses dans deux litres et demi", French))
    }

    @Test fun italian() {
        assertEquals(listOf(Weather("florence", 1), TellTime("tokyo")), all("Che tempo farà domani a Firenze e che ore sono a Tokyo", Italian))
        assertEquals(listOf(Flashlight(true), SetTimer(300)), all("Accendi la torcia e imposta un timer di cinque minuti", Italian))
        val e = all("Aggiungi un appuntamento dal dentista venerdì alle tre del pomeriggio per un'ora al calendario", Italian).single() as CreateEvent
        assertEquals("Appuntamento dal dentista" to 60, e.title to e.minutes)
    }

    @Test fun spanish() {
        assertEquals(listOf(Weather("seville", 1), TellTime("tokyo")), all("Qué tiempo hará mañana en Sevilla y qué hora es en Tokio", Spanish))
        assertEquals(listOf(SetTimer(1500, "pizza"), Flashlight(true)), all("Pon un temporizador de veinticinco minutos para la pizza y enciende la linterna", Spanish))
        val e = all("Añade una cita con el médico el jueves a las cuatro de la tarde por una hora a mi calendario", Spanish).single() as CreateEvent
        assertEquals("Cita con el médico" to 60, e.title to e.minutes)
    }

    @Test fun freeTextStaysWhole() {
        // A reminder's words aren't split, even when the rest sounds like a command.
        assertEquals(1, all("Rappelle-moi d'acheter du pain et du lait", French).size)
        assertEquals(1, all("Ricordami di chiamare la mamma e il papà", Italian).size)
    }
}
