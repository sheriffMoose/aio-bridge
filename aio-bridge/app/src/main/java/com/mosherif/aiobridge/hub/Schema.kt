package com.mosherif.aiobridge.hub

import org.json.JSONArray
import org.json.JSONObject

/**
 * The JSON Schema subset aio/1 manifests may use: type, properties, required, additionalProperties:false, enum,
 * minimum, maximum, minLength, maxLength, items, maxItems. Anything else in a schema is ignored.
 */
object Schema {
    /** Null when [value] fits [schema], else a message naming the offending path. */
    fun check(schema: JSONObject, value: Any?, path: String = "params"): String? {
        val v = if (value == null) JSONObject.NULL else value
        schema.opt("type")?.let { t ->
            val types = if (t is JSONArray) List(t.length()) { t.getString(it) } else listOf(t.toString())
            if (types.none { isType(v, it) }) return "$path must be ${types.joinToString(" or ")}"
        }
        schema.optJSONArray("enum")?.let { e ->
            if ((0 until e.length()).none { same(e.get(it), v) }) return "$path must be one of $e"
        }
        if (v is Number) {
            if (schema.has("minimum") && v.toDouble() < schema.getDouble("minimum")) return "$path must be ≥ ${schema.get("minimum")}"
            if (schema.has("maximum") && v.toDouble() > schema.getDouble("maximum")) return "$path must be ≤ ${schema.get("maximum")}"
        }
        if (v is String) {
            if (schema.has("minLength") && v.length < schema.getInt("minLength")) return "$path is too short"
            if (schema.has("maxLength") && v.length > schema.getInt("maxLength")) return "$path is too long"
        }
        if (v is JSONObject) {
            val props = schema.optJSONObject("properties") ?: JSONObject()
            schema.optJSONArray("required")?.let { r ->
                for (i in 0 until r.length()) if (!v.has(r.getString(i))) return "$path.${r.getString(i)} is required"
            }
            for (k in v.keys()) {
                val p = props.optJSONObject(k)
                if (p != null) check(p, v.get(k), "$path.$k")?.let { return it }
                else if (schema.opt("additionalProperties") == false) return "$path.$k is not allowed"
            }
        }
        if (v is JSONArray) {
            if (schema.has("maxItems") && v.length() > schema.getInt("maxItems")) return "$path has too many items"
            schema.optJSONObject("items")?.let { items ->
                for (i in 0 until v.length()) check(items, v.get(i), "$path[$i]")?.let { return it }
            }
        }
        return null
    }

    private fun isType(v: Any, t: String) =
        when (t) {
            "object" -> v is JSONObject
            "array" -> v is JSONArray
            "string" -> v is String
            "boolean" -> v is Boolean
            "null" -> v == JSONObject.NULL
            "number" -> v is Number
            "integer" -> v is Int || v is Long || (v is Number && v.toDouble() == Math.floor(v.toDouble()) && !v.toDouble().isInfinite())
            else -> true
        }

    private fun same(a: Any?, b: Any?) =
        if (a is Number && b is Number) a.toDouble() == b.toDouble() else a == b
}
