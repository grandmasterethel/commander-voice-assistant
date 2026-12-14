package app.errand.command

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswersTest {
    @Test fun yes() = listOf("yes", "Yeah.", "yep", "sure", "OK", "yes please", "go ahead", "send it", "Um, yes").forEach { assertEquals(it, true, Answers.yesNo(it)) }
    @Test fun no() = listOf("no", "Nope", "no thanks", "cancel", "never mind", "don't send it", "not now", "nevermind").forEach { assertEquals(it, false, Answers.yesNo(it)) }
    @Test fun neither() = listOf("banana", "what", "", "maybe later today").forEach { assertEquals(it, null, Answers.yesNo(it)) }

    private val bobs = listOf("Bob Smith", "Bob Jones", "Bobby Brown")

    @Test fun pickBySurname() = assertEquals(1, Answers.pick("Jones", bobs))
    @Test fun pickByFullName() = assertEquals(0, Answers.pick("Bob Smith", bobs))
    @Test fun pickByOrdinal() {
        assertEquals(0, Answers.pick("the first one", bobs))
        assertEquals(1, Answers.pick("second", bobs))
        assertEquals(2, Answers.pick("number three", bobs))
        assertEquals(2, Answers.pick("the last one", bobs))
    }
    @Test fun pickWithFiller() = assertEquals(1, Answers.pick("I mean Bob Jones please", bobs))
    @Test fun pickNearMiss() = assertEquals(0, Answers.pick("Smyth", bobs))
    @Test fun sharedWordIsUnclear() = assertEquals(null, Answers.pick("Bob", listOf("Bob Smith", "Bob Jones")))
    @Test fun ordinalOutOfRange() = assertEquals(null, Answers.pick("third", listOf("Bob Smith", "Bob Jones")))
    @Test fun nonsenseIsUnclear() = assertEquals(null, Answers.pick("banana", bobs))
}
