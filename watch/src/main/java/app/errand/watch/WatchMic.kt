package app.errand.watch

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.errand.link.WatchWire
import kotlin.concurrent.thread

/** The watch's microphone, in 100 ms pieces for the phone. */
class WatchMic(private val onSound: (ByteArray) -> Unit) {
    @Volatile private var record: AudioRecord? = null

    /** False if the microphone couldn't be opened. */
    @SuppressLint("MissingPermission") // the activity asks first
    fun start(): Boolean {
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, WatchWire.RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, WatchWire.CHUNK * 2 * 4)
        if (r.state == AudioRecord.STATE_UNINITIALIZED) { r.release(); return false }
        r.startRecording()
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); return false }
        record = r
        thread(name = "WatchMic") {
            val buf = ShortArray(WatchWire.CHUNK)
            while (record === r) {
                var got = 0
                while (got < buf.size && record === r) { val n = r.read(buf, got, buf.size - got); if (n <= 0) break; got += n }
                if (got < buf.size) break
                onSound(WatchWire.toBytes(buf))
            }
            runCatching { r.stop() }
            r.release()
        }
        return true
    }

    fun stop() { record = null }
}
