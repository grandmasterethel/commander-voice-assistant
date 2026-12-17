package app.errand.speech

import app.errand.wake.KwsSpotter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Expected pieces come from sentencepiece itself (Python), for the bundled wake word model. */
class UnigramTest {
    private val u = Unigram(File("src/main/assets/kws/bpe.model").readBytes())

    @Test fun pieces() = assertEquals(497, u.scores.size)
    @Test fun ziggy() = assertEquals(listOf("▁", "Z", "IG", "G", "Y"), u.encode("ziggy"))
    @Test fun heyCommander() = assertEquals(listOf("▁HE", "Y", "▁COM", "MAN", "DER"), u.encode("Hey Commander"))
    @Test fun jarvis() = assertEquals(listOf("▁JA", "R", "VI", "S"), u.encode("jarvis"))
    @Test fun okayNabu() = assertEquals(listOf("▁OKAY", "▁NA", "B", "U"), u.encode("okay nabu"))
    @Test fun goodMorning() = assertEquals(listOf("▁GOOD", "▁MO", "R", "N", "ING", "▁COM", "MAN", "DER"), u.encode("good morning commander"))
    @Test fun helloWorld() = assertEquals(listOf("▁HE", "LL", "O", "▁WORLD"), u.encode("hello  world"))
    @Test fun dropsDigits() = assertEquals(listOf("▁HE", "Y"), u.encode("hey 42"))
    @Test fun line() = assertEquals("▁ Z IG G Y @ziggy", KwsSpotter.keywordLine(u, "ziggy"))
    @Test fun lineTwoWords() = assertEquals("▁HE Y ▁COM MAN DER @hey_commander", KwsSpotter.keywordLine(u, "hey commander"))
}
