package com.digitalpostcard

import com.digitalpostcard.ble.BleProtocol
import com.digitalpostcard.config.DeviceConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BleProtocolTest {

    @Test
    fun buildStartPacketEncodesCommandSlotLengthAndCrc32LittleEndian() {
        val payload = ByteArray(153_600) { (it % 251).toByte() }
        val crc = BleProtocol.computeCrc32(payload)
        val packet = BleProtocol.buildStartPacket(
            slot = DeviceConfig.BLE_SLOT_IMAGE,
            payloadLength = payload.size,
            crc32 = crc
        )

        assertEquals(10, packet.size)
        assertEquals(BleProtocol.CMD_START, packet[0])
        assertEquals(DeviceConfig.BLE_SLOT_IMAGE, packet[1])

        val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(2)
        assertEquals(153_600, buf.int)
        assertEquals(crc.toInt(), buf.int)
    }

    @Test
    fun chunkPayloadSplitsAndReassemblesExactly() {
        val payload = ByteArray(1000) { it.toByte() }
        val chunks = BleProtocol.chunkPayload(payload, 240)
        assertEquals(5, chunks.size)
        assertEquals(240, chunks[0].size)
        assertEquals(40, chunks.last().size)
        assertEquals(payload.size, chunks.sumOf { it.size })
    }
}
