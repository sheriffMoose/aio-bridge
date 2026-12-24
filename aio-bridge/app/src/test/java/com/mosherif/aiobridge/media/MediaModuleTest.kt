package com.mosherif.aiobridge.media

import android.content.pm.ApplicationInfo
import com.mosherif.aiobridge.hub.HubError
import com.mosherif.aiobridge.sdk.AioError
import java.io.File
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private class FakePlayer(
    override var playing: Boolean = true,
    override var positionMs: Long = 5_000,
    override var positionAt: Long = 1_000,
    override var volume: Int = 7,
    override val maxVolume: Int = 15,
) : Player {
    override val track = Track("vid", "Song", "Artist", "Album", 200_000, music = true)
    override var artId = "art1"
    override val app = "YouTube Music"
    val calls = mutableListOf<String>()

    override fun artPng() = byteArrayOf(1, 2, 3)
    override fun prev() { calls += "prev" }
    override fun toggle() { calls += "toggle" }
    override fun next() { calls += "next" }
    override fun volDown() { calls += "volDown"; if (volume > 0) volume-- }
    override fun volUp() { calls += "volUp"; if (volume < maxVolume) volume++ }
    override fun seekTo(ms: Long) { calls += "seek $ms" }
}

class MediaModuleTest {
    private val manifest = JSONObject(File("src/main/res/raw/media_module.json").readText())
    private val finder = LyricsFinder(YtLyrics { _, _ -> "{}" }, LrcLib { """{"syncedLyrics":"[00:01.00]hi"}""" })

    private fun module(p: FakePlayer? = FakePlayer(), access: Boolean = true, on: Boolean = true) = MediaModule(manifest, { access }, { p }, finder, { on })

    private fun code(f: () -> Unit): Int {
        try { f() } catch (e: AioError) { return e.code }
        fail("no AioError")
        return 0
    }

    @Test
    fun stateMapsPlayer() {
        val s = module().call("state", JSONObject()) as JSONObject
        assertEquals(true, s.getBoolean("available"))
        assertEquals("Song", s.getString("title"))
        assertEquals("YouTube Music", s.getString("app"))
        assertEquals("Artist", s.getString("artist"))
        assertEquals("Album", s.getString("album"))
        assertEquals(200_000L, s.getLong("durationMs"))
        assertEquals(5_000L, s.getLong("positionMs"))
        assertEquals(1_000L, s.getLong("positionAt"))
        assertEquals(true, s.getBoolean("playing"))
        assertEquals(7, s.getInt("volume"))
        assertEquals(15, s.getInt("maxVolume"))
        assertEquals("art1", s.getString("artId"))
    }

    @Test
    fun stateUnavailableWithoutSession() {
        val s = module(null).call("state", JSONObject()) as JSONObject
        assertEquals(false, s.getBoolean("available"))
        assertEquals(1, s.length())
    }

    @Test
    fun accessOffIsError1() {
        val m = module(access = false)
        for (method in listOf("state", "art", "control", "lyrics")) assertEquals(1, code { m.call(method, JSONObject().put("action", "toggle")) })
    }

    @Test
    fun controlNoSessionIsError2() {
        val m = module(null)
        assertEquals(2, code { m.call("control", JSONObject().put("action", "toggle")) })
        assertEquals(2, code { m.call("art", JSONObject()) })
        assertEquals(2, code { m.call("lyrics", JSONObject()) })
    }

    @Test
    fun controlRunsEachAction() {
        val p = FakePlayer()
        val m = module(p)
        val actions = listOf("prev", "toggle", "next", "volDown", "volUp")
        for (a in actions) m.call("control", JSONObject().put("action", a))
        assertEquals(actions, p.calls)
    }

    @Test
    fun controlSeeks() {
        val p = FakePlayer()
        val m = module(p)
        m.call("control", JSONObject().put("action", "seek").put("positionMs", 61_000))
        assertEquals(listOf("seek 61000"), p.calls)
        try {
            m.call("control", JSONObject().put("action", "seek")) // no position
            fail("no HubError")
        } catch (e: HubError) {
            assertEquals(-32602, e.code)
        }
    }

    @Test
    fun controlRejectsUnknown() {
        val p = FakePlayer()
        try {
            module(p).call("control", JSONObject().put("action", "mute"))
            fail("no HubError")
        } catch (e: HubError) {
            assertEquals(-32602, e.code)
        }
        assertTrue(p.calls.isEmpty())
    }

    @Test
    fun volUpAtMaxStillReturnsState() {
        val p = FakePlayer(volume = 15)
        val s = module(p).call("control", JSONObject().put("action", "volUp")) as JSONObject
        assertEquals(15, s.getInt("volume"))
        assertEquals(true, s.getBoolean("available"))
    }

    @Test
    fun artIsBase64() {
        val r = module().call("art", JSONObject()) as JSONObject
        assertEquals("art1", r.getString("artId"))
        assertEquals(listOf<Byte>(1, 2, 3), Base64.getDecoder().decode(r.getString("png")).toList())
    }

    @Test
    fun lyricsMapsLines() {
        val r = module().call("lyrics", JSONObject()) as JSONObject
        assertEquals("hi", r.getJSONArray("lines").getJSONObject(0).getString("text"))
        assertEquals(1000L, r.getJSONArray("lines").getJSONObject(0).getLong("ms"))
    }

    @Test
    fun onlyMusicAppsAreLookedUp() {
        assertTrue(isMusicApp("com.google.android.apps.youtube.music", null))
        assertTrue(isMusicApp("com.spotify.music", ApplicationInfo.CATEGORY_AUDIO))
        assertFalse(isMusicApp("com.whatsapp", ApplicationInfo.CATEGORY_SOCIAL))
        assertFalse(isMusicApp("com.unknown", null))
    }

    @Test
    fun otherAppsTitlesNeverLeaveThePhone() {
        val asked = mutableListOf<String>()
        val finder = LyricsFinder(YtLyrics { _, b -> asked += b; "{}" }, LrcLib { asked += it; null })
        assertEquals(null to emptyList<Line>(), finder.find(Track(null, "Voice message", "Sara", "", 5_000, music = false)))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun lyricsCarriesArtId() {
        val p = FakePlayer()
        val moving = LyricsFinder(YtLyrics { _, _ -> "{}" }, LrcLib { p.artId = "art2"; """{"syncedLyrics":"[00:01.00]hi"}""" })
        val r = MediaModule(manifest, { true }, { p }, moving).call("lyrics", JSONObject()) as JSONObject
        assertEquals("art1", r.getString("artId")) // the track it looked up, even though the player moved on meanwhile
    }

    @Test
    fun pickSessionLikePanel() {
        assertNull(pickSession(emptyList()))
        assertEquals(0, pickSession(listOf(false, false)))
        assertEquals(1, pickSession(listOf(false, true, true)))
    }

    @Test
    fun changedEmitsStateEvent() {
        val m = module()
        var got: Pair<String, JSONObject>? = null
        m.setEventSink { e, p -> got = e to p }
        m.changed()
        assertEquals("state", got!!.first)
        assertEquals((m.call("state", JSONObject()) as JSONObject).toString(), got!!.second.toString())
    }

    @Test
    fun changedSilentWhenSwitchedOff() {
        val m = module(on = false)
        var got: Pair<String, JSONObject>? = null
        m.setEventSink { e, p -> got = e to p }
        m.changed()
        assertNull(got)
    }

    @Test
    fun pausedPositionAtIsSessionTime() {
        val s = module(FakePlayer(playing = false, positionMs = 9_000, positionAt = 42)).call("state", JSONObject()) as JSONObject
        assertEquals(false, s.getBoolean("playing"))
        assertEquals(9_000L, s.getLong("positionMs"))
        assertEquals(42L, s.getLong("positionAt"))
    }
}
