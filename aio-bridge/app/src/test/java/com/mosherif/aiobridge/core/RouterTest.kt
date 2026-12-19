package com.mosherif.aiobridge.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RouterTest {
    @Test
    fun health() {
        val r = Router(emptyList(), "0.1.0").route("GET", "/health")
        assertEquals(200, r.status)
        assertEquals("""{"ok":true,"version":"0.1.0","modules":[]}""", r.json)
    }

    @Test
    fun dispatchesByPrefix() {
        val m =
            object : BridgeModule {
                override val name = "tv"

                override fun handle(method: String, path: String) =
                    if (path == "/status") BridgeResponse(200, "{}") else null
            }
        assertEquals(200, Router(listOf(m), "x").route("GET", "/tv/status").status)
        assertEquals(404, Router(listOf(m), "x").route("GET", "/tv/nope").status)
        assertEquals(404, Router(listOf(m), "x").route("GET", "/media/x").status)
    }

    @Test
    fun healthListsModules() {
        val m =
            object : BridgeModule {
                override val name = "tv"

                override fun handle(method: String, path: String): BridgeResponse? = null
            }
        assertEquals("""{"ok":true,"version":"x","modules":["tv"]}""", Router(listOf(m), "x").route("GET", "/health").json)
    }

    @Test
    fun prefixMustBeWholeSegment() {
        val m =
            object : BridgeModule {
                override val name = "tv"

                override fun handle(method: String, path: String) = BridgeResponse(200)
            }
        assertEquals(404, Router(listOf(m), "x").route("GET", "/tvx/status").status)
    }
}
