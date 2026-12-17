package app.errand.command.lang

import app.errand.command.Command
import app.errand.command.CommandParser
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every example on the translated "Things you can say" screen must be understood. */
class HelpExamplesTest {
    private fun examples(lang: String): List<String> {
        val f = listOf("src/main/res/values-$lang/strings.xml", "app/src/main/res/values-$lang/strings.xml").map(::File).first { it.exists() }
        val help = Regex("<string name=\"help_text\">\"(.*?)\"</string>", RegexOption.DOT_MATCHES_ALL).find(f.readText())!!.groupValues[1]
        return help.replace("\\'", "'").split("\\n").map { it.trim() }.filter { it.startsWith("•") }
            .flatMap { it.removePrefix("•").split(" · ") }.map { it.trim() }
    }

    private fun check(lang: String, language: Language) {
        val p = CommandParser(listOf("spotify", "youtube music"), language = language)
        val bad = examples(lang).filter { e -> p.parseAll(e).any { it is Command.Unknown } }.map { "$it → ${p.parseAll(it)} (${language.toEnglish(it)})" }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun french() = check("fr", French)
    @Test fun italian() = check("it", Italian)
    @Test fun spanish() = check("es", Spanish)
    @Test fun german() = check("de", German)
    @Test fun dutch() = check("nl", Dutch)
    @Test fun portuguese() = check("pt", Portuguese)
    @Test fun swedish() = check("sv", Swedish)
}
