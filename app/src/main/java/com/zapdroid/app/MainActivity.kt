package com.zapdroid.app

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.zapdroid.app.ui.ZapDroidApp
import com.zapdroid.app.ui.theme.ZapDroidTheme
import com.zapdroid.app.vpn.VpnStateStore

class MainActivity : ComponentActivity() {
    private val viewModel: ZapViewModel by viewModels()
    private val vpnConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.startVpn()
        else VpnStateStore.update { it.copy(message = "VPN izni verilmedi") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZapDroidTheme {
                ZapDroidApp(viewModel = viewModel, onToggleVpn = ::toggleVpn)
            }
        }
    }

    private fun toggleVpn() {
        if (VpnStateStore.state.value.isRunning) {
            viewModel.stopVpn()
            return
        }
        val consent = VpnService.prepare(this)
        if (consent == null) viewModel.startVpn()
        else vpnConsent.launch(consent)
    }
}
