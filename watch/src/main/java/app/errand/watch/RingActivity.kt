package app.errand.watch

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/** A timer or alarm going off, over whatever is on screen. */
class RingActivity : Activity() {
    private val close = { finish() }

    override fun onCreate(state: Bundle?) { super.onCreate(state); setContentView(R.layout.activity_ring); show() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show() }
    override fun onDestroy() { super.onDestroy(); if (RingService.onStopped === close) RingService.onStopped = null }

    private fun show() {
        val name = RingService.ringing ?: run { finish(); return }
        RingService.onStopped = close
        findViewById<TextView>(R.id.what).text = name
        findViewById<Button>(R.id.stop).setOnClickListener { RingService.stop(this) }
    }
}
