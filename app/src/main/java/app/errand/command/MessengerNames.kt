package app.errand.command

/**
 * Spoken messaging app names and the key each stands for. "sms" means the SMS app; any other key is a chat app
 * (see app.errand.Messengers). Longer names come first so "facebook messenger" wins over "messenger".
 */
object MessengerNames {
    val SPOKEN = linkedMapOf(
        "facebook messenger" to "messenger",
        "text message" to "sms", "text" to "sms", "sms" to "sms", "messages" to "sms",
        "whatsapp" to "whatsapp", "signal" to "signal", "telegram" to "telegram", "messenger" to "messenger",
        "instagram" to "instagram", "kik" to "kik", "viber" to "viber", "threema" to "threema",
        "discord" to "discord", "snapchat" to "snapchat", "wechat" to "wechat",
    )
    /** Regex alternation of the spoken names, longest first. */
    val PATTERN = SPOKEN.keys.sortedByDescending { it.length }.joinToString("|")

    /** The key for a spoken message kind ("a Signal message", "an SMS", "a text"); null for a plain "message". */
    fun keyFor(kind: String): String? {
        val k = kind.lowercase().removeSuffix(" message").trim()
        return SPOKEN[k] ?: SPOKEN.entries.firstOrNull { k.contains(it.key) }?.value
    }
}
