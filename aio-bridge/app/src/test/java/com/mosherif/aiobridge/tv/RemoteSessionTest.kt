package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteConfigure
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemotePingRequest
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteSetActive
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteStart
import java.net.ConnectException
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicInteger
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The test plays the TV on a loopback socket. */
class RemoteSessionTest {
    private val tv = ServerSocket(0)
    private val keys = KeyStore.getInstance("PKCS12").apply { load(null, null) }
    private val toTv: (String, Int, KeyStore) -> Socket = { _, _, _ -> Socket("127.0.0.1", tv.localPort) }
    private var session: RemoteSession? = null

    @After
    fun tearDown() {
        session?.stop()
        tv.close()
    }

    private fun start(connect: (String, Int, KeyStore) -> Socket = toTv) =
        RemoteSession("tv", keys, connect).also {
            session = it
            it.start()
        }

    private fun msg(b: RemoteMessage.Builder.() -> Unit) = RemoteMessage.newBuilder().apply(b).build()

    private fun Socket.send(m: RemoteMessage) = Framing.write(getOutputStream(), m)

    private fun Socket.receive() = Framing.read(getInputStream(), RemoteMessage.parser())

    /** Runs the TV side of the handshake and returns the connected TV socket. */
    private fun handshake(): Socket {
        val s = tv.accept().apply { soTimeout = 3000 }
        s.send(msg { setRemoteConfigure(RemoteConfigure.newBuilder().setCode1(Messages.ACTIVE)) })
        assertTrue(s.receive().hasRemoteConfigure())
        s.send(msg { setRemoteSetActive(RemoteSetActive.newBuilder().setActive(0)) })
        assertTrue(s.receive().hasRemoteSetActive())
        s.send(msg { setRemoteStart(RemoteStart.newBuilder().setStarted(true)) })
        return s
    }

    private fun waitFor(state: TvState, s: RemoteSession, ms: Long = 3000) {
        val end = System.currentTimeMillis() + ms
        while (s.state != state && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals(state, s.state)
    }

    @Test
    fun handshakeThenConnected() {
        val s = start()
        handshake()
        waitFor(TvState.CONNECTED, s)
    }

    @Test
    fun answersPing() {
        val s = start()
        val sock = handshake()
        waitFor(TvState.CONNECTED, s)
        sock.send(msg { setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(9)) })
        assertEquals(9, sock.receive().remotePingResponse.val1)
    }

    @Test
    fun sendWritesKeyInject() {
        val s = start()
        val sock = handshake()
        waitFor(TvState.CONNECTED, s)
        assertTrue(s.send(23))
        val k = sock.receive().remoteKeyInject
        assertEquals(23, k.keyCodeValue)
        assertEquals(3, k.directionValue)
    }

    @Test
    fun sendsStayInOrder() {
        val s = start()
        val sock = handshake()
        waitFor(TvState.CONNECTED, s)
        val codes = listOf(19, 20, 21, 22, 23)
        codes.forEach { assertTrue(s.send(it)) }
        assertEquals(codes, List(5) { sock.receive().remoteKeyInject.keyCodeValue })
    }

    @Test
    fun sendFalseWhenNotConnected() {
        val s = start { _, _, _ -> throw ConnectException("refused") }
        assertFalse(s.send(23))
    }

    @Test
    fun tlsFailureMarksUnpaired() {
        val calls = AtomicInteger()
        val s = start { _, _, _ ->
            calls.incrementAndGet()
            throw SSLHandshakeException("bad certificate")
        }
        waitFor(TvState.NOT_PAIRED, s)
        Thread.sleep(1000)
        assertEquals(1, calls.get())
    }

    @Test
    fun ioFailureRetries() {
        val calls = AtomicInteger()
        val s = start { h, p, k ->
            if (calls.incrementAndGet() <= 2) throw ConnectException("TV off")
            toTv(h, p, k)
        }
        handshake()
        waitFor(TvState.CONNECTED, s)
        assertEquals(3, calls.get())
    }

    @Test
    fun tvDropReconnects() {
        val s = start()
        handshake().close()
        handshake()
        waitFor(TvState.CONNECTED, s)
    }

    @Test
    fun tlsErrorMidStreamRetriesInsteadOfUnpairing() {
        // A TV rebooting resets the connection; on Android that arrives as an SSLException, here from our ping reply.
        val attempts = AtomicInteger()
        val ping = ByteArrayOutputStream().also { Framing.write(it, msg { setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(1)) }) }
        val s = start { _, _, _ ->
            attempts.incrementAndGet()
            object : Socket() {
                override fun getInputStream() = ping.toByteArray().inputStream()

                override fun getOutputStream() =
                    object : OutputStream() {
                        override fun write(b: Int): Unit = throw SSLException("Write error: Connection reset by peer")
                    }
            }
        }
        val end = System.currentTimeMillis() + 3000
        while (attempts.get() < 2 && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue("reconnects after a mid-stream TLS error", attempts.get() >= 2)
    }
}
