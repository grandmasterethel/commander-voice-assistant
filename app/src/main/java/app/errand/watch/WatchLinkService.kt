package app.errand.watch

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.LocalServerSocket
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import app.errand.BuildConfig
import app.errand.Compat
import app.errand.MainActivity
import app.errand.Prefs
import app.errand.R
import app.errand.link.WatchMessage
import app.errand.link.WatchWire
import app.errand.tr
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Waits for the chosen watch to connect over Bluetooth (encrypted, between paired devices only), then hands it to a
 * [WatchSession]. It only runs once a watch is chosen in settings. Waiting costs next to nothing: the Bluetooth chip
 * does it, and no radio is kept busier than the watch already keeps it.
 */
class WatchLinkService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopped = false
    private var server: Closeable? = null
    private var testServer: LocalServerSocket? = null
    private var waiting: Thread? = null
    private var client: Client? = null

    private val bluetoothState = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON) listen()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.watch_channel), NotificationManager.IMPORTANCE_MIN))
        registerReceiver(bluetoothState, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        if (BuildConfig.DEBUG) listenForTests()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(tr(R.string.watch_waiting)).setContentIntent(open).setOngoing(true).build()
        try {
            startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: Exception) { // the Nearby devices permission was taken away
            Log.w(TAG, "can't run: $e"); stopSelf(); return START_NOT_STICKY
        }
        listen()
        return START_STICKY
    }

    @SuppressLint("MissingPermission") // checked first
    private fun listen() {
        if (waiting?.isAlive == true || !Compat.granted(this, Manifest.permission.BLUETOOTH_CONNECT)) return
        val adapter = getSystemService(BluetoothManager::class.java).adapter?.takeIf { it.isEnabled } ?: return
        waiting = thread(name = "WatchLink") {
            try {
                val s = adapter.listenUsingRfcommWithServiceRecord("Commander", WatchWire.SERVICE).also { server = it }
                while (!stopped) {
                    val socket = s.accept()
                    // Paired isn't enough (so is the car): only the watch chosen in settings may give orders.
                    if (socket.remoteDevice.address != Prefs(this).watchAddress) {
                        Log.w(TAG, "refused a device that isn't the chosen watch"); runCatching { socket.close() }; continue
                    }
                    serve(socket.inputStream, socket.outputStream, socket)
                }
            } catch (e: IOException) { // Bluetooth was turned off, or this is stopping
                Log.i(TAG, "stopped waiting: ${e.message}")
            } finally { runCatching { server?.close() } }
        }
    }

    /**
     * Debug builds also take a watch emulator through `adb forward tcp:47111 localabstract:commander-watch-test`,
     * as emulators have no Bluetooth between them. Only adb itself (the shell or root user) can connect.
     */
    private fun listenForTests() {
        thread(name = "WatchLinkTest", isDaemon = true) {
            runCatching {
                val s = LocalServerSocket("commander-watch-test").also { testServer = it }
                while (!stopped) {
                    val c = s.accept()
                    if (c.peerCredentials.uid !in setOf(0, 2000)) { c.close(); continue }
                    serve(c.inputStream, c.outputStream, c)
                }
            }
        }
    }

    private fun serve(input: InputStream, output: OutputStream, connection: Closeable) {
        val next = Client(WatchWire(input, output), connection)
        synchronized(this) { client?.close(); client = next }
        next.start()
    }

    private inner class Client(private val wire: WatchWire, private val connection: Closeable) {
        private val writer = Executors.newSingleThreadExecutor()
        private val session = WatchSession(applicationContext, ::send)
        private val awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "commander:watch").apply { setReferenceCounted(false) }

        private fun send(m: WatchMessage) {
            runCatching { writer.execute { try { wire.send(m) } catch (e: IOException) { close() } } }
        }

        fun start() = thread(name = "WatchLinkRead") {
            Log.i(TAG, "watch connected")
            try {
                while (true) {
                    val m = wire.receive()
                    awake.acquire(AWAKE_MS)
                    main.post { session.on(m) }
                }
            } catch (e: IOException) {
                Log.i(TAG, "watch disconnected")
            } finally { close() }
        }

        fun close() {
            runCatching { connection.close() }
            writer.shutdown()
            main.post { session.close(); if (awake.isHeld) awake.release() }
        }
    }

    override fun onDestroy() {
        stopped = true
        unregisterReceiver(bluetoothState)
        runCatching { server?.close() }; runCatching { testServer?.close() }
        synchronized(this) { client?.close(); client = null }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WatchLink"
        private const val CHANNEL = "watch"
        private const val ID = 5
        /** Long enough for a slow lookup after the last thing the watch said. */
        private const val AWAKE_MS = 30_000L

        /** Runs while a watch is chosen, and stops otherwise. */
        fun update(context: Context) {
            val i = Intent(context, WatchLinkService::class.java)
            if (Prefs(context).watchAddress.isNotEmpty() && Compat.granted(context, Manifest.permission.BLUETOOTH_CONNECT))
                runCatching { context.startForegroundService(i) }.onFailure { Log.w(TAG, "couldn't start: $it") }
            else context.stopService(i)
        }
    }
}
