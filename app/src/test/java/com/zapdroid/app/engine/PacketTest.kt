package com.zapdroid.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketTest {
    @Test
    fun `IPv4 TCP packet survives parse and payload rebuild`() {
        val original = TunWriter.tcp(
            srcAddress = "93.184.216.34",
            dstAddress = "10.0.0.2",
            srcPort = 443,
            dstPort = 45678,
            seq = 100,
            ack = 200,
            flags = 0x18,
            payload = byteArrayOf(1, 2, 3, 4)
        )
        val packet = IpPacket.parse(original)
        assertNotNull(packet)
        packet!!
        assertEquals(443, packet.dstPort.let { packet.srcPort })
        assertEquals(45678, packet.dstPort)
        assertEquals(4, packet.payloadLength)
        val rebuilt = packet.rebuildWithPayload(byteArrayOf(9, 8, 7))
        val parsed = IpPacket.parse(rebuilt)
        assertNotNull(parsed)
        assertEquals(3, parsed!!.payloadLength)
        assertEquals(9, parsed.payload()[0].toInt())
    }

    @Test
    fun `IPv6 UDP packet is parsed`() {
        val original = TunWriter.udp(
            srcAddress = "2606:4700:4700::1111",
            dstAddress = "fd00::2",
            srcPort = 53,
            dstPort = 5353,
            payload = byteArrayOf(1, 2, 3)
        )
        val packet = IpPacket.parse(original)
        assertNotNull(packet)
        assertEquals(6, packet!!.version)
        assertTrue(packet.isUdp)
        assertEquals(53, packet.srcPort)
    }
}
