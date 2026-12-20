// Ported from tronikos/androidtvremote2 (Apache-2.0), remote.py and androidtv_remote.py. Modified: Kotlin, threads.
package com.mosherif.aiobridge.tv

import android.util.Log
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import java.io.IOException
import java.net.Socket
import java.security.KeyStore
import java.net.SocketException
import javax.net.ssl.SSLHandshakeException

private class Unpaired(cause: Throwable) : Exception(cause)

enum class TvState { NOT_PAIRED, CONNECTING, CONNECTED, UNREACHABLE }

/** One long-lived remote connection to the paired TV (port 6466), reconnecting on its own until stopped. */
class RemoteSession(
    private val host: String,
    private val keys: KeyStore,
    private val connect: (String, Int, KeyStore) -> Socket = Tls::socket,
) : TvLink {
    /** Called after every state change (the hub turns it into a `tv.state` event). */
    @Volatile var onState: (() -> Unit)? = null

    @Volatile
    override var state = TvState.CONNECTING
        private set(v) {
            val changed = field != v
            field = v
            if (changed) onState?.invoke()
        }

    @Volatile
    override var info = TvInfo()
        private set

    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    private val writeLock = Any()
    private val backoff = Backoff()
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread(::loop, "tv-remote").apply {
            isDaemon = true
            start()
        }
    }

    /** Safe from the main thread: closing a TLS socket writes to the network, so it closes on its own thread. */
    fun stop() {
        running = false
        socket?.let { s -> Thread({ runCatching { s.close() } }, "tv-close").start() }
        thread?.interrupt()
    }

    /** Sends one key press; false when the TV isn't connected or the write fails. */
    override fun send(keyCode: Int): Boolean {
        val s = socket ?: return false
        if (state != TvState.CONNECTED) return false
        return try {
            synchronized(writeLock) { Framing.write(s.getOutputStream(), Messages.key(keyCode)) }
            true
        } catch (e: IOException) {
            s.close() // the reader notices and reconnects
            false
        }
    }

    private fun loop() {
        while (running) {
            state = TvState.CONNECTING
            try {
                val s =
                    try {
                        connect(host, PORT, keys)
                    } catch (e: SSLHandshakeException) {
                        // Only a rejected handshake means unpaired; a reset mid-handshake is just the network.
                        if (e.cause is SocketException) throw e else throw Unpaired(e)
                    }
                s.soTimeout = IDLE_TIMEOUT_MS // the TV pings every ~5 s; silence means the link is dead
                socket = s
                val input = s.getInputStream()
                while (running) {
                    val msg = Framing.read(input, RemoteMessage.parser())
                    info = Messages.info(info, msg)
                    Messages.reply(msg)?.let { r -> synchronized(writeLock) { Framing.write(s.getOutputStream(), r) } }
                    if (msg.hasRemoteStart()) {
                        state = TvState.CONNECTED
                        backoff.reset()
                    }
                }
            } catch (e: Unpaired) {
                // The TV no longer accepts our certificate: retrying won't help until we pair again.
                if (running) Log.w(TAG, "TLS rejected, pair again", e)
                state = TvState.NOT_PAIRED
                running = false
            } catch (e: IOException) {
                if (!running) break
                state = TvState.UNREACHABLE
                try {
                    Thread.sleep(backoff.next())
                } catch (_: InterruptedException) {
                    break
                }
            } finally {
                socket?.close()
                socket = null
            }
        }
    }

    private companion object {
        const val TAG = "AioBridgeTv"
        const val PORT = 6466
        const val IDLE_TIMEOUT_MS = 16_000
    }
}
