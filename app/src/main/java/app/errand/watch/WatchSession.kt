package app.errand.watch

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.errand.AppResolver
import app.errand.CommandExecutor
import app.errand.Kind
import app.errand.Lang
import app.errand.Prefs
import app.errand.R
import app.errand.answerTo
import app.errand.assistant.ErrandInteractionService
import app.errand.command.Command
import app.errand.command.CommandParser
import app.errand.command.lang.Language
import app.errand.link.WatchMessage
import app.errand.link.WatchWire
import app.errand.opensApp
import app.errand.speech.ExtraModels
import app.errand.speech.Listener
import app.errand.speech.SherpaListener
import app.errand.tr
import java.util.concurrent.LinkedBlockingQueue

/**
 * One connected watch: hears its requests with Commander's own speech model, carries them out on this phone without
 * the assistant card, and sends the replies back. Everything here runs on the main thread, except [send]'s writing.
 */
class WatchSession(app: Context, private val send: (WatchMessage) -> Unit) : Listener.Callbacks {
    private val context = ScreenGuard(app)
    private val main = Handler(Looper.getMainLooper())
    private val prefs = Prefs(app)
    private val apps = AppResolver(app)
    private val executor = CommandExecutor(context, prefs, apps)

    private var ears: SherpaListener? = null
    private var sound: LinkedBlockingQueue<ShortArray>? = null
    private val queue = ArrayDeque<Command>()
    private var asked: CommandExecutor.Ask? = null
    private var askTries = 0
    /** Bumped for each request, so work that finishes after a newer one (or a cancel) is dropped. */
    private var turn = 0

    private fun model() = ExtraModels.ownFor(context, prefs.recognizer, Lang.code)

    fun on(m: WatchMessage) {
        when (m) {
            is WatchMessage.Hello -> send(WatchMessage.Welcome(WatchWire.VERSION, model() != null, Lang.code))
            WatchMessage.Listen -> listen()
            is WatchMessage.Audio -> sound?.offer(WatchWire.toSamples(m.pcm))
            is WatchMessage.Say -> { deafen(); heard(m.alternatives) }
            WatchMessage.Cancel -> close()
            else -> {} // only ever sent by a phone
        }
    }

    fun close() { turn++; deafen(); queue.clear(); asked = null }

    // ---------- Hearing ----------

    private fun listen() {
        deafen()
        val m = model() ?: run { onError(tr(R.string.assist_act_no_speech_recognizer_is_available_type), false); return }
        val q = LinkedBlockingQueue<ShortArray>().also { sound = it }
        ears = SherpaListener(context, this, m, prefs.endPauseMs, q).also { it.start() }
    }

    private fun deafen() { ears?.destroy(); ears = null; sound = null }

    override fun onReady() {}
    override fun onPartial(text: String) = send(WatchMessage.Partial(text))
    override fun onResults(alternatives: List<String>) { deafen(); heard(alternatives) }
    override fun onError(message: String, tryNext: Boolean) {
        deafen(); asked = null; queue.clear()
        send(WatchMessage.Heard(""))
        send(WatchMessage.Reply(message, failed = true, asks = false, last = true))
    }

    // ---------- Doing ----------

    private fun heard(alternatives: List<String>) {
        turn++
        val language = Language.forCode(Lang.code)
        asked?.let { ask ->
            asked = null
            send(WatchMessage.Heard(alternatives.firstOrNull().orEmpty()))
            context.blocked = null
            val out = answerTo(ask, alternatives, language, mayRetry = askTries == 0)
            if (out.ask === ask) askTries++
            deliver(out)
            return
        }
        askTries = 0
        val parser = CommandParser(apps.musicAppNames(), prefs.wakePhrase, routines = prefs.routines, language = language)
        val parsed = alternatives.map { it to parser.parseAll(it) }
        val (text, commands) = parsed.firstOrNull { p -> p.second.none { it is Command.Unknown } } ?: parsed.firstOrNull() ?: return
        send(WatchMessage.Heard(text))
        queue.clear()
        queue.addAll(if (commands.size > 1) commands.sortedBy(::opensApp) else commands)
        next()
    }

    private fun next() {
        val c = queue.removeFirstOrNull() ?: return
        Log.i("Errand", "watch command: $c")
        context.blocked = null
        val out = executor.execute(c)
        if (context.blocked != null) {
            // The watch has a clock of its own, so these needn't wait for the phone to be unlocked.
            val here = when {
                c is Command.SetTimer && c.seconds > 0 -> WatchMessage.TimerHere(c.seconds, c.label, queue.isEmpty())
                c is Command.SetAlarm && c.hour != null && c.minute != null && out.kind != Kind.FAILED ->
                    WatchMessage.AlarmHere(c.hour, c.minute, c.label, c.days, queue.isEmpty())
                else -> null
            }
            if (here != null) { send(here); next(); return }
        }
        deliver(out)
    }

    private fun deliver(out: CommandExecutor.Outcome) {
        val mine = turn
        val deferred = out.deferred
        if (deferred != null) { deferred { result -> if (turn == mine) deliver(result) }; return }
        if (out.permissions.isNotEmpty()) {
            reply(tr(R.string.watch_permission, out.message), failed = true)
            return
        }
        out.followUp?.let { f -> main.postDelayed({ runCatching { context.startActivity(f) } }, 800) }
        out.afterClose?.let { main.postDelayed(it, 600) }
        when (context.blocked) {
            Blocked.LOCKED -> { reply(tr(R.string.watch_unlock), failed = true); return }
            Blocked.NOT_ASSISTANT -> { reply(tr(R.string.watch_need_assistant), failed = true); return }
            null -> {}
        }
        if (out.ask != null) {
            asked = out.ask
            send(WatchMessage.Reply(out.message, failed = false, asks = true, last = false))
        } else reply(out.message, out.kind == Kind.FAILED)
    }

    private fun reply(text: String, failed: Boolean) {
        Log.i("Errand", "watch reply: $text")
        send(WatchMessage.Reply(text, failed, asks = false, last = queue.isEmpty()))
        next()
    }

    private enum class Blocked { LOCKED, NOT_ASSISTANT }

    /**
     * Opens other apps only when they'd be seen. Android drops an app opened from the background without telling the
     * caller, unless Commander is the default assistant; and behind a lock screen it would open unseen.
     */
    private class ScreenGuard(base: Context) : ContextWrapper(base) {
        @Volatile var blocked: Blocked? = null

        override fun startActivity(intent: Intent) = startActivity(intent, null)
        override fun startActivity(intent: Intent, options: Bundle?) {
            val why = when {
                getSystemService(KeyguardManager::class.java).isKeyguardLocked -> Blocked.LOCKED
                ErrandInteractionService.instance == null -> Blocked.NOT_ASSISTANT
                else -> null
            }
            if (why != null) { blocked = why; Log.i("Errand", "watch: didn't open ${intent.action} ($why)") }
            else super.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
        }
    }
}
