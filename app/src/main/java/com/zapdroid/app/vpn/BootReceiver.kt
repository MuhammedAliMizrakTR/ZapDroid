package com.zapdroid.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.zapdroid.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val appContext = context.applicationContext
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            val settings = SettingsRepository(appContext).flow.first()
            if (!settings.autoStartOnBoot) return@launch
            // Android still requires the user to grant VPN consent after a reboot on
            // many devices. Starting the service is safe; establish() will fail
            // closed and the UI will explain if consent is no longer valid.
            val serviceIntent = Intent(appContext, ZapVpnService::class.java).apply {
                action = ZapVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(serviceIntent)
            } else {
                appContext.startService(serviceIntent)
            }
        }
    }
}
