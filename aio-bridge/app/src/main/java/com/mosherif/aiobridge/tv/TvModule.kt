package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.core.BridgeModule
import com.mosherif.aiobridge.core.BridgeResponse
import org.json.JSONObject

/** What the module needs from a TV connection ([RemoteSession] in the app, a fake in tests). */
interface TvLink {
    val state: TvState

    fun send(keyCode: Int): Boolean
}

object TvKeys {
    val codes =
        mapOf(
            "up" to 19, "down" to 20, "left" to 21, "right" to 22, "ok" to 23,
            "back" to 4, "home" to 3, "playpause" to 85, "volup" to 24, "voldown" to 25,
        )
}

/** `/tv/status` and `POST /tv/key/{key}` for plugins. */
class TvModule(private val link: () -> TvLink?, private val tvName: () -> String?) : BridgeModule {
    override val name = "tv"

    override fun handle(method: String, path: String): BridgeResponse? {
        if (method == "GET" && path == "/status") {
            val tv = link()
            val body =
                JSONObject()
                    .put("paired", tv != null && tv.state != TvState.NOT_PAIRED)
                    .put("connected", tv?.state == TvState.CONNECTED)
                    .put("name", tvName() ?: JSONObject.NULL)
            return BridgeResponse(200, body.toString())
        }
        if (method != "POST" || !path.startsWith("/key/")) return null
        val code = TvKeys.codes[path.removePrefix("/key/")] ?: return error(404, "unknown_key")
        val tv = link()
        return when {
            tv == null || tv.state == TvState.NOT_PAIRED -> error(503, "not_paired")
            tv.send(code) -> BridgeResponse(204)
            else -> error(503, "tv_unreachable")
        }
    }

    private fun error(status: Int, code: String) = BridgeResponse(status, JSONObject().put("error", code).toString())
}
