package com.mosherif.aiobridge.hub

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemaTest {
    private val obj =
        JSONObject(
            """{"type":"object","properties":{"key":{"type":"integer","minimum":0},"mode":{"enum":["a","b"]},
               "inner":{"type":"object","properties":{"s":{"type":"string","maxLength":3}}},
               "list":{"type":"array","items":{"type":"boolean"}}},
               "required":["key"],"additionalProperties":false}""",
        )

    @Test
    fun typeMismatch() {
        val msg = Schema.check(obj, JSONObject().put("key", "ok"))
        assertTrue(msg, msg!!.contains("params.key"))
    }

    @Test
    fun missingRequired() {
        assertTrue(Schema.check(obj, JSONObject())!!.contains("key"))
    }

    @Test
    fun enumRejects() {
        assertTrue(Schema.check(obj, JSONObject().put("key", 1).put("mode", "c")) != null)
    }

    @Test
    fun extraPropertyRejected() {
        assertTrue(Schema.check(obj, JSONObject().put("key", 1).put("zzz", 1))!!.contains("zzz"))
    }

    @Test
    fun minimumAndLength() {
        assertTrue(Schema.check(obj, JSONObject().put("key", -1)) != null)
        assertTrue(Schema.check(obj, JSONObject().put("key", 1).put("inner", JSONObject().put("s", "long"))) != null)
    }

    @Test
    fun nestedOk() {
        val v = JSONObject().put("key", 2).put("mode", "a").put("inner", JSONObject().put("s", "ab")).put("list", JSONArray().put(true))
        assertNull(Schema.check(obj, v))
    }

    @Test
    fun arrayItemsChecked() {
        assertTrue(Schema.check(obj, JSONObject().put("key", 1).put("list", JSONArray().put(1)))!!.contains("params.list[0]"))
    }

    @Test
    fun maxItems() {
        val s = JSONObject().put("type", "array").put("maxItems", 2)
        assertNull(Schema.check(s, JSONArray().put(1).put(2)))
        assertTrue(Schema.check(s, JSONArray().put(1).put(2).put(3)) != null)
    }

    @Test
    fun integerIsANumberButNotViceVersa() {
        assertNull(Schema.check(JSONObject().put("type", "number"), 3))
        assertTrue(Schema.check(JSONObject().put("type", "integer"), 3.5) != null)
    }
}
