package app.errand

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/**
 * Text in Commander's language: the one chosen in its settings (or Android's per-app language), else the phone's.
 * Works from services and objects as well as screens, on every Android version Commander supports.
 */
object Lang {
    val SUPPORTED = listOf("en", "fr", "it", "es", "de", "nl", "pt", "sv")
    @Volatile private var app: Context? = null
    @Volatile private var cached: Pair<String, Context>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** The language Commander speaks and understands: "en", "fr", "it", "es", "de", "nl", "pt" or "sv". */
    val code: String get() = locale.language.takeIf { it in SUPPORTED } ?: "en"

    val locale: Locale get() {
        // Ask Android each time: a language chosen in the phone's settings while Commander runs doesn't reach
        // AppCompat or the application's resources until the app restarts.
        val ctx = app ?: return Locale.getDefault()
        val framework = if (android.os.Build.VERSION.SDK_INT >= 33) ctx.getSystemService(android.app.LocaleManager::class.java)
            ?.applicationLocales?.takeIf { !it.isEmpty }?.get(0) else null
        val chosen = framework ?: AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)
        return chosen ?: android.content.res.Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
    }

    /** The language for speech and dates: Commander's language, with the phone's country (fr-CA, es-MX…) when it matches. */
    val speechLocale: Locale get() {
        val l = locale; val phone = Locale.getDefault()
        return if (l.country.isEmpty() && phone.language == l.language) phone
        else if (l.language == "pt" && l.country.isEmpty()) Locale("pt", "BR")
        else if (l.language in SUPPORTED) l else Locale.US
    }

    fun appOrNull(): Context? = app

    /** Without Android (unit tests): the English text, read from the source strings file. */
    private val englishStrings by lazy {
        val f = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml").map { java.io.File(it) }.firstOrNull { it.exists() }
        val xml = f?.readText().orEmpty()
        Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(xml).associate { m ->
            m.groupValues[1] to m.groupValues[2].let { if (it.length >= 2 && it.startsWith('"') && it.endsWith('"')) it.substring(1, it.length - 1) else it.trim() }.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        }
    }
    internal fun english(id: Int): String {
        val name = R.string::class.java.fields.firstOrNull { runCatching { it.getInt(null) == id }.getOrDefault(false) }?.name
        return englishStrings[name] ?: name ?: id.toString()
    }

    fun context(): Context {
        val base = app ?: error("Lang.init was not called")
        val chosen = locale
        val tag = chosen.toLanguageTag()
        cached?.let { if (it.first == tag) return it.second }
        // Not `apply { setLocale(locale) }`: inside apply, `locale` is Configuration's own field.
        val conf = Configuration(base.resources.configuration).apply { setLocale(chosen) }
        return base.createConfigurationContext(conf).also { cached = tag to it }
    }
}

fun tr(@StringRes id: Int): String = Lang.appOrNull()?.let { Lang.context().getString(id) } ?: Lang.english(id)
fun tr(@StringRes id: Int, vararg args: Any?): String {
    val a = args.map { it ?: "" }.toTypedArray()
    return Lang.appOrNull()?.let { Lang.context().getString(id, *a) } ?: String.format(Lang.english(id), *a)
}

/** Commander's Application: sets up [Lang] before anything else runs. */
class ErrandApp : android.app.Application() {
    override fun onCreate() { super.onCreate(); Lang.init(this); app.errand.speech.OldModels.removeVosk(this) }
}
