package app.errand.watch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.errand.link.WatchMessage
import app.errand.link.WatchWire
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** The connection to Commander on the phone. Callbacks come on the main thread, and stop after [close]. */
class PhoneLink(private val context: Context, private val cb: Callbacks) {
    interface Callbacks {
        fun onConnected(hello: WatchMessage.Welcome)
        fun onMessage(m: WatchMessage)
        /** Couldn't connect, or the connection ended. */
        fun onGone()
    }

    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var socket: Closeable? = null
    @Volatile private var wire: WatchWire? = null
    @Volatile private var closed = false
    private val tooSlow = Runnable { Log.i(TAG, "no answer from the phone"); gone() }

    fun open() {
        main.postDelayed(tooSlow, CONNECT_MS)
        thread(name = "PhoneLink") {
            try {
                val w = connect() ?: throw IOException("no phone with Commander ready")
                w.send(WatchMessage.Hello(WatchWire.VERSION))
                val hello = w.receive() as? WatchMessage.Welcome ?: throw IOException("unexpected answer")
                wire = w
                post { main.removeCallbacks(tooSlow); cb.onConnected(hello) }
                while (true) { val m = w.receive(); post { cb.onMessage(m) } }
            } catch (e: Exception) { // IOException, or a permission taken away meanwhile
                Log.i(TAG, "phone: ${e.message}"); main.post(::gone)
            }
        }
    }

    fun send(m: WatchMessage) {
        val w = wire ?: return
        runCatching { writer.execute { try { w.send(m) } catch (e: IOException) { main.post(::gone) } } }
    }

    private fun post(what: () -> Unit) { main.post { if (!closed) what() } }
    private fun gone() { if (!closed) { close(); cb.onGone() } }

    fun close() {
        closed = true
        main.removeCallbacks(tooSlow)
        writer.shutdown()
        val s = socket
        thread { runCatching { s?.close() } }
    }

    @SuppressLint("MissingPermission") // checked first
    private fun connect(): WatchWire? {
        if (BuildConfig.DEBUG && Build.HARDWARE == "ranchu") return Socket().let { s ->
            socket = s
            // The emulator's name for this computer, where `adb forward` leads on to the phone.
            s.connect(InetSocketAddress("10.0.2.2", 47111), CONNECT_MS.toInt())
            WatchWire(s.getInputStream(), s.getOutputStream())
        }
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter?.takeIf { it.isEnabled } ?: return null
        val phones = adapter.bondedDevices.filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE }
            .ifEmpty { adapter.bondedDevices.toList() }
        for (phone in phones) {
            if (closed) return null
            val s = phone.createRfcommSocketToServiceRecord(WatchWire.SERVICE)
            socket = s
            try { s.connect(); return WatchWire(s.inputStream, s.outputStream) }
            catch (e: IOException) { Log.i(TAG, "a paired device didn't answer: ${e.message}"); runCatching { s.close() } }
        }
        return null
    }

    private companion object {
        const val TAG = "PhoneLink"
        const val CONNECT_MS = 5000L
    }
}
