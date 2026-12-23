package app.errand.watch

import android.content.Context
import android.os.BatteryManager
import app.errand.command.Calc
import app.errand.command.Command
import app.errand.command.TimeZones
import app.errand.command.Units
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/** What the watch does by itself, when the phone isn't connected (or hands it a timer or alarm). */
class OnWatch(private val context: Context, private val say: Texts) {
    class Answer(val text: String, val failed: Boolean = false)

    fun run(c: Command): Answer = when (c) {
        is Command.SetTimer -> if (c.seconds > 0) timer(c.seconds, c.label) else needsPhone()
        is Command.SetAlarm -> if (c.hour != null && c.minute != null) alarm(c.hour, c.minute, c.label, c.days, c.day) else needsPhone()
        Command.CancelTimer -> Answer(say(if (Rings.cancel(context, timers = true)) R.string.timers_off else R.string.no_timers))
        is Command.CancelAlarm -> Answer(say(if (Rings.cancel(context, timers = false, c.hour, c.minute, c.all)) R.string.alarms_off else R.string.no_alarms))
        Command.ShowTimers -> list(timers = true)
        Command.ShowAlarms -> list(timers = false)
        is Command.TellTime -> time(c.place)
        is Command.TellDate -> date(c)
        is Command.Battery -> if (c.other == null) battery() else needsPhone()
        is Command.Calculate -> runCatching { Calc.eval(c.expression) }.getOrNull()
            ?.let { Answer("${c.expression.replace("%of", "% of").replace("sqrt", "√").replace("*", "×").replace("/", "÷").replace(Regex("\\s+"), " ")} = ${Calc.format(it)}") }
            ?: Answer(say(R.string.info_i_couldn_t_work_that_out), true)
        is Command.Convert -> convert(c)
        Command.FlipCoin -> Answer(say(if (Random.nextBoolean()) R.string.more_heads else R.string.more_tails))
        is Command.RollDice -> List(c.count) { Random.nextInt(1, c.sides + 1) }
            .let { r -> Answer(r.joinToString(" + ") + if (r.size > 1) " = ${r.sum()}" else "") }
        is Command.RandomNumber -> Answer("${Random.nextInt(c.min, c.max + 1)}")
        Command.Dismiss -> Answer("")
        is Command.Unknown -> Answer(say(R.string.command_ex_sorry_i_can_t_do_that), true)
        else -> needsPhone()
    }

    private fun needsPhone() = Answer(say(R.string.needs_phone), true)

    fun timer(seconds: Int, label: String?): Answer {
        val name = label?.let { say(R.string.named_timer, cap(it)) } ?: say(R.string.timer)
        Rings.addTimer(context, name, seconds)
        return Answer(say(R.string.command_ex_set_for, name, say.duration(seconds)))
    }

    fun alarm(hour: Int, minute: Int, label: String?, days: List<Int>, day: LocalDate? = null): Answer {
        val at = Rings.addAlarm(context, label?.let(::cap) ?: say(R.string.alarm), hour, minute, days, day)
            ?: return Answer(say(R.string.time_passed), true)
        val on = at.format(DateTimeFormatter.ofPattern("EEEE", say.locale))
        return Answer(say(if (days.isEmpty()) R.string.alarm_set else R.string.alarm_set_repeating, say.clock(hour, minute), on))
    }

    private fun list(timers: Boolean): Answer {
        val now = System.currentTimeMillis()
        val all = Rings.all(context).filter { it.timer == timers }
        if (all.isEmpty()) return Answer(say(if (timers) R.string.no_timers else R.string.no_alarms))
        return Answer(all.sortedBy { it.at }.joinToString("\n") {
            if (timers) "${it.name}: ${say.duration(((it.at - now + 999) / 1000).toInt().coerceAtLeast(0))}"
            else java.time.Instant.ofEpochMilli(it.at).atZone(java.time.ZoneId.systemDefault())
                .let { t -> "${it.name}: ${t.format(DateTimeFormatter.ofPattern("EEE", say.locale))} ${say.clock(t.hour, t.minute)}" }
        })
    }

    private fun time(place: String?): Answer {
        if (place == null) return ZonedDateTime.now().let { Answer(say(R.string.info_it_s, say.clock(it.hour, it.minute))) }
        val name = TimeZones.spoken(place)
        val zone = TimeZones.zoneFor(place) ?: return Answer(say(R.string.info_i_don_t_know_the_time, name), true)
        val there = ZonedDateTime.now(zone)
        val day = when (ChronoUnit.DAYS.between(LocalDate.now(), there.toLocalDate())) {
            1L -> " " + say(R.string.day_tomorrow); -1L -> " " + say(R.string.day_yesterday); else -> ""
        }
        return Answer(say(R.string.info_in_it_s, name, say.clock(there.hour, there.minute), day))
    }

    private fun date(c: Command.TellDate): Answer {
        val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(say.locale)
        c.place?.let { p ->
            val name = TimeZones.spoken(p)
            val zone = TimeZones.zoneFor(p) ?: return Answer(say(R.string.info_i_don_t_know_the_time, name), true)
            return Answer(say(R.string.info_in_it_s_2, name, LocalDate.now(zone).format(full)))
        }
        val today = LocalDate.now()
        val d = c.date ?: today
        return Answer(say(when {
            d == today -> R.string.info_today_is
            d == today.plusDays(1) -> R.string.info_tomorrow_is
            d == today.minusDays(1) -> R.string.info_yesterday_was
            d < today -> R.string.info_that_was
            else -> R.string.info_that_is
        }, d.format(full)))
    }

    private fun battery(): Answer {
        val bm = context.getSystemService(BatteryManager::class.java)
        return Answer(say(R.string.info_battery_is_at_percent, bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            if (bm.isCharging) say(R.string.info_charging) else ""))
    }

    private fun convert(c: Command.Convert): Answer {
        val from = Units.unit(c.from); val to = Units.unit(c.to)
        if (from == null || to == null) return Answer(say(R.string.more_i_don_t_know_that_unit), true)
        val v = Units.convert(c.amount, from, to)
            ?: return Answer(say(R.string.more_cant_convert, Units.plural(from, say.code), Units.plural(to, say.code)), true)
        return Answer(say(R.string.more_converted, Units.describe(c.amount, from, say.code), Units.describe(v, to, say.code)))
    }

    private fun cap(s: String) = s.replaceFirstChar(Char::uppercase)
}
