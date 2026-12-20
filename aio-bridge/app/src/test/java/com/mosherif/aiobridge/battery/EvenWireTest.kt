package com.mosherif.aiobridge.battery

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EvenWireTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** A ring battery reply with our serial and the given state byte. */
    private fun ringReplyWithState(state: Int) =
        EvenWire.ringFrame(byteArrayOf(0x64, 1, 0x64, 0x5E, 0x7A, 3, 0, 1, 19, 0, 0, 0, 0x60, state.toByte(), 1, 0, 0, 0, 0))

    @Test fun g2RequestMatchesSpike() =
        assertArrayEquals(hex("aa21c70a0101092008021077220208011f02"), EvenWire.g2Request(seq = 0xC7, magic = 0x77))

    @Test fun g2ReplyFromSpike() = assertEquals(EvenLevel(85, false), EvenWire.g2Reply(hex(G2_REPLY), magic = 0x77))

    @Test fun g2ReplyWithOtherMagicIsIgnored() = assertNull(EvenWire.g2Reply(hex(G2_REPLY), magic = 0x78))

    @Test fun g2ReplyWithBadCrcIsIgnored() = assertNull(EvenWire.g2Reply(hex(G2_REPLY.dropLast(2) + "00"), magic = 0x77))

    @Test fun ringRequestMatchesSpike() =
        assertArrayEquals(hex("00f6efb6786401645e7a0000010c005a72"), EvenWire.ringRequest(serial = 0x7A5E))

    @Test fun ringReplyFromSpike() = assertEquals(EvenLevel(96, false), EvenWire.ringReply(hex(RING_REPLY), serial = 0x7A5E))

    @Test fun ringChargingStates() {
        // state byte: 1 charging, 2 not, 3 full
        assertEquals(true, EvenWire.ringReply(ringReplyWithState(1), 0x7A5E)?.charging)
        assertEquals(false, EvenWire.ringReply(ringReplyWithState(3), 0x7A5E)?.charging)
    }

    @Test fun ringFrameWithOtherSerialIsIgnored() = assertNull(EvenWire.ringReply(hex(RING_REPLY), serial = 0x7A5F))

    @Test fun ringStatusPingIsIgnored() =
        assertNull(EvenWire.ringReply(hex("0038cbb20964036452000209001200e87f7073276b0000"), 0x7A5E))

    companion object {
        const val G2_REPLY = "aa12732f010109000802107722270801100f180c20022a08322e352e302e31343208322e352e302e31343801500158016055900101bc88"
        const val RING_REPLY = "006b87e9d26401645e7a0300011300cb2460020100000000"
    }
}
