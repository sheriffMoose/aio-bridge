package com.mosherif.aiobridge.media

import java.net.URLEncoder
import org.json.JSONObject

data class Line(val ms: Long, val text: String)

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
