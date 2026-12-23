package app.errand

import app.errand.CommandExecutor.Ask
import app.errand.CommandExecutor.Outcome
import app.errand.command.Answers
import app.errand.command.Command
import app.errand.command.lang.Language

// What the assistant card and the watch (watch.WatchSession) share.

/** Commands that bring up another app go last, so the rest can finish (and be heard) first. */
internal fun opensApp(c: Command) = when (c) {
    is Command.Navigate, is Command.PlayMedia, is Command.PlayVideo, is Command.OpenApp, is Command.OpenWebsite,
    is Command.ShowMap, is Command.RouteOverview, is Command.ShowPhotos, is Command.StoreSearch, is Command.TakePhoto,
    is Command.Call, is Command.Text, is Command.Email, is Command.CreateEvent, is Command.ShowCalendar, is Command.Note,
    is Command.WebSearch, is Command.ImageSearch, is Command.Toggle, Command.ShowTimers, Command.ShowAlarms,
    Command.Screenshot, Command.LockScreen -> true
    else -> false
}

/**
 * What the reply [alternatives] to Commander's question [ask] leads to. An unclear answer asks the same question
 * again (the outcome's `ask` is [ask] itself) while [mayRetry].
 */
internal fun answerTo(ask: Ask, alternatives: List<String>, language: Language?, mayRetry: Boolean): Outcome {
    val heard = alternatives.firstOrNull { it.isNotBlank() }.orEmpty().trim()
    fun yesNo(s: String) = language?.yesNo(s) ?: Answers.yesNo(s)
    fun neverMind() = Outcome(tr(R.string.assist_act_ok_never_mind), kind = Kind.FAILED)
    return when (ask) {
        is Ask.YesNo -> when (alternatives.firstNotNullOfOrNull(::yesNo)) {
            true -> ask.onYes()
            false -> ask.onNo()
            null -> if (mayRetry) Outcome(tr(R.string.assist_act_please_say_yes_or_no), kind = Kind.ANSWER, ask = ask) else neverMind()
        }
        is Ask.Dictate -> if (heard.isEmpty()) neverMind() else ask.onText(heard)
        is Ask.Choose -> {
            val i = alternatives.firstNotNullOfOrNull { language?.pick(it, ask.options.size) ?: Answers.pick(it, ask.options) }
            when {
                i != null -> ask.onPick(i)
                alternatives.any { yesNo(it) == false } -> neverMind()
                mayRetry -> Outcome(tr(R.string.assist_act_please_say_the_full_name), kind = Kind.ANSWER, ask = ask)
                else -> neverMind()
            }
        }
    }
}
