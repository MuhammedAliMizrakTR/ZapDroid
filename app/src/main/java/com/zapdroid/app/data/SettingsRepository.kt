package com.zapdroid.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("zapdroid_preferences")

data class ZapSettings(
    val engine: ZapretEngine = ZapretEngine.ZAPRET_2,
    val strategyId: String = Strategies.bestFor(ZapretEngine.ZAPRET_2).id,
    val autoStrategy: Boolean = true,
    val autoBlockcheck: Boolean = true,
    val autoFailover: Boolean = true,
    val tlsTricks: Boolean = true,
    val echEnabled: Boolean = true,
    val echGrease: Boolean = true,
    val ja3Randomize: Boolean = true,
    val tlsPadding: Int = 32,
    val quicDesync: Boolean = true,
    val dnsSelection: DnsSelection = DnsSelection.NEAREST,
    val dnsCountry: String = "DE",
    val dnsCustomServers: String = "",
    val fallbackOrder: List<TransportMode> = TransportMode.entries.toList(),
    val warpEnabled: Boolean = true,
    val psiphonEnabled: Boolean = true,
    val psiphonCountry: String = "AUTO",
    val psiphonSocksPort: Int = 1080,
    val orbotEnabled: Boolean = true,
    val orbotSocksPort: Int = 9050,
    val orbotBridges: List<TorBridge> = emptyList(),
    val killSwitch: Boolean = true,
    val excludedApps: Set<String> = emptySet(),
    val autoStartOnBoot: Boolean = false,
    val lastBlockcheckAt: Long = 0L,
    val lastWifiStrategyId: String? = null,
    val lastMobileStrategyId: String? = null
) {
    val activeStrategy: DesyncStrategy
        get() = Strategies.byId(strategyId) ?: Strategies.bestFor(engine)
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ENGINE = stringPreferencesKey("engine")
        val STRATEGY = stringPreferencesKey("strategy_id")
        val AUTO_STRATEGY = booleanPreferencesKey("auto_strategy")
        val AUTO_BLOCKCHECK = booleanPreferencesKey("auto_blockcheck")
        val AUTO_FAILOVER = booleanPreferencesKey("auto_failover")
        val TLS_TRICKS = booleanPreferencesKey("tls_tricks")
        val ECH = booleanPreferencesKey("ech_enabled")
        val ECH_GREASE = booleanPreferencesKey("ech_grease")
        val JA3 = booleanPreferencesKey("ja3_randomize")
        val TLS_PADDING = intPreferencesKey("tls_padding")
        val QUIC_DESYNC = booleanPreferencesKey("quic_desync")
        val DNS_SELECTION = stringPreferencesKey("dns_selection")
        val DNS_COUNTRY = stringPreferencesKey("dns_country")
        val DNS_CUSTOM = stringPreferencesKey("dns_custom_servers")
        val FALLBACK_ORDER = stringPreferencesKey("fallback_order")
        val WARP = booleanPreferencesKey("warp_enabled")
        val PSIPHON = booleanPreferencesKey("psiphon_enabled")
        val PSIPHON_COUNTRY = stringPreferencesKey("psiphon_country")
        val PSIPHON_PORT = intPreferencesKey("psiphon_socks_port")
        val ORBOT = booleanPreferencesKey("orbot_enabled")
        val ORBOT_PORT = intPreferencesKey("orbot_socks_port")
        val ORBOT_BRIDGES = stringPreferencesKey("orbot_bridges")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        val EXCLUDED_APPS = stringSetPreferencesKey("excluded_apps")
        val AUTO_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val LAST_BLOCKCHECK = longPreferencesKey("last_blockcheck_at")
        val WIFI_STRATEGY = stringPreferencesKey("last_wifi_strategy")
        val MOBILE_STRATEGY = stringPreferencesKey("last_mobile_strategy")
    }

    val flow: Flow<ZapSettings> = context.dataStore.data.map { read(it) }

    suspend fun update(transform: (ZapSettings) -> ZapSettings) {
        context.dataStore.edit { preferences ->
            write(preferences, transform(read(preferences)))
        }
    }

    private fun read(p: Preferences): ZapSettings {
        val engine = p[Keys.ENGINE]?.let { runCatching { ZapretEngine.valueOf(it) }.getOrNull() }
            ?: ZapretEngine.ZAPRET_2
        return ZapSettings(
            engine = engine,
            strategyId = p[Keys.STRATEGY] ?: Strategies.bestFor(engine).id,
            autoStrategy = p[Keys.AUTO_STRATEGY] ?: true,
            autoBlockcheck = p[Keys.AUTO_BLOCKCHECK] ?: true,
            autoFailover = p[Keys.AUTO_FAILOVER] ?: true,
            tlsTricks = p[Keys.TLS_TRICKS] ?: true,
            echEnabled = p[Keys.ECH] ?: true,
            echGrease = p[Keys.ECH_GREASE] ?: true,
            ja3Randomize = p[Keys.JA3] ?: true,
            tlsPadding = p[Keys.TLS_PADDING] ?: 32,
            quicDesync = p[Keys.QUIC_DESYNC] ?: true,
            dnsSelection = p[Keys.DNS_SELECTION]?.let { runCatching { DnsSelection.valueOf(it) }.getOrNull() }
                ?: DnsSelection.NEAREST,
            dnsCountry = p[Keys.DNS_COUNTRY] ?: "DE",
            dnsCustomServers = p[Keys.DNS_CUSTOM] ?: "",
            fallbackOrder = decodeOrder(p[Keys.FALLBACK_ORDER]),
            warpEnabled = p[Keys.WARP] ?: true,
            psiphonEnabled = p[Keys.PSIPHON] ?: true,
            psiphonCountry = p[Keys.PSIPHON_COUNTRY] ?: "AUTO",
            psiphonSocksPort = p[Keys.PSIPHON_PORT] ?: 1080,
            orbotEnabled = p[Keys.ORBOT] ?: true,
            orbotSocksPort = p[Keys.ORBOT_PORT] ?: 9050,
            orbotBridges = decodeBridges(p[Keys.ORBOT_BRIDGES]),
            killSwitch = p[Keys.KILL_SWITCH] ?: true,
            excludedApps = p[Keys.EXCLUDED_APPS] ?: emptySet(),
            autoStartOnBoot = p[Keys.AUTO_BOOT] ?: false,
            lastBlockcheckAt = p[Keys.LAST_BLOCKCHECK] ?: 0L,
            lastWifiStrategyId = p[Keys.WIFI_STRATEGY],
            lastMobileStrategyId = p[Keys.MOBILE_STRATEGY]
        )
    }

    private fun write(p: MutablePreferences, s: ZapSettings) {
        p[Keys.ENGINE] = s.engine.name
        p[Keys.STRATEGY] = s.strategyId
        p[Keys.AUTO_STRATEGY] = s.autoStrategy
        p[Keys.AUTO_BLOCKCHECK] = s.autoBlockcheck
        p[Keys.AUTO_FAILOVER] = s.autoFailover
        p[Keys.TLS_TRICKS] = s.tlsTricks
        p[Keys.ECH] = s.echEnabled
        p[Keys.ECH_GREASE] = s.echGrease
        p[Keys.JA3] = s.ja3Randomize
        p[Keys.TLS_PADDING] = s.tlsPadding
        p[Keys.QUIC_DESYNC] = s.quicDesync
        p[Keys.DNS_SELECTION] = s.dnsSelection.name
        p[Keys.DNS_COUNTRY] = s.dnsCountry
        p[Keys.DNS_CUSTOM] = s.dnsCustomServers
        p[Keys.FALLBACK_ORDER] = s.fallbackOrder.joinToString(",") { it.name }
        p[Keys.WARP] = s.warpEnabled
        p[Keys.PSIPHON] = s.psiphonEnabled
        p[Keys.PSIPHON_COUNTRY] = s.psiphonCountry
        p[Keys.PSIPHON_PORT] = s.psiphonSocksPort
        p[Keys.ORBOT] = s.orbotEnabled
        p[Keys.ORBOT_PORT] = s.orbotSocksPort
        p[Keys.ORBOT_BRIDGES] = s.orbotBridges.joinToString("\n") { "${it.type.name}|${it.line.replace('\n', ' ')}" }
        p[Keys.KILL_SWITCH] = s.killSwitch
        p[Keys.EXCLUDED_APPS] = s.excludedApps
        p[Keys.AUTO_BOOT] = s.autoStartOnBoot
        p[Keys.LAST_BLOCKCHECK] = s.lastBlockcheckAt
        if (s.lastWifiStrategyId == null) p.remove(Keys.WIFI_STRATEGY) else p[Keys.WIFI_STRATEGY] = s.lastWifiStrategyId
        if (s.lastMobileStrategyId == null) p.remove(Keys.MOBILE_STRATEGY) else p[Keys.MOBILE_STRATEGY] = s.lastMobileStrategyId
    }

    private fun decodeOrder(raw: String?): List<TransportMode> {
        if (raw.isNullOrBlank()) return TransportMode.entries.toList()
        val parsed = raw.split(',').mapNotNull { runCatching { TransportMode.valueOf(it.trim()) }.getOrNull() }
        return (parsed + TransportMode.entries).distinct()
    }

    private fun decodeBridges(raw: String?): List<TorBridge> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split("|", limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val type = runCatching { BridgeType.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
            TorBridge(type, parts[1])
        }
    }
}
