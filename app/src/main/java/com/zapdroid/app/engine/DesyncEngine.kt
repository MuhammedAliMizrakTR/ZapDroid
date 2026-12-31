package com.zapdroid.app.engine

import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.SockaddrInet4
import android.system.SockaddrInet6
import com.zapdroid.app.data.DesyncStrategy
import com.zapdroid.app.data.HostCatalog
import com.zapdroid.app.data.ZapSettings
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer

data class DesyncPlan(
    val chunks: List<ByteArray>,
    val delayBetweenChunksMs: Long,
    val disorder: Boolean,
    val fakeTtl: Int,
    val fakeCount: Int,
    val strategyId: String
)

/**
 * Zapret 1 / Zapret 2 desync karar motoru.
 * Gerçek paketler korunmuş TCP soketinden, düşük TTL'li sahte paketler ise
 * VpnService.protect() + IP_TTL soket seçeneği ile root olmadan gönderilir.
 */
class DesyncEngine(
    private val vpn: VpnService,
    private val settingsProvider: () -> ZapSettings,
    private val echDiscovery: TlsTricks.EchDiscovery
) {
    private val settings: ZapSettings get() = settingsProvider()

    fun chooseStrategy(host: String?): DesyncStrategy {
        val candidates = com.zapdroid.app.data.Strategies.forEngine(settings.engine)
        val effective = candidates.firstOrNull { it.id == settings.strategyId } ?: candidates.first()
        if (host == null || effective.hostFilter.isEmpty()) return effective
        val base = HostCatalog.registrableDomain(host)
        val matches = effective.hostFilter.any { base == it || base.endsWith(".$it") }
        return if (matches) effective else candidates.firstOrNull { it.hostFilter.isEmpty() } ?: effective
    }

    fun plan(packet: IpPacket, payload: ByteArray): DesyncPlan {
        val info = TlsInspector.detectTlsClientHello(payload)
        val http = if (info == null) TlsInspector.detectHttpHost(payload) else null
        val host = info?.sni ?: http?.host
        val strategy = chooseStrategy(host)

        var working = payload
        if (info != null && settings.tlsTricks && strategy.tlsPadding > 0) {
            val echConfig = if (settings.echEnabled && settings.echGrease && host != null)
                echDiscovery.resolveEchConfig(host)
            else null
            working = TlsTricks.transformClientHello(payload, settings, echConfig)
        }

        val splitAt = resolveSplit(strategy, working, info, http)
        val chunks = mutableListOf<ByteArray>()
        if (strategy.tlsRecordFragment > 0 && working.size > 5 && working[0].toInt() == 0x16) {
            chunks.addAll(TlsTricks.fragmentTlsRecords(working, strategy.tlsRecordFragment))
        } else if (splitAt in 1 until working.size) {
            chunks.add(working.copyOfRange(0, splitAt))
            chunks.add(working.copyOfRange(splitAt, working.size))
        } else {
            chunks.add(working)
        }

        return DesyncPlan(
            chunks = chunks,
            delayBetweenChunksMs = if (chunks.size > 1) 8L else 0L,
            disorder = strategy.disorder,
            fakeTtl = strategy.fakeTtl,
            fakeCount = strategy.fakeCount,
            strategyId = strategy.id
        )
    }

    /** Düşük TTL'li sahte TCP/QUIC paketlerini gerçek hedefe gönderir (DPI yanıltma). */
    fun sendFakePackets(packet: IpPacket, originalPayload: ByteArray, strategy: DesyncStrategy) {
        if (strategy.fakeCount <= 0 || originalPayload.size < 16) return
        val fakePayload = when {
            strategy.fakePayload.startsWith("fake:quic_initial") || strategy.quicFake &&
                TlsInspector.isQuicInitial(originalPayload) -> originalPayload
            TlsInspector.detectTlsClientHello(originalPayload) != null ||
                TlsInspector.detectHttpHost(originalPayload) != null -> originalPayload
            else -> syntheticTlsClientHello(packet.dstAddress)
        }
        repeat(strategy.fakeCount) {
            runCatching {
                val family = if (packet.version == 6) OsConstants.AF_INET6 else OsConstants.AF_INET
                val type = if (packet.isUdp) OsConstants.SOCK_DGRAM else OsConstants.SOCK_STREAM
                val protocol = if (packet.isUdp) OsConstants.IPPROTO_UDP else OsConstants.IPPROTO_TCP
                // Os.socket returns an owned FileDescriptor on Android. The
                // service excludes its own UID from the TUN routes, so these
                // fake packets cannot recursively re-enter the tunnel.
                val fd = Os.socket(family, type, protocol)
                try {
                    if (packet.version == 6) {
                        Os.setsockoptInt(fd, OsConstants.IPPROTO_IPV6, OsConstants.IPV6_UNICAST_HOPS, strategy.fakeTtl)
                        Os.connect(fd, SockaddrInet6(packet.dstPort, 0, InetAddress.getByName(packet.dstAddress).address, 0))
                    } else {
                        Os.setsockoptInt(fd, OsConstants.IPPROTO_IP, OsConstants.IP_TTL, strategy.fakeTtl)
                        Os.connect(fd, SockaddrInet4(packet.dstPort, InetAddress.getByName(packet.dstAddress).address))
                    }
                    Os.write(fd, ByteBuffer.wrap(fakePayload))
                } finally {
                    Os.close(fd)
                }
            }
        }
    }

    private fun resolveSplit(
        strategy: DesyncStrategy,
        payload: ByteArray,
        tls: TlsClientHelloInfo?,
        http: HttpHostInfo?
    ): Int {
        val marker = strategy.splitMarkers.firstOrNull() ?: return payload.size / 2
        val delta = marker.substringAfter('+').toIntOrNull() ?: 0
        val base = when {
            marker.startsWith("sni") && tls != null && tls.sniHostOffsetInPayload >= 0 ->
                tls.sniHostOffsetInPayload + delta
            marker.startsWith("host") && http != null -> http.hostOffsetInPayload + delta
            marker.startsWith("endhost") && http != null -> http.hostOffsetInPayload + http.host.length
            marker.contains("sld") && tls != null && tls.sniHostOffsetInPayload >= 0 ->
                tls.sniHostOffsetInPayload + (tls.sni?.indexOf('.') ?: 0) + delta
            tls != null && tls.sniHostOffsetInPayload >= 0 -> tls.sniHostOffsetInPayload + delta
            http != null -> http.hostOffsetInPayload + delta
            else -> payload.size / 2
        }
        return base.coerceIn(1, payload.size - 1)
    }

    /** SNI veya Host bilgisi yoksa kullanılan minimal sentetik TLS ClientHello. */
    private fun syntheticTlsClientHello(host: String): ByteArray {
        val sniBytes = host.toByteArray(Charsets.US_ASCII)
        val sniExt = ByteBuffer.allocate(5 + sniBytes.size).apply {
            putShort((3 + sniBytes.size).toShort())
            put(0)
            putShort(sniBytes.size.toShort())
            put(sniBytes)
        }.array()
        val extList = ByteBuffer.allocate(2 + 4 + sniExt.size + 4 + 2).apply {
            putShort((4 + sniExt.size + 6).toShort())
            putShort(0x0000)
            putShort(sniExt.size.toShort())
            put(sniExt)
            putShort(0x0015)
            putShort(2)
            putShort(0)
        }.array()
        val body = ByteBuffer.allocate(2 + 32 + 1 + 2 + 2 + 1 + 1 + extList.size).apply {
            putShort(0x0303)
            put(ByteArray(32))
            put(0)
            putShort(2)
            putShort(0x1301)
            put(1)
            put(0)
            put(extList)
        }.array()
        val record = ByteBuffer.allocate(5 + 4 + body.size).apply {
            put(0x16)
            putShort(0x0301)
            putShort((4 + body.size).toShort())
            put(1)
            put((body.size ushr 16).toByte())
            put((body.size ushr 8).toByte())
            put(body.size.toByte())
            put(body)
        }.array()
        return record
    }
}

/** ParcelFileDescriptor yardımcıları (TUN FD yaşam döngüsü için). */
object FdUtils {
    fun dup(fd: ParcelFileDescriptor): ParcelFileDescriptor = ParcelFileDescriptor.dup(fd.fileDescriptor)
    fun closeQuietly(fd: ParcelFileDescriptor?) = runCatching { fd?.close() }
    fun socketAddress(host: String, port: Int): InetSocketAddress = InetSocketAddress.createUnresolved(host, port)
}
