package app.errand

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.errand.command.Command
import app.errand.command.CommandParser
import app.errand.speech.FutoListener
import app.errand.speech.Listener
import app.errand.speech.Speaker
import app.errand.speech.SystemListener
import app.errand.speech.VoskListener
import app.errand.wake.WakeBus

/** The assistant card: listens once, runs the command, then gets out of the way. */
class AssistActivity : AppCompatActivity(), Listener.Callbacks {
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var response: TextView
    private lateinit var mic: ImageButton
    private lateinit var input: EditText

    private lateinit var prefs: Prefs
    private lateinit var apps: AppResolver
    private lateinit var parser: CommandParser
    private lateinit var executor: CommandExecutor

    private val handler = Handler(Looper.getMainLooper())
    private var listener: Listener? = null
    private var engines: List<() -> Listener> = emptyList()
    private var engineIndex = 0
    private var awaitingExternal = false
    private var wakePaused = false

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else showStatus("Errand needs the microphone to hear you. You can still type a command.")
    }
    private val futoResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        awaitingExternal = false
        (listener as? FutoListener)?.onActivityResult(r.resultCode, r.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_assist)
        status = findViewById(R.id.status)
        transcript = findViewById(R.id.transcript)
        response = findViewById(R.id.response)
        mic = findViewById(R.id.mic)
        input = findViewById(R.id.input)

        prefs = Prefs(this)
        apps = AppResolver(this)
        parser = CommandParser(apps.musicAppNames(), prefs.wakePhrase)
        executor = CommandExecutor(this, prefs, apps)
        Speaker.init(this)
        Notifications.cancelTapToTalk(this)
        WakeBus.pause(); wakePaused = true

        findViewById<View>(R.id.root).setOnClickListener { finish() }
        findViewById<View>(R.id.card).setOnClickListener { }
        findViewById<View>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java)); finish()
        }
        mic.setOnClickListener { if (listener == null) begin() else stopListening("Stopped.") }
        input.setOnEditorActionListener { _, actionId, event ->
            val send = actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (send) { val t = input.text.toString(); input.setText(""); stopListening(null); handle(listOf(t)) }
            send
        }
        input.setOnFocusChangeListener { _, focused -> if (focused) stopListening(null) }

        handleLaunch(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handler.removeCallbacksAndMessages(null)
        handleLaunch(intent)
    }

    /** `adb shell am start -n app.errand/.AssistActivity --es text "set a timer for 5 minutes"` runs a command without speaking. */
    private fun handleLaunch(intent: Intent?) {
        val typed = intent?.getStringExtra(EXTRA_TEXT)
        if (!typed.isNullOrBlank()) handle(listOf(typed)) else begin()
    }

    private fun begin() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else listen()
    }

    private fun buildEngines(): List<() -> Listener> {
        val system = SystemListener.factories(this).map { f -> { SystemListener(this, f, this) as Listener } }
        val vosk: () -> Listener = { VoskListener(this, this) }
        val futoInstalled = FutoListener.intent().resolveActivity(packageManager) != null
        val futo: () -> Listener = { FutoListener(futoResult, this).also { awaitingExternal = true } }
        return when (prefs.recognizer) {
            "vosk" -> listOf(vosk)
            "futo" -> (if (futoInstalled) listOf(futo) else emptyList()) + system + vosk
            else -> system + vosk
        }
    }

    private fun listen() {
        Speaker.stop()
        handler.removeCallbacksAndMessages(null)
        transcript.text = ""; response.text = ""
        showStatus("Starting…")
        engines = buildEngines(); engineIndex = 0
        startEngine()
    }

    private fun startEngine() {
        listener?.destroy()
        val factory = engines.getOrNull(engineIndex) ?: run { listener = null; showStatus("No speech recognizer is available. Type a command instead."); return }
        mic.isActivated = true
        listener = factory().also { it.start() }
    }

    private fun stopListening(message: String?) {
        listener?.destroy(); listener = null
        mic.isActivated = false
        message?.let(::showStatus)
    }

    private fun showStatus(s: String) { status.text = s }

    // ---- Listener.Callbacks ----
    override fun onReady() = showStatus("Listening…")
    override fun onPartial(text: String) { transcript.text = text }
    override fun onResults(alternatives: List<String>) {
        stopListening(null)
        handle(alternatives)
    }
    override fun onError(message: String, tryNext: Boolean) {
        if (tryNext && engineIndex + 1 < engines.size) { engineIndex++; startEngine(); return }
        stopListening(message)
        if (!tryNext) handler.postDelayed({ finish() }, 4000)
    }

    // ---- Running a command ----

    private fun handle(alternatives: List<String>) {
        val parsed = alternatives.map { it to parser.parse(it) }
        val (heard, command) = parsed.firstOrNull { it.second !is Command.Unknown } ?: parsed.first()
        transcript.text = heard
        val out = executor.execute(command)
        response.text = out.message
        showStatus("")
        if (out.speak && prefs.speak && out.message.isNotEmpty()) Speaker.say(out.message)
        val deferred = out.deferred
        if (deferred != null) {
            deferred { problem ->
                if (isFinishing || isDestroyed) return@deferred
                if (problem == null) finish()
                else {
                    response.text = problem
                    if (prefs.speak) Speaker.say(problem)
                    handler.postDelayed({ finish() }, 3000)
                }
            }
        } else if (out.followUp != null) handler.postDelayed({
            runCatching { startActivity(out.followUp) }
            finish()
        }, 800)
        else if (out.closeNow) finish()
        else handler.postDelayed({ finish() }, (2000L + out.message.length * 50L).coerceAtMost(6000L))
    }

    override fun onStop() {
        super.onStop()
        // Close when the user leaves (home button, another app), but not while FUTO's screen is on top.
        if (!isChangingConfigurations && !awaitingExternal && !isFinishing) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        listener?.destroy(); listener = null
        if (wakePaused) { wakePaused = false; WakeBus.resume() }
    }

    companion object {
        const val EXTRA_TEXT = "text"
    }
}
