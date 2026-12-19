package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.tv.proto.PoloProto.OuterMessage
import com.mosherif.aiobridge.tv.proto.PoloProto.Options
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteAppInfo
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteConfigure
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteImeKeyInject
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemotePingRequest
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteSetActive
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteSetVolumeLevel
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

    @Test
    fun volumeMessageUpdatesInfo() {
        val tv = RemoteMessage.newBuilder()
            .setRemoteSetVolumeLevel(RemoteSetVolumeLevel.newBuilder().setVolumeLevel(12).setVolumeMax(100).setVolumeMuted(true))
            .build()
        assertEquals(TvInfo(volume = 12, volumeMax = 100, muted = true, app = "x"), Messages.info(TvInfo(app = "x"), tv))
    }

    @Test
    fun imeInjectUpdatesApp() {
        val tv = RemoteMessage.newBuilder()
            .setRemoteImeKeyInject(
                RemoteImeKeyInject.newBuilder().setAppInfo(RemoteAppInfo.newBuilder().setAppPackage("com.google.android.youtube.tv")),
            ).build()
        assertEquals(TvInfo(volume = 5, app = "com.google.android.youtube.tv"), Messages.info(TvInfo(volume = 5), tv))
    }

    @Test
    fun otherMessagesKeepInfo() {
        val ping = RemoteMessage.newBuilder().setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(1)).build()
        assertEquals(TvInfo(volume = 5), Messages.info(TvInfo(volume = 5), ping))
    }

    @Test
    fun volumeWithoutMaxIsUnknown() {
        // A Chromecast passing volume to the TV over HDMI reports 0 of 0.
        val tv = RemoteMessage.newBuilder().setRemoteSetVolumeLevel(RemoteSetVolumeLevel.newBuilder().setVolumeLevel(0).setVolumeMax(0)).build()
        assertEquals(TvInfo(), Messages.info(TvInfo(), tv))
    }

    @Test
    fun announcesImeSoTheTvReportsTheCurrentApp() {
        assertEquals(4, Messages.ACTIVE and 4)
    }

    @Test
    fun ignoresTheTvsOwnRemoteService() {
        val tv = RemoteMessage.newBuilder()
            .setRemoteImeKeyInject(
                RemoteImeKeyInject.newBuilder().setAppInfo(RemoteAppInfo.newBuilder().setAppPackage("com.google.android.tv.remote.service")),
            ).build()
        assertEquals(TvInfo(app = "x"), Messages.info(TvInfo(app = "x"), tv))
    }
}
