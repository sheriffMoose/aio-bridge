package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.core.BridgeModule
import com.mosherif.aiobridge.core.BridgeResponse
import org.json.JSONObject

/** What the TV last reported: volume and the app on screen (null until it says). */
data class TvInfo(
    val volume: Int? = null,
    val volumeMax: Int? = null,
    val muted: Boolean = false,
    val app: String? = null,
)

/** What the module needs from a TV connection ([RemoteSession] in the app, a fake in tests). */
interface TvLink {
    val state: TvState
    val info: TvInfo get() = TvInfo()

    fun send(keyCode: Int): Boolean
}

object TvKeys {
    val codes =
        mapOf(
            "up" to 19, "down" to 20, "left" to 21, "right" to 22, "ok" to 23,
            "back" to 4, "home" to 3, "playpause" to 85, "volup" to 24, "voldown" to 25, "mute" to 164, "power" to 26,
        )
}

/** `/tv/status`, `POST /tv/key/{key}`, `POST /tv/connect` and `POST /tv/disconnect` for plugins. */
class TvModule(
    private val link: () -> TvLink?,
    private val tvName: () -> String?,
    private val disconnect: () -> Unit = {},
    private val connect: () -> Unit = {}, // only key presses reconnect, so a Disconnect survives status polls
) : BridgeModule {
    override val name = "tv"

    override fun handle(method: String, path: String): BridgeResponse? {
        if (method == "GET" && path == "/status") {
            val tv = link()
            val body =
                JSONObject()
                    .put("paired", tvName() != null && tv?.state != TvState.NOT_PAIRED) // a saved TV stays paired while disconnected
                    .put("connected", tv?.state == TvState.CONNECTED)
                    .put("name", tvName() ?: JSONObject.NULL)
                    .put("volume", tv?.info?.volume ?: JSONObject.NULL)
                    .put("volumeMax", tv?.info?.volumeMax ?: JSONObject.NULL)
                    .put("muted", tv?.info?.muted ?: false)
                    .put("app", tv?.info?.app ?: JSONObject.NULL)
            return BridgeResponse(200, body.toString())
        }
        if (method == "POST" && path == "/disconnect") {
            disconnect()
            return BridgeResponse(204)
        }
        if (method == "POST" && path == "/connect") {
            connect()
            return BridgeResponse(204)
        }
        if (method != "POST" || !path.startsWith("/key/")) return null
        val code = TvKeys.codes[path.removePrefix("/key/")] ?: return error(404, "unknown_key")
        connect()
        val tv = link()
        // After a disconnect or a TV wake-up the link is still handshaking: give it a moment rather than fail.
        val until = System.currentTimeMillis() + CONNECT_WAIT_MS
        while (tv?.state == TvState.CONNECTING && System.currentTimeMillis() < until) Thread.sleep(50)
        return when {
            tv == null || tv.state == TvState.NOT_PAIRED -> error(503, "not_paired")
            tv.send(code) -> BridgeResponse(204)
            else -> error(503, "tv_unreachable")
        }
    }

    private fun error(status: Int, code: String) = BridgeResponse(status, JSONObject().put("error", code).toString())

    private companion object {
        const val CONNECT_WAIT_MS = 1500L // under the plugin's 2 s key timeout
    }
}
