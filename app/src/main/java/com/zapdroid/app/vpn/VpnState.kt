package com.zapdroid.app.vpn

import com.zapdroid.app.data.ProbeResult
import com.zapdroid.app.data.SiteCheckReport
import com.zapdroid.app.data.TransportMode
import com.zapdroid.app.data.TunnelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class FallbackStatus(
    val mode: TransportMode,
    val available: Boolean,
    val detail: String,
    val active: Boolean = false
)

data class VpnSnapshot(
    val state: TunnelState = TunnelState.STOPPED,
    val activeTransport: TransportMode = TransportMode.ZAPRET,
    val activeStrategy: String = "",
    val message: String = "Hazır",
    val receivedBytes: Long = 0L,
    val sentBytes: Long = 0L,
    val fallbacks: List<FallbackStatus> = emptyList(),
    val reports: List<SiteCheckReport> = emptyList(),
    val scanRunning: Boolean = false,
    val manualHost: String = "",
    val manualResult: ProbeResult? = null,
    val logs: List<String> = emptyList()
) {
    val isRunning: Boolean get() = state == TunnelState.ACTIVE || state == TunnelState.FAILOVER || state == TunnelState.STARTING
}

/** Process-local state shared by the foreground service and the Compose view model. */
object VpnStateStore {
    private val mutable = MutableStateFlow(VpnSnapshot())
    val state: StateFlow<VpnSnapshot> = mutable.asStateFlow()

    fun update(transform: (VpnSnapshot) -> VpnSnapshot) = mutable.update(transform)
    fun reset() = mutable.update { VpnSnapshot() }
    fun log(message: String) = update { current ->
        current.copy(logs = (current.logs + message).takeLast(80))
    }
}
