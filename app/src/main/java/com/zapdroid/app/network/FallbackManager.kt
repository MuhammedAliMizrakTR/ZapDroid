package com.zapdroid.app.network

import android.content.Context
import com.zapdroid.app.data.TransportMode
import com.zapdroid.app.data.ZapSettings
import com.zapdroid.app.vpn.FallbackStatus
import com.zapdroid.app.vpn.VpnStateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ordered fallback controller. A mode becomes active only after its own
 * availability check; failed modes are never replaced with an unencrypted route.
 */
class FallbackManager(
    private val context: Context,
    private val settingsProvider: () -> ZapSettings,
    private val log: (String) -> Unit = {}
) {
    private val dns = DnscryptProxyManager(context)
    private val companions = CompanionManagers(context)
    private val mutable = MutableStateFlow<List<FallbackStatus>>(emptyList())
    val statuses: StateFlow<List<FallbackStatus>> = mutable.asStateFlow()

    @Volatile var activeDecision: FallbackDecision? = null
        private set
    @Volatile var activeMode: TransportMode = TransportMode.ZAPRET
        private set

    fun refresh() {
        val settings = settingsProvider()
        val current = activeMode
        val items = settings.fallbackOrder.map { mode ->
            val (available, detail) = availability(mode, settings)
            FallbackStatus(mode, available, detail, active = current == mode)
        }
        mutable.value = items
        VpnStateStore.update { it.copy(fallbacks = items) }
    }

    fun availability(mode: TransportMode, settings: ZapSettings = settingsProvider()): Pair<Boolean, String> = when (mode) {
        TransportMode.ZAPRET -> true to "Yerel VpnService / ${settings.engine.label}"
        TransportMode.DNSCRYPT -> {
            val available = dns.isAvailable
            available to if (available) "127.0.0.1:${dns.listenPort} · ${settings.dnsSelection.label}" else "Native dnscrypt-proxy bileşeni eksik"
        }
        TransportMode.WARP -> {
            val installed = companions.isInstalled(companions.warp)
            false to if (installed) "WARP uygulaması kurulu; otomatik tünel aktarımı için yerel motor gerekli" else "Cloudflare WARP companion uygulaması bulunamadı"
        }
        TransportMode.PSIPHON -> {
            val reachable = companions.isSocksReachable(companions.psiphon, settings.psiphonSocksPort)
            reachable to if (reachable) "127.0.0.1:${settings.psiphonSocksPort} · ${settings.psiphonCountry}" else "Psiphon SOCKS proxy çalışmıyor (varsayılan 1080)"
        }
        TransportMode.ORBOT -> {
            val reachable = companions.isSocksReachable(companions.orbot, settings.orbotSocksPort)
            reachable to if (reachable) "Tor SOCKS5 · ${settings.orbotBridges.count { it.enabled }} köprü" else "Orbot SOCKS5 çalışmıyor (varsayılan 9050)"
        }
    }

    /** Starts the selected fallback and returns its concrete upstream route. */
    fun activate(mode: TransportMode): FallbackDecision? {
        val settings = settingsProvider()
        val (available, detail) = availability(mode, settings)
        if (!available) {
            log("${mode.label} kullanılamıyor: $detail")
            refresh()
            return null
        }
        val route = when (mode) {
            TransportMode.ZAPRET -> UpstreamRoute.Direct
            TransportMode.DNSCRYPT -> {
                dns.start(settings)
                if (!dns.isRunning()) {
                    log("DNSCrypt-proxy başlatılamadı: ${dns.lastError}")
                    refresh()
                    return null
                }
                UpstreamRoute.LocalDns(dns.listenHost, dns.listenPort)
            }
            TransportMode.PSIPHON -> UpstreamRoute.Socks5("127.0.0.1", settings.psiphonSocksPort)
            TransportMode.ORBOT -> UpstreamRoute.Socks5("127.0.0.1", settings.orbotSocksPort)
            TransportMode.WARP -> return null
        }
        activeMode = mode
        activeDecision = FallbackDecision(mode, route, detail)
        refresh()
        log("Aktif aktarım: ${mode.label} — $detail")
        return activeDecision
    }

    /** Called after a real probe/connection failure; tries the remaining chain. */
    fun activateNext(): FallbackDecision? {
        val settings = settingsProvider()
        val start = settings.fallbackOrder.indexOf(activeMode)
        val ordered = settings.fallbackOrder.drop(start + 1) + settings.fallbackOrder.take(start)
        for (mode in ordered) {
            if (mode == TransportMode.ZAPRET || mode == activeMode) continue
            val decision = activate(mode) ?: continue
            return decision
        }
        return null
    }

    fun route(destinationPort: Int): UpstreamRoute = FallbackPolicy.routeFor(
        activeMode,
        activeDecision,
        destinationPort
    ) ?: UpstreamRoute.Direct

    fun stop() {
        dns.stop()
        activeDecision = null
        activeMode = TransportMode.ZAPRET
        refresh()
    }

    fun openCompanion(mode: TransportMode) {
        val companion = when (mode) {
            TransportMode.WARP -> companions.warp
            TransportMode.PSIPHON -> companions.psiphon
            TransportMode.ORBOT -> companions.orbot
            else -> return
        }
        companions.open(companion)
    }
}
