package com.zapdroid.app.engine

import java.nio.ByteBuffer

data class TlsClientHelloInfo(
    val sni: String?,
    val alpn: List<String>,
    val echExtensionPresent: Boolean,
    /** SNI uzantısının payload içindeki bayt ofseti (split işlemleri için). */
    val sniOffsetInPayload: Int,
    val sniHostOffsetInPayload: Int,
    val clientHelloLength: Int,
    val hasPadding: Boolean
)

data class HttpHostInfo(val host: String, val hostOffsetInPayload: Int)

/** TLS ClientHello, HTTP Host ve QUIC Initial tespiti (zapret tpws gösterimleri için). */
object TlsInspector {

    private const val EXT_SERVER_NAME = 0x0000
    private const val EXT_ALPN = 0x0010
    private const val EXT_ECH = 0x0033
    private const val EXT_PADDING = 0x0015

    fun detectTlsClientHello(payload: ByteArray): TlsClientHelloInfo? {
        if (payload.size < 5) return null
        if (payload[0].toInt() != 0x16) return null // TLS Handshake record
        val recordMajor = payload[1].toInt() and 0xFF
        val recordMinor = payload[2].toInt() and 0xFF
        if (recordMajor != 0x03 || recordMinor !in 0x00..0x04) return null
        val recordLength = IpPacket.u16(payload, 3)
        if (recordLength > payload.size - 5 || recordLength < 4) return null
        if (payload[5].toInt() != 0x01) return null // ClientHello
        val helloLen = IpPacket.u24(payload, 6)
        if (helloLen + 4 > recordLength) return null

        var p = 9 // record(5) + handshake type(1) + length(3)
        if (p + 34 > payload.size) return null
        p += 2 // client version
        p += 32 // random
        val sessionIdLen = payload[p].toInt() and 0xFF
        p += 1 + sessionIdLen
        if (p + 2 > payload.size) return null
        val cipherLen = IpPacket.u16(payload, p)
        p += 2 + cipherLen
        if (p + 1 > payload.size) return null
        val compressionLen = payload[p].toInt() and 0xFF
        p += 1 + compressionLen
        if (p + 2 > payload.size) return null
        val extensionsLen = IpPacket.u16(payload, p)
        p += 2
        val extEnd = (p + extensionsLen).coerceAtMost(payload.size)

        var sni: String? = null
        var sniOffset = -1
        var sniHostOffset = -1
        var alpn = emptyList<String>()
        var ech = false
        var padding = false

        while (p + 4 <= extEnd) {
            val extType = IpPacket.u16(payload, p)
            val extLen = IpPacket.u16(payload, p + 2)
            val dataStart = p + 4
            val dataEnd = (dataStart + extLen).coerceAtMost(extEnd)
            when (extType) {
                EXT_SERVER_NAME -> {
                    sniOffset = dataStart
                    if (dataStart + 5 <= dataEnd) {
                        val listLen = IpPacket.u16(payload, dataStart)
                        var q = dataStart + 2
                        val listEnd = (q + listLen).coerceAtMost(dataEnd)
                        while (q + 3 <= listEnd) {
                            val nameType = payload[q].toInt() and 0xFF
                            val nameLen = IpPacket.u16(payload, q + 1)
                            if (nameType == 0 && q + 3 + nameLen <= listEnd) {
                                sni = String(payload, q + 3, nameLen, Charsets.US_ASCII)
                                sniHostOffset = q + 3
                                break
                            }
                            q += 3 + nameLen
                        }
                    }
                }
                EXT_ALPN -> {
                    if (dataStart + 3 <= dataEnd) {
                        val listLen = IpPacket.u16(payload, dataStart)
                        var q = dataStart + 2
                        val listEnd = (q + listLen).coerceAtMost(dataEnd)
                        val out = mutableListOf<String>()
                        while (q + 1 <= listEnd) {
                            val l = payload[q].toInt() and 0xFF
                            if (q + 1 + l > listEnd) break
                            out += String(payload, q + 1, l, Charsets.US_ASCII)
                            q += 1 + l
                        }
                        alpn = out
                    }
                }
                EXT_ECH -> ech = true
                EXT_PADDING -> padding = true
            }
            p = dataEnd
        }
        return TlsClientHelloInfo(
            sni = sni,
            alpn = alpn,
            echExtensionPresent = ech,
            sniOffsetInPayload = sniOffset,
            sniHostOffsetInPayload = sniHostOffset,
            clientHelloLength = helloLen + 4,
            hasPadding = padding
        )
    }

    fun detectHttpHost(payload: ByteArray): HttpHostInfo? {
        if (payload.isEmpty() || payload[0].toInt() !in 0x40..0x5A) return null
        val headSize = payload.size.coerceAtMost(4096)
        val head = String(payload, 0, headSize, Charsets.ISO_8859_1)
        val header = Regex("(?im)^host[\\t ]*:[\\t ]*([^\\r\\n]+)").find(head) ?: return null
        val hostGroup = header.groups[1] ?: return null
        val rawHost = hostGroup.value
        val host = rawHost.trim().substringBefore(':').lowercase()
        if (!host.contains('.')) return null
        val leadingWhitespace = rawHost.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        return HttpHostInfo(host, hostGroup.range.first + leadingWhitespace)
    }

    /** QUIC Initial (long header, type 0x00 / 0x01) tespiti. */
    fun isQuicInitial(payload: ByteArray): Boolean =
        payload.size >= 7 && (payload[0].toInt() and 0x80) != 0 && (payload[0].toInt() and 0x30) == 0x00
}
