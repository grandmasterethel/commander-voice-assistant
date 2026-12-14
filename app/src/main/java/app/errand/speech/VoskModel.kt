package app.errand.speech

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

    private var model: Model? = null
    private var loading = false
    private val waiting = mutableListOf<Pair<(Model) -> Unit, (String) -> Unit>>()

    /** Callbacks run on the main thread. */
    fun load(context: Context, onReady: (Model) -> Unit, onError: (String) -> Unit) {
        model?.let { onReady(it); return }
        waiting += onReady to onError
        if (loading) return
        loading = true
        StorageService.unpack(context.applicationContext, "model-en-us", "model",
            { m ->
                model = m; loading = false
                waiting.toList().also { waiting.clear() }.forEach { it.first(m) }
            },
            { e ->
                loading = false
                waiting.toList().also { waiting.clear() }.forEach { it.second(e.message ?: "Couldn't load the offline speech model") }
            })
    }
}
