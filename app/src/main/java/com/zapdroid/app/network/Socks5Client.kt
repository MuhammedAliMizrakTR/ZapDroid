package com.zapdroid.app.network

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** Minimal RFC 1928 SOCKS5 client with no authentication and optional UDP association. */
object Socks5Client {
    fun connect(proxyHost: String, proxyPort: Int, destinationHost: String, destinationPort: Int, timeoutMs: Int = 5_000): Socket {
        val socket = Socket()
        socket.connect(InetSocketAddress(proxyHost, proxyPort), timeoutMs)
        socket.soTimeout = timeoutMs
        val input = DataInputStream(socket.getInputStream())
        val output = DataOutputStream(socket.getOutputStream())
        output.writeByte(5)
        output.writeByte(1)
        output.writeByte(0) // no authentication
        output.flush()
        val greeting = ByteArray(2)
        input.readFully(greeting)
        require(greeting[0] == 5.toByte() && greeting[1] == 0.toByte()) { "SOCKS5 kimlik doğrulaması reddedildi" }
        output.write(byteArrayOf(5, 1, 0))
        writeAddress(output, destinationHost, destinationPort)
        output.flush()
        val response = ByteArray(4)
        input.readFully(response)
        require(response[0] == 5.toByte() && response[1] == 0.toByte()) { "SOCKS5 CONNECT hatası: ${response[1]}" }
        skipAddress(input, response[3].toInt())
        socket.soTimeout = 0
        return socket
    }

    fun udpAssociate(proxyHost: String, proxyPort: Int, timeoutMs: Int = 5_000): UdpAssociation {
        val control = connectUdpControl(proxyHost, proxyPort, timeoutMs)
        val input = DataInputStream(control.getInputStream())
        val output = DataOutputStream(control.getOutputStream())
        output.writeByte(5); output.writeByte(1); output.writeByte(3)
        output.writeByte(0); output.writeByte(0); output.writeByte(0)
        output.flush()
        val greeting = ByteArray(2); input.readFully(greeting)
        require(greeting[0] == 5.toByte() && greeting[1] == 0.toByte()) { "SOCKS5 UDP el sıkışması başarısız" }
        output.write(byteArrayOf(5, 3, 0, 1, 0, 0, 0, 0, 0, 0))
        output.flush()
        val header = ByteArray(4); input.readFully(header)
        require(header[0] == 5.toByte() && header[1] == 0.toByte()) { "SOCKS5 UDP ASSOCIATE reddedildi" }
        val (relayHost, relayPort) = readAddress(input, header[3].toInt())
        return UdpAssociation(control, relayHost, relayPort)
    }

    private fun connectUdpControl(host: String, port: Int, timeoutMs: Int): Socket {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = timeoutMs
        return socket
    }

    private fun writeAddress(output: DataOutputStream, host: String, port: Int) {
        val inet = runCatching { InetAddress.getByName(host) }.getOrNull()
        when {
            inet != null && inet.address.size == 4 -> {
                output.writeByte(1)
                output.write(inet.address)
            }
            inet != null && inet.address.size == 16 -> {
                output.writeByte(4)
                output.write(inet.address)
            }
            else -> {
                val bytes = host.toByteArray(Charsets.US_ASCII)
                require(bytes.size <= 255) { "SOCKS5 alan adı çok uzun" }
                output.writeByte(3)
                output.writeByte(bytes.size)
                output.write(bytes)
            }
        }
        output.writeShort(port)
    }

    private fun readAddress(input: DataInputStream, type: Int): Pair<String, Int> {
        val host = when (type) {
            1 -> {
                val bytes = ByteArray(4); input.readFully(bytes)
                InetAddress.getByAddress(bytes).hostAddress
            }
            4 -> {
                val bytes = ByteArray(16); input.readFully(bytes)
                InetAddress.getByAddress(bytes).hostAddress
            }
            3 -> {
                val length = input.readUnsignedByte()
                val bytes = ByteArray(length); input.readFully(bytes)
                String(bytes, Charsets.US_ASCII)
            }
            else -> throw IllegalArgumentException("Geçersiz SOCKS5 adres tipi")
        }
        return host to input.readUnsignedShort()
    }

    private fun skipAddress(input: DataInputStream, type: Int) {
        readAddress(input, type)
    }

    class UdpAssociation(
        val control: Socket,
        val relayHost: String,
        val relayPort: Int
    ) : AutoCloseable {
        private val socket = DatagramSocket(0)
        private val lock = Any()

        fun send(payload: ByteArray, destinationHost: String, destinationPort: Int) {
            val header = buildHeader(destinationHost, destinationPort)
            val packet = DatagramPacket(header + payload, (header + payload).size, InetAddress.getByName(relayHost), relayPort)
            socket.send(packet)
        }

        fun receive(timeoutMs: Int = 1_000): Pair<ByteArray, Pair<String, Int>>? {
            socket.soTimeout = timeoutMs
            val buffer = ByteArray(65_535)
            val packet = DatagramPacket(buffer, buffer.size)
            return try {
                socket.receive(packet)
                val bytes = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                if (bytes.size < 10 || bytes[2] != 0.toByte()) return null
                val type = bytes[3].toInt() and 0xFF
                var offset = 4
                val host: String
                when (type) {
                    1 -> {
                        host = InetAddress.getByAddress(bytes.copyOfRange(offset, offset + 4)).hostAddress
                        offset += 4
                    }
                    4 -> {
                        host = InetAddress.getByAddress(bytes.copyOfRange(offset, offset + 16)).hostAddress
                        offset += 16
                    }
                    3 -> {
                        val length = bytes[offset].toInt() and 0xFF
                        host = String(bytes, offset + 1, length, Charsets.US_ASCII)
                        offset += 1 + length
                    }
                    else -> return null
                }
                if (offset + 2 > bytes.size) return null
                val port = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
                offset += 2
                bytes.copyOfRange(offset, bytes.size) to (host to port)
            } catch (_: Exception) {
                null
            }
        }

        private fun buildHeader(host: String, port: Int): ByteArray {
            val output = java.io.ByteArrayOutputStream()
            val data = DataOutputStream(output)
            data.writeShort(0)
            data.writeByte(0)
            val inet = runCatching { InetAddress.getByName(host) }.getOrNull()
            if (inet != null && inet.address.size == 4) {
                data.writeByte(1); data.write(inet.address)
            } else if (inet != null && inet.address.size == 16) {
                data.writeByte(4); data.write(inet.address)
            } else {
                val bytes = host.toByteArray(Charsets.US_ASCII)
                data.writeByte(3); data.writeByte(bytes.size); data.write(bytes)
            }
            data.writeShort(port)
            data.flush()
            return output.toByteArray()
        }

        override fun close() {
            synchronized(lock) {
                runCatching { socket.close() }
                runCatching { control.close() }
            }
        }
    }
}
