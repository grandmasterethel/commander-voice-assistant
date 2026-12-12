package app.errand.speech

/** One speech-to-text engine, used for a single utterance. */
interface Listener {
    fun start()
    fun destroy()

    interface Callbacks {
        fun onReady()
        fun onPartial(text: String)
        fun onResults(alternatives: List<String>)
        /** [tryNext]: this engine can't work right now, so fall back to the next one. */
        fun onError(message: String, tryNext: Boolean)
    }
}
