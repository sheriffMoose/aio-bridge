package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * `hub.pair`: a plugin asks for modules, the user taps Allow or Deny on the phone ([prompt] shows it), and the plugin
 * gets a token. The request waits up to 60 s.
 */
class Pairing(private val tokens: TokenStore, private val prompt: (Request) -> Unit) {
    data class Request(val id: String, val name: String, val origin: String?, val modules: Set<String>)

    private class Pending(val request: Request) {
        val done = CountDownLatch(1)

        @Volatile var approved = false
    }

    private val pending = LinkedHashMap<String, Pending>()

    /** Blocks until the user answers or [waitMs] passes; returns the token, or null when denied or timed out. */
    fun request(name: String, origin: String?, modules: Set<String>, waitMs: Long = WAIT_MS): String? {
        val p = Pending(Request(UUID.randomUUID().toString(), name, origin, modules))
        synchronized(pending) {
            if (pending.values.any { it.request.origin == origin }) return null // one prompt per origin: no stacking or spam
            pending[p.request.id] = p
        }
        try {
            prompt(p.request)
            val answered = p.done.await(waitMs, TimeUnit.MILLISECONDS)
            return if (answered && p.approved) tokens.issue(name, origin, modules) else null
        } finally {
            synchronized(pending) { pending.remove(p.request.id) }
        }
    }

    fun approve(id: String) = answer(id, true)

    fun deny(id: String) = answer(id, false)

    fun pending(): List<Request> = synchronized(pending) { pending.values.map { it.request } }

    private fun answer(id: String, ok: Boolean) {
        val p = synchronized(pending) { pending[id] } ?: return
        p.approved = ok
        p.done.countDown()
    }

    /** `hub.pair {name: string (1–40), modules: [string]}` → `{token}`; public, the origin comes from the request. */
    fun builtin(waitMs: Long = WAIT_MS) =
        RpcHandler.Builtin(public = true, timeoutMs = waitMs + 5_000) { params, caller ->
            val name = params.opt("name") as? String
            if (name == null || name.isBlank() || name.length > 40) throw HubError(Rpc.INVALID_PARAMS, "params.name must be 1–40 characters")
            val list = params.opt("modules") as? JSONArray ?: throw HubError(Rpc.INVALID_PARAMS, "params.modules must be an array")
            val modules = (0 until list.length()).map { list.opt(it) as? String ?: throw HubError(Rpc.INVALID_PARAMS, "params.modules[$it] must be a string") }.toSet()
            val token = request(name.trim(), caller.origin, modules, waitMs) ?: throw HubError(Rpc.NOT_AUTHORISED, "not allowed on the phone (denied or timed out)")
            JSONObject().put("token", token)
        }

    companion object {
        const val WAIT_MS = 60_000L
    }
}
