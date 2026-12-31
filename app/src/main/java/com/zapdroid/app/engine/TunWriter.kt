package com.zapdroid.app.engine

import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/** TUN'a geri yazılacak IPv4/IPv6 TCP/UDP yanıt paketlerini üretir. */
object TunWriter {

    private const val FLAG_FIN = 0x01
    private const val FLAG_SYN = 0x02
    private const val FLAG_RST = 0x04
    private const val FLAG_PSH = 0x08
    private const val FLAG_ACK = 0x10

    private val ipId = AtomicInteger(1)

    fun tcp(
        srcAddress: String,
        dstAddress: String,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
        flags: Int,
        window: Int = 65535,
        payload: ByteArray = ByteArray(0)
    ): ByteArray {
        val tcp = ByteBuffer.allocate(20 + payload.size).apply {
            putShort(srcPort.toShort())
            putShort(dstPort.toShort())
            putInt(seq.toInt())
            putInt(ack.toInt())
            put((5 shl 4).toByte())
            put(flags.toByte())
            putShort(window.toShort())
            putShort(0) // checksum yeri
            putShort(0)
            put(payload)
        }.array()
        val pseudoProtocol = 6
        val c = transportChecksum(tcp, srcAddress, dstAddress, pseudoProtocol)
        tcp[16] = (c ushr 8).toByte()
        tcp[17] = c.toByte()
        return ipPacket(srcAddress, dstAddress, pseudoProtocol, tcp)
    }

    fun udp(
        srcAddress: String,
        dstAddress: String,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udp = ByteBuffer.allocate(8 + payload.size).apply {
            putShort(srcPort.toShort())
            putShort(dstPort.toShort())
            putShort((8 + payload.size).toShort())
            putShort(0)
            put(payload)
        }.array()
        val c = transportChecksum(udp, srcAddress, dstAddress, 17)
        udp[6] = (c ushr 8).toByte()
        udp[7] = c.toByte()
        return ipPacket(srcAddress, dstAddress, 17, udp)
    }

    private fun ipPacket(src: String, dst: String, protocol: Int, payload: ByteArray): ByteArray {
        val srcBytes = InetAddress.getByName(src).address
        val dstBytes = InetAddress.getByName(dst).address
        return if (srcBytes.size == 4 && dstBytes.size == 4) {
            val total = 20 + payload.size
            val out = ByteBuffer.allocate(total).apply {
                put(0x45.toByte())
                put(0.toByte())
                putShort(total.toShort())
                putShort(ipId.getAndIncrement().toShort())
                putShort(0x4000.toShort()) // DF
                put(64.toByte())
                put(protocol.toByte())
                putShort(0)
                put(srcBytes)
                put(dstBytes)
                put(payload)
            }.array()
            val hc = IpPacket.checksum(out, 0, 20)
            out[10] = (hc ushr 8).toByte()
            out[11] = hc.toByte()
            out
        } else {
            val out = ByteBuffer.allocate(40 + payload.size).apply {
                putInt(0x60000000)
                putShort(payload.size.toShort())
                put(protocol.toByte())
                put(64.toByte())
                put(srcBytes)
                put(dstBytes)
                put(payload)
            }.array()
            out
        }
    }

    private fun transportChecksum(segment: ByteArray, src: String, dst: String, protocol: Int): Int {
        val version = if (InetAddress.getByName(src).address.size == 4) 4 else 6
        return IpPacket.transportChecksum(segment, src, dst, protocol, version).coerceAtLeast(0)
    }

    fun flagsToString(flags: Int): String = buildString {
        if (flags and FLAG_FIN != 0) append("FIN ")
        if (flags and FLAG_SYN != 0) append("SYN ")
        if (flags and FLAG_RST != 0) append("RST ")
        if (flags and FLAG_PSH != 0) append("PSH ")
        if (flags and FLAG_ACK != 0) append("ACK ")
    }.trim()
}
