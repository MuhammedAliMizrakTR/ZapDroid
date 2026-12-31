package com.zapdroid.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.zapdroid.app.network.FallbackDecision
import com.zapdroid.app.network.FallbackPolicy

class StrategiesTest {
    @Test
    fun `both engines expose selectable profiles`() {
        assertTrue(Strategies.ZAPRET_1.size >= 3)
        assertTrue(Strategies.ZAPRET_2.size >= 3)
        assertEquals(ZapretEngine.ZAPRET_1, Strategies.ZAPRET_1.first().engine)
        assertEquals(ZapretEngine.ZAPRET_2, Strategies.ZAPRET_2.first().engine)
    }

    @Test
    fun `fallback policy never routes non-DNS traffic to local DNS`() {
        val decision = FallbackDecision(
            TransportMode.DNSCRYPT,
            com.zapdroid.app.network.UpstreamRoute.LocalDns("127.0.0.1", 5353),
            "test"
        )
        assertEquals(
            com.zapdroid.app.network.UpstreamRoute.Direct,
            FallbackPolicy.routeFor(TransportMode.DNSCRYPT, decision, 443)
        )
        assertEquals(
            decision.route,
            FallbackPolicy.routeFor(TransportMode.DNSCRYPT, decision, 53)
        )
    }
}
