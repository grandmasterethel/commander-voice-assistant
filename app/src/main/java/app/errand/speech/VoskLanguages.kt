package app.errand.speech

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Vosk's small offline models for the languages Commander speaks besides English (Apache 2.0, alphacephei.com).
 * English is bundled; these are downloaded when chosen, into filesDir/vosk/<lang>.
 */
object VoskLanguages {
    class Model(val lang: String, val url: String, val sha256: String, val mb: Int)

    val all = listOf(
        Model("fr", "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip", "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad", 42),
        Model("it", "https://alphacephei.com/vosk/models/vosk-model-small-it-0.22.zip", "9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267", 50),
        Model("es", "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip", "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f", 40),
    )

    fun forLang(lang: String) = all.firstOrNull { it.lang == lang }
    fun dir(context: Context, lang: String) = File(context.filesDir, "vosk/$lang")
    fun installed(context: Context, lang: String) = File(dir(context, lang), "ready").exists()

    /** Downloads and unpacks [m] (blocking). Throws on failure; nothing is left half-installed. */
    fun download(context: Context, m: Model, progress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        val tmp = File(context.filesDir, "vosk/${m.lang}.part").apply { deleteRecursively(); mkdirs() }
        try {
            val c = ExtraModels.open(m.url, null)
            try {
                val total = c.contentLengthLong
                val sha = MessageDigest.getInstance("SHA-256")
                val raw = DigestInputStream(ExtraModels.Counting(c.inputStream.buffered(1 shl 16), total, 0, total, progress, cancelled), sha)
                val zip = ZipInputStream(raw)
                val root = tmp.canonicalFile
                while (true) {
                    val e = zip.nextEntry ?: break
                    val rel = e.name.substringAfter('/', "").trimEnd('/')
                    if (rel.isEmpty() || e.isDirectory) continue
                    val out = File(root, rel).canonicalFile
                    if (!out.path.startsWith(root.path + File.separator)) continue
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
                val buf = ByteArray(1 shl 16); while (raw.read(buf) >= 0) { }
                if (ExtraModels.hex(sha) != m.sha256) throw IOException("The download was damaged (checksum mismatch). Try again.")
            } finally { c.disconnect() }
            if (!File(tmp, "am/final.mdl").exists()) throw IOException("The download didn't contain the model files")
            File(tmp, "ready").writeText("ok")
            val target = dir(context, m.lang)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the model")
            VoskModel.forget(m.lang)
        } finally { tmp.deleteRecursively() }
    }

    fun delete(context: Context, lang: String) { VoskModel.forget(lang); dir(context, lang).deleteRecursively() }
}
