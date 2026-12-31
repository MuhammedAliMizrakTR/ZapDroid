package com.zapdroid.app.network

import android.content.Context
import com.zapdroid.app.data.DnsSelection
import com.zapdroid.app.data.ZapSettings
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the official dnscrypt-proxy Android executable packaged in nativeLibraryDir.
 * The executable is shipped read-only with the APK; it is never downloaded or
 * executed from writable app storage. If it is absent the manager reports that
 * the optional native component is unavailable instead of pretending to use DNS.
 */
class DnscryptProxyManager(private val context: Context) {
    private val running = AtomicBoolean(false)
    @Volatile private var process: Process? = null
    @Volatile var lastError: String = ""

    val listenHost: String = "127.0.0.1"
    val listenPort: Int = 5353

    val binary: File by lazy { File(context.applicationInfo.nativeLibraryDir, "libdnscrypt-proxy.so") }
    val isAvailable: Boolean get() = binary.isFile && binary.canExecute()

    fun start(settings: ZapSettings) {
        if (running.get()) return
        if (!isAvailable) {
            lastError = "DNSCrypt-proxy native bileşeni APK içinde bulunamadı"
            return
        }
        val config = File(context.filesDir, "dnscrypt-proxy.toml")
        config.writeText(configuration(settings))
        lastError = ""
        try {
            process = ProcessBuilder(binary.absolutePath, "-config", config.absolutePath)
                .directory(context.filesDir)
                .redirectErrorStream(true)
                .start()
            running.set(true)
            Thread({
                process?.inputStream?.bufferedReader()?.useLines { lines ->
                    lines.forEach { line -> if (line.isNotBlank()) lastError = line }
                }
            }, "zap-dnscrypt-log").apply { isDaemon = true; start() }
        } catch (error: Exception) {
            lastError = error.message ?: "dnscrypt-proxy başlatılamadı"
            running.set(false)
        }
    }

    fun stop() {
        running.set(false)
        runCatching { process?.destroy() }
        process = null
    }

    fun isRunning(): Boolean = running.get() && process?.isAlive == true

    private fun configuration(settings: ZapSettings): String {
        val names = when {
            settings.dnsSelection == DnsSelection.COUNTRY && settings.dnsCountry.equals("DE", true) -> "['scaleway-fr', 'scaleway-ams']"
            settings.dnsSelection == DnsSelection.COUNTRY && settings.dnsCountry.equals("NL", true) -> "['scaleway-ams', 'scaleway-fr']"
            settings.dnsSelection == DnsSelection.CUSTOM -> settings.dnsCustomServers
                .split(',').map { it.trim() }.filter { it.isNotBlank() }.joinToString(",", "[", "]") { "'$it'" }
            else -> "['scaleway-fr', 'scaleway-ams', 'dnscrypt.eu-nl']"
        }.ifBlank { "[]" }
        return """
            listen_addresses = ['127.0.0.1:5353']
            server_names = $names
            doh_servers = false
            ipv6_servers = true
            require_dnssec = false
            require_nofilter = false
            bootstrap_resolvers = ['1.1.1.1:53', '8.8.8.8:53']
            netprobe_address = '1.1.1.1:53'
            dnscrypt_ephemeral_keys = true
            log_level = 1
            log_files = []

            [sources.'public-resolvers']
            urls = ['https://raw.githubusercontent.com/DNSCrypt/dnscrypt-resolvers/master/v3/public-resolvers.md']
            minisign_key = 'RWQf6LRCGA9i53mlYecO4IzT51TGPpvWucNSCh1CBM0QTaLn73Y7GFO3'
            cache_file = 'public-resolvers.md'
        """.trimIndent()
    }
}
