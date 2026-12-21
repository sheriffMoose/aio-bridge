package com.mosherif.aiobridge.smartthings

import com.mosherif.aiobridge.hub.MemoryKeyValue
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StAuthTest {
    private val kv = MemoryKeyValue()
    private var now = 1_000_000L
    private val posts = mutableListOf<Pair<String, Map<String, String>>>()
    private var reply: () -> String = { """{"access_token":"a1","refresh_token":"r1","expires_in":86399}""" }

    private val auth = StAuth({ url, form -> posts += url to form; reply() }, kv) { now }

    private fun query(url: String) =
        URI(url).rawQuery.split("&").associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }

    @Test
    fun challengeMatchesRfc7636Vector() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", StAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun authorizeUrlHasAllParams() {
        val url = auth.authorizeUrl()
        assertTrue(url.startsWith("https://oauthin-regional.api.smartthings.com/oauth/authorize?"))
        val q = query(url)
        assertEquals("code", q["response_type"])
        assertEquals("d18cf96e-c626-4433-bf51-ddbb10c5d1ed", q["client_id"])
        assertEquals("controller:stCli", q["scope"])
        assertEquals("S256", q["code_challenge_method"])
        assertEquals("http://localhost:61973/finish", q["redirect_uri"])
        assertEquals("USER_LEVEL", q["client_type"])
        assertEquals(43, q["code_challenge"]!!.length)
    }

    @Test
    fun finishSavesTokens() {
        val challenge = query(auth.authorizeUrl())["code_challenge"]
        auth.finish("c0de")
        val (url, form) = posts.single()
        assertEquals("https://oauthin-regional.api.smartthings.com/oauth/token", url)
        assertEquals("authorization_code", form["grant_type"])
        assertEquals("c0de", form["code"])
        assertEquals("http://localhost:61973/finish", form["redirect_uri"])
        assertEquals(challenge, StAuth.challenge(form["code_verifier"]!!))
        assertEquals("a1", auth.accessToken())
        assertTrue(auth.signedIn())
    }

    @Test(expected = IOException::class)
    fun finishWithoutAuthorizeFails() {
        auth.finish("c0de")
    }

    @Test
    fun refreshesWhenUnderAnHour() {
        auth.authorizeUrl()
        auth.finish("c0de")
        now += 86_399_000L - 3_599_000L // 59 min 59 s left
        reply = { """{"access_token":"a2","refresh_token":"r2","expires_in":86399}""" }
        assertEquals("a2", auth.accessToken())
        val (url, form) = posts.last()
        assertEquals("https://auth-global.api.smartthings.com/oauth/token", url)
        assertEquals(mapOf("grant_type" to "refresh_token", "client_id" to "d18cf96e-c626-4433-bf51-ddbb10c5d1ed", "refresh_token" to "r1"), form)
        assertEquals("r2", kv.get("refresh"))
    }

    @Test
    fun noRefreshWithMoreThanAnHourLeft() {
        auth.authorizeUrl()
        auth.finish("c0de")
        now += 3_600_000L
        assertEquals("a1", auth.accessToken())
        assertEquals(1, posts.size)
    }

    @Test
    fun refreshFailureClearsTokens() {
        auth.authorizeUrl()
        auth.finish("c0de")
        now += 86_400_000L
        reply = { throw StAuth.Refused(401) }
        assertNull(auth.accessToken())
        assertFalse(auth.signedIn())
    }

    @Test
    fun networkFailureKeepsTokens() {
        auth.authorizeUrl()
        auth.finish("c0de")
        now += 86_400_000L
        reply = { throw IOException("timeout") }
        try {
            auth.accessToken()
            throw AssertionError("expected IOException")
        } catch (e: IOException) {
            assertTrue(auth.signedIn())
            assertEquals("r1", kv.get("refresh"))
        }
    }

    @Test
    fun signOutClears() {
        auth.authorizeUrl()
        auth.finish("c0de")
        auth.signOut()
        assertNull(auth.accessToken())
        assertFalse(auth.signedIn())
    }
}
