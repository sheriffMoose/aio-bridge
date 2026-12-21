package com.mosherif.aiobridge.media

import org.json.JSONArray
import org.json.JSONObject

/** Unofficial InnerTube lyrics. Only the ANDROID_MUSIC client returns timestamps (probe Dec 21). */
class YtLyrics(private val post: (endpoint: String, body: String) -> String) {
    private fun body(client: String, version: String, extra: String) =
        """{"context":{"client":{"clientName":"$client","clientVersion":"$version","hl":"en"}},$extra}"""

    /** Null when not time-synced or the JSON is not what we expect; network errors propagate (the finder logs them). */
    fun synced(videoId: String?, title: String, artist: String): List<Line>? {
        val id = videoId ?: parse(
            post("search", body("WEB_REMIX", "1.20241127.01.00", """"query":${JSONObject.quote("$title $artist")},"params":"EgWKAQIIAWoKEAkQBRAKEAMQBA=="""")),
        ) { search ->
            // The first song result's title run: {text, navigationEndpoint.watchEndpoint.videoId}; it must be this title.
            val runs = search.first { k, v -> k == "runs" && v is JSONArray && v.optJSONObject(0)?.watchId() != null } as JSONArray
            runs.getJSONObject(0).takeIf { it.optString("text").trim().equals(title.trim(), ignoreCase = true) }?.watchId()
        } ?: return null
        val nextBody = body("ANDROID_MUSIC", "7.27.52", """"videoId":${JSONObject.quote(id)}""")
        val browseId = parse(post("next", nextBody)) {
            it.first { k, v -> k == "browseId" && v is String && v.startsWith("MPLY") } as String
        } ?: return null
        val browseBody = body("ANDROID_MUSIC", "7.27.52", """"browseId":${JSONObject.quote(browseId)}""")
        return parse(post("browse", browseBody)) {
            val cues = it.first { k, _ -> k == "timedLyricsData" } as JSONArray
            (0 until cues.length()).map { i ->
                val c = cues.getJSONObject(i)
                Line(c.getJSONObject("cueRange").getString("startTimeMilliseconds").toLong(), c.getString("lyricLine"))
            }.sortedBy { l -> l.ms }.ifEmpty { null }
        }
    }

    private fun <T> parse(text: String, f: (JSONObject) -> T?): T? = try {
        f(JSONObject(text))
    } catch (e: Exception) {
        null // odd JSON from Google: fall through to LRCLIB
    }
}

private fun JSONObject.watchId(): String? = optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.ifEmpty { null }

/** Depth-first search for the first value whose key matches. */
private fun Any?.first(match: (String, Any?) -> Boolean): Any? {
    when (this) {
        is JSONObject -> for (k in keys()) { val v = get(k); if (match(k, v)) return v; v.first(match)?.let { return it } }
        is JSONArray -> for (i in 0 until length()) get(i).first(match)?.let { return it }
    }
    return null
}
