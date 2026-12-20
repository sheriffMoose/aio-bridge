package com.mosherif.aiobridge.battery

import com.mosherif.aiobridge.battery.proto.DeviceReceiveRequestFromAPP
import com.mosherif.aiobridge.battery.proto.G2SettingPackage
import java.util.UUID

/** A device's battery as it answered. */
data class EvenLevel(val percent: Int, val charging: Boolean)

/**
 * The two read requests Battery Status sends to the Even devices, and their replies. Verified against the devices on
 * 2026-12-20 (spike branch `aio-bridge-ring-ble-spike`); see docs/superpowers/specs/2026-12-20-battery-ble-levels-design.md.
 */
object EvenWire {
    val G2_WRITE: UUID = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e5401")
    val G2_NOTIFY: UUID = UUID.fromString("00002760-08c2-11e1-9073-0e8ac72e5402")
    val RING_WRITE: UUID = UUID.fromString("bae80012-4f05-4503-8e65-3af1f7329d1f")
    val RING_NOTIFY: UUID = UUID.fromString("bae80013-4f05-4503-8e65-3af1f7329d1f")

    private const val SETTINGS_SID = 0x09

    /** `aa 21 seq len 01 01 09 20` + G2SettingPackage{DeviceReceiveRequest, magic, {APP_REQUIRE_BASIC_SETTING}} + crc. */
    fun g2Request(seq: Int, magic: Int): ByteArray {
        val pb = G2SettingPackage.newBuilder().setCommandId(2).setMagicRandom(magic)
            .setDeviceReceiveRequestFromApp(DeviceReceiveRequestFromAPP.newBuilder().setSettingInfoType(1)).build().toByteArray()
        val c = ccitt(pb)
        return byteArrayOf(0xAA.toByte(), 0x21, seq.toByte(), (pb.size + 2).toByte(), 1, 1, SETTINGS_SID.toByte(), 0x20) +
            pb + byteArrayOf(c.toByte(), (c shr 8).toByte())
    }

    /** The glasses' answer to [g2Request] with this [magic]; null for any other frame. */
    fun g2Reply(frame: ByteArray, magic: Int): EvenLevel? {
        if (frame.size < 11 || frame[0] != 0xAA.toByte() || frame[1] != 0x12.toByte() || frame[4].toInt() != 1 || frame[6].toInt() != SETTINGS_SID) return null
        val pb = frame.copyOfRange(8, frame.size - 2)
        if (ccitt(pb) != u16(frame, frame.size - 2)) return null
        val p = runCatching { G2SettingPackage.parseFrom(pb) }.getOrNull() ?: return null
        if (p.commandId != 2 || p.magicRandom != magic || !p.hasDeviceReceiveRequestFromApp()) return null
        val r = p.deviceReceiveRequestFromApp
        return r.battery.takeIf { it in 0..100 }?.let { EvenLevel(it, r.chargingStatus != 0) }
    }

    /** GET battery status (module 1, command 0, sub 1) with this [serial], in one fragment. */
    fun ringRequest(serial: Int): ByteArray = ringFrame(byteArrayOf(0x64, 1, 0x64, serial.toByte(), (serial shr 8).toByte(), 0, 0, 1, 12, 0, 0, 0))

    /** The ring's answer to [ringRequest] with this [serial]: payload `[percent, state (1 charging, 2 not, 3 full), …]`. */
    fun ringReply(frame: ByteArray, serial: Int): EvenLevel? {
        if (frame.size < 19 || frame[0].toInt() != 0) return null
        val m = frame.copyOfRange(5, frame.size)
        if (crc32(m) != (u16(frame, 1).toLong() or (u16(frame, 3).toLong() shl 16))) return null
        if (m[0] != 0x64.toByte() || m[1].toInt() != 1 || m[5].toInt() != 3 || m[6].toInt() != 0 || m[7].toInt() != 1) return null
        if (u16(m, 3) != serial || u16(m, 8) != m.size || modbus(m) != u16(m, 10)) return null
        val percent = m[12].toInt() and 0xFF
        return if (percent in 0..100) EvenLevel(percent, m[13].toInt() == 1) else null
    }

    /** Fills the model's CRC-16 and wraps it in a single fragment: `00` + CRC-32 LE + model. */
    internal fun ringFrame(model: ByteArray): ByteArray {
        val m = model.copyOf()
        val c = modbus(m)
        m[10] = c.toByte()
        m[11] = (c shr 8).toByte()
        val k = crc32(m)
        return byteArrayOf(0, k.toByte(), (k shr 8).toByte(), (k shr 16).toByte(), (k shr 24).toByte()) + m
    }

    private fun u16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    /** CRC-16/CCITT-FALSE: the glasses' frame check. */
    private fun ccitt(d: ByteArray): Int = d.fold(0xFFFF) { acc, b ->
        (0 until 8).fold(acc xor ((b.toInt() and 0xFF) shl 8)) { c, _ -> if (c and 0x8000 != 0) ((c shl 1) xor 0x1021) and 0xFFFF else (c shl 1) and 0xFFFF }
    }

    /** CRC-16/MODBUS over a ring model, its own CRC bytes (10, 11) counted as zero. */
    private fun modbus(m: ByteArray): Int = m.foldIndexed(0xFFFF) { i, acc, b ->
        (0 until 8).fold(acc xor (if (i == 10 || i == 11) 0 else b.toInt() and 0xFF)) { c, _ -> if (c and 1 != 0) (c ushr 1) xor 0xA001 else c ushr 1 }
    }

    /** CRC-32 with poly 0x1EDC6F41, init 0, MSB first: the ring's fragment check. */
    private fun crc32(d: ByteArray): Long = d.fold(0L) { acc, b ->
        (0 until 8).fold(acc xor ((b.toLong() and 0xFF) shl 24)) { k, _ -> if (k and 0x80000000L != 0L) ((k shl 1) xor 0x1EDC6F41L) and 0xFFFFFFFFL else (k shl 1) and 0xFFFFFFFFL }
    }
}
