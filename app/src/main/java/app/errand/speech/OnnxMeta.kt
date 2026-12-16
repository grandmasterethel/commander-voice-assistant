package app.errand.speech

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Reads and adds the key/value details stored in an ONNX model (ModelProto field 14, `metadata_props`), without an
 * ONNX library. A protobuf message may have fields appended at the end, and a later value for a key wins, so adding
 * details is just appending bytes. sherpa-onnx needs these details (sample rate, language, …) to load a voice.
 */
object OnnxMeta {
    private const val METADATA_PROPS = 14

    private fun varint(out: ByteArrayOutputStream, v: Long) {
        var n = v
        while (true) {
            val b = (n and 0x7f).toInt(); n = n ushr 7
            if (n == 0L) { out.write(b); return } else out.write(b or 0x80)
        }
    }

    private fun field(out: ByteArrayOutputStream, number: Int, data: ByteArray) {
        varint(out, ((number shl 3) or 2).toLong()); varint(out, data.size.toLong()); out.write(data)
    }

    /** The bytes that add [meta] to a model, in order. */
    fun encode(meta: Map<String, String>): ByteArray {
        val all = ByteArrayOutputStream()
        for ((k, v) in meta) {
            val entry = ByteArrayOutputStream()
            field(entry, 1, k.toByteArray()); field(entry, 2, v.toByteArray())
            field(all, METADATA_PROPS, entry.toByteArray())
        }
        return all.toByteArray()
    }

    fun append(file: File, meta: Map<String, String>) = file.appendBytes(encode(meta))

    /** The model's details (later values win, as when the model is loaded). Empty if it has none or isn't a model. */
    fun read(file: File): Map<String, String> = RandomAccessFile(file, "r").use { raf ->
        val out = LinkedHashMap<String, String>()
        val end = raf.length()
        fun readVarint(): Long {
            var shift = 0; var result = 0L
            while (true) {
                val b = raf.read(); if (b < 0 || shift > 63) throw IllegalStateException("truncated")
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }
        try {
            while (raf.filePointer < end) {
                val tag = readVarint()
                when ((tag and 7).toInt()) {
                    0 -> readVarint()
                    1 -> raf.seek(raf.filePointer + 8)
                    5 -> raf.seek(raf.filePointer + 4)
                    2 -> {
                        val len = readVarint()
                        if (len < 0 || raf.filePointer + len > end) return@use out
                        if ((tag ushr 3).toInt() == METADATA_PROPS && len < 1_000_000) {
                            val b = ByteArray(len.toInt()); raf.readFully(b)
                            parseEntry(b)?.let { (k, v) -> out[k] = v }
                        } else raf.seek(raf.filePointer + len)
                    }
                    else -> return@use out
                }
            }
        } catch (_: Exception) { }
        out
    }

    private fun parseEntry(b: ByteArray): Pair<String, String>? {
        var i = 0; var key: String? = null; var value = ""
        fun varint(): Long { var s = 0; var r = 0L; while (true) { val x = b[i++].toInt() and 0xff; r = r or ((x and 0x7f).toLong() shl s); if (x and 0x80 == 0) return r; s += 7 } }
        return try {
            while (i < b.size) {
                val tag = varint()
                if ((tag and 7).toInt() != 2) return null
                val len = varint().toInt()
                val s = String(b, i, len); i += len
                when ((tag ushr 3).toInt()) { 1 -> key = s; 2 -> value = s }
            }
            key?.let { it to value }
        } catch (_: Exception) { null }
    }
}
