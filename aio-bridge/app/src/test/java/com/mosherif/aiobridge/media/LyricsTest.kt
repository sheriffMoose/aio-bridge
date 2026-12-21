package com.mosherif.aiobridge.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {
    @Test
    fun parsesLrcSorted() {
        assertEquals(listOf(Line(1_500, "a"), Line(62_340, "b")), parseLrc("[01:02.34] b\n[00:01.50] a\n[ar:x]"))
    }

    @Test
    fun multipleTagsYieldOneLineEach() {
        assertEquals(listOf(Line(1_000, "x"), Line(5_000, "x")), parseLrc("[00:01.00][00:05.00] x"))
    }

    @Test
    fun emptyTextKept() {
        assertEquals(listOf(Line(2_000, "")), parseLrc("[00:02.00]"))
    }

    @Test
    fun lrclibQueryAndParse() {
        var asked = ""
        val lib = LrcLib { url ->
            asked = url
            """{"syncedLyrics":"[00:01.00] hi"}"""
        }
        assertEquals(listOf(Line(1_000, "hi")), lib.synced("Blinding Lights", "The Weeknd", "After Hours", 200_400))
        assertEquals(
            "https://lrclib.net/api/get?track_name=Blinding+Lights&artist_name=The+Weeknd&album_name=After+Hours&duration=200",
            asked,
        )
    }

    @Test
    fun lrclibNoSyncedIsNull() {
        assertNull(LrcLib { """{"syncedLyrics":null,"plainLyrics":"x"}""" }.synced("a", "b", "", 1_000))
        assertNull(LrcLib { null }.synced("a", "b", "", 1_000))
        assertNull(LrcLib { """{"syncedLyrics":"  "}""" }.synced("a", "b", "", 1_000))
        assertNull(LrcLib { """{"syncedLyrics":"[ar:x]"}""" }.synced("a", "b", "", 1_000))
    }
}
