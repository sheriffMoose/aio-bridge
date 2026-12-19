package com.mosherif.aiobridge.sdk

/** Throw from a module method to answer with a JSON-RPC error; modules use codes 1–9999. */
class AioError(val code: Int, message: String, val data: Any? = null) : Exception(message)
