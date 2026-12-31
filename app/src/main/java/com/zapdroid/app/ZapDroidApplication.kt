package com.zapdroid.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class ZapDroidApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val vpn = NotificationChannel(
            ZapDroidApplication.CHANNEL_VPN,
            getString(R.string.notification_channel_vpn),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_vpn_description)
            setShowBadge(false)
        }
        val checks = NotificationChannel(
            ZapDroidApplication.CHANNEL_CHECKS,
            getString(R.string.notification_channel_check),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_check_description)
        }
        manager.createNotificationChannels(listOf(vpn, checks))
    }

    companion object {
        const val CHANNEL_VPN = "vpn"
        const val CHANNEL_CHECKS = "checks"
    }
}
