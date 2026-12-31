package com.zapdroid.app

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zapdroid.app.data.SettingsRepository
import com.zapdroid.app.data.Strategies
import com.zapdroid.app.data.StrategyScore
import com.zapdroid.app.data.TransportMode
import com.zapdroid.app.data.ZapSettings
import com.zapdroid.app.network.BlockcheckScanner
import com.zapdroid.app.network.CompanionManagers
import com.zapdroid.app.network.SiteChecker
import com.zapdroid.app.vpn.VpnStateStore
import com.zapdroid.app.vpn.ZapVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ZapViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    private val scanner = BlockcheckScanner()
    private val siteChecker = SiteChecker()
    private val companions = CompanionManagers(application)

    private val mutableSettings = MutableStateFlow(ZapSettings())
    val settings: StateFlow<ZapSettings> = mutableSettings.asStateFlow()
    val vpn = VpnStateStore.state
    private val mutableScores = MutableStateFlow<List<StrategyScore>>(emptyList())
    val scores: StateFlow<List<StrategyScore>> = mutableScores.asStateFlow()

    init {
        viewModelScope.launch {
            repository.flow.collect { value ->
                mutableSettings.value = value
            }
        }
    }

    fun updateSettings(transform: (ZapSettings) -> ZapSettings) {
        viewModelScope.launch {
            repository.update { current ->
                val requested = transform(current)
                if (requested.engine != current.engine && requested.strategyId == current.strategyId) {
                    requested.copy(strategyId = Strategies.bestFor(requested.engine).id)
                } else requested
            }
        }
    }

    fun startVpn() {
        val intent = Intent(getApplication(), ZapVpnService::class.java).setAction(ZapVpnService.ACTION_START)
        getApplication<Application>().startForegroundService(intent)
        if (mutableSettings.value.autoBlockcheck) runBlockcheck()
    }

    fun stopVpn() {
        getApplication<Application>().startService(
            Intent(getApplication(), ZapVpnService::class.java).setAction(ZapVpnService.ACTION_STOP)
        )
    }

    fun requestFallback(mode: TransportMode) {
        val intent = Intent(getApplication(), ZapVpnService::class.java)
            .setAction(ZapVpnService.ACTION_FALLBACK)
            .putExtra(ZapVpnService.EXTRA_MODE, mode.name)
        getApplication<Application>().startService(intent)
    }

    fun openCompanion(mode: TransportMode) {
        when (mode) {
            TransportMode.WARP -> companions.open(companions.warp)
            TransportMode.PSIPHON -> companions.open(companions.psiphon)
            TransportMode.ORBOT -> companions.open(companions.orbot)
            else -> return
        }
    }

    fun runBlockcheck() {
        if (vpn.value.scanRunning) return
        VpnStateStore.update { it.copy(scanRunning = true, message = "Blockcheck çalışıyor") }
        viewModelScope.launch {
            try {
                val current = settings.value
                val result = withContext(Dispatchers.IO) {
                    scanner.scan(current.engine, Strategies.forEngine(current.engine))
                }
                mutableScores.value = result
                val best = result.firstOrNull()
                if (best != null && current.autoStrategy) {
                    updateSettings { it.copy(strategyId = best.strategyId, lastBlockcheckAt = System.currentTimeMillis()) }
                } else {
                    updateSettings { it.copy(lastBlockcheckAt = System.currentTimeMillis()) }
                }
                VpnStateStore.update {
                    it.copy(
                        scanRunning = false,
                        message = "Blockcheck tamamlandı · ${result.firstOrNull()?.passed ?: 0}/3 başarılı profil"
                    )
                }
            } catch (error: Exception) {
                VpnStateStore.update { it.copy(scanRunning = false, message = "Blockcheck hatası: ${error.message}") }
            }
        }
    }

    fun checkSites() {
        if (vpn.value.scanRunning) return
        VpnStateStore.update { it.copy(scanRunning = true, message = "Discord ve Roblox kontrol ediliyor") }
        viewModelScope.launch {
            try {
                val reports = withContext(Dispatchers.IO) { siteChecker.checkAll() }
                VpnStateStore.update {
                    it.copy(
                        reports = reports,
                        scanRunning = false,
                        message = "Site kontrolleri tamamlandı"
                    )
                }
                updateSettings { it.copy(lastBlockcheckAt = System.currentTimeMillis()) }
            } catch (error: Exception) {
                VpnStateStore.update { it.copy(scanRunning = false, message = "Site kontrolü hatası: ${error.message}") }
            }
        }
    }

    fun manualScan(host: String) {
        VpnStateStore.update { it.copy(manualHost = host, manualResult = null, message = "Manuel tarama çalışıyor") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { siteChecker.manualScan(host) }
            VpnStateStore.update {
                it.copy(manualResult = result, message = if (result.ok) "Manuel tarama başarılı" else "Manuel taramada engel/hata tespit edildi")
            }
        }
    }

    fun setManualHost(host: String) = VpnStateStore.update { it.copy(manualHost = host) }

    fun refreshFallbacks() {
        getApplication<Application>().startService(
            Intent(getApplication(), ZapVpnService::class.java).setAction(ZapVpnService.ACTION_REFRESH)
        )
    }

    suspend fun currentSettings(): ZapSettings = settings.first()
}
