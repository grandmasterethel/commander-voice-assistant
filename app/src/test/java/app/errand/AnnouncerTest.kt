package app.errand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncerTest {
    private val t = 1_800_000_000_000L

    @Test fun chattingLastsTenMinutesAfterListening() {
        assertFalse(Announcer.chatting("a", t))
        Announcer.engaged("a", t)
        assertTrue(Announcer.chatting("a", t + 9 * 60_000L))
        assertFalse(Announcer.chatting("a", t + 11 * 60_000L))
        assertFalse(Announcer.chatting("other", t))
    }

    @Test fun twoNosInARowCount() {
        assertEquals(1, Announcer.declined("b", t))
        assertEquals(2, Announcer.declined("b", t + 60_000L))
        Announcer.forgetDeclines("b")
        assertEquals(1, Announcer.declined("b", t + 120_000L))
    }

    @Test fun nosFarApartStartOver() {
        assertEquals(1, Announcer.declined("c", t))
        assertEquals(1, Announcer.declined("c", t + 31 * 60_000L))
    }

    @Test fun listeningResetsNos() {
        Announcer.declined("d", t)
        Announcer.engaged("d", t + 1000)
        assertEquals(1, Announcer.declined("d", t + 2000))
    }

    @Test fun muteExpires() {
        Announcer.engaged("e", t)
        Announcer.snooze("e", t + Announcer.SNOOZE_MS)
        assertTrue(Announcer.snoozed("e", t + 60_000L))
        assertFalse(Announcer.chatting("e", t + 60_000L))
        assertFalse(Announcer.snoozed("e", t + Announcer.SNOOZE_MS + 1))
    }
}
