package com.zapdroid.app.engine

import android.net.VpnService
import com.zapdroid.app.data.ZapSettings
import com.zapdroid.app.network.Socks5Client
import com.zapdroid.app.network.UpstreamRoute
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** UDP/QUIC relay with direct, local-DNS and SOCKS5 UDP-associate routes. */
class UdpRelayManager(
    private val vpn: VpnService,
    private val tunWrite: (ByteArray) -> Unit,
    private val desync: DesyncEngine,
    private val settingsProvider: () -> ZapSettings,
    private val routeProvider: (Int) -> UpstreamRoute = { UpstreamRoute.Direct },
    private val log: (String) -> Unit = {}
) {
    private val sessions = ConcurrentHashMap<ConnKey, UdpSession>()

    fun onPacket(packet: IpPacket) {
        if (!packet.isUdp) return
        val key = ConnKey(packet.srcAddress, packet.srcPort, packet.dstAddress, packet.dstPort)
        val session = sessions.getOrPut(key) {
            UdpSession(key, tunWrite, desync, settingsProvider, vpn, routeProvider, log).also { it.open() }
        }
        val payload = packet.payload()
        session.send(payload)
        if (settingsProvider().quicDesync && routeProvider(key.dstPort) is UpstreamRoute.Direct) {
            val strategy = desync.chooseStrategy(TlsInspector.detectTlsClientHello(payload)?.sni)
            if (strategy.quicFake || TlsInspector.isQuicInitial(payload)) {
                desync.sendFakePackets(packet, payload, strategy)
            }
        }
    }

    fun closeAll() {
        sessions.values.forEach { it.close() }
        sessions.clear()
    }

    private class UdpSession(
        private val key: ConnKey,
        private val tunWrite: (ByteArray) -> Unit,
        private val desync: DesyncEngine,
        private val settingsProvider: () -> ZapSettings,
        private val vpn: VpnService,
        private val routeProvider: (Int) -> UpstreamRoute,
        private val log: (String) -> Unit
    ) {
        private var socket: DatagramSocket? = null
        private var association: Socks5Client.UdpAssociation? = null
        private var closed = false
        private val lock = Any()

        fun open() {
            try {
                when (val route = routeProvider(key.dstPort)) {
                    is UpstreamRoute.Socks5 -> {
                        val association = Socks5Client.udpAssociate(route.host, route.port)
                        synchronized(lock) { this.association = association }
                        startAssociationReader(association)
                    }
                    is UpstreamRoute.LocalDns, UpstreamRoute.Direct -> {
                        val destination = if (route is UpstreamRoute.LocalDns) route.host to route.port else key.dst to key.dstPort
                        val s = DatagramSocket(0)
                        vpn.protect(s)
                        s.connect(InetAddress.getByName(destination.first), destination.second)
                        synchronized(lock) { socket = s }
                        startSocketReader(s)
                    }
                }
            } catch (error: Exception) {
                log("UDP soket hatası ${key.dst}:${key.dstPort}: ${error.message}")
                close()
            }
        }

        fun send(payload: ByteArray) {
            try {
                when {
                    association != null -> association?.send(payload, key.dst, key.dstPort)
                    socket != null -> {
                        val route = routeProvider(key.dstPort)
                        val destination = if (route is UpstreamRoute.LocalDns) route.host to route.port else key.dst to key.dstPort
                        val s = socket ?: return
                        if (!s.isConnected) s.connect(InetAddress.getByName(destination.first), destination.second)
                        s.send(DatagramPacket(payload, payload.size))
                    }
                    else -> log("UDP rotası hazır değil ${key.dst}:${key.dstPort}")
                }
            } catch (error: Exception) {
                log("UDP gönderim hatası ${key.dst}: ${error.message}")
            }
        }

        private fun startSocketReader(s: DatagramSocket) {
            thread(name = "zap-udp-read", start = true) {
                val buffer = ByteArray(65_535)
                while (!closed) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        s.receive(packet)
                        if (packet.length <= 0) continue
                        writeReply(buffer.copyOf(packet.length))
                    } catch (error: Exception) {
                        if (!closed) log("UDP okuma hatası ${key.dst}: ${error.message}")
                        break
                    }
                }
            }
        }

        private fun startAssociationReader(association: Socks5Client.UdpAssociation) {
            thread(name = "zap-udp-socks-read", start = true) {
                while (!closed) {
                    val result = association.receive(1_000) ?: continue
                    writeReply(result.first)
                }
            }
        }

        private fun writeReply(payload: ByteArray) {
            val reply = TunWriter.udp(
                srcAddress = key.dst,
                dstAddress = key.src,
                srcPort = key.dstPort,
                dstPort = key.srcPort,
                payload = payload
            )
            runCatching { tunWrite(reply) }
        }

        fun close() {
            synchronized(lock) {
                if (closed) return
                closed = true
                runCatching { socket?.close() }
                runCatching { association?.close() }
                socket = null
                association = null
            }
        }
    }
}
