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
 * [catalogue], the Piper voices the sherpa-onnx project has packaged (one archive each, with published checksums),
 * GLaDOS and the other character voices among them. (Voices added from Hugging Face before 1.2 still load and play.)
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

    /** True when [lang] ("en_GB") is in Commander's language. */
    fun sameLanguage(lang: String) = lang.substringBefore('_').substringBefore('-').equals(app.errand.Lang.code, ignoreCase = true)

    private var cachedCatalogue: List<Listing>? = null

    /**
     * Drops "high" voices that also come lighter: on a phone they take longer to work out a sentence than to say it
     * (GLaDOS high on a Pixel 5: 8.8 s for 6.9 s of speech), so they stall mid-reply. A voice only made in high stays.
     */
    internal fun withoutHeavy(list: List<Listing>): List<Listing> {
        val lighter = list.filter { it.quality != "high" }.map { it.lang to it.name }.toSet()
        return list.filter { it.quality != "high" || (it.lang to it.name) !in lighter }
    }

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
        return withoutHeavy(out).sortedWith(compareBy<Listing>({ !it.lang.endsWith("_$country") }, { it.lang }, { it.name }, { it.quality })).also { cachedCatalogue = it }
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

    private fun fetch(url: String): String {
        val c = ExtraModels.openPlain(url)
        try {
            if (c.responseCode !in 200..299) throw IOException("Couldn't reach ${java.net.URL(url).host} (HTTP ${c.responseCode})")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }
}
