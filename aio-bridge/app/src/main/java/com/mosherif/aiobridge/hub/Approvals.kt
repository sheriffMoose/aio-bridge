package com.mosherif.aiobridge.hub

/** The user's Enable/Disable per module app, keyed by package and signing certificate (a new key means ask again). */
class Approvals(private val kv: KeyValue) {
    enum class State { PENDING, ENABLED, DISABLED }

    fun state(pkg: String, certSha: String): State =
        when (kv.get(key(pkg, certSha))) {
            "on" -> State.ENABLED
            "off" -> State.DISABLED
            else -> State.PENDING
        }

    fun set(pkg: String, certSha: String, enabled: Boolean) = kv.put(key(pkg, certSha), if (enabled) "on" else "off")

    /** Built-in modules (TV) are on until the user switches them off. */
    fun builtinOn(id: String) = kv.get("builtin.$id") != "off"

    fun setBuiltin(id: String, on: Boolean) = kv.put("builtin.$id", if (on) null else "off")

    private fun key(pkg: String, certSha: String) = "module.$pkg|$certSha"
}
