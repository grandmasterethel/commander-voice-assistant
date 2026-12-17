package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import android.util.Log
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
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
        /** A file that must be there for this version of the model (so an older download is offered again). */
        val mainFile: String? = null,
        /** The language it recognizes ("en", "fr"…). */
        val lang: String = "en",
        /** The "Speech recognition" setting's value for it, when it isn't [id] (all newer Kroko models share one). */
        val prefValue: String = id,
    )

    val PARAKEET = Model("parakeet", "Parakeet 110M (NVIDIA)", Kind.OFFLINE_NEMO_CTC, 104,
        "https://huggingface.co/nvidia/parakeet-tdt_ctc-110m", needsToken = false)
    val VOXNEXUS = Model("voxnexus", "VoxNexus 24M", Kind.STREAMING_TRANSDUCER, 27,
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1", needsToken = true)
    val NEMO_STREAMING = Model("nemo_streaming", "NeMo FastConformer (NVIDIA)", Kind.STREAMING_TRANSDUCER, 101,
        "https://huggingface.co/nvidia/stt_en_fastconformer_hybrid_large_streaming_multi", needsToken = false)
    val KROKO = Model("kroko", "Kroko English (small, built in)", Kind.STREAMING_TRANSDUCER, 54,
        "https://huggingface.co/Banafo/Kroko-ASR", needsToken = false)

    /** The "Speech recognition" setting's value for the newer Kroko, whatever Commander's language. */
    const val KROKO_001 = "kroko_001"

    /**
     * Banafo's newer Kroko community models (CC BY-SA), hosted in Commander's own GitHub release "models-kroko-001"
     * (see docs/MODELS.md): language to (download MB, SHA-256 of the .tar.gz).
     */
    private val KROKO_001_FILES = mapOf(
        "en" to (118 to "83d88c903ddcbb23f3bbd070404b8046ee5bf37ff0f5e9e8de9c8a6ea616ee9e"),
        "fr" to (119 to "06c4c6b465fe8cf531ec48a1ff2ee8597e2199ac79f2808b14fdabe4115b06a1"),
        "it" to (119 to "43248f23e479c59dd9813fdb2ed1f199aa1110303f52b996771bfb72b7c253c3"),
        "es" to (119 to "1b0013cb9914947a781374654ac0ae67946cf6343bc3b2f57732b9e89408ccc8"),
        "de" to (117 to "6616c0810901685a7abe7899fec6978053dc0b9de4dbfe209a578a320811cfa0"),
        "nl" to (120 to "7c97c9f065e963cfad6658d863e3c164ba463192d4e9123e8db3ed644a3a2313"),
        "pt" to (118 to "210fb61f1ba65b0a544922196b0a07dcc93c1a3c3565dd8f6f61a77fd052622b"),
        "sv" to (119 to "2607131dcc71b9c03fb8502e57b7841c31ad43f3d94935c3857e0c8d3a779f66"),
        "tr" to (118 to "48471fd8c9b29de02658bffd3a09ee1d224e3549e8b01a5fcc40dcd941881615"),
        "he" to (119 to "1b9d19bac31efd49624a2bbe5df10083a7070e77760d5f1fc2a7a19dd6375489"),
    )
    private const val KROKO_001_BASE = "https://github.com/grandmasterethel/commander-voice-assistant/releases/download/models-kroko-001/"
    private val KROKO_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

    private val kroko001: Map<String, Model> = KROKO_001_FILES.mapValues { (lang, f) ->
        val name = java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.forLanguageTag(lang))
            .replaceFirstChar { it.titlecase() }
        Model("kroko_${lang}_001", "Kroko $name" + if (lang == "en") " (newer, larger)" else "", Kind.STREAMING_TRANSDUCER, f.first,
            "https://huggingface.co/Banafo/Kroko-ASR", needsToken = false, lang = lang, prefValue = KROKO_001)
    }

    /** The newer Kroko for [lang], if Banafo made one. */
    fun kroko001(lang: String): Model? = kroko001[lang]

    /** Speech recognizers (the "Speech recognition" setting), English and every language's Kroko. */
    val all = listOf(VOXNEXUS, KROKO, NEMO_STREAMING, PARAKEET) + kroko001.values

    /** The recognizers for [lang], for the settings list. */
    fun forLanguage(lang: String) = all.filter { it.lang == lang }

    fun byId(id: String) = all.firstOrNull { it.id == id }

    /**
     * The model the "Speech recognition" setting [value] means in [lang], or null for the phone's own.
     * Kroko means the newer Kroko in every language but English, where the older one is still a choice.
     */
    fun resolve(value: String, lang: String): Model? = when {
        value == KROKO_001 -> kroko001(lang)
        value == KROKO.id && lang != "en" -> kroko001(lang)
        else -> byId(value)?.takeIf { it.lang == lang }
    }

    /**
     * The model Commander listens with itself in [lang]: the one [value] names if it's downloaded, else any downloaded
     * one for that language (the newer Kroko first), or null.
     */
    fun ownFor(context: Context, value: String, lang: String): Model? =
        resolve(value, lang)?.takeIf { installed(context, it) }
            ?: kroko001(lang)?.takeIf { installed(context, it) }
            ?: forLanguage(lang).firstOrNull { installed(context, it) }

    /**
     * Carried in the app's assets, in a folder named after the model (see app/build.gradle.kts): the full build has the
     * small English Kroko, the offline build the newer one.
     */
    fun bundled(context: Context, m: Model): Boolean = bundledIds.getOrPut(m.id) {
        runCatching { context.assets.list(m.id)?.contains("encoder.onnx") == true }.getOrDefault(false)
    }
    private val bundledIds = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    // Parakeet: sherpa-onnx's packaging of NVIDIA's model, one archive with a published SHA-256.
    private const val PARAKEET_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2"
    private const val PARAKEET_SHA256 = "17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b"
    private val PARAKEET_FILES = setOf("model.int8.onnx", "tokens.txt")

    /** A sherpa-onnx release archive: its address, published SHA-256, and which files to keep under which names. */
    private class Archive(val url: String, val sha256: String, val files: Map<String, String>)
    private const val SHERPA_ASR = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"
    /** Streaming transducers are kept as encoder/decoder/joiner.onnx + tokens.txt, whatever the archive calls them. */
    private val ARCHIVES = mapOf(
        PARAKEET.id to Archive(PARAKEET_URL, PARAKEET_SHA256, PARAKEET_FILES.associateWith { it }),
        // NVIDIA's streaming FastConformer (CC BY 4.0), 480 ms chunks: a balance of accuracy and delay.
        NEMO_STREAMING.id to Archive(SHERPA_ASR + "sherpa-onnx-nemo-streaming-fast-conformer-transducer-en-480ms-int8.tar.bz2",
            "da93061cbf7b708b6b65976f70b29f519be29df750d8cdcabf98c65645930f13",
            mapOf("encoder.int8.onnx" to "encoder.onnx", "decoder.int8.onnx" to "decoder.onnx", "joiner.int8.onnx" to "joiner.onnx", "tokens.txt" to "tokens.txt")),
        // Banafo's Kroko community model (CC BY-SA 4.0), a small streaming Zipformer.
        KROKO.id to Archive(SHERPA_ASR + "sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2",
            "c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834",
            KROKO_FILES.associateWith { it }),
    ) + kroko001.map { (lang, m) ->
        m.id to Archive(KROKO_001_BASE + "kroko-$lang-001.tar.gz", KROKO_001_FILES.getValue(lang).second, KROKO_FILES.associateWith { it })
    }

    // VoxNexus: pinned to one revision, so the files can't change underneath; checked against its SHA256SUMS.
    private const val VOX_BASE =
        "https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1/resolve/4e25a9508c73841d9cf364dc3e807095a3cc2410/int8/"
    private val VOX_FILES = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

    fun dir(context: Context, m: Model) = File(context.filesDir, "models/${m.id}")
    fun installed(context: Context, m: Model) = bundled(context, m) || File(dir(context, m), "ready").exists() &&
        (m.mainFile == null || File(dir(context, m), m.mainFile).exists())

    fun delete(context: Context, m: Model) {
        SherpaListener.forget(m.id)
        dir(context, m).deleteRecursively()
    }

    class Cancelled : IOException("Cancelled")
    /** The server refused: for VoxNexus, the token is wrong or the licence hasn't been accepted. */
    class NotAllowed(message: String = tr(R.string.extra_mode_hugging_face_refused_the_download)) : IOException(message)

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
                VOXNEXUS.id -> downloadVoxNexus(tmp, token, progress, cancelled)
                else -> {
                    val a = ARCHIVES[m.id] ?: throw IOException("Unknown model")
                    val got = downloadArchive(a.url, a.sha256, tmp, progress, cancelled) { it in a.files }
                    if (got != a.files.keys) throw IOException("The download didn't contain the model files")
                    for ((from, to) in a.files) if (from != to && !File(tmp, from).renameTo(File(tmp, to))) throw IOException("Couldn't save the model")
                }
            }
            File(tmp, "ready").writeText("ok")
            SherpaListener.forget(m.id)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the model")
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** A GET whose status the caller checks. */
    internal fun openPlain(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Commander-voice-assistant")
    }

    internal fun open(url: String, token: String?): HttpURLConnection {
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

    internal class Counting(inner: InputStream, private val total: Long, private val base: Long, private val grand: Long,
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

    internal fun hex(d: MessageDigest) = d.digest().joinToString("") { "%02x".format(it) }

    /**
     * Downloads a .tar.bz2 or .tar.gz from [url], checks the whole download against [sha256], and unpacks the entries [keep] wants
     * into [tmp], dropping the archive's top folder. Returns the paths unpacked (relative to [tmp]).
     */
    internal fun downloadArchive(url: String, sha256: String, tmp: File, progress: (Long, Long) -> Unit, cancelled: () -> Boolean,
                                keep: (String) -> Boolean): Set<String> {
        val c = open(url, null)
        try {
            val total = c.contentLengthLong
            val sha = MessageDigest.getInstance("SHA-256")
            val raw = DigestInputStream(Counting(c.inputStream.buffered(1 shl 16), total, 0, total, progress, cancelled), sha)
            // The decompressor gets its own buffer: gzip marks and rewinds its input, and a rewind that reached the
            // checksum would count those bytes twice.
            val unpacked = raw.buffered(1 shl 16)
            val tar = TarArchiveInputStream(if (url.endsWith(".gz")) GzipCompressorInputStream(unpacked) else BZip2CompressorInputStream(unpacked))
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
        if (token.isNullOrBlank()) return tr(R.string.extra_mode_no_token_was_entered)
        val c = runCatching {
            (URL("https://huggingface.co/api/whoami-v2").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 15_000; setRequestProperty("Authorization", "Bearer $token")
            }
        }.getOrNull() ?: return tr(R.string.extra_mode_hugging_face_refused_the_download)
        return try {
            if (c.responseCode == 401) return tr(R.string.extra_mode_hugging_face_doesn_t_recognise_that)
            val o = org.json.JSONObject(c.inputStream.bufferedReader().readText())
            val user = o.optString("name", tr(R.string.extra_mode_your_account))
            val auth = o.optJSONObject("auth")?.optJSONObject("accessToken")
            val role = auth?.optString("role").orEmpty()
            Log.i(TAG, "token belongs to $user, role $role")
            if (role == "fineGrained") return tr(R.string.extra_mode_the_token_works_account_but_it, user) +
                tr(R.string.extra_mode_licence_gated_models_unless_allowed_either) +
                tr(R.string.extra_mode_or_edit_this_one_and_tick) +
                tr(R.string.extra_mode_also_check_you_pressed_agree_and, user)
            tr(R.string.extra_mode_the_token_works_account_but_that, user, user)
        } catch (e: Exception) {
            tr(R.string.extra_mode_hugging_face_refused_the_download)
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
