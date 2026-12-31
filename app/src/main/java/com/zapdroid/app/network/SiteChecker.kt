package com.zapdroid.app.network

import com.zapdroid.app.data.HostCatalog
import com.zapdroid.app.data.SiteCheckReport
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class SiteChecker(private val probe: NetworkProbe = NetworkProbe()) {
    suspend fun check(service: String, targets: List<HostCatalog.Target>): SiteCheckReport = coroutineScope {
        val started = System.currentTimeMillis()
        val results = targets.map { target ->
            async { probe.probe(target) }
        }.map { it.await() }
        SiteCheckReport(
            service = service,
            checkedAt = started,
            results = results,
            blockedCount = results.count { !it.ok },
            healthyCount = results.count { it.ok }
        )
    }

    suspend fun manualScan(host: String) = probe.manualScan(host)

    suspend fun checkDiscord(): SiteCheckReport = check("Discord", HostCatalog.DISCORD)
    suspend fun checkRoblox(): SiteCheckReport = check("Roblox", HostCatalog.ROBLOX)
    suspend fun checkAll(): List<SiteCheckReport> = listOf(checkDiscord(), checkRoblox())
}
