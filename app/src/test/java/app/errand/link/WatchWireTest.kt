package app.errand.link

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

class WatchWireTest {
    private fun sent(vararg m: WatchMessage) = ByteArrayOutputStream().also { o -> WatchWire(ByteArrayInputStream(ByteArray(0)), o).let { w -> m.forEach(w::send) } }.toByteArray()
    private fun wire(b: ByteArray) = WatchWire(ByteArrayInputStream(b), ByteArrayOutputStream())

    @Test fun everyMessageArrivesAsSent() {
        val all = arrayOf(
            WatchMessage.Hello(1), WatchMessage.Listen, WatchMessage.Say(listOf("set a timer", "set the timer")), WatchMessage.Cancel,
            WatchMessage.Welcome(1, true, "sv"), WatchMessage.Partial("ställ in"), WatchMessage.Heard(""),
            WatchMessage.Reply("Qu'est-ce que c'est ? 你好", failed = false, asks = true, last = false),
            WatchMessage.TimerHere(300, null, true), WatchMessage.TimerHere(60, "pasta", false),
            WatchMessage.AlarmHere(7, 30, "work", listOf(2, 3), true),
        )
        val w = wire(sent(*all))
        all.forEach { assertEquals(it, w.receive()) }
        assertThrows(EOFException::class.java) { w.receive() }
    }

    @Test fun soundSurvives() {
        val s = shortArrayOf(0, 1, -1, 255, 256, -256, Short.MAX_VALUE, Short.MIN_VALUE)
        val got = wire(sent(WatchMessage.Audio(WatchWire.toBytes(s)))).receive() as WatchMessage.Audio
        assertArrayEquals(s, WatchWire.toSamples(got.pcm))
    }

    private fun frame(type: Int, size: Int, body: ByteArray = ByteArray(0)) =
        ByteArrayOutputStream().also { DataOutputStream(it).run { writeByte(type); writeInt(size); write(body) } }.toByteArray()

    @Test fun newerTypesAreSkipped() = assertEquals(WatchMessage.Listen, wire(frame(99, 3, ByteArray(3)) + sent(WatchMessage.Listen)).receive())

    @Test fun nonsenseIsRefused() {
        assertThrows(IOException::class.java) { wire(frame(3, Int.MAX_VALUE)).receive() }
        assertThrows(IOException::class.java) { wire(frame(3, -1)).receive() }
        assertThrows(IOException::class.java) { wire(frame(4, 4, byteArrayOf(127, 0, 0, 0))).receive() } // two billion alternatives
        assertThrows(IOException::class.java) { wire(frame(33, 4, byteArrayOf(127, 0, 0, 0))).receive() } // a text longer than its message
    }
}
