package com.zapdroid.app.engine

import com.zapdroid.app.data.ZapSettings
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Gelişmiş istemci TLS tricks:
 *  - ECH (Encrypted Client Hello) uzantısı: DNS HTTPS RR (type 65) üzerinden
 *    ech= ECHConfigList keşfi + GREASE ECH enjeksiyonu + platform ECH sinyali
 *  - ClientHello padding (GREASE padding uzantısı, 0x0015)
 *  - GREASE extension rotasyonu ve JA3/JA4 parmak izi çeşitlendirme
 *  - TLS kayıt parçalama (tlsrec)
 *
 * Not: Gerçek ECH şifrelemesi (HPKE) sunucu ECHConfigList'i ve istemci yığını
 * (Conscrypt / Chrome / Firefox) tarafından yapılır. Bu katman, TUN'dan geçen
 * ClientHello'yu ECH uyumlu hale getirir ve DNS üzerinden ECH anahtarlarını
 * çözer; uygulama dışı trafikte ECH'nin tam uygulanması işletim sistemi
 * TLS yığınına bağlıdır.
 */
object TlsTricks {

    private const val EXT_ECH = 0x0033
    private const val EXT_PADDING = 0x0015
    private val random = SecureRandom()

    private data class Extension(val type: Int, val data: ByteArray)

    /** DNS-over-HTTPS ile HTTPS (type 65) kaydından ECHConfigList çıkarır. */
    class EchDiscovery(private val dohUrl: String = "https://cloudflare-dns.com/dns-query") {
        private val client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        private val cache = mutableMapOf<String, Pair<Long, ByteArray>>()

        fun resolveEchConfig(host: String): ByteArray? {
            val now = System.currentTimeMillis()
            val cached = cache[host]
            if (cached != null && now - cached.first < 600_000L) return cached.second
            return runCatching {
                val body = JSONObject().apply {
                    put("name", host)
                    put("type", 65)
                    put("ct", true)
                }.toString().toRequestBody("application/dns-json".toMediaType())
                val req = Request.Builder()
                    .url(dohUrl)
                    .header("Accept", "application/dns-json")
                    .post(body)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val json = JSONObject(resp.body!!.string())
                    val answer = json.optJSONArray("Answer") ?: return null
                    for (i in 0 until answer.length()) {
                        val rr = answer.getJSONObject(i)
                        if (rr.optInt("type") != 65) continue
                        val data = rr.optString("data")
                        val ech = Regex("""ech=([A-Za-z0-9+/=]+)""").find(data)?.groupValues?.get(1)
                            ?: continue
                        val bytes = android.util.Base64.decode(ech, android.util.Base64.DEFAULT)
                        if (bytes.isNotEmpty()) {
                            cache[host] = now to bytes
                            return bytes
                        }
                    }
                    null
                }
            }.getOrNull()
        }
    }

    /** ClientHello'yu ECH / padding / GREASE kurallarına göre dönüştürür. */
    fun transformClientHello(
        payload: ByteArray,
        settings: ZapSettings,
        echConfigList: ByteArray? = null
    ): ByteArray {
        if (!settings.tlsTricks) return payload
        val info = TlsInspector.detectTlsClientHello(payload) ?: return payload
        val extStart = extensionsStart(payload) ?: return payload
        val extensions = parseExtensions(payload, extStart)
        val out = extensions.toMutableList()

        // ECH uzantısı: gerçek ECHConfigList varsa ekle, yoksa GREASE ECH
        if (settings.echEnabled) {
            out.removeAll { it.type == EXT_ECH }
            val echData = if (echConfigList != null && settings.echGrease) {
                echConfigList
            } else {
                greaseEchExtension()
            }
            out.add(0, Extension(EXT_ECH, echData))
        }

        // ClientHello padding (RFC 7685)
        if (settings.tlsPadding > 0) {
            out.removeAll { it.type == EXT_PADDING }
            val padLen = (settings.tlsPadding - (out.sumOf { 4 + it.data.size } + 2))
                .coerceAtLeast(0).coerceAtMost(2048)
            out.add(Extension(EXT_PADDING, ByteArray(padLen)))
        }

        // JA3/JA4 çeşitlendirme: uzantı sırasını hafifçe karıştır
        if (settings.ja3Randomize && out.size > 2) {
            val greases = out.filter { isGreaseValue(it.type) }
            val normal = out.filterNot { isGreaseValue(it.type) }.toMutableList()
            if (normal.size > 2) {
                val swap = 1 + random.nextInt(normal.size - 1)
                val tmp = normal[swap]
                normal[swap] = normal[1]
                normal[1] = tmp
            }
            out.clear()
            out.addAll(greases.take(1))
            out.addAll(normal)
            out.addAll(greases.drop(1))
        }

        // Uzantı listesini yeniden seri hale getir
        val extBytes = serializeExtensions(out) ?: return payload
        val result = payload.copyOf(extStart + extBytes.size)
        System.arraycopy(payload, 0, result, 0, extStart)
        System.arraycopy(extBytes, 0, result, extStart, extBytes.size)
        val newRecordLen = result.size - 5
        result[3] = (newRecordLen ushr 8).toByte()
        result[4] = newRecordLen.toByte()
        val newHelloLen = result.size - 9
        result[6] = (newHelloLen ushr 16).toByte()
        result[7] = (newHelloLen ushr 8).toByte()
        result[8] = newHelloLen.toByte()
        return result
    }

    /** TLS akışını sabit boyutlu kayıtlara böler (tlsrec / record fragmentation). */
    fun fragmentTlsRecords(payload: ByteArray, chunkSize: Int): List<ByteArray> {
        if (chunkSize <= 0 || chunkSize >= payload.size) return listOf(payload)
        return (0 until payload.size step chunkSize).map { start ->
            payload.copyOfRange(start, minOf(start + chunkSize, payload.size))
        }
    }

    /** RFC 8701 GREASE ECH uzantısı (0x0033 / draft-ietf-tls-esni). */
    private fun greaseEchExtension(): ByteArray {
        val configId = random.nextInt(256)
        val enc = ByteArray(32).also { random.nextBytes(it) }
        val payload = ByteArray(16).also { random.nextBytes(it) }
        // ECH extension: config_id(1) + kem_id(2) + kdf_id(2) + aead_id(2) + enc_len(2) + enc + payload_len(2) + payload
        return ByteBuffer.allocate(1 + 2 + 2 + 2 + 2 + enc.size + 2 + payload.size).apply {
            put(configId.toByte())
            putShort(0x0020) // X25519
            putShort(0x0001) // HKDF-SHA256
            putShort(0x0001) // AES-128-GCM
            putShort(enc.size.toShort())
            put(enc)
            putShort(payload.size.toShort())
            put(payload)
        }.array()
    }

    private fun isGreaseValue(value: Int): Boolean =
        (value and 0x0F) == 0x0A && (value ushr 8) == value and 0xFF

    private fun extensionsStart(payload: ByteArray): Int? {
        val info = TlsInspector.detectTlsClientHello(payload) ?: return null
        var p = 9 + 2 + 32
        val sessionIdLen = payload[p].toInt() and 0xFF
        p += 1 + sessionIdLen
        val cipherLen = IpPacket.u16(payload, p)
        p += 2 + cipherLen
        val compLen = payload[p].toInt() and 0xFF
        p += 1 + compLen
        if (p + 2 > payload.size) return null
        // extensions length alanı dahil başlangıç
        return p.takeIf { info.clientHelloLength > 0 }
    }

    private fun parseExtensions(payload: ByteArray, extLengthOffset: Int): List<Extension> {
        val extLen = IpPacket.u16(payload, extLengthOffset)
        var p = extLengthOffset + 2
        val end = (p + extLen).coerceAtMost(payload.size)
        val out = mutableListOf<Extension>()
        while (p + 4 <= end) {
            val type = IpPacket.u16(payload, p)
            val len = IpPacket.u16(payload, p + 2)
            val dataEnd = (p + 4 + len).coerceAtMost(end)
            out += Extension(type, payload.copyOfRange(p + 4, dataEnd))
            p = dataEnd
        }
        return out
    }

    private fun serializeExtensions(extensions: List<Extension>): ByteArray? {
        val bodyLen = extensions.sumOf { 4 + it.data.size }
        if (bodyLen > 65531) return null
        val buf = ByteBuffer.allocate(2 + bodyLen)
        buf.putShort(bodyLen.toShort())
        extensions.forEach { ext ->
            buf.putShort(ext.type.toShort())
            buf.putShort(ext.data.size.toShort())
            buf.put(ext.data)
        }
        return buf.array()
    }
}
