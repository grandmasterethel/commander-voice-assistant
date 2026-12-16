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

    enum class Kind { STREAMING_TRANSDUCER, OFFLINE_NEMO_CTC, VOICE_VITS }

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
        /** A file that must be there for this version of the model (so an older download is offered again). */
        val mainFile: String? = null,
    )

    val PARAKEET = Model("parakeet", "Parakeet 110M (NVIDIA)", Kind.OFFLINE_NEMO_CTC, 104,
        "https://huggingface.co/nvidia/parakeet-tdt_ctc-110m", needsToken = false)
    val VOXNEXUS = Model("voxnexus", "VoxNexus 24M", Kind.STREAMING_TRANSDUCER, 27,
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1", needsToken = true)
    /** A voice for Commander's replies (Piper VITS, via sherpa-onnx). */
    val GLADOS = Model("glados", "GLaDOS", Kind.VOICE_VITS, 67,
        "https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models", needsToken = false, mainFile = "en_US-glados.onnx")
    /** Speech recognizers (the "Speech recognition" setting). */
    val all = listOf(VOXNEXUS, PARAKEET)
    val voices = listOf(GLADOS)

    fun byId(id: String) = all.firstOrNull { it.id == id }
    fun voiceById(id: String) = voices.firstOrNull { it.id == id }

    // Parakeet: sherpa-onnx's packaging of NVIDIA's model, one archive with a published SHA-256.
    private const val PARAKEET_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2"
    private const val PARAKEET_SHA256 = "17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b"
    private val PARAKEET_FILES = setOf("model.int8.onnx", "tokens.txt")

    // The standard (float) GLaDOS Piper voice. The smaller int8 one is ~17× slower: minutes per sentence on a phone.
    private const val GLADOS_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-glados.tar.bz2"
    private const val GLADOS_SHA256 = "fa2b82a4984468081db8cebbaa7c0b1e008492ac2b4276d7f628d6141b6a2d1c"

    // VoxNexus: pinned to one revision, so the files can't change underneath; checked against its SHA256SUMS.
    private const val VOX_BASE =
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1/resolve/4e25a9508c73841d9cf364dc3e807095a3cc2410/int8/"
    private val VOX_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

    fun dir(context: Context, m: Model) = File(context.filesDir, "models/${m.id}")
    fun installed(context: Context, m: Model) = File(dir(context, m), "ready").exists() &&
        (m.mainFile == null || File(dir(context, m), m.mainFile).exists())

    fun delete(context: Context, m: Model) {
        SherpaListener.forget(m.id); SherpaVoice.forget(m.id)
        dir(context, m).deleteRecursively()
    }

    class Cancelled : IOException("Cancelled")
    /** The server refused: for VoxNexus, the token is wrong or the licence hasn't been accepted. */
    class NotAllowed(message: String = "Hugging Face refused the download.") : IOException(message)

    /** Tidies a pasted token: "Bearer hf_…", quotes, spaces and line breaks are common. */
    fun cleanToken(s: String?) = s.orEmpty().trim().removePrefix("Bearer ").trim().trim('"', '\'', '“', '”').replace(Regex("\\s"), "")

    /**
     * Downloads [m] (blocking: call off the main thread). [progress] gets bytes so far and the total (or -1).
     * Throws on failure; nothing is left half-installed.
     */
    fun download(context: Context, m: Model, token: String?, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        val target = dir(context, m)
        val tmp = File(context.filesDir, "models/${m.id}.part").apply { deleteRecursively(); mkdirs() }
        try {
            when (m.id) {
                PARAKEET.id -> downloadArchive(PARAKEET_URL, PARAKEET_SHA256, tmp, progress, cancelled) { it in PARAKEET_FILES }
                    .let { if (it.map { f -> f.substringAfterLast('/') }.toSet() != PARAKEET_FILES) throw IOException("The download didn't contain the model files") }
                GLADOS.id -> downloadArchive(GLADOS_URL, GLADOS_SHA256, tmp, progress, cancelled) { true }
                    .let { if (GLADOS.mainFile !in it || "tokens.txt" !in it) throw IOException("The download didn't contain the voice files") }
                VOXNEXUS.id -> downloadVoxNexus(tmp, token, progress, cancelled)
            }
            File(tmp, "ready").writeText("ok")
            SherpaListener.forget(m.id); SherpaVoice.forget(m.id)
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
        token?.takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        when (c.responseCode) {
            in 200..299 -> return c
            401, 403 -> {
                val why = c.getHeaderField("X-Error-Message")
                Log.w(TAG, "download refused: HTTP ${c.responseCode} ${c.getHeaderField("X-Error-Code")}: $why")
                c.disconnect(); throw NotAllowed(explainRefusal(token))
            }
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

    /**
     * Downloads a .tar.bz2 from [url], checks the whole download against [sha256], and unpacks the entries [keep] wants
     * into [tmp], dropping the archive's top folder. Returns the paths unpacked (relative to [tmp]).
     */
    private fun downloadArchive(url: String, sha256: String, tmp: File, progress: (Long, Long) -> Unit, cancelled: () -> Boolean,
                                keep: (String) -> Boolean): Set<String> {
        val c = open(url, null)
        try {
            val total = c.contentLengthLong
            val sha = MessageDigest.getInstance("SHA-256")
            val raw = DigestInputStream(Counting(c.inputStream.buffered(1 shl 16), total, 0, total, progress, cancelled), sha)
            val tar = TarArchiveInputStream(BZip2CompressorInputStream(raw))
            val found = mutableSetOf<String>()
            val root = tmp.canonicalFile
            while (true) {
                val e = tar.nextEntry ?: break
                val rel = e.name.substringAfter('/', "").trimEnd('/')
                if (rel.isEmpty() || e.isDirectory || !e.isFile || !keep(rel)) continue
                val out = File(root, rel).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) continue // never write outside the folder
                out.parentFile?.mkdirs()
                out.outputStream().use { tar.copyTo(it) }
                found += rel
            }
            // Read whatever follows the archive, so the checksum covers the whole download.
            val buf = ByteArray(1 shl 16); while (raw.read(buf) >= 0) { }
            if (hex(sha) != sha256) throw IOException("The download was damaged (checksum mismatch). Try again.")
            return found
        } finally { c.disconnect() }
    }

    /**
     * Hugging Face answers a missing token, a wrong one, and one without access the same way, so ask who the token
     * belongs to and what it may do, and say which it is.
     */
    private fun explainRefusal(token: String?): String {
        if (token.isNullOrBlank()) return "No token was entered."
        val c = runCatching {
            (URL("https://huggingface.co/api/whoami-v2").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 15_000; setRequestProperty("Authorization", "Bearer $token")
            }
        }.getOrNull() ?: return "Hugging Face refused the download."
        return try {
            if (c.responseCode == 401) return "Hugging Face doesn't recognise that token. Copy it again from huggingface.co/settings/tokens (it starts with hf_)."
            val o = org.json.JSONObject(c.inputStream.bufferedReader().readText())
            val user = o.optString("name", "your account")
            val auth = o.optJSONObject("auth")?.optJSONObject("accessToken")
            val role = auth?.optString("role").orEmpty()
            Log.i(TAG, "token belongs to $user, role $role")
            if (role == "fineGrained") return "The token works (account: $user), but it's a fine-grained token, which can't read " +
                "licence-gated models unless allowed. Either make a new token of type “Read” on huggingface.co/settings/tokens, " +
                "or edit this one and tick “Read access to contents of all public gated repos you can access”. " +
                "Also check you pressed “Agree and access” on the model page as $user."
            "The token works (account: $user), but that account doesn't have access to VoxNexus yet. Open the model page while signed in as $user, fill in the form and press “Agree and access”, then try again."
        } catch (e: Exception) {
            "Hugging Face refused the download."
        } finally { c.disconnect() }
    }

    private fun downloadVoxNexus(tmp: File, token: String?, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        if (token.isNullOrBlank()) throw NotAllowed("No token was entered.")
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
