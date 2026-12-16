package app.errand.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SherpaVoiceTest {
    @Test fun splitsSentences() = assertEquals(
        listOf("It's 14° and drizzly right now.", "Today: rain, high 17°, low 12°, 92% chance of rain."),
        SherpaVoice.sentences("It's 14° and drizzly right now. Today: rain, high 17°, low 12°, 92% chance of rain."))
    @Test fun keepsQuestionsAndDropsEmpty() = assertEquals(
        listOf("Shall I read it?", "OK."), SherpaVoice.sentences("Shall I read it?  … \n OK."))
    @Test fun oneSentence() = assertEquals(listOf("Timer set for 5 minutes"), SherpaVoice.sentences("Timer set for 5 minutes"))
}
