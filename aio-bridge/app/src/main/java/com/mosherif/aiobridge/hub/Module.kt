package com.mosherif.aiobridge.hub

import org.json.JSONObject

/**
 * One aio/1 module as the hub sees it: built in (TV) or another app over Binder ([BinderModule]).
 * [manifest] is its OpenRPC document; method names there are short (`key`, not `tv.key`).
 */
interface Module {
    val id: String
    val manifest: JSONObject
    val available: Boolean get() = true

    /** Runs a method; throws `AioError` (module codes) or [HubError] (hub codes). */
    fun call(method: String, params: JSONObject): Any?

    /** Where the module's events go (`event` is short, e.g. `state`); null stops them. */
    fun setEventSink(sink: ((event: String, params: JSONObject) -> Unit)?)
}

/** An error raised by the hub itself (module unavailable, timeout, not authorised), never rewritten. */
class HubError(val code: Int, message: String) : Exception(message)
