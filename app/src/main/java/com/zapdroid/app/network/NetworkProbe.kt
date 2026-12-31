package com.zapdroid.app.network

import com.zapdroid.app.data.HostCatalog
import com.zapdroid.app.data.ProbeResult
import com.zapdroid.app.data.ProbeStage
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Small, timeout-bounded DNS/TCP/TLS/HTTP probe used by blockcheck and manual scan. */
class NetworkProbe(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
) {
    fun probe(target: HostCatalog.Target): ProbeResult {
        val started = System.nanoTime()
        val host = target.host
        val port = target.port
        val dns = runCatching { java.net.InetAddress.getAllByName(host) }
        if (dns.isFailure) {
            return ProbeResult(host, false, elapsed(started), stage = ProbeStage.DNS, detail = dns.exceptionOrNull()?.message ?: "DNS çözülemedi")
        }
        val addresses = dns.getOrThrow()
        if (addresses.isEmpty()) return ProbeResult(host, false, elapsed(started), stage = ProbeStage.DNS, detail = "Adres bulunamadı")

        val tcp = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(addresses.first(), port), 3_000)
                socket.soTimeout = 3_000
                true
            }
        }
        if (tcp.isFailure) {
            return ProbeResult(host, false, elapsed(started), stage = ProbeStage.TCP, detail = tcp.exceptionOrNull()?.message ?: "TCP bağlantısı kurulamadı")
        }

        if (port == 443) {
            val tls = runCatching {
                val raw = Socket()
                raw.connect(InetSocketAddress(addresses.first(), port), 3_000)
                val socket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(raw, host, port, true) as SSLSocket
                socket.use {
                    it.soTimeout = 4_000
                    it.enabledProtocols = arrayOf("TLSv1.3", "TLSv1.2")
                    it.startHandshake()
                    true
                }
            }
            if (tls.isFailure) {
                return ProbeResult(host, false, elapsed(started), stage = ProbeStage.TLS, detail = tls.exceptionOrNull()?.message ?: "TLS el sıkışması başarısız")
            }
        }

        return runCatching {
            val url = if (port == 443) "https://$host${target.path}" else "http://$host:${target.port}${target.path}"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "ZapDroid/1.0 Blockcheck")
                .header("Accept", "text/html,application/json,*/*")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty().take(8_192).lowercase()
                val status = response.code
                val signature = listOf(
                    "request blocked", "access denied", "blocked by", "network administrator",
                    "cgnat", "dns resolution failed", "this site can't be reached",
                    "err_connection", "err_cert", "forbidden by", "451 unavailable"
                ).firstOrNull { body.contains(it) }
                val blockedStatus = status == 451 || status == 403 && signature != null
                val ok = !blockedStatus && status !in 500..599 && signature == null
                val stage = if (ok) ProbeStage.HTTP else ProbeStage.BLOCK_SIGNATURE
                val detail = when {
                    signature != null -> "Blok imzası: $signature"
                    blockedStatus -> "HTTP $status — erişim engeli olabilir"
                    status in 500..599 -> "HTTP $status — sunucu yanıtı"
                    else -> "HTTP $status — hizmete ulaşılabildi"
                }
                ProbeResult(host, ok, elapsed(started), status, stage, detail)
            }
        }.getOrElse { error ->
            ProbeResult(host, false, elapsed(started), stage = ProbeStage.HTTP, detail = error.message ?: "HTTP kontrolü başarısız")
        }
    }

    fun manualScan(hostInput: String): ProbeResult {
        val host = hostInput.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore(':').trimEnd('.')
        if (!NetworkSecurity.validHost(host)) {
            return ProbeResult(host, false, 0, stage = ProbeStage.DNS, detail = "Geçerli bir alan adı veya IP girin")
        }
        return probe(HostCatalog.Target(host, path = "/"))
    }

    private fun elapsed(started: Long): Long = ((System.nanoTime() - started) / 1_000_000).coerceAtLeast(0)
}
