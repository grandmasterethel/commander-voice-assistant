package app.errand

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import app.errand.command.Command
import app.errand.command.CommandParser
import app.errand.speech.BtAudio
import app.errand.speech.Earcons
import app.errand.speech.FutoListener
import app.errand.speech.Listener
import app.errand.speech.Speaker
import app.errand.speech.SystemListener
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
    /** Whether Commander's own recognizer took the last request: Android's recognizers play their own tone. */
    private var usingOwn = false
    private var engines: List<() -> Listener> = emptyList()
    private var engineIndex = 0
    private var awaitingExternal = false
    private var wakePaused = false
    private var silent = false
    private var pending: Command? = null
    /** Commands still to run, when one request held several ("…and then…") or named a routine. */
    private val queue = ArrayDeque<Command>()
    /** Replies so far in this request, shown together. */
    private val replies = mutableListOf<String>()
    /** A question Commander asked ("Do you wish to reply?"); the next thing heard answers it. */
    private var pendingAsk: CommandExecutor.Ask? = null
    private var askTries = 0
    private var afterClose: (() -> Unit)? = null

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val c = pending; pending = null
        if (c != null && r.values.all { it }) run(c)
        else { queue.clear(); show(tr(R.string.assist_act_ok_i_ll_need_that_permission), kind = Kind.FAILED); closeAfter(3000) }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else showStatus(tr(R.string.assist_act_commander_needs_the_microphone_to_hear))
    }
    private val futoResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        awaitingExternal = false
        (listener as? FutoListener)?.onActivityResult(r.resultCode, r.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Appear over a lock screen or screensaver and light the screen (wake word on a dozing smart display).
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContentView(R.layout.activity_assist)
        status = findViewById(R.id.status)
        transcript = findViewById(R.id.transcript)
        response = findViewById(R.id.response)
        mic = findViewById(R.id.mic)
        input = findViewById(R.id.input)

        prefs = Prefs(this)
        apps = AppResolver(this)
        parser = newParser()
        if (prefs.btAudio) BtAudio.init(this)
        executor = CommandExecutor(this, prefs, apps)
        Speaker.init(this, Privacy.ttsEngine(this, prefs.privacy))
        Notifications.cancelTapToTalk(this)
        engageWake()

        val root = findViewById<View>(R.id.root)
        // Android 15+ draws apps edge to edge; keep the card above the navigation bar and keyboard.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        root.setOnClickListener { finish() }
        // Moving TalkBack around the card counts as using it, so it doesn't close meanwhile.
        root.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(host: ViewGroup, child: View, event: AccessibilityEvent): Boolean {
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) stayOpen()
                return super.onRequestSendAccessibilityEvent(host, child, event)
            }
        }
        findViewById<View>(R.id.card).setOnClickListener { }
        applyCardSize(prefs.cardFull)
        findViewById<View>(R.id.expand).setOnClickListener { prefs.cardFull = !prefs.cardFull; applyCardSize(prefs.cardFull) }
        findViewById<View>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java)); finish()
        }
        mic.setOnClickListener {
            val waiting = startWaiting
            when {
                waiting != null -> { handler.removeCallbacks(waiting); startWaiting = null; startEngine() } // don't wait for the screen reader
                listener == null -> begin()
                else -> stopListening(tr(R.string.assist_act_stopped))
            }
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val send = actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            // A physical Enter key arrives here twice, the second time with nothing left to send.
            if (send && input.text.isNotBlank()) { val t = input.text.toString(); input.setText(""); stopListening(null); engage(); handle(listOf(t)) }
            send
        }
        input.setOnFocusChangeListener { _, focused -> if (focused) stopListening(null) }
        input.doAfterTextChanged { stayOpen() }

        handleLaunch(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handler.removeCallbacksAndMessages(null)
        handleLaunch(intent)
    }

    /** `adb shell am start -n app.errand/.AssistActivity --es text "set a timer for 5 minutes"` runs a command without speaking. */
    private fun handleLaunch(intent: Intent?) {
        silent = intent?.getBooleanExtra(EXTRA_SILENT, false) == true
        engage()
        intent?.getStringExtra(Announcer.EXTRA_KEY)?.let { key -> announce(key, intent.getLongExtra(Announcer.EXTRA_SINCE, 0L)); return }
        val typed = intent?.getStringExtra(EXTRA_TEXT)
        if (!typed.isNullOrBlank()) { stopListening(null); handle(listOf(typed)) } else begin()
    }

    /** A message arrived while connected to the car: ask whether to read it, over Bluetooth if possible. */
    private fun announce(key: String, since: Long) {
        stopListening(null)
        queue.clear(); replies.clear(); pendingAsk = null; askTries = 0
        transcript.text = ""
        val go = { if (!isFinishing && !isDestroyed) { app.errand.speech.OtherAudio.update(); apply(executor.announceMessage(key, since)) } }
        if (prefs.btAudio && !silent && !BtAudio.active && BtAudio.available(this)) {
            showStatus(tr(R.string.assist_act_connecting_to_bluetooth))
            BtAudio.start(this) { go() }
        } else go()
    }

    private fun begin() {
        engage()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else listen()
    }

    private fun newParser() = CommandParser(apps.musicAppNames(), prefs.wakePhrase, routines = prefs.routines,
        language = app.errand.command.lang.Language.forCode(Lang.code))

    private fun buildEngines(): List<() -> Listener> {
        val system = SystemListener.factories(this, prefs.privacy).map { f -> { SystemListener(this, f, this, prefs.endPauseMs) as Listener } }
        val futoInstalled = FutoListener.intent().resolveActivity(packageManager) != null
        val futo: () -> Listener = { FutoListener(futoResult, this).also { awaitingExternal = true } }
        // Commander's own recognizer in its language: the chosen model if it's downloaded, else any downloaded one.
        val own = app.errand.speech.ExtraModels.ownFor(this, prefs.recognizer, Lang.code)
            ?.let { m -> listOf<() -> Listener>({ app.errand.speech.SherpaListener(this, this, m, prefs.endPauseMs) }) } ?: emptyList()
        val chosen = app.errand.speech.ExtraModels.resolve(prefs.recognizer, Lang.code) != null
        return when {
            chosen -> own + system
            prefs.recognizer == "futo" -> (if (futoInstalled) listOf(futo) else emptyList()) + system + own
            else -> system + own
        }
    }

    /** Compact card at the bottom, or [full] screen with large text so dictation is easy to read. */
    private fun scrollToEnd() { findViewById<android.widget.ScrollView>(R.id.texts).let { v -> v.post { v.fullScroll(View.FOCUS_DOWN) } } }

    private fun applyCardSize(full: Boolean) {
        val d = resources.displayMetrics.density
        val card = findViewById<android.widget.LinearLayout>(R.id.card)
        (card.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
            height = if (full) android.view.ViewGroup.LayoutParams.MATCH_PARENT else android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            setMargins(((if (full) 4 else 12) * d).toInt(), ((if (full) 4 else 12) * d).toInt(), ((if (full) 4 else 12) * d).toInt(), ((if (full) 4 else 12) * d).toInt())
            card.layoutParams = this
        }
        (findViewById<View>(R.id.texts).layoutParams as android.widget.LinearLayout.LayoutParams).apply {
            height = if (full) 0 else android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            weight = 1f // compact: shrinks and scrolls when large text doesn't fit, so the buttons below stay
            findViewById<View>(R.id.texts).layoutParams = this
        }
        transcript.textSize = if (full) 40f else 22f
        response.textSize = if (full) 30f else 16f
        status.textSize = if (full) 20f else 14f
        findViewById<android.widget.ImageButton>(R.id.expand).apply {
            setImageResource(if (full) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen)
            contentDescription = getString(if (full) R.string.exit_full_screen else R.string.full_screen)
        }
    }

    /** [fresh] false: listening for the answer to Commander's own question, so keep the conversation. */
    private fun listen(fresh: Boolean = true) {
        Speaker.stop()
        handler.removeCallbacksAndMessages(null)
        if (fresh) { pendingAsk = null; queue.clear(); replies.clear(); response.text = "" }
        transcript.text = ""
        engines = buildEngines(); engineIndex = 0
        // In the car (or with a headset), hear and answer through Bluetooth.
        if (prefs.btAudio && !silent && !BtAudio.active && BtAudio.available(this)) {
            showStatus(tr(R.string.assist_act_connecting_to_bluetooth), announce = false)
            BtAudio.start(this) { if (!isFinishing && !isDestroyed) { showStatus("Starting…", announce = false); startWhenHeard(fresh) } }
            return
        }
        showStatus("Starting…", announce = false)
        startWhenHeard(fresh)
    }

    private var startWaiting: Runnable? = null

    /** Starts listening, but with a screen reader only once it has stopped talking, so Commander doesn't hear it. */
    private fun startWhenHeard(opening: Boolean) {
        startWaiting?.let(handler::removeCallbacks); startWaiting = null
        if (!ScreenReader.on(this)) { startEngine(); return }
        val begun = SystemClock.uptimeMillis()
        // TalkBack can take well over a second to begin reading a card that has just opened, and pauses between parts.
        val atLeast = if (opening) 1800 else 600
        var quietSince = begun
        startWaiting = object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                if (ScreenReader.talking(this@AssistActivity)) quietSince = now
                // Don't wait forever: it can be reading something long. It goes quiet by itself when the microphone opens.
                if ((now - begun < atLeast || now - quietSince < 600) && now - begun < 8000) handler.postDelayed(this, 100)
                else { startWaiting = null; startEngine() }
            }
        }.also(handler::post)
    }

    private fun startEngine() {
        listener?.destroy()
        val factory = engines.getOrNull(engineIndex) ?: run { listener = null; showStatus(tr(R.string.assist_act_no_speech_recognizer_is_available_type)); return }
        micOn(true)
        app.errand.speech.OtherAudio.update()
        listener = factory().also { usingOwn = it is app.errand.speech.SherpaListener; it.start() }
    }

    private fun stopListening(message: String?) {
        startWaiting?.let(handler::removeCallbacks); startWaiting = null
        listener?.destroy(); listener = null
        micOn(false)
        message?.let(::showStatus)
    }

    private fun micOn(on: Boolean) {
        mic.isActivated = on
        mic.contentDescription = getString(if (on) R.string.stop_listening else R.string.talk)
    }

    /** [announce] false: a screen reader stays quiet about it, because the microphone is opening. */
    private fun showStatus(s: String, announce: Boolean = true) {
        status.accessibilityLiveRegion = if (announce) View.ACCESSIBILITY_LIVE_REGION_POLITE else View.ACCESSIBILITY_LIVE_REGION_NONE
        status.text = s
    }

    // ---- Closing ----

    private var closeMs = 0L
    private val close = object : Runnable {
        override fun run() {
            // Not while a command is being typed.
            if (input.text.isEmpty()) finish() else { rest.run(); handler.postDelayed(this, closeMs) }
        }
    }
    /** The card is only still there to be read: music and the wake word carry on. */
    private val rest = object : Runnable {
        override fun run() {
            if (Speaker.speaking || Earcons.playing) { handler.postDelayed(this, 250); return }
            if (BtAudio.active) BtAudio.release(this@AssistActivity)
            if (wakePaused) { wakePaused = false; WakeBus.resume() }
            if (holdingAudio) { holdingAudio = false; app.errand.speech.OtherAudio.release("card") }
        }
    }

    /** Closes the card in [ms], or later for someone who needs longer to read it. */
    private fun closeAfter(ms: Long) {
        cancelClose()
        closeMs = ScreenReader.timeout(this, ms)
        if (closeMs > ms) handler.postDelayed(rest, ms)
        handler.postDelayed(close, closeMs)
    }

    private fun cancelClose() { handler.removeCallbacks(close); handler.removeCallbacks(rest) }

    /** The card is being used: start its closing time again. */
    private fun stayOpen() {
        if (!handler.hasCallbacks(close)) return
        handler.removeCallbacks(close); handler.postDelayed(close, closeMs)
    }

    override fun onUserInteraction() { super.onUserInteraction(); stayOpen() }

    private fun engageWake() { if (!wakePaused) { wakePaused = true; WakeBus.pause() } }

    /** A request is starting: keep music quiet for the whole conversation (listening included), and the wake word off the microphone. */
    private fun engage() {
        cancelClose()
        engageWake()
        if (!silent && !holdingAudio) { holdingAudio = true; app.errand.speech.OtherAudio.acquire(this, "card") }
    }

    // ---- Listener.Callbacks ----
    override fun onReady() {
        showStatus("Listening…", announce = false)
        // Felt instead of spoken, so the microphone doesn't hear it.
        if (ScreenReader.on(this)) mic.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
    override fun onPartial(text: String) { transcript.text = text; scrollToEnd() }
    override fun onResults(alternatives: List<String>) {
        stopListening(null)
        handle(alternatives)
    }
    override fun onError(message: String, tryNext: Boolean) {
        if (tryNext && engineIndex + 1 < engines.size) { engineIndex++; startEngine(); return }
        if (pendingAsk != null) {
            pendingAsk = null
            stopListening(null)
            apply(CommandExecutor.Outcome(tr(R.string.assist_act_i_didn_t_hear_an_answer), kind = Kind.FAILED))
            return
        }
        stopListening(message)
        if (prefs.replyStyle == "sounds") sound(Kind.FAILED)
        if (!tryNext) closeAfter(4000)
    }

    // ---- Running a command ----

    private fun handle(alternatives: List<String>) {
        pendingAsk?.let { answer(it, alternatives); return }
        askTries = 0
        // The screen can outlive a change of language (it's reused for each request): follow the current one.
        if (parser.language?.code != app.errand.command.lang.Language.forCode(Lang.code)?.code) parser = newParser()
        val parsed = alternatives.map { it to parser.parseAll(it) }
        val (heard, commands) = parsed.firstOrNull { p -> p.second.none { it is Command.Unknown } } ?: parsed.first()
        transcript.text = heard
        queue.clear(); replies.clear()
        queue.addAll(if (commands.size > 1) commands.sortedBy { opensApp(it) } else commands)
        next()
    }

    /** The user's reply to a question Commander asked. */
    private fun answer(ask: CommandExecutor.Ask, alternatives: List<String>) {
        pendingAsk = null
        val heard = alternatives.firstOrNull { it.isNotBlank() }.orEmpty().trim()
        transcript.text = heard
        android.util.Log.i("Errand", "answer: $heard")
        val out = answerTo(ask, alternatives, parser.language, mayRetry = askTries == 0)
        if (out.ask === ask) askTries++
        apply(out)
    }

    /** Ask the question's follow-up: listen again (after the bing, for a message to send). */
    private fun startAsk(ask: CommandExecutor.Ask) {
        if (isFinishing || isDestroyed) return
        pendingAsk = ask
        if (silent) {
            // Testing: wait for a typed answer (am start … --es text "yes") instead of using the microphone.
            showStatus(tr(R.string.assist_act_waiting_for_a_typed_answer))
            handler.postDelayed({ if (pendingAsk === ask) finish() }, 30_000)
            return
        }
        if (ask is CommandExecutor.Ask.Dictate) {
            showStatus(tr(R.string.assist_act_say_your_message))
            // Android's recognizers play their own "listening" tone; only Commander's own recognizer needs our cue.
            if (prefs.replyStyle != "silent" && usingOwn) Earcons.success()
            whenQuiet(150) { if (pendingAsk === ask) listen(fresh = false) }
        } else listen(fresh = false)
    }

    private fun next() { queue.removeFirstOrNull()?.let(::run) }

    /** Wait until any reply has finished playing, then [action]. */
    private fun whenQuiet(minDelay: Long, action: () -> Unit) {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (Speaker.speaking || Earcons.playing) handler.postDelayed(this, 200) else action()
            }
        }, minDelay)
    }

    private fun run(command: Command) {
        android.util.Log.i("Errand", "command: $command")
        val out = executor.execute(command)
        if (out.permissions.isNotEmpty()) {
            show(out.message, out.speak, kind = null)
            pending = command
            permissionRequest.launch(Compat.existing(out.permissions.toTypedArray()))
            return
        }
        apply(out)
    }

    /**
     * Shows a reply and, depending on the Replies setting, reads it out or plays a sound.
     * [kind] null means no sound (a permission prompt, or a placeholder while work finishes).
     */
    private fun show(message: String, speak: Boolean = true, kind: Kind? = Kind.DONE) {
        // A screen reader reads the reply out, unless Commander says it itself.
        val spoken = !silent && speak && (prefs.replyStyle == "spoken" || prefs.replyStyle == "sounds" && kind == Kind.ANSWER)
        response.accessibilityLiveRegion = if (spoken) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE
        response.text = (replies + message).filter { it.isNotEmpty() }.joinToString("\n")
        scrollToEnd()
        showStatus("")
        if (message.isEmpty()) return
        when (prefs.replyStyle) {
            "spoken" -> if (speak) say(message)
            "sounds" -> if (kind == Kind.ANSWER) { if (speak) say(message) } else if (kind != null) sound(kind)
        }
    }

    private fun say(message: String) { if (!silent) Speaker.say(message) }

    private fun sound(kind: Kind) {
        android.util.Log.i("Errand", "reply sound: $kind")
        if (silent) return
        if (kind == Kind.FAILED) Earcons.failure() else Earcons.success()
    }

    private fun apply(out: CommandExecutor.Outcome) {
        android.util.Log.i("Errand", "reply: ${out.message}")
        show(out.message, out.speak, kind = if (out.deferred != null) null else out.kind)
        if (out.deferred == null && out.message.isNotEmpty()) replies += out.message
        afterClose = out.afterClose ?: afterClose
        val deferred = out.deferred
        when {
            deferred != null -> deferred { result -> if (!isFinishing && !isDestroyed) apply(result) }
            out.ask != null -> whenQuiet(300) { startAsk(out.ask) }
            queue.isNotEmpty() -> {
                out.followUp?.let { f -> handler.postDelayed({ runCatching { startActivity(f) } }, 800) }
                whenQuiet(if (out.closeNow || out.followUp != null) 1500 else 400) { next() }
            }
            out.followUp != null -> handler.postDelayed({ runCatching { startActivity(out.followUp) }; finish() }, 800)
            out.closeNow -> finish()
            else -> closeAfter((2500L + out.message.length * 50L).coerceAtMost(9000L))
        }
    }

    private var holdingAudio = false

    override fun onStart() { super.onStart(); showing = true }

    override fun onStop() {
        super.onStop()
        // Close when the user leaves (home button, another app), but not while FUTO's screen is on top.
        if (!isChangingConfigurations && !awaitingExternal && !isFinishing && queue.isEmpty()) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        showing = false
        handler.removeCallbacksAndMessages(null)
        listener?.destroy(); listener = null
        if (wakePaused) { wakePaused = false; WakeBus.resume() }
        if (BtAudio.active) BtAudio.releaseWhenQuiet(this)
        if (holdingAudio) { holdingAudio = false; app.errand.speech.OtherAudio.release("card") }
        afterClose?.let { a -> afterClose = null; Handler(Looper.getMainLooper()).postDelayed(a, 600) }
    }

    companion object {
        const val EXTRA_TEXT = "text"
        /** Testing aid: never speak replies. */
        const val EXTRA_SILENT = "silent"
        /** True while the card is on screen (so a new message doesn't interrupt a conversation). */
        @Volatile var showing = false
    }
}
