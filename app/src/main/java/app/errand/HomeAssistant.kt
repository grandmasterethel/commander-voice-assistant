package app.errand

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to the user's own Home Assistant server: requests Commander doesn't recognise go to its Assist
 * conversation API ("turn on the bedroom lamp", "which lights are on"), and its app's notifications can be read out
 * (see [Announcer]). Needs the server's address and a long-lived access token from the user's HA profile.
 */
object HomeAssistant {
    /** The Home Assistant phone apps (Play Store and F-Droid builds), whose notifications are HA alerts. */
    val APP_PACKAGES = setOf("io.homeassistant.companion.android", "io.homeassistant.companion.android.minimal")

    /** What Home Assistant made of a request. */
    sealed interface Reply {
        /** It did something or answered: say [speech]. */
        data class Said(val speech: String, val answer: Boolean) : Reply
        /** It understood the kind of request but couldn't do it ("no device called…"): still worth saying. */
        data class Refused(val speech: String) : Reply
        /** It didn't understand: let Commander's usual fallback handle it. */
        data object NotUnderstood : Reply
        /** Couldn't talk to it (offline, wrong address, token rejected). */
        data class Failed(val why: String) : Reply
    }

    /** "homeassistant.local:8123/" → "http://homeassistant.local:8123"; null if it isn't an address. */
    fun normalise(address: String): String? {
        var a = address.trim().trimEnd('/')
        if (a.isEmpty() || a.any { it.isWhitespace() }) return null
        if (!a.startsWith("http://", true) && !a.startsWith("https://", true)) a = "http://$a"
        return runCatching { URL(a) }.getOrNull()?.takeIf { !it.host.isNullOrEmpty() }?.let { a }
    }

    /** Reads a /api/conversation/process response. */
    fun parseReply(json: String): Reply = runCatching {
        val r = JSONObject(json).getJSONObject("response")
        val speech = r.optJSONObject("speech")?.optJSONObject("plain")?.optString("speech").orEmpty().trim()
        when (r.optString("response_type")) {
            "action_done" -> Reply.Said(speech.ifEmpty { tr(R.string.home_assis_done) }, answer = false)
            "query_answer" -> if (speech.isEmpty()) Reply.NotUnderstood else Reply.Said(speech, answer = true)
            "error" -> when (r.optJSONObject("data")?.optString("code")) {
                "no_intent_match" -> Reply.NotUnderstood
                else -> if (speech.isEmpty()) Reply.NotUnderstood else Reply.Refused(speech)
            }
            else -> Reply.NotUnderstood
        }
    }.getOrElse { Reply.Failed(tr(R.string.home_assis_home_assistant_sent_an_answer_i)) }

    /** Looks like something meant for the house, so "couldn't reach Home Assistant" is a better answer than a web search. */
    fun soundsLikeHome(text: String) = Regex(
        "^(?:please )?(?:turn|switch|dim|brighten|set|lock|unlock|open|close|activate|start|stop)\\b.*\\b(?:on|off|light|lights|lamp|lamps|plug|scene|fan|heating|blinds?|door)\\b|^(?:lights?|lamps?) (?:on|off)\\b",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(text.trim())

    /** One request, with one address. */
    private fun call(base: String, token: String, method: String, path: String, body: String?, connectMs: Int): Pair<Int, String> {
        val c = URL(base + path).openConnection() as HttpURLConnection
        c.connectTimeout = connectMs; c.readTimeout = 10_000
        c.requestMethod = method
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("User-Agent", "Commander (Android voice assistant)")
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to text
        } finally { c.disconnect() }
    }

    /** The address that answered last, so the next request tries it first. */
    @Volatile private var lastGood: String? = null

    /**
     * [method] [path] on the first of [addresses] that answers; the HTTP status and body, or a reason it failed.
     * Call off the main thread.
     */
    private fun request(addresses: List<String>, token: String, method: String, path: String, body: String? = null): Result<Pair<Int, String>> {
        val order = addresses.sortedByDescending { it == lastGood }
        var last: Throwable = IllegalStateException(tr(R.string.ha_no_address))
        for ((i, a) in order.withIndex()) {
            try {
                // Shorter wait on all but the last address, so a home-only address doesn't hold things up when away.
                return Result.success(call(a, token, method, path, body, if (i < order.size - 1) 2500 else 5000)).also { lastGood = a }
            } catch (e: Exception) { Log.w("Errand", "Home Assistant at $a: $e"); last = e }
        }
        return Result.failure(last)
    }

    private fun failure(code: Int) = when (code) {
        401, 403 -> tr(R.string.home_assis_home_assistant_didn_t_accept_the)
        404 -> tr(R.string.home_assis_that_address_doesn_t_look_like)
        else -> tr(R.string.home_assis_home_assistant_answered_with_an_error, code)
    }

    /** Checks an address and token; null if they work, otherwise what's wrong. */
    fun check(addresses: List<String>, token: String): String? {
        val r = request(addresses, token, "GET", "/api/").getOrElse {
            return tr(R.string.home_assis_i_couldn_t_reach_home_assistant, addresses.joinToString(" or "))
        }
        return if (r.first == 200 && r.second.contains("API running")) null else failure(r.first)
    }

    /** Hands [text] to Home Assistant's Assist. Call off the main thread. */
    fun ask(prefs: Prefs, text: String): Reply {
        val body = JSONObject().put("text", text).put("language", Lang.code).toString()
        val r = request(prefs.haAddresses, prefs.haToken, "POST", "/api/conversation/process", body)
            .getOrElse { return Reply.Failed(tr(R.string.command_ex_i_couldn_t_reach_home_assistant)) }
        return if (r.first == 200) parseReply(r.second) else Reply.Failed(failure(r.first))
    }
}
