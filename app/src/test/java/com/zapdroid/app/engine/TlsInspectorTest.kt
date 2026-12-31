package com.zapdroid.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class TlsInspectorTest {
    @Test
    fun `ClientHello SNI and ECH extension are detected`() {
        val payload = clientHello("discord.com", ech = true)
        val info = TlsInspector.detectTlsClientHello(payload)
        assertNotNull(info)
        info!!
        assertEquals("discord.com", info.sni)
        assertTrue(info.echExtensionPresent)
        assertTrue(info.sniHostOffsetInPayload > 0)
    }

    @Test
    fun `HTTP Host header is detected`() {
        val payload = "GET / HTTP/1.1\r\nHost: www.roblox.com\r\n\r\n".toByteArray()
        val info = TlsInspector.detectHttpHost(payload)
        assertNotNull(info)
        assertEquals("www.roblox.com", info!!.host)
    }

    private fun clientHello(host: String, ech: Boolean): ByteArray {
        val hostBytes = host.toByteArray()
        val sni = ByteBuffer.allocate(9 + hostBytes.size).apply {
            putShort((3 + hostBytes.size).toShort())
            put(0)
            putShort(hostBytes.size.toShort())
            put(hostBytes)
        }.array()
        val extensions = ByteBuffer.allocate(2 + 4 + sni.size + if (ech) 4 else 0).apply {
            putShort(((4 + sni.size) + if (ech) 4 else 0).toShort())
            putShort(0)
            putShort(sni.size.toShort())
            put(sni)
            if (ech) {
                putShort(0x33)
                putShort(0)
            }
        }.array()
        val body = ByteBuffer.allocate(2 + 32 + 1 + 2 + 2 + 1 + 1 + extensions.size).apply {
            putShort(0x0303)
            put(ByteArray(32))
            put(0)
            putShort(2)
            putShort(0x1301)
            put(1)
            put(0)
            put(extensions)
        }.array()
        return ByteBuffer.allocate(5 + 4 + body.size).apply {
            put(0x16)
            putShort(0x0301)
            putShort((4 + body.size).toShort())
            put(1)
            putShort(0)
            put((body.size ushr 16).toByte())
            put((body.size ushr 8).toByte())
            put(body.size.toByte())
            put(body)
        }.array()
    }
}
