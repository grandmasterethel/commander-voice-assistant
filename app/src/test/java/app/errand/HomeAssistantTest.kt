package app.errand

import app.errand.HomeAssistant.Reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAssistantTest {
    private fun reply(type: String, speech: String, code: String? = null) =
        """{"response":{"response_type":"$type","speech":{"plain":{"speech":"$speech"}},"data":{${code?.let { "\"code\":\"$it\"" } ?: ""}}},"conversation_id":"x"}"""

    @Test fun normaliseAddsScheme() = assertEquals("http://homeassistant.local:8123", HomeAssistant.normalise(" homeassistant.local:8123/ "))
    @Test fun normaliseKeepsHttps() = assertEquals("https://ha.tail0.ts.net", HomeAssistant.normalise("https://ha.tail0.ts.net/"))
    @Test fun normaliseRejectsJunk() { assertNull(HomeAssistant.normalise("")); assertNull(HomeAssistant.normalise("not an address")) }

    @Test fun actionDone() = assertEquals(Reply.Said("Turned on the light", false), HomeAssistant.parseReply(reply("action_done", "Turned on the light")))
    @Test fun actionDoneSilent() = assertEquals(Reply.Said("Done.", false), HomeAssistant.parseReply(reply("action_done", "")))
    @Test fun answer() = assertEquals(Reply.Said("Living Room Tall Lamp", true), HomeAssistant.parseReply(reply("query_answer", "Living Room Tall Lamp")))
    @Test fun notUnderstood() = assertEquals(Reply.NotUnderstood, HomeAssistant.parseReply(reply("error", "Sorry, I couldn't understand that", "no_intent_match")))
    @Test fun noSuchDevice() = assertEquals(Reply.Refused("Sorry, I am not aware of any device called tv"),
        HomeAssistant.parseReply(reply("error", "Sorry, I am not aware of any device called tv", "no_valid_targets")))
    @Test fun garbage() = assertTrue(HomeAssistant.parseReply("<html>") is Reply.Failed)

    @Test fun homeish() {
        listOf("turn on the bedroom lamp", "switch off the kitchen lights", "lights off", "dim the living room lights", "activate the movie scene")
            .forEach { assertTrue(it, HomeAssistant.soundsLikeHome(it)) }
        listOf("what is the capital of peru", "who sang yellow submarine", "tell me a joke").forEach { assertFalse(it, HomeAssistant.soundsLikeHome(it)) }
    }

    @Test fun alertTitleAndBody() = assertEquals("Fridge open. The fridge has been open for 5 minutes.",
        Announcer.joinAlert("Fridge open", "The fridge has been open for 5 minutes."))
    @Test fun alertExclaim() = assertEquals("Water leak! Water detected under the bathroom sink.",
        Announcer.joinAlert("Water leak!", "Water detected under the bathroom sink."))
    @Test fun alertBodyOnly() = assertEquals("Front door opened.", Announcer.joinAlert("", "Front door opened"))
    @Test fun alertNothing() = assertNull(Announcer.joinAlert(" ", ""))
}
