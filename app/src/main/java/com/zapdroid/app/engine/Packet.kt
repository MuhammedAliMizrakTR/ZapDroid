package com.zapdroid.app.engine

import java.net.InetAddress
import java.nio.ByteBuffer

/** IPv4/IPv6 + TCP/UDP paket çözümleyici ve yeniden oluşturucu (TUN ham paketleri). */
data class IpPacket(
    val raw: ByteArray,
    val version: Int,
    val protocol: Int,
    val ttl: Int,
    val srcAddress: String,
    val dstAddress: String,
    val srcPort: Int,
    val dstPort: Int,
    val ipHeaderLength: Int,
    val transportHeaderLength: Int,
    val tcpFlags: Int = 0,
    val tcpSeq: Long = 0,
    val tcpAck: Long = 0
) {
    val transportOffset: Int get() = ipHeaderLength
    val payloadOffset: Int get() = ipHeaderLength + transportHeaderLength
    val payloadLength: Int get() = (raw.size - payloadOffset).coerceAtLeast(0)
    val isTcp: Boolean get() = protocol == 6
    val isUdp: Boolean get() = protocol == 17
    val isTls: Boolean get() = dstPort == 443 || srcPort == 443
    val isDns: Boolean get() = dstPort == 53 || srcPort == 53

    fun payload(): ByteArray = raw.copyOfRange(payloadOffset, raw.size)

    /** Aynı IP/TCP (veya UDP) başlıklarını yeni taşıma yüküyle yeniden üretir. */
    fun rebuildWithPayload(newPayload: ByteArray): ByteArray {
        val tcpOptions = if (isTcp) raw.copyOfRange(
            transportOffset + 20,
            payloadOffset
        ) else ByteArray(0)
        val newTransportHeaderLength = if (isTcp) 20 + tcpOptions.size else 8
        val newIpTotal = ipHeaderLength + newTransportHeaderLength + newPayload.size

        if (version == 4 && newIpTotal > 65535) return raw

        val out = ByteArray(newIpTotal)
        System.arraycopy(raw, 0, out, 0, ipHeaderLength)
        System.arraycopy(raw, transportOffset, out, ipHeaderLength, newTransportHeaderLength)
        System.arraycopy(newPayload, 0, out, ipHeaderLength + newTransportHeaderLength, newPayload.size)

        // IP toplam uzunluk ve başlık checksum
        if (version == 4) {
            out[2] = (newIpTotal ushr 8).toByte()
            out[3] = newIpTotal.toByte()
            out[10] = 0
            out[11] = 0
            val sum = checksum(out, 0, ipHeaderLength)
            out[10] = (sum ushr 8).toByte()
            out[11] = sum.toByte()
        } else {
            val payloadLen = newIpTotal - 40
            out[4] = (payloadLen ushr 8).toByte()
            out[5] = payloadLen.toByte()
        }

        // Taşıma uzunluk ve checksum (IPv4'te zorunlu, IPv6'da zorunlu)
        val tOff = ipHeaderLength
        if (isTcp) {
            out[tOff + 12] = ((newTransportHeaderLength / 4) shl 4).toByte()
            writeChecksum(out, tOff, tOff + newTransportHeaderLength + newPayload.size, version, protocol, srcAddress, dstAddress, 16)
        } else if (isUdp) {
            out[tOff + 4] = (newTransportHeaderLength + newPayload.size ushr 8).toByte()
            out[tOff + 5] = (newTransportHeaderLength + newPayload.size).toByte()
            out[tOff + 6] = 0
            out[tOff + 7] = 0
            writeChecksum(out, tOff, tOff + newTransportHeaderLength + newPayload.size, version, protocol, srcAddress, dstAddress, 6)
        }
        return out
    }

    /** Düşük TTL'li sahte paket için IP başlığındaki TTL/Hop Limit alanını değiştirir. */
    fun withTtl(newTtl: Int): ByteArray {
        val out = raw.copyOf()
        if (version == 4) {
            out[8] = newTtl.toByte()
            out[10] = 0
            out[11] = 0
            val sum = checksum(out, 0, ipHeaderLength)
            out[10] = (sum ushr 8).toByte()
            out[11] = sum.toByte()
        } else {
            out[7] = newTtl.toByte()
        }
        return out
    }

    companion object {
        fun parse(raw: ByteArray): IpPacket? {
            if (raw.size < 20) return null
            val version = raw[0].toInt() ushr 4
            return when (version) {
                4 -> parseIpv4(raw)
                6 -> parseIpv6(raw)
                else -> null
            }
        }

        private fun parseIpv4(raw: ByteArray): IpPacket? {
            if (raw.size < 20) return null
            val ihl = (raw[0].toInt() and 0x0F) * 4
            if (ihl < 20 || ihl > raw.size) return null
            val total = ((raw[2].toInt() and 0xFF) shl 8) or (raw[3].toInt() and 0xFF)
            if (total < ihl || total > raw.size) return null
            val protocol = raw[9].toInt() and 0xFF
            val ttl = raw[8].toInt() and 0xFF
            val src = InetAddress.getByAddress(raw.copyOfRange(12, 16)).hostAddress
            val dst = InetAddress.getByAddress(raw.copyOfRange(16, 20)).hostAddress
            return parseTransport(raw, ihl, total, protocol, ttl, src, dst, 4)
        }

        private fun parseIpv6(raw: ByteArray): IpPacket? {
            if (raw.size < 40) return null
            var offset = 40
            var next = raw[6].toInt() and 0xFF
            val hopLimit = raw[7].toInt() and 0xFF
            // Uzatma başlıklarını atla
            while (next in listOf(0, 43, 44, 60, 51, 135) && offset + 8 <= raw.size) {
                val length = (raw[offset + 1].toInt() and 0xFF) + 1
                next = raw[offset].toInt() and 0xFF
                offset += length * 8
            }
            if (offset >= raw.size) return null
            val src = InetAddress.getByAddress(raw.copyOfRange(8, 24)).hostAddress
            val dst = InetAddress.getByAddress(raw.copyOfRange(24, 40)).hostAddress
            return parseTransport(raw, offset, raw.size, next, hopLimit, src, dst, 6)
        }

        private fun parseTransport(
            raw: ByteArray,
            transportOffset: Int,
            totalLength: Int,
            protocol: Int,
            ttl: Int,
            src: String,
            dst: String,
            version: Int
        ): IpPacket? {
            val srcPort: Int
            val dstPort: Int
            val transportHeaderLength: Int
            var flags = 0
            var seq = 0L
            var ack = 0L
            when (protocol) {
                6 -> {
                    if (transportOffset + 20 > totalLength) return null
                    srcPort = u16(raw, transportOffset)
                    dstPort = u16(raw, transportOffset + 2)
                    transportHeaderLength = (raw[transportOffset + 12].toInt() ushr 4) * 4
                    if (transportHeaderLength < 20 || transportOffset + transportHeaderLength > totalLength) return null
                    flags = raw[transportOffset + 13].toInt() and 0xFF
                    seq = u32(raw, transportOffset + 4)
                    ack = u32(raw, transportOffset + 8)
                }
                17 -> {
                    if (transportOffset + 8 > totalLength) return null
                    srcPort = u16(raw, transportOffset)
                    dstPort = u16(raw, transportOffset + 2)
                    transportHeaderLength = 8
                }
                else -> return null
            }
            return IpPacket(
                raw = raw.copyOfRange(0, totalLength),
                version = version,
                protocol = protocol,
                ttl = ttl,
                srcAddress = src,
                dstAddress = dst,
                srcPort = srcPort,
                dstPort = dstPort,
                ipHeaderLength = transportOffset,
                transportHeaderLength = transportHeaderLength,
                tcpFlags = flags,
                tcpSeq = seq,
                tcpAck = ack
            )
        }

        fun u16(b: ByteArray, o: Int): Int = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

        fun u24(b: ByteArray, o: Int): Int =
            ((b[o].toInt() and 0xFF) shl 16) or ((b[o + 1].toInt() and 0xFF) shl 8) or (b[o + 2].toInt() and 0xFF)

        fun u32(b: ByteArray, o: Int): Long =
            ((u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()) and 0xFFFFFFFFL

        fun checksum(data: ByteArray, start: Int, end: Int): Int {
            var sum = 0
            var i = start
            while (i + 1 < end) {
                sum += u16(data, i)
                i += 2
            }
            if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
            while (sum ushr 16 != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
            return sum.inv() and 0xFFFF
        }

        private fun writeChecksum(
            out: ByteArray,
            tOff: Int,
            end: Int,
            version: Int,
            protocol: Int,
            src: String,
            dst: String,
            checksumOffsetInTransport: Int
        ) {
            val segment = out.copyOfRange(tOff, end)
            segment[checksumOffsetInTransport] = 0
            segment[checksumOffsetInTransport + 1] = 0
            val c = transportChecksum(segment, src, dst, protocol, version)
            out[tOff + checksumOffsetInTransport] = (c ushr 8).toByte()
            out[tOff + checksumOffsetInTransport + 1] = c.toByte()
        }

        fun transportChecksum(segment: ByteArray, src: String, dst: String, protocol: Int, version: Int): Int {
            val source = InetAddress.getByName(src).address
            val destination = InetAddress.getByName(dst).address
            val pseudo = if (version == 4) {
                ByteBuffer.allocate(12).apply {
                    put(source)
                    put(destination)
                    put(0.toByte())
                    put(protocol.toByte())
                    putShort(segment.size.toShort())
                }.array()
            } else {
                ByteBuffer.allocate(40).apply {
                    put(source)
                    put(destination)
                    putInt(segment.size)
                    put(byteArrayOf(0, 0, 0, protocol.toByte()))
                }.array()
            }
            val buffer = ByteBuffer.allocate(pseudo.size + segment.size)
            buffer.put(pseudo)
            buffer.put(segment)
            return checksum(buffer.array(), 0, buffer.array().size)
        }
    }
}
