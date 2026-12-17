package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Voices for Commander's replies, which people choose and download themselves. Commander names no voices of its own:
 * - [catalogue]: the Piper voices the sherpa-onnx project has packaged (one archive each, with published checksums);
 * - [inspectHf]: any Piper voice on Hugging Face (`x.onnx` with its `x.onnx.json`), converted on the phone by writing
 *   `tokens.txt` and adding the details sherpa-onnx needs to the model ([OnnxMeta]), as sherpa-onnx's own script does.
 *
 * Each voice lives in files/voices/<id>/ with a voice.json saying its name, model file and where it came from.
 */
object Voices {
    private const val TAG = "Errand"
    private const val RELEASE_API = "https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/tts-models"
    private const val RELEASE_BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    private const val ESPEAK_ARCHIVE = "espeak-ng-data.tar.bz2"
    const val CATALOGUE_SOURCE = "sherpa-onnx voice list"
    const val SAMPLES_URL = "https://rhasspy.github.io/piper-samples/"

    class Voice(val id: String, val name: String, val dir: File, val model: String, val source: String, val dataDir: File) {
        val bytes: Long get() = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** The language a downloaded Piper voice speaks ("en", "fr"…), from its .onnx.json, or null if it doesn't say. */
    fun languageOf(v: Voice): String? = languages.getOrPut(v.dir.path) {
        runCatching {
            val json = v.dir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".onnx.json") } ?: return@runCatching ""
            val o = org.json.JSONObject(json.readText())
            (o.optJSONObject("language")?.optString("code")?.takeIf { it.isNotBlank() }
                ?: o.optJSONObject("espeak")?.optString("voice").orEmpty())
                .substringBefore('_').substringBefore('-').lowercase()
        }.getOrDefault("")
    }.ifEmpty { null }
    private val languages = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun root(context: Context) = File(context.filesDir, "voices")
    private fun sharedEspeak(context: Context) = File(root(context), "_espeak-ng-data")

    fun installed(context: Context): List<Voice> {
        migrate(context)
        return root(context).listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith("_") && !it.name.endsWith(".part") }
            .mapNotNull { load(context, it) }.sortedBy { it.name.lowercase() }
    }

    fun byId(context: Context, id: String?): Voice? {
        if (id.isNullOrBlank() || id == "system" || id.contains('/') || id.startsWith(".")) return null
        migrate(context)
        return load(context, File(root(context), if (id == "glados") OLD_GLADOS_ID else id))
    }

    private fun load(context: Context, d: File): Voice? {
        val o = runCatching { JSONObject(File(d, "voice.json").readText()) }.getOrNull() ?: return null
        val model = o.optString("model")
        if (model.isBlank() || !File(d, model).isFile || !File(d, "tokens.txt").isFile) return null
        val data = File(d, "espeak-ng-data").takeIf { it.isDirectory } ?: sharedEspeak(context)
        return Voice(d.name, o.optString("name", d.name), d, model, o.optString("source"), data)
    }

    fun delete(context: Context, v: Voice) {
        SherpaVoice.forget(v.id)
        v.dir.deleteRecursively()
        if (installed(context).none { !File(it.dir, "espeak-ng-data").isDirectory }) sharedEspeak(context).deleteRecursively()
    }

    private fun save(tmp: File, target: File, name: String, model: String, source: String) {
        File(tmp, "voice.json").writeText(JSONObject().put("name", name).put("model", model).put("source", source).toString())
        SherpaVoice.forget(target.name)
        target.deleteRecursively()
        if (!tmp.renameTo(target)) throw IOException("Couldn't save the voice")
    }

    private const val OLD_GLADOS_ID = "vits-piper-en_US-glados"

    /** Voices from before voices were chosen freely: GLaDOS was built in, under models/glados. */
    private fun migrate(context: Context) {
        val old = File(context.filesDir, "models/glados")
        val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val newId = OLD_GLADOS_ID
        if (File(old, "ready").exists() && File(old, "en_US-glados.onnx").exists()) {
            val target = File(root(context), newId)
            root(context).mkdirs()
            if (!target.exists() && old.renameTo(target)) {
                File(target, "ready").delete()
                File(target, "voice.json").writeText(JSONObject().put("name", "GLaDOS · English (United States)")
                    .put("model", "en_US-glados.onnx").put("source", CATALOGUE_SOURCE).toString())
            }
        }
        if (old.exists()) old.deleteRecursively()
        if (sp.getString(app.errand.Prefs.VOICE, "system") == "glados") sp.edit().putString(app.errand.Prefs.VOICE, newId).apply()
    }

    // ---- The sherpa-onnx catalogue ----

    class Listing(val id: String, val name: String, val lang: String, val quality: String?, val bytes: Long, val url: String, val sha256: String?) {
        val label: String get() = listOfNotNull(name, languageName(lang), quality?.replace('_', ' '), "${(bytes + 500_000) / 1_000_000} MB").joinToString(" · ")
    }

    /** "vits-piper-en_GB-alan-medium.tar.bz2" → (en_GB, Alan, medium). Not the slower int8 or fp16 copies. */
    internal fun parseListing(file: String): Triple<String, String, String?>? {
        if (!file.startsWith("vits-piper-") || !file.endsWith(".tar.bz2")) return null
        val stem = file.removePrefix("vits-piper-").removeSuffix(".tar.bz2")
        if (stem.endsWith("-int8") || stem.endsWith("-fp16")) return null
        val parts = stem.split('-')
        if (parts.size < 2) return null
        val qualities = setOf("x_low", "low", "medium", "high")
        val quality = parts.last().takeIf { it in qualities && parts.size >= 3 }
        val middle = (if (quality != null) parts.subList(1, parts.size - 1) else parts.drop(1)).joinToString(" ")
        if (middle.isBlank()) return null
        return Triple(parts[0], prettyName(middle), quality)
    }

    internal fun prettyName(raw: String) = raw.replace('_', ' ').split(' ').filter { it.isNotBlank() }
        .joinToString(" ") { w -> if (w.length <= 3 && w.uppercase() == w) w else w.replaceFirstChar { it.titlecase(Locale.ROOT) } }

    fun languageName(code: String): String {
        val tag = code.replace('_', '-')
        val l = Locale.forLanguageTag(tag)
        return l.getDisplayName(Locale.getDefault()).takeIf { it.isNotBlank() && l.language.isNotBlank() } ?: code
    }

    /** True when [lang] ("en_GB") is in the phone's language. */
    fun sameLanguage(lang: String) = lang.substringBefore('_').substringBefore('-').equals(Locale.getDefault().language, ignoreCase = true)

    private var cachedCatalogue: List<Listing>? = null

    /** The packaged voices (blocking). Sorted: the phone's own country first, then by name. */
    fun catalogue(): List<Listing> {
        cachedCatalogue?.let { return it }
        val sums = fetch(RELEASE_BASE + "checksum.txt").lines().mapNotNull { line ->
            val p = line.trim().split(Regex("\\s+")); if (p.size == 2) p[0] to p[1].lowercase() else null
        }.toMap()
        val assets = JSONObject(fetch(RELEASE_API)).getJSONArray("assets")
        val out = ArrayList<Listing>()
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val file = a.getString("name")
            val (lang, name, quality) = parseListing(file) ?: continue
            val sha = sums[file] ?: a.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 }
            out += Listing(file.removeSuffix(".tar.bz2"), name, lang, quality, a.optLong("size"), a.getString("browser_download_url"), sha)
        }
        val country = Locale.getDefault().country
        return out.sortedWith(compareBy<Listing>({ !it.lang.endsWith("_$country") }, { it.lang }, { it.name }, { it.quality })).also { cachedCatalogue = it }
    }

    fun downloadListing(context: Context, l: Listing, progress: (Long, Long) -> Unit, cancelled: () -> Boolean): Voice {
        val sha = l.sha256 ?: throw IOException("No checksum is published for that voice, so Commander won't install it.")
        val target = File(root(context), l.id)
        val tmp = File(root(context), "${l.id}.part").apply { deleteRecursively(); mkdirs() }
        try {
            val found = ExtraModels.downloadArchive(l.url, sha, tmp, progress, cancelled) { true }
            val model = found.firstOrNull { it.endsWith(".onnx") && '/' !in it }
            if (model == null || "tokens.txt" !in found) throw IOException("The download didn't contain a voice")
            if (!File(tmp, "espeak-ng-data").isDirectory) ensureEspeak(context, progress, cancelled)
            save(tmp, target, l.name + " · " + languageName(l.lang), model, CATALOGUE_SOURCE)
        } finally { tmp.deleteRecursively() }
        return byId(context, l.id) ?: throw IOException("Couldn't save the voice")
    }

    /** The pronunciation data Piper voices from Hugging Face need (7 MB), shared by all of them. */
    private fun ensureEspeak(context: Context, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        val target = sharedEspeak(context)
        if (File(target, "phontab").exists()) return
        val sha = fetch(RELEASE_BASE + "checksum.txt").lines().firstNotNullOfOrNull { line ->
            line.trim().split(Regex("\\s+")).takeIf { it.size == 2 && it[0] == ESPEAK_ARCHIVE }?.get(1)?.lowercase()
        } ?: throw IOException("Couldn't check the pronunciation data")
        val tmp = File(root(context), "_espeak-ng-data.part").apply { deleteRecursively(); mkdirs() }
        try {
            ExtraModels.downloadArchive(RELEASE_BASE + ESPEAK_ARCHIVE, sha, tmp, progress, cancelled) { true }
            if (!File(tmp, "phontab").exists()) throw IOException("The pronunciation data was incomplete")
            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the pronunciation data")
        } finally { tmp.deleteRecursively() }
    }

    // ---- Hugging Face ----

    class HfRef(val repo: String, val rev: String, val path: String)

    /** Accepts "owner/repo", or a huggingface.co link to a repo, a folder in it, or a file. */
    internal fun parseHfLink(input: String): HfRef? {
        var s = input.trim().substringBefore('?').substringBefore('#').trimEnd('/')
        val hadScheme = s.contains("://")
        s = s.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        s = when {
            s.startsWith("huggingface.co/") -> s.removePrefix("huggingface.co/")
            s.startsWith("hf.co/") -> s.removePrefix("hf.co/")
            hadScheme || s.contains("://") || s.contains(' ') -> return null // a link to another site
            else -> s
        }
        if (s.startsWith("spaces/") || s.startsWith("datasets/")) return null
        val parts = s.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val ok = Regex("[A-Za-z0-9._-]+")
        if (!ok.matches(parts[0]) || !ok.matches(parts[1])) return null
        val repo = parts[0] + "/" + parts[1]
        if (parts.size >= 4 && parts[2] in setOf("tree", "blob", "resolve")) return HfRef(repo, parts[3], parts.drop(4).joinToString("/"))
        return HfRef(repo, "main", "")
    }

    /** Hugging Face links that aren't models, explained. */
    fun whyNotALink(input: String): String = when {
        Regex("huggingface\\.co/spaces/").containsMatchIn(input) -> "That's a Hugging Face Space (an app that runs on their servers), not a model you can download. Look for the model it uses."
        Regex("huggingface\\.co/datasets/").containsMatchIn(input) -> "That's a dataset (recordings for training a voice), not a voice."
        else -> tr(R.string.voices_that_doesn_t_look_like_a)
    }

    /** A voice found in a Hugging Face repo. [config]: its Piper settings file; or [tokens] for one already converted. */
    class HfVoice(val repo: String, val rev: String, val onnx: String, val config: String?, val tokens: String?, val bytes: Long, val sha256: String?) {
        val stem get() = onnx.substringAfterLast('/').removeSuffix(".onnx")
        val label: String get() {
            val p = parseListing("vits-piper-$stem.tar.bz2")
            val base = p?.let { (lang, name, q) -> listOfNotNull(name, languageName(lang), q?.replace('_', ' ')).joinToString(" · ") } ?: stem
            return "$base · ${(bytes + 500_000) / 1_000_000} MB"
        }
        val name: String get() {
            val p = parseListing("vits-piper-$stem.tar.bz2")
            return p?.let { (lang, n, _) -> "$n · ${languageName(lang)}" } ?: prettyName(repo.substringAfter('/').replace('-', ' '))
        }
    }

    sealed class HfResult {
        class Found(val voices: List<HfVoice>) : HfResult()
        class NotUsable(val why: String) : HfResult()
    }

    class HfFile(val path: String, val size: Long, val sha256: String?)

    /** Picks out the Piper voices among a repo's [files], or says why there are none. Pure: see [inspectHf]. */
    internal fun findVoices(repo: String, rev: String, files: List<HfFile>, under: String): HfResult {
        val pick = when {
            under.endsWith(".onnx.json") -> under.removeSuffix(".json")
            under.endsWith(".onnx") -> under
            else -> null
        }
        // A link to a file means "this voice": look in its folder.
        val folderOf = if (pick != null) pick.substringBeforeLast('/', "") else under
        val inside = files.filter { folderOf.isEmpty() || it.path.startsWith("$folderOf/") }
        val paths = files.map { it.path }.toSet()
        val voices = inside.filter { it.path.endsWith(".onnx") && (pick == null || it.path == pick) }.mapNotNull { f ->
            val folder = f.path.substringBeforeLast('/', "")
            fun inFolder(n: String) = if (folder.isEmpty()) n else "$folder/$n"
            val onnxHere = inside.count { it.path.endsWith(".onnx") && it.path.substringBeforeLast('/', "") == folder }
            val config = (f.path + ".json").takeIf { it in paths }
                ?: inFolder("config.json").takeIf { it in paths && onnxHere == 1 }
            // A voice someone already converted for sherpa-onnx: one model with tokens.txt, and nothing that marks
            // another kind of model (speech recognizers have encoder/decoder files, Kokoro a voices.bin).
            val others = inside.filter { it.path.substringBeforeLast('/', "") == folder }.map { it.path.substringAfterLast('/').lowercase() }
            val tokens = inFolder("tokens.txt").takeIf {
                config == null && it in paths && onnxHere == 1 &&
                    others.none { n -> n.contains("encoder") || n.contains("decoder") || n.contains("joiner") || n == "voices.bin" || n.contains("vocos") }
            }
            if (config == null && tokens == null) null else HfVoice(repo, rev, f.path, config, tokens, f.size, f.sha256)
        }
        if (voices.isNotEmpty()) return HfResult.Found(voices.sortedBy { it.onnx })
        val names = inside.map { it.path.lowercase() }
        return HfResult.NotUsable(when {
            // RVC models are a .pth with a matching .index; GPT-SoVITS and the like also ship .pth files, among others.
            names.any { it.endsWith(".index") } && names.none { it.endsWith(".ckpt") || it.endsWith(".safetensors") } ->
                tr(R.string.voices_that_s_a_voice_conversion_model)
            names.any { it.endsWith(".safetensors") || it.endsWith(".ckpt") || it.endsWith(".pt") || it.endsWith(".pth") || it.endsWith(".bin") || it.endsWith(".gguf") } ->
                tr(R.string.voices_that_s_a_model_for_a)
            names.any { it.endsWith(".onnx") } ->
                tr(R.string.voices_there_s_an_onnx_model_there)
            else -> tr(R.string.voices_there_s_no_piper_voice_there)
        })
    }

    /** Looks at a Hugging Face link (blocking) and finds the voices in it. */
    fun inspectHf(link: String): HfResult {
        val ref = parseHfLink(link) ?: return HfResult.NotUsable(whyNotALink(link))
        val api = "https://huggingface.co/api/models/${ref.repo}/revision/${URLEncoder.encode(ref.rev, "UTF-8")}?blobs=true"
        val c = ExtraModels.openPlain(api)
        val body = try {
            when (c.responseCode) {
                in 200..299 -> c.inputStream.bufferedReader().readText()
                401, 403, 404 -> return HfResult.NotUsable(tr(R.string.voices_hugging_face_can_t_find_that))
                else -> throw IOException("Hugging Face answered ${c.responseCode}")
            }
        } finally { c.disconnect() }
        val o = JSONObject(body)
        val gated = o.opt("gated")
        if (gated != null && gated != false && gated.toString() != "false")
            return HfResult.NotUsable(tr(R.string.voices_that_model_asks_you_to_accept))
        val sha = o.optString("sha").takeIf { it.length == 40 } ?: ref.rev
        val sib = o.optJSONArray("siblings") ?: return HfResult.NotUsable(tr(R.string.voices_that_model_has_no_files))
        val files = (0 until sib.length()).map { i ->
            val f = sib.getJSONObject(i)
            HfFile(f.getString("rfilename"), f.optLong("size", f.optJSONObject("lfs")?.optLong("size") ?: 0L),
                f.optJSONObject("lfs")?.optString("sha256")?.takeIf { it.length == 64 })
        }
        return findVoices(ref.repo, sha, files, ref.path.trimEnd('/'))
    }

    /** What sherpa-onnx needs, from a Piper settings file: tokens.txt's text and the model's details. Throws if unusable. */
    internal fun convertConfig(json: String): Pair<String, Map<String, String>> {
        val cfg = JSONObject(json)
        val ids = cfg.optJSONObject("phoneme_id_map") ?: throw IOException("That settings file isn't a Piper voice's.")
        val type = cfg.optString("phoneme_type", "espeak")
        if (type != "espeak") throw IOException("That voice uses “$type” pronunciation, which Commander doesn't support yet.")
        val lang = cfg.optJSONObject("language")?.optString("code").orEmpty()
        val tokens = StringBuilder()
        for (s in ids.keys()) {
            if (s == "\n" || s.codePointCount(0, s.length) != 1) continue
            var id = ids.get(s).let { if (it is org.json.JSONArray) it.getInt(0) else (it as Number).toInt() }
            if (lang == "lt_LT" && s == "ʂ") ids.optJSONArray("s")?.let { id = it.getInt(0) }
            tokens.append(s).append(' ').append(id).append('\n')
        }
        var rate = cfg.optJSONObject("audio")?.optInt("sample_rate", 0) ?: 0
        if (rate == 22500) rate = 22050
        if (rate <= 0) throw IOException("That settings file has no sample rate.")
        var voice = cfg.optString("lang_code").ifBlank { cfg.optJSONObject("espeak")?.optString("voice").orEmpty() }
        if (voice.isBlank()) throw IOException("That settings file doesn't say which language to pronounce.")
        if (voice == "pt-PT") voice = "pt"
        val english = cfg.optJSONObject("language")?.optString("name_english").orEmpty().ifBlank {
            Locale.forLanguageTag(voice.substringBefore('-')).getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
        }
        val meta = linkedMapOf(
            "model_type" to "vits", "comment" to "piper", "language" to english, "voice" to voice, "version" to "1",
            "has_espeak" to "1", "has_g2pw" to "0", "n_speakers" to cfg.optInt("num_speakers", 1).toString(), "sample_rate" to rate.toString(),
        )
        return tokens.toString() to meta
    }

    /** The details sherpa-onnx refuses to load a voice without (it closes the app rather than failing politely). */
    internal fun loadable(meta: Map<String, String>) =
        listOf("sample_rate", "n_speakers", "language", "comment").all { !meta[it].isNullOrBlank() } &&
            meta["model_type"].let { it == null || it == "vits" } && meta["sample_rate"]!!.toIntOrNull() != null && meta["n_speakers"]!!.toIntOrNull() != null

    fun hfId(v: HfVoice) = "hf-" + (v.repo + "-" + v.stem).replace(Regex("[^A-Za-z0-9._-]"), "-").take(100)

    fun downloadHf(context: Context, v: HfVoice, progress: (Long, Long) -> Unit, cancelled: () -> Boolean): Voice {
        val id = hfId(v)
        val target = File(root(context), id)
        val tmp = File(root(context), "$id.part").apply { deleteRecursively(); mkdirs() }
        fun url(path: String) = "https://huggingface.co/${v.repo}/resolve/${v.rev}/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        try {
            // The small settings file first, so an unusable voice is caught before the big download.
            val converted = v.config?.let { convertConfig(fetch(url(it))) }
            val model = File(tmp, "model.onnx")
            val c = ExtraModels.openPlain(url(v.onnx))
            try {
                if (c.responseCode !in 200..299) throw IOException("Download failed (HTTP ${c.responseCode})")
                val sha = MessageDigest.getInstance("SHA-256")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: v.bytes
                DigestInputStream(ExtraModels.Counting(c.inputStream.buffered(1 shl 16), total, 0, total, progress, cancelled), sha)
                    .use { input -> model.outputStream().use { input.copyTo(it) } }
                if (v.sha256 != null && ExtraModels.hex(sha) != v.sha256) throw IOException("The download was damaged (checksum mismatch). Try again.")
            } finally { c.disconnect() }
            if (converted != null) {
                File(tmp, "tokens.txt").writeText(converted.first)
                OnnxMeta.append(model, converted.second)
            } else {
                File(tmp, "tokens.txt").writeText(fetch(url(v.tokens!!)))
            }
            val meta = OnnxMeta.read(model)
            Log.i(TAG, "voice ${v.repo}/${v.onnx}: $meta")
            if (!loadable(meta)) throw IOException("That model isn't set up as a voice Commander can use.")
            ensureEspeak(context, progress, cancelled)
            save(tmp, target, v.name, "model.onnx", "huggingface.co/${v.repo}")
        } finally { tmp.deleteRecursively() }
        return byId(context, id) ?: throw IOException("Couldn't save the voice")
    }

    private fun fetch(url: String): String {
        val c = ExtraModels.openPlain(url)
        try {
            if (c.responseCode !in 200..299) throw IOException("Couldn't reach ${java.net.URL(url).host} (HTTP ${c.responseCode})")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }
}
