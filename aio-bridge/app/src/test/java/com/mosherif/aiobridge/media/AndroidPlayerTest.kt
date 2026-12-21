package com.mosherif.aiobridge.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidPlayerTest {
    private val yt = "com.google.android.apps.youtube.music"

    @Test
    fun videoIdOnlyFromYouTubeMusicAndOnlyWhenItLooksLikeOne() {
        assertEquals("dQw4w9WgXcQ", videoIdFor(yt, "dQw4w9WgXcQ"))
        assertEquals("a-b_c123456", videoIdFor(yt, "a-b_c123456"))
        assertNull(videoIdFor("com.spotify.music", "dQw4w9WgXcQ"))
        assertNull(videoIdFor(yt, "dQw4w9WgXc")) // 10 chars
        assertNull(videoIdFor(yt, "spotify:track:x"))
        assertNull(videoIdFor(yt, null))
    }
}
