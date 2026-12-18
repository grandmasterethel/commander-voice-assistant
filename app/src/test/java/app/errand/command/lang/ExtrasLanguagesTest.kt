package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.Command.*
import app.errand.command.CommandParser
import app.errand.command.StopwatchAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Lists, stopwatch, parking, days until, sun, spelling, remembering, translating and what's playing, in every language. */
class ExtrasLanguagesTest {
    private val now = LocalDateTime.of(2026, 12, 17, 18, 0)
    private fun p(l: Language) = CommandParser(clock = { now }, language = l)
    private val today = LocalDate.of(2026, 12, 17)
    private val tomorrow = today.plusDays(1)
    private val christmas = LocalDate.of(2026, 12, 25)
    private val easter = LocalDate.of(2027, 3, 28)

    @Before fun us() = Locale.setDefault(Locale.US)

    private fun check(l: Language, cases: List<Pair<String, Command>>) {
        val parser = p(l)
        val wrong = cases.mapNotNull { (said, want) -> parser.parse(said).takeIf { it != want }?.let { "$said → $it (want $want)" } }
        assertEquals("", wrong.joinToString("\n"))
    }
    private fun recall(l: Language, vararg said: String) {
        val parser = p(l)
        for (s in said) assertTrue(s + " → " + parser.parse(s), parser.parse(s) is Recall)
    }

    @Test fun swedish() {
        check(Swedish, listOf(
            "vad står på inköpslistan" to ReadList("Inköpslistan"),
            "hur många saker står på inköpslistan" to ReadList("Inköpslistan", true),
            "läs upp handlingslistan" to ReadList("Handlingslistan"),
            "bocka av mjölk på inköpslistan" to ListItemDone("Mjölk", "Inköpslistan", false),
            "stryk ägg" to ListItemDone("Ägg", "Shopping", false),
            "ta bort bröd från inköpslistan" to ListItemDone("Bröd", "Inköpslistan", true),
            "starta stoppuret" to Stopwatch(StopwatchAction.START),
            "stoppa stoppuret" to Stopwatch(StopwatchAction.STOP),
            "hur länge har stoppuret gått" to Stopwatch(StopwatchAction.CHECK),
            "kom ihåg var jag parkerade" to Parking(save = true),
            "jag har parkerat på plan tre" to Parking(save = true, note = "på plan tre"),
            "var parkerade jag" to Parking(save = false),
            "ta mig till bilen" to Parking(save = false, go = true),
            "hur många dagar är det kvar till julafton" to DaysUntil(LocalDate.of(2026, 12, 24), "@christmas_eve"),
            "hur många nätter till jul" to DaysUntil(christmas, "@christmas"),
            "när är påsk" to DaysUntil(easter, "@easter"),
            "när går solen upp i morgon" to Sun(true, tomorrow),
            "när är solnedgången" to Sun(false, today),
            "hur stavas nödvändig" to Spell("nödvändig"),
            "kom ihåg att min skåpkod är 42" to Remember("min skåpkod är 42"),
            "vad kommer du ihåg" to ListMemories,
            "glöm allt" to Forget("", all = true),
            "hur säger man tack på spanska" to Translate("tack", "es"),
            "vad spelas just nu" to IdentifySong,
        ))
        recall(Swedish, "var är mina nycklar", "vad är min skåpkod")
        assertTrue(p(Swedish).parse("glöm det") !is Forget)
        assertTrue(p(Swedish).parse("vad är klockan") !is Recall)
    }

    @Test fun german() {
        check(German, listOf(
            "was steht auf der einkaufsliste" to ReadList("Einkaufsliste"),
            "wie viele sachen stehen auf der einkaufsliste" to ReadList("Einkaufsliste", true),
            "hak milch auf der einkaufsliste ab" to ListItemDone("Milch", "Einkaufsliste", false),
            "nimm brot von der einkaufsliste" to ListItemDone("Brot", "Einkaufsliste", true),
            "starte die stoppuhr" to Stopwatch(StopwatchAction.START),
            "stopp die stoppuhr" to Stopwatch(StopwatchAction.STOP),
            "merk dir wo ich geparkt habe" to Parking(save = true),
            "wo habe ich geparkt" to Parking(save = false),
            "wie viele tage noch bis weihnachten" to DaysUntil(christmas, "@christmas"),
            "wann ist ostern" to DaysUntil(easter, "@easter"),
            "wann geht morgen die sonne auf" to Sun(true, tomorrow),
            "wann geht die sonne unter" to Sun(false, today),
            "wie schreibt man rhythmus" to Spell("rhythmus"),
            "merk dir dass mein spind 42 ist" to Remember("mein spind 42 ist"),
            "vergiss alles" to Forget("", all = true),
            "was heißt danke auf französisch" to Translate("danke", "fr"),
            "was läuft gerade" to IdentifySong,
        ))
        recall(German, "wo sind meine schlüssel")
        assertTrue(p(German).parse("vergiss es") !is Forget)
    }

    @Test fun dutch() {
        check(Dutch, listOf(
            "wat staat er op de boodschappenlijst" to ReadList("Boodschappenlijst"),
            "hoeveel dingen staan er op de boodschappenlijst" to ReadList("Boodschappenlijst", true),
            "vink melk af" to ListItemDone("Melk", "Shopping", false),
            "haal brood van de boodschappenlijst" to ListItemDone("Brood", "Boodschappenlijst", true),
            "start de stopwatch" to Stopwatch(StopwatchAction.START),
            "onthoud waar ik geparkeerd heb" to Parking(save = true),
            "waar staat mijn auto" to Parking(save = false),
            "hoeveel nachtjes nog tot kerst" to DaysUntil(christmas, "@christmas"),
            "wanneer is pasen" to DaysUntil(easter, "@easter"),
            "hoe laat is de zonsondergang" to Sun(false, today),
            "hoe spel je noodzakelijk" to Spell("noodzakelijk"),
            "onthoud dat mijn kluisje 42 is" to Remember("mijn kluisje 42 is"),
            "hoe zeg je bedankt in het italiaans" to Translate("bedankt", "it"),
            "wat speelt er nu" to IdentifySong,
        ))
        recall(Dutch, "waar zijn mijn sleutels")
    }

    @Test fun french() {
        check(French, listOf(
            "qu'est-ce qu'il y a sur ma liste de courses" to ReadList("Liste de courses"),
            "combien d'articles sur ma liste de courses" to ReadList("Liste de courses", true),
            "coche le lait sur la liste de courses" to ListItemDone("Le lait", "Liste de courses", false),
            "enlève le pain de la liste de courses" to ListItemDone("Le pain", "Liste de courses", true),
            "lance le chronomètre" to Stopwatch(StopwatchAction.START),
            "arrête le chrono" to Stopwatch(StopwatchAction.STOP),
            "souviens-toi où je me suis garé" to Parking(save = true),
            "où est ma voiture" to Parking(save = false),
            "combien de jours avant noël" to DaysUntil(christmas, "@christmas"),
            "quand tombe pâques" to DaysUntil(easter, "@easter"),
            "à quelle heure se lève le soleil demain" to Sun(true, tomorrow),
            "comment s'écrit nécessaire" to Spell("nécessaire"),
            "retiens que mon casier est le 42" to Remember("mon casier est le 42"),
            "oublie tout" to Forget("", all = true),
            "comment dit-on merci en allemand" to Translate("merci", "de"),
        ))
        recall(French, "où sont mes clés")
        assertTrue(p(French).parse("oublie ça") !is Forget)
    }

    @Test fun italian() {
        check(Italian, listOf(
            "cosa c'è sulla lista della spesa" to ReadList("Lista della spesa"),
            "leggimi la spesa" to ReadList("Shopping"),
            "quante cose ci sono sulla lista della spesa" to ReadList("Lista della spesa", true),
            "spunta il latte" to ListItemDone("Il latte", "Shopping", false),
            "togli il pane dalla lista della spesa" to ListItemDone("Il pane", "Lista della spesa", true),
            "avvia il cronometro" to Stopwatch(StopwatchAction.START),
            "dove ho parcheggiato" to Parking(save = false),
            "ricordati dove ho parcheggiato" to Parking(save = true),
            "quanti giorni mancano a natale" to DaysUntil(christmas, "@christmas"),
            "quando è pasqua" to DaysUntil(easter, "@easter"),
            "a che ora tramonta il sole" to Sun(false, today),
            "come si scrive necessario" to Spell("necessario"),
            "ricorda che il mio armadietto è il 42" to Remember("il mio armadietto è il 42"),
            "come si dice grazie in inglese" to Translate("grazie", "en"),
            "cosa sta suonando" to IdentifySong,
        ))
        recall(Italian, "dove sono le mie chiavi")
    }

    @Test fun spanish() {
        check(Spanish, listOf(
            "qué hay en mi lista de la compra" to ReadList("Lista de la compra"),
            "cuántas cosas hay en la lista de la compra" to ReadList("Lista de la compra", true),
            "tacha la leche" to ListItemDone("La leche", "Shopping", false),
            "quita el pan de la lista de la compra" to ListItemDone("El pan", "Lista de la compra", true),
            "inicia el cronómetro" to Stopwatch(StopwatchAction.START),
            "dónde he aparcado" to Parking(save = false),
            "recuerda dónde he aparcado" to Parking(save = true),
            "cuántos días faltan para navidad" to DaysUntil(christmas, "@christmas"),
            "cuándo es el día de la madre" to DaysUntil(LocalDate.of(2027, 5, 9), "@mothers_day"),
            "a qué hora sale el sol mañana" to Sun(true, tomorrow),
            "cómo se escribe necesario" to Spell("necesario"),
            "recuerda que mi taquilla es la 42" to Remember("mi taquilla es la 42"),
            "cómo se dice gracias en francés" to Translate("gracias", "fr"),
            "qué está sonando" to IdentifySong,
        ))
        recall(Spanish, "dónde están mis llaves")
    }

    @Test fun portuguese() {
        check(Portuguese, listOf(
            "o que tem na minha lista de compras" to ReadList("Lista de compras"),
            "quantos itens tem na lista de compras" to ReadList("Lista de compras", true),
            "risca o leite" to ListItemDone("O leite", "Shopping", false),
            "tira o pão da lista de compras" to ListItemDone("O pão", "Lista de compras", true),
            "inicia o cronómetro" to Stopwatch(StopwatchAction.START),
            "onde estacionei" to Parking(save = false),
            "quantos dias faltam para o natal" to DaysUntil(christmas, "@christmas"),
            "quando é a páscoa" to DaysUntil(easter, "@easter"),
            "a que horas se põe o sol" to Sun(false, today),
            "como se escreve necessário" to Spell("necessário"),
            "lembra-te que o meu cacifo é o 42" to Remember("o meu cacifo é o 42"),
            "como se diz obrigado em inglês" to Translate("obrigado", "en"),
            "o que está a tocar" to IdentifySong,
        ))
        recall(Portuguese, "onde estão as minhas chaves")
    }
}
