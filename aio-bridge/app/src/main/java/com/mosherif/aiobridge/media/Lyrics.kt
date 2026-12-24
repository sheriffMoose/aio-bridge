package com.mosherif.aiobridge.media

import java.net.URLEncoder
import org.json.JSONObject

data class Line(val ms: Long, val text: String)

/** [music]: from a music app, so its title and artist may be sent to the lyrics services. */
data class Track(
    val videoId: String?,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val ytMusic: Boolean = false,
    val music: Boolean = ytMusic,
)

private val TIME_TAG = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")

/** Time-tagged lines sorted by time; metadata tags like [ar:x] have no time and are skipped. */
fun parseLrc(lrc: String): List<Line> =
    lrc.lineSequence()
        .flatMap { raw ->
            val tags = TIME_TAG.findAll(raw).toList()
            val text = raw.substring(tags.lastOrNull()?.range?.last?.plus(1) ?: 0).trim()
            tags.map { Line(it.groupValues[1].toLong() * 60_000 + (it.groupValues[2].toDouble() * 1000).toLong(), text) }
        }
        .sortedBy { it.ms }
        .toList()

class LrcLib(private val http: (url: String) -> String?) {
    fun synced(title: String, artist: String, album: String, durationMs: Long): List<Line>? {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val url =
            "https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(artist)}" +
                "&album_name=${enc(album)}&duration=${durationMs / 1000}"
        val lrc = http(url)?.let { JSONObject(it).optString("syncedLyrics", "") } ?: return null
        return parseLrc(lrc).ifEmpty { null }
    }
}

/** YouTube Music first (only for its own sessions: a search would find the wrong song for videos), LRCLIB second; remembers the last 20 tracks (misses too). */
class LyricsFinder(private val yt: YtLyrics, private val lrc: LrcLib, private val log: (String) -> Unit = {}) {
    private val cache = object : LinkedHashMap<String, Pair<String?, List<Line>>>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<String?, List<Line>>>) = size > 20
    }

    @Synchronized
    fun find(t: Track): Pair<String?, List<Line>> {
        if (!t.music) return null to emptyList() // a voice message's title can be a person's name
        val key = "${t.title}|${t.artist}|${t.durationMs}"
        cache[key]?.let { return it }
        var failed = false
        fun attempt(f: () -> List<Line>?): List<Line>? = try {
            f()
        } catch (e: Exception) {
            if (!failed) log("lyrics failed for ${t.title}: $e")
            failed = true
            null
        }
        if (t.ytMusic) attempt { yt.synced(t.videoId, t.title, t.artist) }?.let { return remember(key, "ytmusic" to it) }
        attempt { lrc.synced(t.title, t.artist, t.album, t.durationMs) }?.let { return remember(key, "lrclib" to it) }
        return if (failed) null to emptyList() else remember(key, null to emptyList())
    }

    private fun remember(key: String, r: Pair<String?, List<Line>>) = r.also { cache[key] = it } // failures are not cached: retry next time
}
