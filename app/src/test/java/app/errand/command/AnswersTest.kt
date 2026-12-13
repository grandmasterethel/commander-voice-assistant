package app.errand.command

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswersTest {
    @Test fun yes() = listOf("yes", "Yeah.", "yep", "sure", "OK", "yes please", "go ahead", "send it", "Um, yes").forEach { assertEquals(it, true, Answers.yesNo(it)) }
    @Test fun no() = listOf("no", "Nope", "no thanks", "cancel", "never mind", "don't send it", "not now", "nevermind").forEach { assertEquals(it, false, Answers.yesNo(it)) }
    @Test fun neither() = listOf("banana", "what", "", "maybe later today").forEach { assertEquals(it, null, Answers.yesNo(it)) }
}
