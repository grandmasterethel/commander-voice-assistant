package app.errand.speech

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicesTest {
    // ---- OnnxMeta ----

    @Test fun encodesOneEntryLikeProtobuf() = assertArrayEquals(
        byteArrayOf(0x72, 0x06, 0x0a, 0x01, 0x61, 0x12, 0x01, 0x62), OnnxMeta.encode(mapOf("a" to "b")))

    @Test fun appendedDetailsReadBackAndLaterWins() {
        val f = File.createTempFile("model", ".onnx")
        try {
            // A stand-in model: ir_version (varint), a 300-byte graph, and an existing detail.
            val head = java.io.ByteArrayOutputStream().apply {
                write(byteArrayOf(0x08, 0x07)); write(0x3a); write(byteArrayOf(0xac.toByte(), 0x02)); write(ByteArray(300) { 9 })
                write(OnnxMeta.encode(mapOf("comment" to "old", "keep" to "me")))
            }
            f.writeBytes(head.toByteArray())
            OnnxMeta.append(f, linkedMapOf("comment" to "piper", "sample_rate" to "22050"))
            assertEquals(mapOf("comment" to "piper", "keep" to "me", "sample_rate" to "22050"), OnnxMeta.read(f))
        } finally { f.delete() }
    }

    @Test fun notAModelReadsAsNoDetails() {
        val f = File.createTempFile("junk", ".onnx")
        try { f.writeText("<html>not found</html>"); assertTrue(OnnxMeta.read(f)["sample_rate"] == null) } finally { f.delete() }
    }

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

    // ---- Hugging Face ----

    @Test fun parsesLinks() {
        Voices.parseHfLink("https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_GB/alan/low")!!.let {
            assertEquals("rhasspy/piper-voices", it.repo); assertEquals("main", it.rev); assertEquals("en/en_GB/alan/low", it.path)
        }
        Voices.parseHfLink("huggingface.co/campwill/HAL-9000-Piper-TTS")!!.let { assertEquals("campwill/HAL-9000-Piper-TTS", it.repo); assertEquals("", it.path) }
        Voices.parseHfLink("campwill/HAL-9000-Piper-TTS")!!.let { assertEquals("main", it.rev) }
        Voices.parseHfLink("https://huggingface.co/a/b/blob/abc123/x/v.onnx?download=true")!!.let { assertEquals("abc123", it.rev); assertEquals("x/v.onnx", it.path) }
        assertNull(Voices.parseHfLink("https://huggingface.co/spaces/someone/app"))
        assertNull(Voices.parseHfLink("https://example.com/a/b"))
        assertNull(Voices.parseHfLink("justone"))
    }

    private fun files(vararg p: String) = p.map { Voices.HfFile(it, 1000L, null) }

    @Test fun findsPiperVoices() {
        val r = Voices.findVoices("o/r", "sha", files("README.md", "en_GB-alan-low.onnx", "en_GB-alan-low.onnx.json", "samples/a.mp3"), "")
        assertTrue(r is Voices.HfResult.Found)
        val v = (r as Voices.HfResult.Found).voices.single()
        assertEquals("en_GB-alan-low.onnx.json", v.config); assertEquals("en_GB-alan-low", v.stem)
    }

    @Test fun narrowsToTheLinkedFolderOrFile() {
        val all = files("en/a/x.onnx", "en/a/x.onnx.json", "en/b/y.onnx", "en/b/y.onnx.json")
        assertEquals(listOf("en/b/y.onnx"), (Voices.findVoices("o/r", "s", all, "en/b") as Voices.HfResult.Found).voices.map { it.onnx })
        assertEquals(listOf("en/a/x.onnx"), (Voices.findVoices("o/r", "s", all, "en/a/x.onnx.json") as Voices.HfResult.Found).voices.map { it.onnx })
        assertEquals(2, (Voices.findVoices("o/r", "s", all, "") as Voices.HfResult.Found).voices.size)
    }

    @Test fun acceptsConfigJsonBesideASingleModel() {
        val r = Voices.findVoices("o/r", "s", files("model.onnx", "config.json"), "") as Voices.HfResult.Found
        assertEquals("config.json", r.voices.single().config)
    }

    @Test fun acceptsAlreadyConvertedVoices() {
        val r = Voices.findVoices("o/r", "s", files("v/en_US-x.onnx", "v/tokens.txt", "v/espeak-ng-data/phontab"), "") as Voices.HfResult.Found
        assertEquals("v/tokens.txt", r.voices.single().tokens)
    }

    @Test fun rejectsOtherKinds() {
        fun why(vararg p: String) = (Voices.findVoices("o/r", "s", files(*p), "") as Voices.HfResult.NotUsable).why
        assertTrue(why("model.pth", "added.index").contains("voice-conversion"))
        assertTrue(why("model.safetensors", "config.json").contains("graphics card"))
        // GPT-SoVITS / Style-BERT-VITS2 (like the GLaDOS_TTS repo): full voices, but for a graphics card.
        assertTrue(why("GPT_weights/a.ckpt", "SoVITS_weights/b.pth", "Style/c.safetensors", "Style/config.json").contains("graphics card"))
        assertTrue(why("model.onnx").contains("no Piper settings"))
        // A speech recognizer has tokens.txt too, but it isn't a voice.
        assertTrue(Voices.findVoices("o/r", "s", files("encoder.onnx", "tokens.txt"), "") !is Voices.HfResult.Found)
        assertTrue(Voices.findVoices("o/r", "s", files("model.onnx", "voices.bin", "tokens.txt"), "") !is Voices.HfResult.Found)
        assertTrue(why("README.md").contains("no Piper voice"))
    }

    @Test fun convertsPiperSettingsLikeSherpaOnnx() {
        val json = """{"audio":{"sample_rate":22500,"quality":"low"},"espeak":{"voice":"en-gb-x-rp"},"num_speakers":1,
            "language":{"code":"en_GB","name_english":"English"},
            "phoneme_id_map":{"_":[0],"^":[1],"$":[2]," ":[3],"\n":[9],"aɪ":[150],"ə":[59]}}"""
        val (tokens, meta) = Voices.convertConfig(json)
        // One line per single-character symbol ("sym id"), the space included; order doesn't matter.
        assertEquals(setOf("_ 0", "^ 1", "$ 2", "  3", "ə 59"), tokens.removeSuffix("\n").split("\n").toSet())
        assertEquals("piper", meta["comment"]); assertEquals("22050", meta["sample_rate"]); assertEquals("en-gb-x-rp", meta["voice"])
        assertEquals("English", meta["language"]); assertEquals("1", meta["n_speakers"])
        assertTrue(Voices.loadable(meta))
    }

    @Test fun refusesNonEspeakVoices() {
        val json = """{"audio":{"sample_rate":22050},"phoneme_type":"pinyin","espeak":{"voice":"zh"},"phoneme_id_map":{"a":[1]}}"""
        assertTrue(runCatching { Voices.convertConfig(json) }.isFailure)
    }

    @Test fun loadableNeedsTheDetailsSherpaOnnxRequires() {
        assertFalse(Voices.loadable(mapOf("comment" to "piper", "sample_rate" to "22050")))
        assertFalse(Voices.loadable(mapOf("comment" to "x", "sample_rate" to "22050", "n_speakers" to "1", "language" to "English", "model_type" to "kokoro")))
        assertTrue(Voices.loadable(mapOf("comment" to "x", "sample_rate" to "22050", "n_speakers" to "1", "language" to "English")))
    }
}
