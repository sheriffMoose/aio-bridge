package com.mosherif.aiobridge.battery

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * The Even glasses' and ring's battery; null where there's no answer. An ask also says when a device wasn't connected
 * ([g2Connected], [ringConnected] false), so its old answer is dropped instead of served for ten minutes.
 */
data class EvenLevels(val g2: EvenLevel?, val ring: EvenLevel?, val g2Connected: Boolean = true, val ringConnected: Boolean = true)

/**
 * Asks the G2 and the R1 for their battery when someone wants it (never in the background), keeping each answer for a
 * minute and serving it up to ten minutes old when a later ask gets nothing. [ask] does the Bluetooth work.
 */
class EvenBle(private val ask: (timeoutMs: Long) -> EvenLevels, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Stamped(val level: EvenLevel, val at: Long)

    private val lock = Any()
    @Volatile private var g2: Stamped? = null
    @Volatile private var ring: Stamped? = null
    @Volatile private var lastAsk: Long? = null
    private val refreshing = AtomicBoolean()

    /** Called when an answer differs from the last one. */
    @Volatile var onChange: (() -> Unit)? = null

    /** Asks if the last ask is a minute old or more (waiting up to 1.5 s); callers at the same time share one ask. */
    fun fresh(): EvenLevels {
        var changed = false
        val out = synchronized(lock) {
            if (stale()) {
                val before = current()
                lastAsk = clock()
                val got = runCatching { ask(TIMEOUT_MS) }.getOrDefault(EvenLevels(null, null)) // e.g. Nearby devices revoked
                val at = clock()
                got.g2?.let { g2 = Stamped(it, at) } ?: run { if (!got.g2Connected) g2 = null }
                got.ring?.let { ring = Stamped(it, at) } ?: run { if (!got.ringConnected) ring = null }
                changed = current() != before
            }
            current()
        }
        if (changed) onChange?.invoke()
        return out
    }

    /** The answers we have, without waiting; when they're old, asks in the background (and [onChange] reports it). */
    fun cached(): EvenLevels {
        if (stale() && refreshing.compareAndSet(false, true)) Thread { try { fresh() } finally { refreshing.set(false) } }.start()
        return current()
    }

    private fun stale() = lastAsk.let { it == null || clock() - it >= FRESH_MS }

    private fun current(): EvenLevels {
        val now = clock()
        fun Stamped?.ok() = this?.takeIf { now - it.at < KEEP_MS }?.level
        return EvenLevels(g2.ok(), ring.ok())
    }

    companion object {
        const val FRESH_MS = 60_000L
        const val KEEP_MS = 600_000L
        const val TIMEOUT_MS = 1_500L

        @Volatile private var shared: EvenBle? = null

        /** The process-wide instance, so Battery Status, the widget and the app share one cache and one ask. */
        @Synchronized
        fun forDevice(context: Context): EvenBle = shared ?: EvenBle({ gattAsk(context.applicationContext, it) }).also { shared = it }

        private val ARM = Regex("""G\d+_\d+_([LR])_""", RegexOption.IGNORE_CASE)
        private const val RING = "EVEN R1_"

        /**
         * One ask: an AIO Bridge GATT client on each connected device's existing link, one read request each, closed
         * after the reply or [timeoutMs]. The Even app has already turned notifications on, so this only registers for
         * them and never writes a CCCD (writing the ring's preceded it dropping its link).
         */
        @SuppressLint("MissingPermission") // a SecurityException without Nearby devices is caught by fresh()
        private fun gattAsk(context: Context, timeoutMs: Long): EvenLevels {
            val bonded = context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().filter(::connected)
            val arms = bonded.filter { ARM.containsMatchIn(it.name ?: "") }
            val ring = bonded.firstOrNull { (it.name ?: "").startsWith(RING, ignoreCase = true) }
            val g2Result = AtomicReference<EvenLevel?>()
            val ringResult = AtomicReference<EvenLevel?>()
            val done = CountDownLatch((if (arms.isNotEmpty()) 1 else 0) + (if (ring != null) 1 else 0))
            if (done.count == 0L) return EvenLevels(null, null, g2Connected = false, ringConnected = false)
            val gatts = mutableListOf<BluetoothGatt>()
            try {
                if (arms.isNotEmpty()) {
                    val seq = (0xC0..0xEF).random()
                    val magic = (0x1000..0x1FFF).random()
                    val writer = arms.firstOrNull { ARM.find(it.name ?: "")?.groupValues?.get(1).equals("L", true) } ?: arms.first()
                    val ready = java.util.concurrent.ConcurrentHashMap<String, BluetoothGatt>()
                    arms.forEach { arm ->
                        val cb = Listener(EvenWire.G2_NOTIFY, onReady = { g ->
                            // The left arm takes the request and the right one answers: write once both are listening.
                            ready[g.device.address] = g
                            if (ready.size == arms.size) ready[writer.address]?.let { write(it, EvenWire.G2_WRITE, EvenWire.g2Request(seq, magic)) }
                        }) { frame -> EvenWire.g2Reply(frame, magic)?.let { if (g2Result.compareAndSet(null, it)) done.countDown() } }
                        gatts += arm.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
                    }
                }
                ring?.let { r ->
                    val serial = (0x7A00..0x7AFF).random()
                    val cb = Listener(EvenWire.RING_NOTIFY, onReady = { g -> write(g, EvenWire.RING_WRITE, EvenWire.ringRequest(serial)) }) { frame ->
                        EvenWire.ringReply(frame, serial)?.let { if (ringResult.compareAndSet(null, it)) done.countDown() }
                    }
                    gatts += r.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
                }
                done.await(timeoutMs, TimeUnit.MILLISECONDS)
            } finally {
                gatts.forEach { runCatching { it.disconnect(); it.close() } } // only our client goes; the Even app keeps its link
            }
            return EvenLevels(g2Result.get(), ringResult.get(), g2Connected = arms.isNotEmpty(), ringConnected = ring != null)
        }

        @SuppressLint("MissingPermission")
        private fun connectedNamed(context: Context, match: (String) -> Boolean) =
            runCatching { context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().any { connected(it) && match(it.name ?: "") } }.getOrDefault(false)

        internal fun glassesConnected(context: Context) = connectedNamed(context) { ARM.containsMatchIn(it) }

        internal fun ringConnected(context: Context) = connectedNamed(context) { it.startsWith(RING, ignoreCase = true) }

        /** isConnected is hidden API, stable since Android 5; it sees the links the Even app opened. */
        private fun connected(d: BluetoothDevice) = runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)

        @SuppressLint("MissingPermission")
        private fun write(g: BluetoothGatt, uuid: java.util.UUID, bytes: ByteArray) {
            val c = g.services.flatMap { it.characteristics }.firstOrNull { it.uuid == uuid } ?: return
            if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            else @Suppress("DEPRECATION") { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE; c.value = bytes; g.writeCharacteristic(c) }
        }
    }

    /** Connects, registers for [notify] (no CCCD write), says when ready, and hands every frame to [onFrame]. */
    @SuppressLint("MissingPermission")
    private class Listener(private val notify: java.util.UUID, private val onReady: (BluetoothGatt) -> Unit, private val onFrame: (ByteArray) -> Unit) : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val c = g.services.flatMap { it.characteristics }.firstOrNull { it.uuid == notify } ?: return
            if (g.setCharacteristicNotification(c, true)) onReady(g)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = onFrame(value)

        @Deprecated("before Android 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) = @Suppress("DEPRECATION") onFrame(c.value)
    }
}
