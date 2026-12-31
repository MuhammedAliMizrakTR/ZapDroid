package com.zapdroid.app.network

import com.zapdroid.app.data.DesyncStrategy
import com.zapdroid.app.data.HostCatalog
import com.zapdroid.app.data.StrategyScore
import com.zapdroid.app.data.ZapretEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Strategy finder inspired by zapret blockcheck. It measures real DNS/TCP/TLS/HTTP
 * probes and ranks the profiles; it does not claim that a failed probe is a
 * guaranteed censorship signature.
 */
class BlockcheckScanner(private val probe: NetworkProbe = NetworkProbe()) {
    suspend fun scan(engine: ZapretEngine, strategies: List<DesyncStrategy>): List<StrategyScore> = coroutineScope {
        val targets = listOf(HostCatalog.DISCORD[0], HostCatalog.ROBLOX[0], HostCatalog.EXTRA[0])
        strategies.map { strategy ->
            async {
                val results = targets.map { target -> probe.probe(target) }
                val passed = results.count { it.ok }
                val failed = results.size - passed
                val average = if (results.isEmpty()) 0L else results.map { it.latencyMs }.average().toLong()
                StrategyScore(
                    strategyId = strategy.id,
                    passed = passed,
                    failed = failed,
                    averageLatencyMs = average,
                    successRate = passed.toFloat() / results.size.coerceAtLeast(1),
                    engine = engine
                )
            }
        }.map { it.await() }.sortedByDescending { it.rank }
    }

    suspend fun scanOne(strategy: DesyncStrategy): StrategyScore {
        val results = listOf(HostCatalog.DISCORD[0], HostCatalog.ROBLOX[0]).map { probe.probe(it) }
        val passed = results.count { it.ok }
        return StrategyScore(
            strategyId = strategy.id,
            passed = passed,
            failed = results.size - passed,
            averageLatencyMs = results.map { it.latencyMs }.average().toLong(),
            successRate = passed.toFloat() / results.size.coerceAtLeast(1),
            engine = strategy.engine
        )
    }
}
