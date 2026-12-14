package app.errand

import android.util.Log
import java.net.HttpURLConnection
import java.net.URL

object Net {
    /** GET [url] and return the body, or null on any failure. Call off the main thread. */
    fun get(url: String, readTimeoutMs: Int = 5000): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = readTimeoutMs
        c.setRequestProperty("User-Agent", "Commander/1.0 (Android voice assistant)")
        try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }.onFailure { Log.w("Errand", "GET failed: $url: $it") }.getOrNull()
}
