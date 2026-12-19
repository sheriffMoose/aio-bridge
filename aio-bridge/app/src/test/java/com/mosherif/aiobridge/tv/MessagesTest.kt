package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.tv.proto.PoloProto.OuterMessage
import com.mosherif.aiobridge.tv.proto.PoloProto.Options
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteConfigure
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemotePingRequest
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteSetActive
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessagesTest {
    @Test
    fun pingEchoesVal1() {
        val req = RemoteMessage.newBuilder().setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(42).setVal2(7)).build()
        assertEquals(42, Messages.reply(req)!!.remotePingResponse.val1)
    }

    @Test
    fun configureMasksFeatures() {
        val tv = RemoteMessage.newBuilder().setRemoteConfigure(RemoteConfigure.newBuilder().setCode1(2 or 1)).build()
        val reply = Messages.reply(tv)!!.remoteConfigure
        assertEquals(3, reply.code1)
        assertEquals("atvremote", reply.deviceInfo.packageName)
        assertEquals(1, reply.deviceInfo.unknown1)
        assertEquals("1", reply.deviceInfo.unknown2)
        assertEquals("1.0.0", reply.deviceInfo.appVersion)
    }

    @Test
    fun setActiveRepliesWithOurFeatures() {
        val tv = RemoteMessage.newBuilder().setRemoteSetActive(RemoteSetActive.newBuilder().setActive(0)).build()
        assertEquals(Messages.ACTIVE, Messages.reply(tv)!!.remoteSetActive.active)
    }

    @Test
    fun keyIsShort() {
        val k = Messages.key(23).remoteKeyInject
        assertEquals(23, k.keyCodeValue)
        assertEquals(3, k.directionValue)
    }

    @Test
    fun unknownMessageNoReply() {
        assertNull(Messages.reply(RemoteMessage.newBuilder().setRemoteStart(RemoteStart.newBuilder().setStarted(true)).build()))
    }

    @Test
    fun pairingMessagesAreVersion2Ok() {
        for (m in listOf(Messages.pairingRequest("AIO Bridge"), Messages.options(), Messages.configuration(), Messages.secret(ByteArray(32)))) {
            assertEquals(2, m.protocolVersion)
            assertEquals(OuterMessage.Status.STATUS_OK, m.status)
        }
        assertEquals("atvremote", Messages.pairingRequest("AIO Bridge").pairingRequest.serviceName)
        assertEquals("AIO Bridge", Messages.pairingRequest("AIO Bridge").pairingRequest.clientName)
        val enc = Messages.options().options.getInputEncodings(0)
        assertEquals(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL, enc.type)
        assertEquals(6, enc.symbolLength)
        assertEquals(Options.RoleType.ROLE_TYPE_INPUT, Messages.options().options.preferredRole)
        assertEquals(Options.RoleType.ROLE_TYPE_INPUT, Messages.configuration().configuration.clientRole)
    }
}
