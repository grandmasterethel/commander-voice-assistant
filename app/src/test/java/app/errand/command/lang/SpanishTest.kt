package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each Spanish sentence must mean what its English counterpart means. */
class SpanishTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val fr = CommandParser(clock = clock, language = Spanish)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "añade reunión con Carlos mañana a las 15 por 2 horas al calendario" to "add reunión con carlos tomorrow at 3 pm for 2 hours to my calendar",
        "pon un temporizador de cinco minutos" to "set a timer for 5 minutes",
        "temporizador diez minutos" to "set a timer for 10 minutes",
        "pon un temporizador de una hora y media" to "set a timer for 90 minutes",
        "pon un temporizador de veinte minutos para la pasta" to "set a 20 minute timer for the pasta",
        "cancela el temporizador" to "cancel the timer",
        "despiértame a las siete" to "wake me up at 7",
        "despiértame a las 6 y media mañana" to "wake me up at 6:30 tomorrow",
        "pon una alarma a las 7 de la mañana" to "set an alarm for 7 am",
        "pon una alarma para las 19" to "set an alarm for 7 pm",
        "borra todas las alarmas" to "cancel all alarms",
        "recuérdame llamar a mamá mañana a las 5 de la tarde" to "remind me to llamar a mamá tomorrow at 5 pm",
        "recuérdame mañana a las 17 llamar a mamá" to "remind me tomorrow at 5 pm to llamar a mamá",
        "recuérdame en 10 minutos apagar el horno" to "remind me in 10 minutes to apagar el horno",
        "recuérdame dar de comer al gato cuando llegue a casa" to "remind me to dar de comer al gato when i get home",
        "cuáles son mis recordatorios" to "what are my reminders",
        "qué tengo mañana" to "what's on tomorrow",
        "cuál es mi próxima cita" to "when is my next meeting",
        "qué hora es" to "what time is it",
        "qué hora es en Londres" to "what time is it in london",
        "qué día es hoy" to "what's the date",
        "qué día es mañana" to "what's the date tomorrow",
        "qué tiempo hace" to "what's the weather",
        "qué tiempo hará mañana en París" to "what's the weather in paris tomorrow",
        "va a llover mañana" to "will it rain tomorrow",
        "el tiempo para el fin de semana" to "what's the weather this weekend",
        "llama a mamá" to "call mamá",
        "llama a Carlos en altavoz" to "call carlos on speaker",
        "envía un mensaje a Carlos diciendo que llego tarde" to "send a message to carlos saying llego tarde",
        "manda un mensaje a Carlos por WhatsApp que llego tarde" to "message carlos on whatsapp llego tarde",
        "dile a Carlos que voy en camino" to "send a message to carlos saying voy en camino",
        "pon Shakira en Spotify" to "play shakira on spotify",
        "pon música" to "play music",
        "pausa" to "pause",
        "siguiente canción" to "next song",
        "sube el volumen" to "turn up the volume",
        "pon el volumen al 50 por ciento" to "set the volume to 50%",
        "enciende la linterna" to "turn on the flashlight",
        "apaga el wifi" to "turn off wifi",
        "activa el bluetooth" to "turn on bluetooth",
        "pon el teléfono en silencio" to "put the phone on silent",
        "activa el modo no molestar" to "turn on do not disturb",
        "baja el brillo" to "turn down the brightness",
        "haz una foto" to "take a photo",
        "hazme un selfie" to "take a selfie",
        "nivel de batería" to "battery",
        "batería de los auriculares" to "what's the battery on my headphones",
        "cara o cruz" to "flip a coin",
        "tira un dado" to "roll a die",
        "cuánto es doce por tres" to "what is 12 times 3",
        "convierte 5 kilómetros a millas" to "convert 5 kilometres to miles",
        "cuántos kilómetros son cinco millas" to "convert 5 miles to kilometres",
        "cuánto es el diecisiete y medio por ciento de dos mil trescientos cuarenta" to "what is 17.5 percent of 2340",
        "cuánto es diecisiete coma cinco por ciento de dos mil trescientos cuarenta" to "what is 17.5 percent of 2340",
        "cuánto son cinco millas en kilómetros" to "convert 5 miles to kilometres",
        "lee mis mensajes" to "read my messages",
        "llévame a casa" to "navigate home",
        "cómo llego a Toledo a pie" to "walking directions to toledo",
        "cuánto tardo en llegar al trabajo" to "how long to get to work",
        "dónde está la farmacia más cercana" to "where is the nearest pharmacy",
        "abre YouTube" to "open youtube",
        "busca receta de paella" to "search for receta de paella",
        "enciende el wifi y pon un temporizador de cinco minutos" to "turn on wifi and set a timer for 5 minutes",
        "olvídalo" to "never mind",
        "pon mi pódcast" to "play my podcast",
        "reproduce el último episodio de Radiolab" to "play the latest episode of radiolab",
        "pon el podcast Radiolab en AntennaPod" to "play the podcast radiolab on antennapod",
        "¿qué canción es esta?" to "what song is this",
        "cómo se llama esta canción" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (f, e) ->
            val a = fr.parseAll(f); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$f\n   sp → $a\n   en → $b  (${Spanish.toEnglish(f)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("35", Spanish.numbers("treinta y cinco")); assertEquals("22", Spanish.numbers("veintidós")); assertEquals("2026", Spanish.numbers("dos mil veintiséis"))
        assertEquals("7 y 10", Spanish.numbers("siete y diez"))
    }
    @Test fun unknownKeepsSpanish() = assertEquals(Command.Unknown("Enciende la luz del salón"), fr.parse("Enciende la luz del salón"))
    @Test fun yesNo() { assertEquals(true, Spanish.yesNo("sí envíalo")); assertEquals(false, Spanish.yesNo("no gracias")); assertEquals(1, Spanish.pick("el segundo", 3)) }
}
