package app.errand

import android.net.Uri
import app.errand.command.Command
import app.errand.command.MediaFocus
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * YouTube Music only autoplays for Google's own callers: its play-from-search intent just shows
 * results, and its media-browser service rejects other apps. A music.youtube.com watch/playlist
 * link does autoplay, so this turns a spoken request into one, using the same search endpoint the
 * YouTube Music website uses. Blocking: call off the main thread.
 */
object YouTubeMusicLookup {
    const val PACKAGE = "com.google.android.apps.youtube.music"
    const val NEWPIPE = "org.schabi.newpipe"

    /**
     * The same link for NewPipe, which has no account: "Liked music" (LM) can't play there, and a bare playlist
     * opens as a playlist page rather than playing.
     */
    fun forNewPipe(url: String): String? {
        val u = android.net.Uri.parse(url)
        val v = u.getQueryParameter("v"); val list = u.getQueryParameter("list")?.takeIf { it != "LM" }
        return when {
            v != null -> "https://www.youtube.com/watch?v=$v" + (list?.let { "&list=$it" } ?: "")
            list != null -> "https://www.youtube.com/playlist?list=$list"
            else -> null
        }
    }

    // Search filters (as used by the YouTube Music web client).
    private const val SONGS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
    private const val ALBUMS = "EgWKAQIYAWoMEA4QChADEAQQCRAF"
    private const val PLAYLISTS = "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU%3D"
    private val LIKED = Regex("^(?:my )?(?:liked(?: songs| music| tracks)?|likes|favou?rites?|thumbs up)$", RegexOption.IGNORE_CASE)

    fun watchUrl(c: Command.PlayMedia): String? {
        val playlistName = c.playlist ?: c.query
        if (c.query.isEmpty() || (c.focus == MediaFocus.PLAYLIST && LIKED.matches(playlistName.trim()))) return link(playlist = "LM")
        return runCatching {
            when (c.focus) {
                MediaFocus.ALBUM -> firstItem(search(c.query, ALBUMS))?.let { item ->
                    firstString(item, "playlistId") { it.startsWith("OLAK5uy_") }?.let { link(playlist = it) }
                }
                MediaFocus.PLAYLIST -> firstItem(search(c.query, PLAYLISTS))?.let { item ->
                    (firstString(item, "playlistId") { !it.startsWith("RDAMPL") }
                        ?: firstString(item, "browseId") { it.startsWith("VL") }?.removePrefix("VL"))
                        ?.let { link(playlist = it) }
                }
                // Songs, artists ("play Radiohead" → their top song, then YouTube Music's radio continues) and anything else.
                else -> firstItem(search(c.query, SONGS))?.let { item -> firstString(item, "videoId")?.let { link(video = it) } }
            }
        }.onFailure { android.util.Log.w("Errand", "YouTube Music lookup failed for '${c.query}': $it") }
            .getOrNull().also { android.util.Log.i("Errand", "YouTube Music lookup '${c.query}' (${c.focus}) -> $it") }
    }

    private fun link(video: String? = null, playlist: String? = null): String {
        val b = Uri.Builder().scheme("https").authority("music.youtube.com").path("watch")
        video?.let { b.appendQueryParameter("v", it) }
        playlist?.let { b.appendQueryParameter("list", it) }
        return b.build().toString()
    }

    private fun search(query: String, params: String): JSONObject {
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "WEB_REMIX").put("clientVersion", "1.20251201.01.00").put("hl", "en")))
            .put("query", query)
            .put("params", Uri.decode(params))
        val conn = (URL("https://music.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4000; readTimeout = 5000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Origin", "https://music.youtube.com")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0 Safari/537.36")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }

    /** First result row, walking the response in display order. */
    private fun firstItem(node: Any?): JSONObject? = when (node) {
        is JSONObject -> node.optJSONObject("musicResponsiveListItemRenderer")
            ?: node.keys().asSequence().firstNotNullOfOrNull { firstItem(node.opt(it)) }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { firstItem(node.opt(it)) }
        else -> null
    }

    private fun firstString(node: Any?, key: String, accept: (String) -> Boolean = { true }): String? = when (node) {
        is JSONObject -> node.optString(key).takeIf { node.has(key) && accept(it) }
            ?: node.keys().asSequence().firstNotNullOfOrNull { firstString(node.opt(it), key, accept) }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { firstString(node.opt(it), key, accept) }
        else -> null
    }
}
