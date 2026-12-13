package app.errand.command

/** Short spoken answers to the assistant's own questions. */
object Answers {
    private val no = Regex(
        "^(?:no|nope|nah|naw|don't|do not|dont|cancel|never ?mind|stop|not now|no thanks?|negative|forget it|" +
            "leave it|skip it|i'm good|don't send(?: it)?|do not send(?: it)?)\\b",
    )
    private val yes = Regex(
        "^(?:yes|yeah|yea|yep|yup|ya|sure|ok|okay|alright|all right|please|yes please|do it|go ahead|go on|send(?: it)?|" +
            "reply|correct|that's right|right|affirmative|definitely|of course|absolutely|why not|i do|i would|sounds good)\\b",
    )

    /** true for yes, false for no, null if it's neither. */
    fun yesNo(spoken: String): Boolean? {
        val s = spoken.lowercase().replace('’', '\'').replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^(?:hey commander|um+|uh+|er+|erm|well|oh)\\s+"), "")
        return when {
            no.containsMatchIn(s) -> false
            yes.containsMatchIn(s) -> true
            else -> null
        }
    }
}
