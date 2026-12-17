package app.errand.speech

import android.content.Context
import java.io.File

/** Cleans up after Vosk, which Commander no longer uses, and after downloads that are now built in. */
object OldModels {
    /**
     * Deletes what Vosk left on the phone: the English model unpacked from the app (in external files, "model", about
     * 68 MB) and the French, Italian and Spanish models downloaded by 1.0.9–1.1.0 (files/vosk). Runs once, off the
     * main thread.
     */
    fun removeVosk(context: Context) {
        val app = context.applicationContext
        val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(app)
        if (sp.getBoolean("vosk_removed", false)) return
        Thread {
            runCatching { File(app.filesDir, "vosk").deleteRecursively() }
            runCatching {
                val unpacked = File(app.getExternalFilesDir(null) ?: return@runCatching, "model")
                // Only Vosk's model: it has its own layout (am/, conf/, graph/).
                if (File(unpacked, "am").exists() || File(unpacked, "conf").exists()) unpacked.deleteRecursively()
            }
            // The small English Kroko is built in from 1.2: a downloaded copy is no longer needed.
            runCatching { if (ExtraModels.bundled(app, ExtraModels.KROKO)) ExtraModels.delete(app, ExtraModels.KROKO) }
            sp.edit().putBoolean("vosk_removed", true).apply()
        }.apply { isDaemon = true; start() }
    }
}
