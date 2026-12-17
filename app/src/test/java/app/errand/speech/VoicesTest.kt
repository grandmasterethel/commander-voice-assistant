package app.errand.speech

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicesTest {
    // ---- The sherpa-onnx list ----

    @Test fun parsesListings() {
        assertEquals(Triple("en_GB", "Alan", "medium"), Voices.parseListing("vits-piper-en_GB-alan-medium.tar.bz2"))
        assertEquals(Triple("en_US", "Glados", null), Voices.parseListing("vits-piper-en_US-glados.tar.bz2"))
        assertEquals(Triple("en_GB", "Southern English Female Medium", null), Voices.parseListing("vits-piper-en_GB-southern_english_female_medium.tar.bz2"))
        assertEquals(Triple("en_GB", "Sweetbbak Amy", null), Voices.parseListing("vits-piper-en_GB-sweetbbak-amy.tar.bz2"))
        assertNull(Voices.parseListing("vits-piper-en_GB-alan-medium-int8.tar.bz2"))
        assertNull(Voices.parseListing("vits-piper-en_GB-alan-medium-fp16.tar.bz2"))
        assertNull(Voices.parseListing("kokoro-en-v0_19.tar.bz2"))
        assertNull(Voices.parseListing("espeak-ng-data.tar.bz2"))
    }

    @Test fun heavyVoicesHiddenWhenLighterExists() {
        fun l(lang: String, name: String, q: String?) = Voices.Listing("$lang-$name-$q", name, lang, q, 1, "", null)
        val kept = Voices.withoutHeavy(listOf(l("en_US", "GLaDOS", null), l("en_US", "GLaDOS", "high"), l("en_US", "Lessac", "medium"),
            l("en_US", "Lessac", "high"), l("de_DE", "Thorsten", "high")))
        org.junit.Assert.assertEquals(listOf("en_US-GLaDOS-null", "en_US-Lessac-medium", "de_DE-Thorsten-high"), kept.map { it.id })
    }
}
