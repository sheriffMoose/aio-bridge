package com.mosherif.aiobridge.media

import android.content.Context
import android.util.Log
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.HubError
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** The phone's current media session; `MediaModule`'s `player()` returns null when there is none. */
interface Player {
    val track: Track
    val artId: String
    val app: String // the player app's name, for the phone page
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

    fun seekTo(ms: Long)
}

/** Like the notification panel: the first playing session, else the first; null if there are none. */
fun pickSession(playing: List<Boolean>): Int? = if (playing.isEmpty()) null else playing.indexOf(true).takeIf { it >= 0 } ?: 0

/** The built-in `media` module: shows and controls whatever media session the phone has. */
class MediaModule(
    override val manifest: JSONObject,
    private val access: () -> Boolean,
    private val player: () -> Player?,
    private val lyrics: LyricsFinder,
    private val on: () -> Boolean = { true }, // the panel's switch; the hub doesn't filter built-in events by it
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
                val artId = p.artId // the track asked about; the plugin drops the reply if it has moved on
                val (source, lines) = lyrics.find(p.track)
                JSONObject()
                    .put("artId", artId)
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
                        "seek" -> {
                            val ms = params.optLong("positionMs", -1)
                            if (ms < 0) throw HubError(-32602, "seek needs positionMs >= 0")
                            ({ p.seekTo(ms) })
                        }
                        else -> throw HubError(-32602, "action must be prev, toggle, next, volDown, volUp or seek")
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

    /** Called by the session listener on any session, metadata, playback or volume change. Nothing is emitted while switched off or access is off. */
    fun changed() {
        if (on() && access()) sink?.invoke("state", state(player()))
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
                .put("app", p.app)
        }

    companion object {
        /** The app's name; its package name when hidden (only launcher apps are visible) or unknown. */
        private fun label(c: Context, pkg: String): String =
            runCatching { c.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } }.getOrDefault(pkg)

        private fun category(c: Context, pkg: String): Int? = runCatching { c.packageManager.getApplicationInfo(pkg, 0).category }.getOrNull()

        fun create(c: Context): MediaModule {
            val app = c.applicationContext
            return MediaModule(
                JSONObject(app.resources.openRawResource(R.raw.media_module).bufferedReader().readText()),
                { MediaListener.accessGranted(app) },
                { MediaListener.current?.let { AndroidPlayer(it, label(app, it.packageName), isMusicApp(it.packageName, category(app, it.packageName))) } },
                LyricsFinder(YtLyrics(::post), LrcLib(::get), log = { Log.w("media", it) }),
                { com.mosherif.aiobridge.core.Bridge.registry(app).builtinOn("media") },
            )
        }

        private fun post(endpoint: String, body: String): String =
            request("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false", body, "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                ?: throw IOException("HTTP 404")

        private fun get(url: String): String? = request(url, null, "AIO-Bridge")

        /** GET, or POST when there is a JSON body; null on 404, IOException on any other non-2xx. */
        private fun request(url: String, body: String?, agent: String): String? {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 3_000
                conn.readTimeout = 5_000
                conn.setRequestProperty("User-Agent", agent)
                if (body != null) {
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                if (conn.responseCode == 404) return null
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                return conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }
    }
}
