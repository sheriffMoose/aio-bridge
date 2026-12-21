package com.mosherif.aiobridge.media

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtLyricsTest {
    private fun fx(name: String) = javaClass.getResource("/media/$name")!!.readText()

    private val calls = mutableListOf<Pair<String, String>>()

    private fun yt(browse: String = "yt-browse-synced.json") = YtLyrics { ep, body ->
        calls += ep to body
        when (ep) {
            "search" -> fx("yt-search.json")
            "next" -> fx("yt-next.json")
            else -> fx(browse)
        }
    }

    private val lrcLib = LrcLib { """{"syncedLyrics":"[00:01.00] lrc"}""" }
    private val track = Track(null, "Blinding Lights", "The Weeknd", "After Hours", 200_000, ytMusic = true)

    @Test
    fun searchesWhenNoVideoId() {
        yt().synced(null, "Blinding Lights", "The Weeknd")
        assertEquals(listOf("search", "next", "browse"), calls.map { it.first })
        assertTrue(calls[1].second.contains("\"videoId\":\"J7p4bzqLvCw\""))
        assertTrue(calls[1].second.contains("ANDROID_MUSIC"))
    }

    @Test
    fun searchRejectsTitleMismatch() {
        assertNull(yt().synced(null, "Save Your Tears", "The Weeknd"))
        assertEquals(listOf("search"), calls.map { it.first })
    }

    @Test
    fun searchMatchesTitleIgnoringCase() {
        yt().synced(null, " blinding LIGHTS ", "The Weeknd")
        assertEquals(listOf("search", "next", "browse"), calls.map { it.first })
    }

    @Test
    fun searchSkippedForOtherApps() {
        assertEquals("lrclib", LyricsFinder(yt(), lrcLib).find(track.copy(ytMusic = false)).first)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun skipsSearchWithVideoId() {
        yt().synced("abc", "t", "a")
        assertEquals(listOf("next", "browse"), calls.map { it.first })
        assertTrue(calls[0].second.contains("\"videoId\":\"abc\""))
    }

    @Test
    fun parsesSyncedTimestamps() {
        assertEquals(listOf(Line(0, "♪"), Line(13_540, "Yeah")), yt().synced("abc", "t", "a")!!.take(2))
    }

    @Test
    fun plainOnlyIsNull() {
        assertNull(yt("yt-browse-plain.json").synced("abc", "t", "a"))
    }

    @Test
    fun finderPrefersYt() {
        val (src, lines) = LyricsFinder(yt(), lrcLib).find(track)
        assertEquals("ytmusic", src)
        assertEquals(Line(0, "♪"), lines[0])
    }

    @Test
    fun finderFallsBackOnPlain() {
        assertEquals("lrclib" to listOf(Line(1_000, "lrc")), LyricsFinder(yt("yt-browse-plain.json"), lrcLib).find(track))
    }

    @Test
    fun finderFallsBackOnException() {
        val logged = mutableListOf<String>()
        val finder = LyricsFinder(YtLyrics { _, _ -> throw IOException("down") }, lrcLib) { logged += it }
        assertEquals("lrclib" to listOf(Line(1_000, "lrc")), finder.find(track))
        assertEquals(1, logged.size)
    }

    @Test
    fun finderGarbageJsonFallsBack() {
        assertEquals("lrclib", LyricsFinder(YtLyrics { _, _ -> "{}" }, lrcLib).find(track).first)
    }

    @Test
    fun finderLogsOncePerTrackWhenBothFail() {
        val logged = mutableListOf<String>()
        val bad = LrcLib { throw IOException("down") }
        val finder = LyricsFinder(YtLyrics { _, _ -> throw IOException("down") }, bad) { logged += it }
        assertEquals(null to emptyList<Line>(), finder.find(track))
        assertEquals(1, logged.size)
    }

    @Test
    fun finderCaches() {
        val finder = LyricsFinder(yt(), lrcLib)
        finder.find(track)
        val n = calls.size
        finder.find(track)
        assertEquals(n, calls.size)
    }

    @Test
    fun finderDoesNotCacheFailures() {
        var n = 0
        val finder = LyricsFinder(YtLyrics { _, _ -> n++; throw IOException("down") }, LrcLib { n++; throw IOException("down") })
        finder.find(track)
        val first = n
        finder.find(track)
        assertEquals(first * 2, n)
    }
}
