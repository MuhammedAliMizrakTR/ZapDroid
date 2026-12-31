package com.zapdroid.app.network

import com.zapdroid.app.data.TransportMode

sealed interface UpstreamRoute {
    data object Direct : UpstreamRoute
    data class Socks5(val host: String, val port: Int) : UpstreamRoute
    data class LocalDns(val host: String, val port: Int) : UpstreamRoute
}

data class FallbackDecision(
    val mode: TransportMode,
    val route: UpstreamRoute,
    val detail: String
)

/** A route is never silently downgraded to Direct when a fallback fails. */
object FallbackPolicy {
    fun routeFor(mode: TransportMode, decision: FallbackDecision?, destinationPort: Int): UpstreamRoute? {
        val selected = decision ?: return UpstreamRoute.Direct
        return when (selected.mode) {
            TransportMode.ZAPRET -> UpstreamRoute.Direct
            TransportMode.DNSCRYPT -> if (destinationPort == 53) selected.route else UpstreamRoute.Direct
            TransportMode.WARP, TransportMode.PSIPHON, TransportMode.ORBOT -> selected.route
        }
    }
}
