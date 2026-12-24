package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Each Portuguese sentence (Brazilian and European) must mean what its English counterpart means. */
class PortugueseTest {
    private val clock = { LocalDate.of(2026, 12, 12).atTime(14, 0) }
    private val pt = CommandParser(clock = clock, language = Portuguese)
    private val en = CommandParser(clock = clock)

    private val pairs = listOf(
        "coloca um timer de cinco minutos" to "set a timer for 5 minutes",
        "você pode colocar um timer de vinte minutos para o macarrão" to "set a 20 minute timer for the macarrão",
        "define um temporizador de uma hora e meia" to "set a timer for 90 minutes",
        "cancela o timer" to "cancel the timer",
        "me acorda às sete" to "wake me up at 7",
        "me acorda amanhã às seis e meia" to "wake me up at 6:30 tomorrow",
        "coloca um alarme para quinze para as oito" to "set an alarm for 7:45",
        "põe o despertador para as oito menos um quarto" to "set an alarm for 7:45",
        "me acorda nos dias úteis às sete horas" to "wake me up at 7 every weekday",
        "me acorda às vinte e uma e quinze" to "wake me up at 21:15",
        "apaga todos os alarmes" to "cancel all alarms",
        "me lembra amanhã às cinco da tarde de ligar para a minha mãe" to "remind me tomorrow at 5 pm to ligar para a minha mãe",
        "me lembra de comprar leite quando eu for ao supermercado" to "remind me to comprar leite when i go to the supermarket",
        "me lembra de comprar um presente amanhã" to "remind me to comprar um presente tomorrow",
        "o que eu tenho na agenda amanhã" to "what's on tomorrow",
        "coloca dentista amanhã às três da tarde na minha agenda" to "add dentista tomorrow at 3 pm to my calendar",
        "que horas são em Tóquio" to "what time is it in tokyo",
        "como vai estar o tempo amanhã em Lisboa" to "what's the weather in lisbon tomorrow",
        "vai chover amanhã" to "will it rain tomorrow",
        "toca Radiohead no Spotify" to "play radiohead on spotify",
        "toca Hey Jude dos Beatles" to "play hey jude by beatles",
        "coloca o volume em 40 por cento" to "set the volume to 40%",
        "você pode ligar o bluetooth" to "turn on bluetooth",
        "desliga a lanterna" to "turn off the flashlight",
        "tira uma selfie" to "take a selfie",
        "coloca o celular no silencioso" to "put the phone on silent",
        "coloca o telemóvel em silêncio" to "put the phone on silent",
        "liga para a mãe" to "call mãe",
        "manda uma mensagem para o Sam dizendo que vou me atrasar" to "send a message to sam saying vou me atrasar",
        "manda um zap pro Alex dizendo que estou a caminho" to "send a whatsapp message to alex saying estou a caminho",
        "lê as minhas mensagens" to "read my messages",
        "me leva para casa" to "navigate home",
        "como chego a pé à estação" to "navigate to estação walking",
        "onde fica a farmácia mais próxima" to "where is the nearest pharmacy",
        "quanto é dezessete e meio por cento de dois mil trezentos e quarenta" to "what is 17.5 percent of 2340",
        "quantas xícaras tem em dois litros e meio" to "how many cups in 2.5 litres",
        "quanto são cinquenta dólares em euros" to "convert 50 dollars to euros",
        "escolhe um número entre um e dez" to "pick a number between 1 and 10",
        "coloca um timer de cinco minutos e liga a lanterna" to "set a timer for 5 minutes and turn on the flashlight",
        "quanto tempo levo para chegar ao trabalho" to "how long to get to work",
        "deixa pra lá" to "never mind",
        "toca o meu podcast" to "play my podcast",
        "toca o último episódio do Radiolab" to "play the latest episode of radiolab",
        "coloca o podcast Radiolab" to "play the radiolab podcast",
        "que música é essa" to "what song is this",
        "qual é essa música" to "what song is this",
    )

    @Test fun meaningsMatch() {
        val wrong = pairs.mapNotNull { (p, e) ->
            val a = pt.parseAll(p); val b = en.parseAll(e)
            if (a.toString().lowercase() == b.toString().lowercase()) null else "$p\n   pt → $a\n   en → $b  (${Portuguese.toEnglish(p)})"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun numbers() {
        assertEquals("23", Portuguese.numbers("vinte e três")); assertEquals("21", Portuguese.numbers("vinte e um"))
        assertEquals("2340", Portuguese.numbers("dois mil trezentos e quarenta")); assertEquals("125", Portuguese.numbers("cento e vinte e cinco"))
        // "um" as an article stays a word, and "por cento" isn't a hundred.
        assertEquals("comprar um presente", Portuguese.numbers("comprar um presente")); assertEquals("15 porcento", Portuguese.numbers("quinze por cento"))
    }
    @Test fun listKeepsItsName() = assertEquals("[Note(text=Leite, title=Lista de compras, due=null, dueHasTime=false)]", pt.parseAll("adiciona leite à lista de compras").toString())
    @Test fun unknownKeepsPortuguese() = assertEquals(Command.Unknown("Acende a luz da sala"), pt.parse("Acende a luz da sala"))
    @Test fun yesNo() { assertEquals(true, Portuguese.yesNo("sim pode mandar")); assertEquals(false, Portuguese.yesNo("não obrigado")); assertEquals(1, Portuguese.pick("a segunda", 3)) }
}
