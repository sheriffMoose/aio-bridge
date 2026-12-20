package com.mosherif.aiobridge.battery

import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvenBleTest {
    private var now = 0L
    private val both = EvenLevels(EvenLevel(85, false), EvenLevel(96, false))
    private val none = EvenLevels(null, null)

    @Test fun askWithNoDevicesReturnsNothing() = assertEquals(none, EvenBle({ none }, { now }).fresh())

    @Test fun freshAsksOncePerMinute() {
        val asks = AtomicInteger()
        val ble = EvenBle({ asks.incrementAndGet(); both }, { now })
        ble.fresh()
        now += 30_000
        assertEquals(both, ble.fresh())
        assertEquals(1, asks.get())
        now += 31_000
        ble.fresh()
        assertEquals(2, asks.get())
    }

    @Test fun timedOutAskServesRecentAnswer() {
        var answer = both
        val ble = EvenBle({ answer }, { now })
        ble.fresh()
        answer = none
        now += 5 * 60_000
        assertEquals(EvenLevel(85, false), ble.fresh().g2)
        now += 6 * 60_000
        assertEquals(none, ble.fresh())
    }

    @Test fun eachDeviceKeepsItsOwnAnswer() {
        var answer = both
        val ble = EvenBle({ answer }, { now })
        ble.fresh()
        answer = EvenLevels(EvenLevel(80, true), null)
        now += 61_000
        assertEquals(EvenLevels(EvenLevel(80, true), EvenLevel(96, false)), ble.fresh())
    }

    @Test fun concurrentAsksShareOne() {
        val asks = AtomicInteger()
        val ble = EvenBle({ asks.incrementAndGet(); Thread.sleep(200); both })
        val results = arrayOfNulls<EvenLevels>(2)
        val threads = (0..1).map { i -> Thread { results[i] = ble.fresh() }.apply { start() } }
        threads.forEach { it.join() }
        assertEquals(1, asks.get())
        assertEquals(listOf(both, both), results.toList())
    }

    @Test fun cachedNeverBlocks() {
        val ble = EvenBle({ Thread.sleep(1000); both })
        val t = System.nanoTime()
        assertEquals(none, ble.cached())
        assertTrue((System.nanoTime() - t) / 1_000_000 < 50)
    }

    @Test fun onChangeOnlyWhenDifferent() {
        val changes = AtomicInteger()
        var answer = both
        val ble = EvenBle({ answer }, { now }).apply { onChange = { changes.incrementAndGet() } }
        ble.fresh()
        now += 61_000
        ble.fresh()
        assertEquals(1, changes.get())
        answer = EvenLevels(EvenLevel(84, false), EvenLevel(96, false))
        now += 61_000
        ble.fresh()
        assertEquals(2, changes.get())
    }

    @Test fun askWithoutPermissionReturnsNothing() = assertEquals(none, EvenBle({ throw SecurityException("no Nearby devices") }, { now }).fresh())

    @Test fun disconnectedDeviceForgetsItsLevel() {
        var answer = both
        val ble = EvenBle({ answer }, { now })
        ble.fresh()
        answer = EvenLevels(null, null, g2Connected = false) // glasses in the case; the ring timed out
        now += 61_000
        assertEquals(EvenLevels(null, EvenLevel(96, false)), ble.fresh())
    }

}
