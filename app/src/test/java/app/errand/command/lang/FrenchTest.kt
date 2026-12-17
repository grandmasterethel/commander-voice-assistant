package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each French sentence must mean what its English counterpart means. */
class FrenchTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val fr = CommandParser(clock = clock, language = French)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "ajoute réunion avec Ted demain à 15h pour 2 heures à mon agenda" to "add réunion avec ted tomorrow at 3 pm for 2 hours to my calendar",
        "mets un minuteur de cinq minutes" to "set a timer for 5 minutes",
        "minuteur dix minutes" to "set a timer for 10 minutes",
        "lance un minuteur d'une heure et demie" to "set a timer for 90 minutes",
        "mets un minuteur de vingt minutes pour les pâtes" to "set a 20 minute timer for the pâtes",
        "annule le minuteur" to "cancel the timer",
        "réveille-moi à sept heures" to "wake me up at 7",
        "réveille moi à 6h30 demain" to "wake me up at 6:30 tomorrow",
        "mets une alarme à 7 heures du matin" to "set an alarm for 7 am",
        "mets une alarme pour 19h" to "set an alarm for 7 pm",
        "annule mon alarme de 7h" to "cancel my 7:00 alarm",
        "annule toutes les alarmes" to "cancel all alarms",
        "rappelle-moi d'appeler maman demain à 17h" to "remind me to appeler maman tomorrow at 5 pm",
        "rappelle moi demain à 17h d'appeler maman" to "remind me tomorrow at 5 pm to appeler maman",
        "rappelle-moi dans 10 minutes de sortir le gâteau" to "remind me in 10 minutes to sortir le gâteau",
        "rappelle moi de nourrir le chat quand j'arrive à la maison" to "remind me to nourrir le chat when i get home",
        "quels sont mes rappels" to "what are my reminders",
        "qu'est-ce que j'ai demain" to "what's on tomorrow",
        "quel est mon prochain rendez-vous" to "when is my next meeting",
        "quelle heure est-il" to "what time is it",
        "quelle heure est-il à Londres" to "what time is it in london",
        "quel jour sommes-nous" to "what's the date",
        "quelle est la date de demain" to "what's the date tomorrow",
        "quel temps fait-il" to "what's the weather",
        "quel temps fera-t-il demain à Paris" to "what's the weather in paris tomorrow",
        "va-t-il pleuvoir demain" to "will it rain tomorrow",
        "météo pour le week-end" to "what's the weather this weekend",
        "appelle maman" to "call maman",
        "appelle Ted sur haut-parleur" to "call ted on speaker",
        "envoie un message à Ted pour lui dire que j'arrive" to "send a message to ted saying j'arrive",
        "envoie un message à Ted sur WhatsApp pour lui dire que j'arrive" to "message ted on whatsapp j'arrive",
        "dis à Ted que je serai en retard" to "send a message to ted saying je serai en retard",
        "joue Daft Punk sur Spotify" to "play daft punk on spotify",
        "mets de la musique" to "play music",
        "pause" to "pause",
        "chanson suivante" to "next song",
        "monte le son" to "turn up the volume",
        "mets le volume à 50 %" to "set the volume to 50%",
        "allume la lampe torche" to "turn on the flashlight",
        "éteins le wifi" to "turn off wifi",
        "active le bluetooth" to "turn on bluetooth",
        "mets le téléphone en silencieux" to "put the phone on silent",
        "active le mode ne pas déranger" to "turn on do not disturb",
        "baisse la luminosité" to "turn down the brightness",
        "prends une photo" to "take a photo",
        "prends un selfie" to "take a selfie",
        "niveau de batterie" to "battery",
        "batterie de mes écouteurs" to "what's the battery on my headphones",
        "pile ou face" to "flip a coin",
        "lance un dé" to "roll a die",
        "combien font douze fois trois" to "what is 12 times 3",
        "convertis 5 kilomètres en miles" to "convert 5 kilometres to miles",
        "combien font cinq miles en kilomètres" to "convert 5 miles to kilometres",
        "combien font dix-sept et demi pour cent de deux mille trois cent quarante" to "what is 17.5 percent of 2340",
        "combien font dix-sept virgule cinq pour cent de deux mille trois cent quarante" to "what is 17.5 percent of 2340",
        "lis mes messages" to "read my messages",
        "emmène-moi à la maison" to "navigate home",
        "itinéraire vers Lyon à pied" to "walking directions to lyon",
        "combien de temps pour aller au travail" to "how long to get to work",
        "où est la pharmacie la plus proche" to "where is the nearest pharmacy",
        "ouvre YouTube" to "open youtube",
        "cherche recette de crêpes" to "search for recette de crêpes",
        "allume le wifi et mets un minuteur de cinq minutes" to "turn on wifi and set a timer for 5 minutes",
        "laisse tomber" to "never mind",
        "mets mon podcast" to "play my podcast",
        "lance le dernier épisode de Radiolab" to "play the latest episode of radiolab",
        "mets le podcast Radiolab sur AntennaPod" to "play the podcast radiolab on antennapod",
        "c'est quoi cette chanson" to "what song is this",
        "quelle est cette chanson ?" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (f, e) ->
            val a = fr.parseAll(f); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$f\n   fr → $a\n   en → $b  (${French.toEnglish(f)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun listKeepsFrenchName() = assertEquals(Command.Note("Du lait", "Liste de courses"), fr.parse("ajoute du lait à ma liste de courses"))
    @Test fun unknownKeepsFrench() = assertEquals(Command.Unknown("Allume la lumière du salon"), fr.parse("Allume la lumière du salon"))
    @Test fun weatherInRoomGoesToHomeAssistant() = assertTrue(fr.parse("quelle est la température dans la chambre") is Command.Unknown)
    @Test fun numbers() {
        assertEquals("21", French.numbers("vingt et un")); assertEquals("80", French.numbers("quatre vingt"))
        assertEquals("97", French.numbers("quatre vingt dix sept")); assertEquals("1984", French.numbers("mille neuf cent quatre vingt quatre"))
        assertEquals("7 30", French.numbers("sept trente")); assertEquals("71", French.numbers("soixante et onze"))
    }
    @Test fun yesNo() { assertEquals(true, French.yesNo("oui vas-y")); assertEquals(false, French.yesNo("non merci")); assertEquals(1, French.pick("le deuxième", 3)) }
}
