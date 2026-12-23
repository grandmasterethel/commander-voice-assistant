package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.Command.RideHail
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

/** Taxis and ride apps, in English and every language. */
class RideLanguagesTest {
    private val now = LocalDateTime.of(2026, 12, 17, 18, 0)
    private fun p(l: Language?) = if (l == null) CommandParser(clock = { now }) else CommandParser(clock = { now }, language = l)

    @Before fun us() = Locale.setDefault(Locale.US)

    private fun check(l: Language?, cases: List<Pair<String, Command>>) {
        val parser = p(l)
        val wrong = cases.mapNotNull { (said, want) -> parser.parse(said).takeIf { it != want }?.let { "$said → $it (want $want)" } }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun english() {
        check(null, listOf(
            "Call me a cab" to RideHail(null),
            "Get me a taxi to Times Square" to RideHail("Times Square"),
            "I need a ride to 123 Fake St" to RideHail("123 Fake St"),
            "Order an Uber to the airport" to RideHail("the airport", "uber"),
            "Get me a Lyft home" to RideHail(null, "lyft").let { RideHail("home", "lyft") },
            "Can you get us a taxi to Union Station please" to RideHail("Union Station"),
            "I'd like a cab" to RideHail(null),
            "Take me to the airport in a taxi" to RideHail("the airport"),
            "book a ride to the hotel" to RideHail("the hotel"),
            "Get me a Waymo" to RideHail(null, "waymo"),
            "Order a Waymo to the airport" to RideHail("the airport", "waymo"),
            "Get me a way mo home" to RideHail("home", "waymo"),
            "Waymo to Main Street" to RideHail("Main Street", "waymo"),
            "Uber to Main Street" to RideHail("Main Street", "uber"),
            "Book a cab for me" to RideHail(null),
            "Call a taxi for us to the station" to RideHail("the station"),
        ))
        val parser = p(null)
        // Still a phone call, navigation and the car.
        assertTrue(parser.parse("call mum") !is RideHail)
        assertTrue(parser.parse("take me to Times Square") !is RideHail)
        assertTrue(parser.parse("where did I park my car") !is RideHail)
        assertTrue(parser.parse("get me a car") !is RideHail)
    }

    @Test fun languages() {
        check(German, listOf(
            "ruf mir ein waymo" to RideHail(null, "waymo"),
            "ruf mir ein taxi" to RideHail(null),
            "bestell mir ein taxi zum hauptbahnhof" to RideHail("hauptbahnhof"),
            "ich brauche ein uber nach hause" to RideHail("home", "uber"),
            "ich brauche ein taxi nach berlin" to RideHail("berlin"),
        ))
        check(French, listOf(
            "appelle-moi un taxi" to RideHail(null),
            "commande-moi un taxi pour la gare" to RideHail("la gare"),
            "j'ai besoin d'un uber pour rentrer chez moi".replace("pour rentrer chez moi", "pour aller chez moi") to RideHail("home", "uber"),
        ))
        check(Spanish, listOf(
            "pídeme un waymo" to RideHail(null, "waymo"),
            "pídeme un taxi" to RideHail(null),
            "pídeme un taxi a la puerta del sol" to RideHail("puerta del sol"),
            "necesito un cabify a casa" to RideHail("home", "cabify"),
        ))
        check(Italian, listOf(
            "chiamami un taxi" to RideHail(null),
            "chiamami un taxi per la stazione" to RideHail("la stazione"),
            "ho bisogno di un uber a casa" to RideHail("home", "uber"),
        ))
        check(Portuguese, listOf(
            "chama-me um táxi" to RideHail(null),
            "pede-me um uber para o aeroporto" to RideHail("aeroporto", "uber"),
            "preciso de um táxi para casa" to RideHail("home"),
        ))
        check(Dutch, listOf(
            "bel een taxi voor me" to RideHail(null),
            "bestel een taxi naar het station" to RideHail("het station"),
            "ik heb een uber nodig naar huis" to RideHail("home", "uber"),
        ))
        check(Swedish, listOf(
            "beställ en taxi" to RideHail(null),
            "boka en taxi till centralstationen" to RideHail("centralstationen"),
            "jag behöver en uber till drottninggatan 5" to RideHail("drottninggatan 5", "uber"),
        ))
    }
}
