package com.zapdroid.app.data

/** Zapret 1 (nfqws / tpws ailesi) ve Zapret 2 (nfqws2 / Lua profilleri) motorları. */
enum class ZapretEngine(val label: String, val summary: String) {
    ZAPRET_1("Zapret 1", "nfqws / tpws tarzı klasik desync stratejileri"),
    ZAPRET_2("Zapret 2", "nfqws2 / Lua profilleri, QUIC fake ve yeni desync")
}

/** Otomatik yedek zincirindeki 5 aktarım kademesi. */
enum class TransportMode(val label: String, val order: Int) {
    ZAPRET("Zapret Motoru", 1),
    DNSCRYPT("DNSCrypt-proxy", 2),
    WARP("Cloudflare WARP", 3),
    PSIPHON("Psiphon", 4),
    ORBOT("Orbot / Tor", 5)
}

enum class TunnelState(val label: String) {
    STOPPED("Bağlı değil"),
    STARTING("Bağlanıyor"),
    ACTIVE("Aktif"),
    FAILOVER("Yedek moda geçildi"),
    ERROR("Hata")
}

enum class DnsSelection(val label: String) {
    NEAREST("En yakın sunucu (otomatik)"),
    COUNTRY("Sunucu ülkesi seç"),
    CUSTOM("Özel resolver listesi")
}

enum class BridgeType(val label: String, val scheme: String) {
    VANILLA("Vanilla Tor", "bridge"),
    OBFS4("obfs4", "obfs4"),
    WEBTUNNEL("WebTunnel", "webtunnel"),
    SNOWFLAKE("Snowflake", "snowflake"),
    MEEK("Meek (Azure)", "meek_lite"),
    LYREBIRD("Lyrebird", "lyrebird")
}

/** TUN üzerinde uygulanan tek bir desync profili. */
data class DesyncStrategy(
    val id: String,
    val name: String,
    val engine: ZapretEngine,
    val description: String,
    /** TLS ClientHello veya HTTP Host içindeki bölme konumları (tpws / nfqws gösterimleri). */
    val splitMarkers: List<String> = emptyList(),
    /** Parçaların gönderilme sırasını tersine çevirir. */
    val disorder: Boolean = false,
    /** DPI'ı şaşırtmak için düşük TTL ile gönderilen sahte paket sayısı. */
    val fakeCount: Int = 0,
    val fakeTtl: Int = 3,
    val fakePayload: String = "tls_client_hello",
    /** TLS kayıt sınırını zorla (tlsrec). */
    val tlsRecordFragment: Int = 0,
    /** ClientHello padding / GREASE / ECH takviyesi. */
    val tlsPadding: Int = 0,
    /** QUIC/UDP Initial için sahte datagram. */
    val quicFake: Boolean = false,
    val hostFilter: List<String> = emptyList(),
    val tags: List<String> = emptyList()
)

data class StrategyScore(
    val strategyId: String,
    val passed: Int,
    val failed: Int,
    val averageLatencyMs: Long,
    val successRate: Float,
    val engine: ZapretEngine
) {
    val rank: Float get() = successRate * 1000f - averageLatencyMs.coerceAtMost(2000L)
}

data class ProbeResult(
    val host: String,
    val ok: Boolean,
    val latencyMs: Long,
    val httpStatus: Int? = null,
    val stage: ProbeStage,
    val detail: String
)

enum class ProbeStage(val label: String) {
    DNS("DNS"),
    TCP("TCP"),
    TLS("TLS"),
    HTTP("HTTP"),
    BLOCK_SIGNATURE("Blok imzası")
}

data class SiteCheckReport(
    val service: String,
    val checkedAt: Long,
    val results: List<ProbeResult>,
    val blockedCount: Int,
    val healthyCount: Int
) {
    val isBlocked: Boolean get() = blockedCount > 0
}

data class TorBridge(
    val type: BridgeType,
    val line: String,
    val enabled: Boolean = true
)
