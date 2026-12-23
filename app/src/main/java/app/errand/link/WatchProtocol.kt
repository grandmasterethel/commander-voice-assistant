package app.errand.link

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * What the watch and the phone say to each other, over a Bluetooth connection between the two and nothing else. This
 * folder and `command` have no Android code: the watch app (:watch) compiles the same files.
 *
 * The watch says [Hello]; the phone answers [Welcome]. For each request the watch sends [Listen] and then [Audio]
 * until the phone says [Heard], or [Say] when the words are already known. The phone answers with [Reply], one or more.
 */
sealed interface WatchMessage {
    // ---- From the watch ----
    data class Hello(val version: Int) : WatchMessage
    /** A new request follows as [Audio]; when the phone has just asked something, this is the answer to it. */
    data object Listen : WatchMessage
    /** 16 kHz, mono, 16-bit little-endian sound. */
    class Audio(val pcm: ByteArray) : WatchMessage
    /** Words the watch recognised itself, best guess first. */
    data class Say(val alternatives: List<String>) : WatchMessage
    data object Cancel : WatchMessage

    // ---- From the phone ----
    /** [hears]: the phone has a speech model for its language, so the watch can send sound. [language]: "en", "fr"… */
    data class Welcome(val version: Int, val hears: Boolean, val language: String) : WatchMessage
    data class Partial(val text: String) : WatchMessage
    /** The request is complete (the watch stops its microphone). Empty: nothing was understood. */
    data class Heard(val text: String) : WatchMessage
    /** [asks]: the phone waits for an answer. [last]: nothing more is coming for this request. */
    data class Reply(val text: String, val failed: Boolean, val asks: Boolean, val last: Boolean) : WatchMessage
    /** The phone can't set this now (it's locked, say): the watch does it instead. */
    data class TimerHere(val seconds: Int, val label: String?, val last: Boolean) : WatchMessage
    /** [days]: java.util.Calendar's day numbers. */
    data class AlarmHere(val hour: Int, val minute: Int, val label: String?, val days: List<Int>, val last: Boolean) : WatchMessage
}

/** Reads and writes [WatchMessage]s: a type byte, the length, then the content. */
class WatchWire(input: InputStream, output: OutputStream) {
    private val input = DataInputStream(input.buffered())
    private val output = DataOutputStream(output.buffered())

    @Throws(IOException::class)
    fun send(m: WatchMessage) {
        val body = ByteArrayOutputStream()
        val type = DataOutputStream(body).write(m)
        if (body.size() > MAX_BYTES) throw IOException("Message too long")
        synchronized(output) {
            output.writeByte(type); output.writeInt(body.size()); body.writeTo(output); output.flush()
        }
    }

    /** Waits for the next message; throws when the connection ends. Types from a newer version are skipped. */
    @Throws(IOException::class)
    fun receive(): WatchMessage {
        while (true) {
            val type = input.readByte().toInt()
            val size = input.readInt()
            if (size < 0 || size > MAX_BYTES) throw IOException("Bad message length $size")
            val body = ByteArray(size).also(input::readFully)
            DataInputStream(ByteArrayInputStream(body)).read(type, body)?.let { return it }
        }
    }

    private fun DataOutputStream.write(m: WatchMessage): Int = when (m) {
        is WatchMessage.Hello -> { writeInt(m.version); 1 }
        WatchMessage.Listen -> 2
        is WatchMessage.Audio -> { write(m.pcm); 3 }
        is WatchMessage.Say -> { writeInt(m.alternatives.size); m.alternatives.forEach { text(it) }; 4 }
        WatchMessage.Cancel -> 5
        is WatchMessage.Welcome -> { writeInt(m.version); writeBoolean(m.hears); text(m.language); 32 }
        is WatchMessage.Partial -> { text(m.text); 33 }
        is WatchMessage.Heard -> { text(m.text); 34 }
        is WatchMessage.Reply -> { text(m.text); writeBoolean(m.failed); writeBoolean(m.asks); writeBoolean(m.last); 35 }
        is WatchMessage.TimerHere -> { writeInt(m.seconds); text(m.label.orEmpty()); writeBoolean(m.last); 36 }
        is WatchMessage.AlarmHere -> {
            writeInt(m.hour); writeInt(m.minute); text(m.label.orEmpty())
            writeInt(m.days.size); m.days.forEach(::writeInt); writeBoolean(m.last); 37
        }
    }

    private fun DataInputStream.read(type: Int, body: ByteArray): WatchMessage? = when (type) {
        1 -> WatchMessage.Hello(readInt())
        2 -> WatchMessage.Listen
        3 -> WatchMessage.Audio(body)
        4 -> WatchMessage.Say(List(count()) { text() })
        5 -> WatchMessage.Cancel
        32 -> WatchMessage.Welcome(readInt(), readBoolean(), text())
        33 -> WatchMessage.Partial(text())
        34 -> WatchMessage.Heard(text())
        35 -> WatchMessage.Reply(text(), readBoolean(), readBoolean(), readBoolean())
        36 -> WatchMessage.TimerHere(readInt(), text().ifEmpty { null }, readBoolean())
        37 -> WatchMessage.AlarmHere(readInt(), readInt(), text().ifEmpty { null }, List(count()) { readInt() }, readBoolean())
        else -> null
    }

    private fun DataInputStream.count() = readInt().also { if (it !in 0..20) throw IOException("Bad count $it") }
    private fun DataOutputStream.text(s: String) { val b = s.toByteArray(); writeInt(b.size); write(b) }
    private fun DataInputStream.text(): String {
        val n = readInt()
        if (n < 0 || n > available()) throw IOException("Bad text length $n")
        return String(ByteArray(n).also(::readFully))
    }

    companion object {
        const val VERSION = 1
        /** The Bluetooth service the phone offers and the watch looks for. */
        val SERVICE: UUID = UUID.fromString("7d0c1c5e-3f0b-4a52-9a57-2f6d1e8b4c10")
        const val RATE = 16000
        /** Samples in one [WatchMessage.Audio]: 100 ms. */
        const val CHUNK = RATE / 10
        private const val MAX_BYTES = 64 * 1024

        fun toBytes(s: ShortArray) = ByteArray(s.size * 2) { i -> (s[i / 2].toInt() shr (if (i % 2 == 0) 0 else 8)).toByte() }
        fun toSamples(b: ByteArray) = ShortArray(b.size / 2) { i -> ((b[i * 2].toInt() and 0xff) or (b[i * 2 + 1].toInt() shl 8)).toShort() }
    }
}
