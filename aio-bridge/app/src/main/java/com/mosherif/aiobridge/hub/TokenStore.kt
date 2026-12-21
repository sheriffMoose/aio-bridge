package com.mosherif.aiobridge.hub

import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

/** A plugin the user allowed: its name, the origin it paired from, and the module ids it may use. */
data class Grant(val id: String, val name: String, val origin: String?, val modules: Set<String>, val created: Long)

/** Plugin tokens: 256-bit random, stored only as SHA-256, each bound to its origin and granted modules. */
class TokenStore(private val kv: KeyValue) {
    private val random = SecureRandom()

    /** Returns the raw token; only its hash is kept. An app asking again under the same name replaces its old grants. */
    @Synchronized
    fun issue(name: String, origin: String?, modules: Set<String>): String {
        all().filter { (_, j) -> j.getString("name") == name }.forEach { (id, _) -> revoke(id) }
        val token = hex(ByteArray(32).also(random::nextBytes))
        val id = hex(ByteArray(4).also(random::nextBytes))
        val json =
            JSONObject()
                .put("hash", sha256(token))
                .put("name", name)
                .put("origin", origin ?: JSONObject.NULL)
                .put("modules", JSONArray(modules.sorted()))
                .put("created", System.currentTimeMillis())
        kv.put(PREFIX + id, json.toString())
        return token
    }

    /** The grant for [token] when it was issued to this same [origin] (both may be null), else null. */
    fun check(token: String?, origin: String?): Grant? = find(token)?.takeIf { it.origin == origin }

    /** The grant for [token], whatever origin it was issued to. */
    @Synchronized
    fun find(token: String?): Grant? {
        if (token == null) return null
        val hash = sha256(token)
        return all().firstOrNull { (_, j) -> MessageDigest.isEqual(j.getString("hash").toByteArray(), hash.toByteArray()) }
            ?.let { (id, j) -> grant(id, j) }
    }

    @Synchronized fun list(): List<Grant> = all().map { (id, j) -> grant(id, j) }.sortedBy { it.created }

    /** The token hashes of grants that may use [module]: the widget relay keys each plugin's data by them. */
    @Synchronized
    fun hashes(module: String): List<String> =
        all().filter { (_, j) -> (0 until j.getJSONArray("modules").length()).any { j.getJSONArray("modules").getString(it) == module } }
            .map { (_, j) -> j.getString("hash") }

    @Synchronized fun revoke(id: String) = kv.put(PREFIX + id, null)

    private fun all() = kv.keys().filter { it.startsWith(PREFIX) }.mapNotNull { k -> kv.get(k)?.let { k.removePrefix(PREFIX) to JSONObject(it) } }

    private fun grant(id: String, j: JSONObject): Grant {
        val m = j.getJSONArray("modules")
        return Grant(
            id,
            j.getString("name"),
            if (j.isNull("origin")) null else j.getString("origin"),
            (0 until m.length()).map { m.getString(it) }.toSet(),
            j.getLong("created"),
        )
    }

    private companion object {
        const val PREFIX = "grant."

        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

        fun sha256(s: String) = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))
    }
}
