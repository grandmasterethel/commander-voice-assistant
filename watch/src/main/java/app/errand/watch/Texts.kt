package app.errand.watch

import android.content.Context
import android.content.res.Configuration
import android.text.format.DateFormat
import app.errand.command.TimeOfDay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The watch app's words in [code]'s language: the phone's while connected (it's what the phone listens in), else the watch's own. */
class Texts(base: Context, val code: String = own()) {
    val locale: Locale = Locale.getDefault().takeIf { it.language == code }
        ?: when (code) { "pt" -> Locale("pt", "BR"); "en" -> Locale.US; else -> Locale(code) }
    val context: Context = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })

    operator fun invoke(id: Int, vararg args: Any): String = if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    fun duration(seconds: Int): String {
        val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
        fun q(id: Int, n: Int) = context.resources.getQuantityString(id, n, n)
        return listOfNotNull(q(R.plurals.hours, h).takeIf { h > 0 }, q(R.plurals.minutes, m).takeIf { m > 0 },
            q(R.plurals.seconds, s).takeIf { s > 0 }).joinToString(" ").ifEmpty { q(R.plurals.seconds, 0) }
    }

    fun clock(h: Int, m: Int): String = when {
        DateFormat.is24HourFormat(context) -> "%02d:%02d".format(h, m)
        code == "en" -> TimeOfDay.format(h, m)
        else -> LocalTime.of(h, m).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    }

    companion object {
        private val SUPPORTED = setOf("en", "fr", "it", "es", "de", "nl", "pt", "sv")
        fun own() = Locale.getDefault().language.takeIf { it in SUPPORTED } ?: "en"
    }
}
