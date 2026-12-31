package com.zapdroid.app.engine

import android.net.VpnService
import com.zapdroid.app.network.Socks5Client
import com.zapdroid.app.network.UpstreamRoute
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

data class ConnKey(val src: String, val srcPort: Int, val dst: String, val dstPort: Int)

/** A small userspace TCP relay for the VpnService TUN interface. */
class TcpRelayManager(
    private val vpn: VpnService,
    private val tunWrite: (ByteArray) -> Unit,
    private val desync: DesyncEngine,
    private val routeProvider: (Int) -> UpstreamRoute = { UpstreamRoute.Direct },
    private val log: (String) -> Unit = {}
) {
    private val sessions = ConcurrentHashMap<ConnKey, TcpSession>()

    fun onPacket(packet: IpPacket) {
        if (!packet.isTcp) return
        val key = ConnKey(packet.srcAddress, packet.srcPort, packet.dstAddress, packet.dstPort)
        val flags = packet.tcpFlags
        val isSyn = flags and 0x02 != 0
        val isAck = flags and 0x10 != 0
        if (isSyn && !isAck) {
            sessions[key]?.close()
            val session = TcpSession(key, packet, tunWrite, desync, vpn, routeProvider, log)
            sessions[key] = session
            session.open()
            return
        }
        val session = sessions[key] ?: return
        when {
            flags and 0x04 != 0 || flags and 0x01 != 0 -> {
                session.close()
                sessions.remove(key)
            }
            packet.payloadLength > 0 && isAck -> session.onData(packet)
        }
    }

    fun closeAll() {
        sessions.values.forEach { it.close() }
        sessions.clear()
    }

    private class TcpSession(
        private val key: ConnKey,
        private val initialPacket: IpPacket,
        private val tunWrite: (ByteArray) -> Unit,
        private val desync: DesyncEngine,
        private val vpn: VpnService,
        private val routeProvider: (Int) -> UpstreamRoute,
        private val log: (String) -> Unit
    ) {
        private val clientIsn = initialPacket.tcpSeq
        private val serverIsn = (System.nanoTime() and 0x7FFFFFFF).toLong()
        private var clientSeq = clientIsn + 1
        private var serverSeq = serverIsn
        private var socket: Socket? = null
        private var closed = false
        private val lock = Any()

        fun open() {
            thread(name = "zap-tcp-connect", start = true) {
                try {
                    val route = routeProvider(key.dstPort)
                    val s = when (route) {
                        is UpstreamRoute.Socks5 -> Socks5Client.connect(route.host, route.port, key.dst, key.dstPort)
                        is UpstreamRoute.LocalDns -> Socket().also {
                            vpn.protect(it)
                            it.connect(InetSocketAddress(route.host, route.port), 5_000)
                        }
                        UpstreamRoute.Direct -> Socket().also {
                            vpn.protect(it)
                            it.connect(InetSocketAddress(key.dst, key.dstPort), 8_000)
                        }
                    }
                    s.tcpNoDelay = true
                    synchronized(lock) {
                        if (closed) {
                            s.close()
                            return@thread
                        }
                        socket = s
                    }
                    sendToTun(flags = 0x12, seq = serverIsn, ack = clientIsn + 1)
                    startReader(s)
                } catch (error: Exception) {
                    log("TCP bağlantı hatası ${key.dst}:${key.dstPort} (${routeProvider(key.dstPort)}): ${error.message}")
                    sendToTun(flags = 0x14, seq = serverIsn, ack = clientIsn + 1)
                    close()
                }
            }
        }

        fun onData(packet: IpPacket) {
            val s = synchronized(lock) { socket } ?: return
            val payload = packet.payload()
            clientSeq += payload.size
            sendToTun(flags = 0x10, seq = serverSeq, ack = clientSeq)
            val route = routeProvider(key.dstPort)
            try {
                val output = s.getOutputStream()
                if (route is UpstreamRoute.Direct && payload.isNotEmpty()) {
                    val plan = desync.plan(packet, payload)
                    val strategy = desync.chooseStrategy(
                        TlsInspector.detectTlsClientHello(payload)?.sni
                            ?: TlsInspector.detectHttpHost(payload)?.host
                    )
                    desync.sendFakePackets(packet, payload, strategy)
                    val chunks = if (plan.disorder && plan.chunks.size > 1) plan.chunks.reversed() else plan.chunks
                    chunks.forEachIndexed { index, chunk ->
                        if (index > 0 && plan.delayBetweenChunksMs > 0) Thread.sleep(plan.delayBetweenChunksMs)
                        output.write(chunk)
                        output.flush()
                    }
                } else {
                    output.write(payload)
                    output.flush()
                }
            } catch (error: Exception) {
                log("TCP gönderim hatası ${key.dst}: ${error.message}")
                close()
            }
        }

        private fun startReader(socket: Socket) {
            thread(name = "zap-tcp-read", start = true) {
                try {
                    val buffer = ByteArray(8_192)
                    val input = socket.getInputStream()
                    while (!closed) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            var offset = 0
                            while (offset < read) {
                                val length = minOf(1_200, read - offset)
                                sendToTun(
                                    flags = 0x18,
                                    seq = serverSeq,
                                    ack = clientSeq,
                                    payload = buffer.copyOfRange(offset, offset + length)
                                )
                                serverSeq += length
                                offset += length
                            }
                        }
                    }
                    sendToTun(flags = 0x11, seq = serverSeq, ack = clientSeq)
                } catch (error: Exception) {
                    if (!closed) log("TCP okuma hatası ${key.dst}: ${error.message}")
                } finally {
                    close()
                }
            }
        }

        private fun sendToTun(flags: Int, seq: Long, ack: Long, payload: ByteArray = ByteArray(0)) {
            val packet = TunWriter.tcp(
                srcAddress = key.dst,
                dstAddress = key.src,
                srcPort = key.dstPort,
                dstPort = key.srcPort,
                seq = seq,
                ack = ack,
                flags = flags,
                payload = payload
            )
            runCatching { tunWrite(packet) }
        }

        fun close() {
            synchronized(lock) {
                if (closed) return
                closed = true
                runCatching { socket?.close() }
                socket = null
            }
        }
    }
}
