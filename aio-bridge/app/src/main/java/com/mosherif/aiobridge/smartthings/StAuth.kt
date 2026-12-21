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
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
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
    @Volatile private var state: String? = null

    // Refreshes run here, out of reach of the hub's timeout (it interrupts the caller): a lost response would burn the
    // single-use refresh token.
    private val refresher = Executors.newSingleThreadExecutor()
    private var inflight: Future<*>? = null

    private fun random() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

    /** A fresh login URL; the verifier and state stay in memory until [finish]. */
    fun authorizeUrl(): String {
        val v = random()
        verifier = v
        state = random()
        val params =
            linkedMapOf(
                "response_type" to "code",
                "client_id" to CLIENT_ID,
                "scope" to SCOPE,
                "code_challenge" to challenge(v),
                "code_challenge_method" to "S256",
                "redirect_uri" to REDIRECT,
                "client_type" to "USER_LEVEL",
                "state" to state!!,
            )
        return "$OAUTH_IN/authorize?" + params.entries.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
    }

    /** Swaps the redirect's code for tokens; [returnedState] must match this login's (no codes from elsewhere). */
    @Synchronized
    fun finish(code: String, returnedState: String?) {
        val v = verifier ?: throw IOException("no login in progress")
        if (returnedState == null || returnedState != state) throw IOException("state mismatch")
        save(post("$OAUTH_IN/token", mapOf("grant_type" to "authorization_code", "client_id" to CLIENT_ID, "code_verifier" to v, "code" to code, "redirect_uri" to REDIRECT)))
        verifier = null
        state = null
    }

    /** A valid access token, refreshed when under an hour is left; null when signed out (or the refresh was refused). Throws IOException when SmartThings can't be reached. */
    @Synchronized
    fun accessToken(): String? {
        val access = kv.get("access") ?: return null
        val expires = kv.get("expires")?.toLongOrNull() ?: 0
        if (expires - now() > HOUR) return access
        val refresh = kv.get("refresh") ?: return null.also { signOut() }
        val job = inflight?.takeUnless { it.isDone } ?: refresher.submit { save(post(REFRESH_URL, mapOf("grant_type" to "refresh_token", "client_id" to CLIENT_ID, "refresh_token" to refresh))) }.also { inflight = it }
        try {
            job.get()
        } catch (e: ExecutionException) {
            val cause = e.cause
            if (cause is Refused) return null.also { signOut() }
            throw cause as? IOException ?: IOException(cause)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt() // the refresh carries on and saves; the next call uses it
            throw IOException("interrupted")
        }
        return kv.get("access")
    }

    /** Forces a refresh on the next [accessToken] (the API said 401 to a token we thought valid). */
    @Synchronized
    fun expire() {
        if (kv.get("access") != null) kv.put("expires", "0")
    }

    fun signedIn() = kv.get("access") != null

    @Synchronized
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

    /** SmartThings answered 400 or 401: the token or code is no good (not 408/429, which are worth retrying). */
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
                conn.connectTimeout = 2_500
                conn.readTimeout = 3_000 // a refresh + a call fit the hub's per-method timeouts
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { o -> o.write(form.entries.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }.toByteArray()) }
                if (conn.responseCode == 400 || conn.responseCode == 401) throw Refused(conn.responseCode)
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                return conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }
    }
}
