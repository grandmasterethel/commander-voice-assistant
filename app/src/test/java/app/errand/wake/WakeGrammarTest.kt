package app.errand.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeGrammarTest {
    private val phrase = "hey commander"

    @Test fun grammarHasPhraseWordsDecoysAndUnknown() {
        val g = WakeGrammar.phrases(phrase)
        assertEquals(phrase, g.first())
        assertEquals("[unk]", g.last())
        assertTrue(g.containsAll(listOf("hey", "commander", "computer")))
        assertEquals(g.size, g.toSet().size)
    }

    @Test fun endIndexFindsPhraseEnd() {
        assertEquals(0, WakeGrammar.endIndex(listOf("ziggy" to 1.0, "[unk]" to 0.5), "ziggy"))
        assertEquals(2, WakeGrammar.endIndex(listOf("so" to 1.0, "hey" to 1.0, "commander" to 1.0, "what" to 1.0), "hey commander"))
        assertNull(WakeGrammar.endIndex(listOf("piggy" to 1.0), "ziggy"))
    }

    @Test fun ziggyGetsSoundAlikes() {
        val g = WakeGrammar.phrases("ziggy")
        assertEquals("ziggy", g.first())
        assertTrue(g.containsAll(listOf("piggy", "dizzy", "hey")))
        assertTrue("computer" !in g)
        assertEquals(1.0, WakeGrammar.match(listOf("ziggy" to 1.0), "ziggy")!!, 1e-9)
        assertNull(WakeGrammar.match(listOf("piggy" to 1.0), "ziggy"))
    }

    @Test fun customPhraseWordsBecomeDecoys() {
        val g = WakeGrammar.phrases("okay jarvis")
        assertTrue(g.containsAll(listOf("okay jarvis", "okay", "jarvis")))
    }

    @Test fun matchReturnsLowestPhraseConfidence() {
        val words = listOf("so" to 0.4, "hey" to 0.95, "commander" to 0.8)
        assertEquals(0.8, WakeGrammar.match(words, phrase)!!, 1e-9)
    }

    @Test fun phraseSplitIntoSeparateWordsStillMatches() {
        assertEquals(0.9, WakeGrammar.match(listOf("hey" to 0.9, "commander" to 0.99), phrase)!!, 1e-9)
    }

    @Test fun decoyOrPartialPhraseDoesNotMatch() {
        assertNull(WakeGrammar.match(listOf("commander" to 1.0), phrase))
        assertNull(WakeGrammar.match(listOf("hey" to 1.0, "computer" to 1.0), phrase))
        assertNull(WakeGrammar.match(listOf("commander" to 1.0, "hey" to 1.0), phrase))
        assertNull(WakeGrammar.match(emptyList(), phrase))
    }

    @Test fun thresholdsOrderedBySensitivity() {
        assertTrue(WakeGrammar.threshold("low") > WakeGrammar.threshold("normal"))
        assertTrue(WakeGrammar.threshold("normal") > WakeGrammar.threshold("high"))
        assertEquals(WakeGrammar.threshold("normal"), WakeGrammar.threshold("unexpected"), 0.0)
    }
}
