package app.errand.speech

import app.errand.R
import app.errand.tr

import android.content.Context
import org.vosk.Model
import org.vosk.android.StorageService

/** Unpacks the bundled offline model once and shares it (wake word, offline listening, recognition service). */
object VoskModel {
    /**
     * Held while any recognizer is created, fed or closed: two recognizers working on the shared model at the same
     * time can crash inside Vosk (seen when the wake word restarted while a command was still being decoded).
     */
    val lock = Any()

    private val models = mutableMapOf<String, Model>()
    private val loading = mutableSetOf<String>()
    private val waiting = mutableMapOf<String, MutableList<Pair<(Model) -> Unit, (String) -> Unit>>>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Drops a cached model, after it's replaced or deleted. */
    fun forget(lang: String) { synchronized(lock) { models.remove(lang)?.close() } }

    /** True if [lang] can be recognised offline: English is bundled, the others are downloaded. */
    fun available(context: Context, lang: String) = lang == "en" || VoskLanguages.installed(context, lang)

    /** Callbacks run on the main thread. [lang]: "en" (bundled; also the wake word's) or a downloaded language. */
    fun load(context: Context, onReady: (Model) -> Unit, onError: (String) -> Unit) = load(context, "en", onReady, onError)

    fun load(context: Context, lang: String, onReady: (Model) -> Unit, onError: (String) -> Unit) {
        models[lang]?.let { onReady(it); return }
        waiting.getOrPut(lang) { mutableListOf() } += onReady to onError
        if (!loading.add(lang)) return
        fun done(m: Model?, e: String?) {
            loading.remove(lang)
            if (m != null) models[lang] = m
            val w = waiting.remove(lang).orEmpty()
            w.forEach { if (m != null) it.first(m) else it.second(e ?: tr(R.string.vosk_model_couldn_t_load_the_offline_speech)) }
        }
        if (lang == "en") {
            StorageService.unpack(context.applicationContext, "model-en-us", "model", { m -> done(m, null) }, { e -> done(null, e.message) })
        } else {
            val dir = VoskLanguages.dir(context, lang)
            Thread {
                val r = runCatching { Model(dir.path) }
                main.post { done(r.getOrNull(), r.exceptionOrNull()?.message) }
            }.start()
        }
    }
}
