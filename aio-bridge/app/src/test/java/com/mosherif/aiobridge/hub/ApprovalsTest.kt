package com.mosherif.aiobridge.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class ApprovalsTest {
    private val kv = MemoryKeyValue()
    private val approvals = Approvals(kv)

    @Test
    fun newIsPending() {
        assertEquals(Approvals.State.PENDING, approvals.state("com.a", "cert1"))
    }

    @Test
    fun enabledSticks() {
        approvals.set("com.a", "cert1", true)
        assertEquals(Approvals.State.ENABLED, approvals.state("com.a", "cert1"))
        approvals.set("com.a", "cert1", false)
        assertEquals(Approvals.State.DISABLED, approvals.state("com.a", "cert1"))
    }

    @Test
    fun builtinsStartOnAndCanBeSwitchedOff() {
        assertEquals(true, approvals.builtinOn("tv"))
        approvals.setBuiltin("tv", false)
        assertEquals(false, approvals.builtinOn("tv"))
        assertEquals(false, Approvals(kv).builtinOn("tv")) // remembered
    }

    @Test
    fun newCertIsPendingAgain() {
        approvals.set("com.a", "cert1", true)
        assertEquals(Approvals.State.PENDING, approvals.state("com.a", "cert2"))
    }
}

class ManifestCheckTest {
    private fun m(id: String, protocol: String = "aio/1") =
        org.json.JSONObject().put("x-aio-id", id).put("x-aio-protocol", protocol).put("methods", org.json.JSONArray())

    @Test
    fun acceptsGoodId() {
        assertEquals(null, ModuleRegistry.problem(m("battery"), emptySet()))
    }

    @Test
    fun rejectsBadReservedOrDuplicate() {
        assertEquals(true, ModuleRegistry.problem(m("Battery"), emptySet()) != null)
        assertEquals(true, ModuleRegistry.problem(m("hub"), emptySet()) != null)
        assertEquals(true, ModuleRegistry.problem(m("tv"), emptySet()) != null)
        assertEquals(true, ModuleRegistry.problem(m("battery"), setOf("battery")) != null)
        assertEquals(true, ModuleRegistry.problem(m("battery", "aio/2"), emptySet()) != null)
    }

class ManifestChangeTest {
    @Test
    fun updatedManifestIsStale() {
        val a = org.json.JSONObject().put("x-aio-id", "battery").put("info", org.json.JSONObject().put("version", "1.0.0"))
        val b = org.json.JSONObject(a.toString())
        assertEquals(false, ModuleRegistry.stale(a, b))
        b.getJSONObject("info").put("version", "1.1.0")
        assertEquals(true, ModuleRegistry.stale(a, b))
        assertEquals(true, ModuleRegistry.stale(null, b))
    }
}
}
