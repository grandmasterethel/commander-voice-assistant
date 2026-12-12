package app.errand

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService

/**
 * Asks a music app to play directly through its media-browser service (the route car
 * displays use). Apps that only show search results for the play-from-search intent often
 * start playback this way. Reports false if the app refuses or nothing starts playing.
 */
object BrowserPlayer {
    private const val TIMEOUT_MS = 6000L
    private var browser: MediaBrowser? = null

    fun play(context: Context, pkg: String, query: String, extras: Bundle, onResult: (Boolean) -> Unit) {
        // 1. The app's live media session (needs notification access), 2. its media-browser service.
        viaSession(context, pkg, query, extras) { ok -> if (ok) onResult(true) else viaBrowser(context, pkg, query, extras, onResult) }
    }

    private fun viaSession(context: Context, pkg: String, query: String, extras: Bundle, onResult: (Boolean) -> Unit) {
        if (!MediaListener.enabled(context)) return onResult(false)
        val msm = context.getSystemService(android.media.session.MediaSessionManager::class.java)
        val c = runCatching { msm.getActiveSessions(MediaListener.component(context)) }.getOrNull()
            ?.firstOrNull { it.packageName == pkg } ?: return onResult(false)
        val handler = Handler(Looper.getMainLooper())
        var done = false
        lateinit var cb: MediaController.Callback
        fun finish(ok: Boolean) {
            if (done) return
            done = true; handler.removeCallbacksAndMessages(null); c.unregisterCallback(cb); onResult(ok)
        }
        cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) { if (state?.state == PlaybackState.STATE_PLAYING) finish(true) }
        }
        c.registerCallback(cb, handler)
        handler.postDelayed({ finish(c.playbackState?.state == PlaybackState.STATE_PLAYING) }, TIMEOUT_MS)
        c.transportControls.playFromSearch(query, extras)
    }

    private fun viaBrowser(context: Context, pkg: String, query: String, extras: Bundle, onResult: (Boolean) -> Unit) {
        val svc = context.packageManager
            .queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0)
            .firstOrNull()?.serviceInfo ?: return onResult(false)
        val handler = Handler(Looper.getMainLooper())
        var done = false
        var controller: MediaController? = null
        var callback: MediaController.Callback? = null

        fun finish(ok: Boolean) {
            if (done) return
            done = true
            handler.removeCallbacksAndMessages(null)
            callback?.let { controller?.unregisterCallback(it) }
            onResult(ok)
        }

        browser?.disconnect()
        val b = MediaBrowser(context.applicationContext, ComponentName(pkg, svc.name), object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                val c = MediaController(context.applicationContext, browser!!.sessionToken).also { controller = it }
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        if (state?.state == PlaybackState.STATE_PLAYING) finish(true)
                    }
                }.also { callback = it }
                c.registerCallback(cb, handler)
                c.transportControls.playFromSearch(query, extras)
            }
            override fun onConnectionFailed() = finish(false)
            override fun onConnectionSuspended() = finish(false)
        }, null)
        browser = b
        handler.postDelayed({ finish(controller?.playbackState?.state == PlaybackState.STATE_PLAYING) }, TIMEOUT_MS)
        runCatching { b.connect() }.onFailure { finish(false) }
    }
}
