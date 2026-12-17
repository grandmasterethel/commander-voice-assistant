package app.errand.speech

/**
 * Splits text into a SentencePiece unigram model's pieces, the way sentencepiece itself does (the best-scoring
 * segmentation of each word), so a wake phrase typed in settings can be given to the keyword spotter.
 * Reads the model's pieces and scores straight from its bpe.model file.
 */
class Unigram(model: ByteArray) {
    /** Normal pieces and their log-probabilities. */
    val scores: Map<String, Float> = parse(model)
    private val longest = scores.keys.maxOfOrNull { it.length } ?: 1

    /** "hey ziggy" → ["▁HE", "Y", "▁", "Z", "IG", "G", "Y"]; letters this model lacks are dropped. */
    fun encode(text: String): List<String> = text.uppercase().split(Regex("\\s+")).flatMap { raw ->
        val word = raw.filter { (it.toString() in scores) }
        if (word.isEmpty()) return@flatMap emptyList()
        val s = "▁$word"
        val n = s.length
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }.also { it[0] = 0.0 }
        val from = IntArray(n + 1) { -1 }
        for (end in 1..n) for (start in maxOf(0, end - longest) until end) {
            if (best[start] == Double.NEGATIVE_INFINITY) continue
            val score = scores[s.substring(start, end)] ?: continue
            val v = best[start] + score
            if (v > best[end]) { best[end] = v; from[end] = start }
        }
        if (from[n] < 0) return@flatMap emptyList()
        val pieces = ArrayList<String>()
        var end = n
        while (end > 0) { val start = from[end]; pieces += s.substring(start, end); end = start }
        pieces.reversed()
    }

    private companion object {
        /** ModelProto: field 1 = repeated SentencePiece { 1: piece, 2: score (float), 3: type (1 = normal) }. */
        fun parse(b: ByteArray): Map<String, Float> {
            val out = HashMap<String, Float>()
            var i = 0
            fun varint(): Long { var r = 0L; var shift = 0; while (true) { val c = b[i++].toInt() and 0xff; r = r or ((c and 0x7f).toLong() shl shift); shift += 7; if (c < 0x80) return r } }
            fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> i += 8; 2 -> { val n = varint().toInt(); i += n }; 5 -> i += 4; else -> throw IllegalArgumentException("bad model") } }
            while (i < b.size) {
                val key = varint().toInt()
                val field = key ushr 3; val wire = key and 7
                if (field != 1 || wire != 2) { skip(wire); continue }
                val size = varint().toInt() // read first: it moves i
                val end = i + size
                var piece: String? = null; var score = 0f; var type = 1
                while (i < end) {
                    val k = varint().toInt()
                    when {
                        k ushr 3 == 1 && k and 7 == 2 -> { val len = varint().toInt(); piece = String(b, i, len, Charsets.UTF_8); i += len }
                        k ushr 3 == 2 && k and 7 == 5 -> {
                            score = Float.fromBits((b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
                                ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)); i += 4
                        }
                        k ushr 3 == 3 && k and 7 == 0 -> type = varint().toInt()
                        else -> skip(k and 7)
                    }
                }
                i = end
                if (piece != null && type == 1) out[piece] = score
            }
            return out
        }
    }
}
