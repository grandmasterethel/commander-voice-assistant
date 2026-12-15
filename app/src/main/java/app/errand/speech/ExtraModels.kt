package app.errand.speech

import android.content.Context
import android.util.Log
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Optional speech models, downloaded from inside the app and run by sherpa-onnx ([SherpaListener]).
 * Each is checked against a known checksum before it's used, and kept in the app's private storage.
 */
object ExtraModels {
    private const val TAG = "Errand"

    enum class Kind { STREAMING_TRANSDUCER, OFFLINE_NEMO_CTC }

    class Model(
        /** Also the "Speech recognition" setting's value. */
        val id: String,
        val name: String,
        val kind: Kind,
        /** Download size, for the confirmation dialog. */
        val downloadMb: Int,
        val pageUrl: String,
        /** Needs a Hugging Face access token (the model is gated behind accepting its licence). */
        val needsToken: Boolean,
    )

    val PARAKEET = Model("parakeet", "Parakeet 110M (NVIDIA)", Kind.OFFLINE_NEMO_CTC, 104,
        "https://huggingface.co/nvidia/parakeet-tdt_ctc-110m", needsToken = false)
    val VOXNEXUS = Model("voxnexus", "VoxNexus 24M", Kind.STREAMING_TRANSDUCER, 27,
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1", needsToken = true)
    val all = listOf(VOXNEXUS, PARAKEET)

    fun byId(id: String) = all.firstOrNull { it.id == id }

    // Parakeet: sherpa-onnx's packaging of NVIDIA's model, one archive with a published SHA-256.
    private const val PARAKEET_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2"
    private const val PARAKEET_SHA256 = "17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b"
    private val PARAKEET_FILES = setOf("model.int8.onnx", "tokens.txt")

    // VoxNexus: pinned to one revision, so the files can't change underneath; checked against its SHA256SUMS.
    private const val VOX_BASE =
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1/resolve/4e25a9508c73841d9cf364dc3e807095a3cc2410/int8/"
    private val VOX_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

    fun dir(context: Context, m: Model) = File(context.filesDir, "models/${m.id}")
    fun installed(context: Context, m: Model) = File(dir(context, m), "ready").exists()

    fun delete(context: Context, m: Model) {
        SherpaListener.forget(m.id)
        dir(context, m).deleteRecursively()
    }

    class Cancelled : IOException("Cancelled")
    /** The server refused: for VoxNexus, the token is wrong or the licence hasn't been accepted. */
    class NotAllowed : IOException("Not allowed")

    /**
     * Downloads [m] (blocking: call off the main thread). [progress] gets bytes so far and the total (or -1).
     * Throws on failure; nothing is left half-installed.
     */
    fun download(context: Context, m: Model, token: String?, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        val target = dir(context, m)
        val tmp = File(context.filesDir, "models/${m.id}.part").apply { deleteRecursively(); mkdirs() }
        try {
            when (m.id) {
                PARAKEET.id -> downloadParakeet(tmp, progress, cancelled)
                VOXNEXUS.id -> downloadVoxNexus(tmp, token, progress, cancelled)
            }
            File(tmp, "ready").writeText("ok")
            SherpaListener.forget(m.id)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the model")
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun open(url: String, token: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        token?.takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization", "Bearer ${it.trim()}") }
        when (c.responseCode) {
            in 200..299 -> return c
            401, 403 -> { c.disconnect(); throw NotAllowed() }
            else -> { val code = c.responseCode; c.disconnect(); throw IOException("Download failed (HTTP $code)") }
        }
    }

    private class Counting(inner: InputStream, private val total: Long, private val base: Long, private val grand: Long,
                           private val progress: (Long, Long) -> Unit, private val cancelled: () -> Boolean) : java.io.FilterInputStream(inner) {
        var count = 0L
        private var lastReport = 0L
        private fun add(n: Int) {
            if (n <= 0) return
            count += n
            if (cancelled()) throw Cancelled()
            if (count - lastReport > 256 * 1024 || count == total) { lastReport = count; progress(base + count, grand) }
        }
        override fun read(): Int = super.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { add(it) }
    }

    private fun hex(d: MessageDigest) = d.digest().joinToString("") { "%02x".format(it) }

    private fun downloadParakeet(tmp: File, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        val c = open(PARAKEET_URL, null)
        try {
            val total = c.contentLengthLong
            val sha = MessageDigest.getInstance("SHA-256")
            val raw = DigestInputStream(Counting(c.inputStream.buffered(1 shl 16), total, 0, total, progress, cancelled), sha)
            val tar = TarArchiveInputStream(BZip2CompressorInputStream(raw))
            val found = mutableSetOf<String>()
            while (true) {
                val e = tar.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                if (e.isDirectory || name !in PARAKEET_FILES || e.name.contains("..")) continue
                File(tmp, name).outputStream().use { tar.copyTo(it) }
                found += name
            }
            // Read whatever follows the archive, so the checksum covers the whole download.
            val buf = ByteArray(1 shl 16); while (raw.read(buf) >= 0) { }
            if (hex(sha) != PARAKEET_SHA256) throw IOException("The download was damaged (checksum mismatch). Try again.")
            if (found != PARAKEET_FILES) throw IOException("The download didn't contain the model files")
        } finally { c.disconnect() }
    }

    private fun downloadVoxNexus(tmp: File, token: String?, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        if (token.isNullOrBlank()) throw NotAllowed()
        val sums = open(VOX_BASE + "SHA256SUMS", token).let { c ->
            try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
        }.lines().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) parts[1].removePrefix("*").substringAfterLast('/') to parts[0].lowercase() else null
        }.toMap()
        val grand = 27_300_000L
        var done = 0L
        for (name in VOX_FILES) {
            val want = sums[name] ?: throw IOException("No checksum published for $name")
            val c = open(VOX_BASE + name, token)
            try {
                val sha = MessageDigest.getInstance("SHA-256")
                val counting = Counting(c.inputStream.buffered(1 shl 16), c.contentLengthLong, done, grand, progress, cancelled)
                DigestInputStream(counting, sha).use { input -> File(tmp, name).outputStream().use { input.copyTo(it) } }
                if (hex(sha) != want) throw IOException("$name was damaged (checksum mismatch). Try again.")
                done += counting.count
            } finally { c.disconnect() }
        }
        Log.i(TAG, "VoxNexus downloaded and verified")
    }
}
