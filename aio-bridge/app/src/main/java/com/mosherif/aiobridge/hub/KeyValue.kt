package com.mosherif.aiobridge.hub

import android.content.SharedPreferences

/** The few string settings the hub persists (tokens, module approvals). */
interface KeyValue {
    fun get(k: String): String?

    fun put(k: String, v: String?)

    fun keys(): Set<String>
}

class PrefsKeyValue(private val prefs: SharedPreferences) : KeyValue {
    override fun get(k: String) = prefs.getString(k, null)

    override fun put(k: String, v: String?) = prefs.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply()

    override fun keys(): Set<String> = prefs.all.keys
}

class MemoryKeyValue : KeyValue {
    private val map = LinkedHashMap<String, String>()

    @Synchronized override fun get(k: String) = map[k]

    @Synchronized override fun put(k: String, v: String?) {
        if (v == null) map.remove(k) else map[k] = v
    }

    @Synchronized override fun keys(): Set<String> = map.keys.toSet()

    @Synchronized fun values(): List<String> = map.values.toList()
}
