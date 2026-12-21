package com.mosherif.aiobridge.media

import com.mosherif.aiobridge.hub.HubError
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** The phone's current media session; `MediaModule`'s `player()` returns null when there is none. */
interface Player {
    val track: Track
    val artId: String
    val playing: Boolean
    val positionMs: Long
    val positionAt: Long // phone clock ms of positionMs
    val volume: Int
    val maxVolume: Int

    fun artPng(): ByteArray // 100x100 PNG

    fun prev()

    fun toggle()

    fun next()

    fun volDown()

    fun volUp()
}

/** Like the notification panel: the first playing session, else the first; null if there are none. */
fun pickSession(playing: List<Boolean>): Int? = if (playing.isEmpty()) null else playing.indexOf(true).takeIf { it >= 0 } ?: 0

/** The built-in `media` module: shows and controls whatever media session the phone has. */
class MediaModule(
    override val manifest: JSONObject,
    private val access: () -> Boolean,
    private val player: () -> Player?,
    private val lyrics: LyricsFinder,
) : Module {
    override val id = "media"

    @Volatile private var sink: ((String, JSONObject) -> Unit)? = null

    override fun call(method: String, params: JSONObject): Any? {
        if (!access()) throw AioError(1, "notification access off")
        if (method == "state") return state(player())
        val p = player() ?: throw AioError(2, "nothing playing")
        return when (method) {
            "art" -> JSONObject().put("artId", p.artId).put("png", Base64.getEncoder().encodeToString(p.artPng()))
            "lyrics" -> {
                val (source, lines) = lyrics.find(p.track)
                JSONObject()
                    .put("source", source ?: JSONObject.NULL)
                    .put("lines", JSONArray(lines.map { JSONObject().put("ms", it.ms).put("text", it.text) }))
            }
            "control" -> {
                val run: () -> Unit =
                    when (params.optString("action")) {
                        "prev" -> p::prev
                        "toggle" -> p::toggle
                        "next" -> p::next
                        "volDown" -> p::volDown
                        "volUp" -> p::volUp
                        else -> throw HubError(-32602, "action must be prev, toggle, next, volDown or volUp")
                    }
                run()
                state(p)
            }
            else -> throw IllegalArgumentException(method) // the hub only forwards methods in the manifest
        }
    }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) {
        this.sink = sink
    }

    /** Called by the session listener on any session, metadata, playback or volume change. Nothing is emitted while access is off. */
    fun changed() {
        if (access()) sink?.invoke("state", state(player()))
    }

    private fun state(p: Player?): JSONObject =
        if (p == null) {
            JSONObject().put("available", false)
        } else {
            JSONObject()
                .put("available", true)
                .put("title", p.track.title)
                .put("artist", p.track.artist)
                .put("album", p.track.album)
                .put("durationMs", p.track.durationMs)
                .put("positionMs", p.positionMs)
                .put("positionAt", p.positionAt)
                .put("playing", p.playing)
                .put("volume", p.volume)
                .put("maxVolume", p.maxVolume)
                .put("artId", p.artId)
        }
}
