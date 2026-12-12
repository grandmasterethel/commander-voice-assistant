package app.errand.wake

/** Lets anything that needs the microphone pause the wake word listener, then hand it back. */
object WakeBus {
    interface Client { fun pauseListening(); fun resumeListening() }

    var client: Client? = null
    private var holds = 0
    val paused get() = holds > 0

    fun pause() { holds++; client?.pauseListening() }
    fun resume() {
        holds = (holds - 1).coerceAtLeast(0)
        if (holds == 0) client?.resumeListening()
    }
}
