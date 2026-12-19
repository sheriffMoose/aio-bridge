// Ported from tronikos/androidtvremote2 (Apache-2.0), pairing.py and remote.py. Modified: Kotlin port.
package com.mosherif.aiobridge.tv

import com.google.protobuf.ByteString
import com.mosherif.aiobridge.tv.proto.PoloProto.Configuration
import com.mosherif.aiobridge.tv.proto.PoloProto.OuterMessage
import com.mosherif.aiobridge.tv.proto.PoloProto.Options
import com.mosherif.aiobridge.tv.proto.PoloProto.PairingRequest
import com.mosherif.aiobridge.tv.proto.PoloProto.Secret
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteConfigure
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteDeviceInfo
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteKeyInject
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteMessage
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemotePingResponse
import com.mosherif.aiobridge.tv.proto.RemoteProto.RemoteSetActive

object Messages {
    // Feature bits: PING 1, KEY 2, POWER 32, VOLUME 64, APP_LINK 512.
    // ping, key, IME (4: the TV then reports the app on screen), power, volume, app link
    private const val REMOTE_SERVICE = "com.google.android.tv.remote.service"

    const val ACTIVE = 1 or 2 or 4 or 32 or 64 or 512
    private const val SHORT = 3

    private val hex6 =
        Options.Encoding.newBuilder()
            .setType(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
            .setSymbolLength(6)

    private fun outer() = OuterMessage.newBuilder().setProtocolVersion(2).setStatus(OuterMessage.Status.STATUS_OK)

    fun pairingRequest(clientName: String): OuterMessage =
        outer()
            .setPairingRequest(PairingRequest.newBuilder().setServiceName("atvremote").setClientName(clientName))
            .build()

    fun options(): OuterMessage =
        outer()
            .setOptions(
                Options.newBuilder().setPreferredRole(Options.RoleType.ROLE_TYPE_INPUT).addInputEncodings(hex6),
            )
            .build()

    fun configuration(): OuterMessage =
        outer()
            .setConfiguration(
                Configuration.newBuilder().setClientRole(Options.RoleType.ROLE_TYPE_INPUT).setEncoding(hex6),
            )
            .build()

    fun secret(bytes: ByteArray): OuterMessage =
        outer().setSecret(Secret.newBuilder().setSecret(ByteString.copyFrom(bytes))).build()

    /** Folds what the TV tells us (volume changes, the app on screen) into [prev]. */
    fun info(prev: TvInfo, msg: RemoteMessage): TvInfo =
        when {
            // Max 0 means the TV's own volume (over HDMI) isn't visible to us: leave it unknown.
            msg.hasRemoteSetVolumeLevel() && msg.remoteSetVolumeLevel.volumeMax == 0 -> prev
            msg.hasRemoteSetVolumeLevel() ->
                msg.remoteSetVolumeLevel.let {
                    prev.copy(volume = it.volumeLevel, volumeMax = it.volumeMax, muted = it.volumeMuted)
                }
            // The TV names its own remote service when we connect; that's not an app the user opened.
            msg.hasRemoteImeKeyInject() &&
                msg.remoteImeKeyInject.appInfo.appPackage.let { it.isNotEmpty() && it != REMOTE_SERVICE } ->
                prev.copy(app = msg.remoteImeKeyInject.appInfo.appPackage)
            else -> prev
        }

    /** The TV drives the remote session; this is our answer to each message that needs one. */
    fun reply(msg: RemoteMessage): RemoteMessage? =
        when {
            msg.hasRemoteConfigure() ->
                RemoteMessage.newBuilder()
                    .setRemoteConfigure(
                        RemoteConfigure.newBuilder()
                            .setCode1(ACTIVE and msg.remoteConfigure.code1)
                            .setDeviceInfo(
                                RemoteDeviceInfo.newBuilder()
                                    .setUnknown1(1)
                                    .setUnknown2("1")
                                    .setPackageName("atvremote")
                                    .setAppVersion("1.0.0"),
                            ),
                    )
                    .build()
            msg.hasRemoteSetActive() ->
                RemoteMessage.newBuilder().setRemoteSetActive(RemoteSetActive.newBuilder().setActive(ACTIVE)).build()
            msg.hasRemotePingRequest() ->
                RemoteMessage.newBuilder()
                    .setRemotePingResponse(RemotePingResponse.newBuilder().setVal1(msg.remotePingRequest.val1))
                    .build()
            else -> null
        }

    fun key(code: Int): RemoteMessage =
        RemoteMessage.newBuilder()
            .setRemoteKeyInject(RemoteKeyInject.newBuilder().setKeyCodeValue(code).setDirectionValue(SHORT))
            .build()
}
