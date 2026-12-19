package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FramingTest {
    private fun ping(v: Int) =
        RemoteMessage.newBuilder()
            .setRemotePingRequest(
                com.mosherif.aiobridge.tv.proto.RemoteProto.RemotePingRequest.newBuilder().setVal1(v),
            )
            .build()

    @Test
    fun roundTrip() {
        val out = ByteArrayOutputStream()
        val sent = listOf(ping(1), ping(2), ping(3))
        sent.forEach { Framing.write(out, it) }
        val input = ByteArrayInputStream(out.toByteArray())
        assertEquals(sent, List(3) { Framing.read(input, RemoteMessage.parser()) })
    }

    @Test
    fun longMessageUsesTwoBytePrefix() {
        val big =
            RemoteMessage.newBuilder()
                .setRemoteAppLinkLaunchRequest(
                    com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteAppLinkLaunchRequest.newBuilder()
                        .setAppLink("x".repeat(300)),
                )
                .build()
        val out = ByteArrayOutputStream()
        Framing.write(out, big)
        assertEquals(big.serializedSize + 2, out.size())
    }

    @Test
    fun closedStreamThrowsEof() {
        assertThrows(EOFException::class.java) {
            Framing.read(ByteArrayInputStream(ByteArray(0)), RemoteMessage.parser())
        }
    }
}
