package com.mosherif.aiobridge.smartthings

import android.content.Context
import com.mosherif.aiobridge.hub.KeyValue
import com.mosherif.aiobridge.hub.PrefsKeyValue
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject

/**
 * Signs in to SmartThings the way the SmartThings CLI does: OAuth code + PKCE with the CLI's public client (no secret).
 * shortcut: this client is SmartThings' own and undocumented; Samsung can close it. Upgrade to their paid long-lived
 * tokens or an API Access app if it stops working.
 * Tokens live in [kv] (`access`, `refresh`, `expires` epoch ms). Refresh tokens are single-use: the new pair is saved
 * before the new access token is used.
 */
class StAuth(
    private val post: (url: String, form: Map<String, String>) -> String,
    private val kv: KeyValue,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var verifier: String? = null

    /** A fresh login URL; the verifier stays in memory until [finish]. */
    fun authorizeUrl(): String {
        val v = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
        verifier = v
        val params =
            linkedMapOf(
                "response_type" to "code",
                "client_id" to CLIENT_ID,
                "scope" to SCOPE,
                "code_challenge" to challenge(v),
                "code_challenge_method" to "S256",
                "redirect_uri" to REDIRECT,
                "client_type" to "USER_LEVEL",
            )
        return "$OAUTH_IN/authorize?" + params.entries.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
    }

    /** Swaps the redirect's code for tokens. */
    @Synchronized
    fun finish(code: String) {
        val v = verifier ?: throw IOException("no login in progress")
        save(post("$OAUTH_IN/token", mapOf("grant_type" to "authorization_code", "client_id" to CLIENT_ID, "code_verifier" to v, "code" to code, "redirect_uri" to REDIRECT)))
        verifier = null
    }

    /** A valid access token, refreshed when under an hour is left; null when signed out (or the refresh was refused). Throws IOException when SmartThings can't be reached. */
    @Synchronized
    fun accessToken(): String? {
        val access = kv.get("access") ?: return null
        val expires = kv.get("expires")?.toLongOrNull() ?: 0
        if (expires - now() > HOUR) return access
        val refresh = kv.get("refresh") ?: return null.also { signOut() }
        return try {
            save(post(REFRESH_URL, mapOf("grant_type" to "refresh_token", "client_id" to CLIENT_ID, "refresh_token" to refresh)))
            kv.get("access")
        } catch (e: Refused) {
            signOut()
            null
        }
    }

    fun signedIn() = kv.get("access") != null

    fun signOut() = listOf("access", "refresh", "expires").forEach { kv.put(it, null) }

    private fun save(body: String) {
        try {
            val j = JSONObject(body)
            kv.put("refresh", j.getString("refresh_token")) // first: the old one is already spent
            kv.put("access", j.getString("access_token"))
            kv.put("expires", (now() + j.getLong("expires_in") * 1000).toString())
        } catch (e: JSONException) {
            throw IOException("bad token response", e)
        }
    }

    /** SmartThings answered 4xx: the token or code is no good. */
    class Refused(code: Int) : IOException("HTTP $code")

    companion object {
        const val CLIENT_ID = "d18cf96e-c626-4433-bf51-ddbb10c5d1ed"
        const val SCOPE = "controller:stCli"
        const val PORT = 61973
        const val REDIRECT = "http://localhost:$PORT/finish"
        private const val OAUTH_IN = "https://oauthin-regional.api.smartthings.com/oauth"
        private const val REFRESH_URL = "https://auth-global.api.smartthings.com/oauth/token"
        private const val HOUR = 3_600_000L

        fun challenge(verifier: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

        @Volatile private var instance: StAuth? = null

        /** One per process: the login page and the module share the verifier and tokens. */
        fun get(c: Context): StAuth =
            instance ?: synchronized(this) {
                instance ?: StAuth(::postForm, PrefsKeyValue(c.applicationContext.getSharedPreferences("smartthings", Context.MODE_PRIVATE))).also { instance = it }
            }

        private fun postForm(url: String, form: Map<String, String>): String {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 4_000
                conn.readTimeout = 4_000
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { o -> o.write(form.entries.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }.toByteArray()) }
                if (conn.responseCode in 400..499) throw Refused(conn.responseCode)
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                return conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }
    }
}
