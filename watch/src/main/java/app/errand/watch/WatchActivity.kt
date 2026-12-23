package app.errand.watch

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import app.errand.command.CommandParser
import app.errand.command.lang.Language
import app.errand.link.WatchMessage

/**
 * Opens listening. With the phone connected, the phone hears and does what's asked; without it, the watch does what it
 * can by itself ([OnWatch]).
 */
class WatchActivity : Activity(), PhoneLink.Callbacks, WatchEars.Callbacks {
    private lateinit var status: TextView
    private lateinit var heard: TextView
    private lateinit var reply: TextView
    private lateinit var mic: ImageButton
    private lateinit var scroll: ScrollView

    private val main = Handler(Looper.getMainLooper())
    private var link: PhoneLink? = null
    private var hello: WatchMessage.Welcome? = null
    private lateinit var say: Texts
    private var recorder: WatchMic? = null
    private var ears: WatchEars? = null
    /** Words given at launch (a test), instead of listening. */
    private var typed: String? = null
    /** A request is with the phone, so losing it now means no answer is coming. */
    private var waiting = false
    private val leave = Runnable { finish() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_watch)
        status = findViewById(R.id.status); heard = findViewById(R.id.heard); reply = findViewById(R.id.reply)
        mic = findViewById(R.id.mic); scroll = findViewById(R.id.scroll)
        say = Texts(this)
        // The square that fits inside a round screen, a little wider for the lines in the middle.
        val m = resources.displayMetrics
        val side = m.widthPixels / 10; val top = m.heightPixels / 6
        findViewById<View>(R.id.texts).setPadding(side, top, side, if (resources.configuration.isScreenRound) top else side)
        mic.setOnClickListener { if (mic.isActivated) stopListening() else begin() }
        scroll.setOnTouchListener { _, _ -> main.removeCallbacks(leave); false }
        scroll.requestFocus() // so the crown scrolls
        typed = debugText(intent)
        if (state == null) Rings.rearm(this) // Android forgets them if it force-stops the app
        begin()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); typed = debugText(intent); begin() }

    /** `adb shell am start -n …/app.errand.watch.WatchActivity --es text "…"`, in debug builds only. */
    private fun debugText(i: Intent) = if (BuildConfig.DEBUG) i.getStringExtra("text") else null

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !askingPermission) finish()
    }

    override fun onDestroy() { super.onDestroy(); main.removeCallbacksAndMessages(null); quiet(); link?.close(); link = null }

    // ---------- Starting ----------

    private var askingPermission = false

    private fun begin() {
        // Something is ringing: whoever opens the app wants it to stop.
        if (RingService.ringing != null) { startActivity(Intent(this, RingActivity::class.java)); finish(); return }
        main.removeCallbacks(leave)
        quiet(); waiting = false
        heard.text = ""; reply.text = ""
        val need = buildList {
            if (typed == null) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        val asked = getPreferences(MODE_PRIVATE)
        // Ask for everything the first time; after that, only the microphone is worth asking for again.
        if (need.isNotEmpty() && (!asked.getBoolean("asked", false) || Manifest.permission.RECORD_AUDIO in need)) {
            asked.edit().putBoolean("asked", true).apply()
            askingPermission = true
            requestPermissions(need.toTypedArray(), 1)
            return
        }
        val now = hello
        if (link != null && now != null) { ready(now); return }
        if (link != null) return // still connecting
        status.text = say(R.string.connecting)
        link = PhoneLink(applicationContext, this).also { it.open() }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        askingPermission = false
        if (typed == null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) status.text = say(R.string.mic_needed)
        else begin()
    }

    override fun onConnected(hello: WatchMessage.Welcome) {
        this.hello = hello
        say = Texts(this, hello.language)
        ready(hello)
    }

    override fun onGone() {
        val lostAnswer = waiting || recorder != null
        link = null; hello = null; waiting = false
        if (lostAnswer) { quiet(); answer(say(R.string.lost_phone), failed = true, last = true); return }
        if (ears != null || reply.text.isNotEmpty()) return // it was finished with, or the watch is listening by itself
        say = Texts(this)
        ready(null)
    }

    /** Ready for a request, with the phone's [hello] or on the watch alone. */
    private fun ready(hello: WatchMessage.Welcome?) {
        typed?.let { t -> typed = null; onHeard(listOf(t)); return }
        if (hello?.hears == true) {
            val r = WatchMic { pcm -> link?.send(WatchMessage.Audio(pcm)) }
            link?.send(WatchMessage.Listen)
            if (!r.start()) { link?.send(WatchMessage.Cancel); answer(say(R.string.mic_busy), failed = true, last = true); return }
            recorder = r
            onReady()
        } else {
            ears = WatchEars(this, say.locale.toLanguageTag(), this)
            if (ears?.start() != true) { ears = null; answer(say(R.string.no_recognizer), failed = true, last = true) }
        }
    }

    private fun quiet() { recorder?.stop(); recorder = null; ears?.stop(); ears = null; mic.isActivated = false }

    private fun stopListening() { quiet(); link?.send(WatchMessage.Cancel); status.text = "" }

    // ---------- Hearing ----------

    override fun onReady() {
        mic.isActivated = true
        status.text = say(if (hello != null) R.string.listening else R.string.listening_alone)
        buzz(VibrationEffect.EFFECT_CLICK)
    }

    override fun onPartial(text: String) { heard.text = text }

    override fun onHeard(alternatives: List<String>) {
        quiet()
        val phone = link?.takeIf { hello != null }
        when {
            alternatives.isEmpty() -> { phone?.send(WatchMessage.Cancel); answer(say(R.string.futo_liste_i_didn_t_catch_that), failed = true, last = true) }
            phone != null -> { heard.text = alternatives.first(); working(); phone.send(WatchMessage.Say(alternatives)) }
            else -> alone(alternatives)
        }
    }

    private fun working() { waiting = true; status.text = "…" }

    // ---------- Doing ----------

    private fun alone(alternatives: List<String>) {
        val parser = CommandParser(language = Language.forCode(say.code))
        val parsed = alternatives.map { it to parser.parseAll(it) }
        val (text, commands) = parsed.firstOrNull { p -> p.second.none { it is app.errand.command.Command.Unknown } } ?: parsed.first()
        Log.i("Errand", "on the watch: $commands")
        heard.text = text
        val out = commands.map { OnWatch(this, say).run(it) }
        answer(out.map { it.text }.filter { it.isNotEmpty() }.distinct().joinToString("\n"), out.any { it.failed }, last = true)
    }

    override fun onMessage(m: WatchMessage) {
        when (m) {
            is WatchMessage.Partial -> onPartial(m.text)
            is WatchMessage.Heard -> { quiet(); if (m.text.isNotEmpty()) heard.text = m.text; working() }
            is WatchMessage.Reply -> {
                answer(m.text, m.failed, m.last)
                if (m.asks) { main.postDelayed({ hello?.let(::ready) }, 600) }
            }
            is WatchMessage.TimerHere -> OnWatch(this, say).timer(m.seconds, m.label).let { answer(it.text, it.failed, m.last) }
            is WatchMessage.AlarmHere -> OnWatch(this, say).alarm(m.hour, m.minute, m.label, m.days).let { answer(it.text, it.failed, m.last) }
            else -> {}
        }
    }

    private fun answer(text: String, failed: Boolean, last: Boolean) {
        Log.i("Errand", "answer: $text")
        reply.text = listOf(reply.text.toString(), text).filter { it.isNotEmpty() }.joinToString("\n")
        if (last) waiting = false
        status.text = if (last) "" else "…"
        scroll.post { scroll.smoothScrollTo(0, 0) }
        buzz(if (failed) VibrationEffect.EFFECT_DOUBLE_CLICK else VibrationEffect.EFFECT_TICK)
        main.removeCallbacks(leave)
        if (last) main.postDelayed(leave, (6000L + text.length * 60L).coerceAtMost(20_000L))
    }

    private fun buzz(effect: Int) = getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createPredefined(effect))
}
