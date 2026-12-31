package com.zapdroid.app.network

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.zapdroid.app.data.BridgeType
import com.zapdroid.app.data.TorBridge
import java.net.InetSocketAddress
import java.net.Socket

/** Detection and launch helpers for free companion VPN apps. No root or paid SDK is used. */
class CompanionManagers(private val context: Context) {
    data class Companion(val packageName: String, val label: String, val socksPort: Int? = null)

    val warp = Companion("com.cloudflare.warp", "Cloudflare WARP")
    val psiphon = Companion("ca.psiphon3.subscription", "Psiphon", 1080)
    val orbot = Companion("org.torproject.android", "Orbot", 9050)

    fun isInstalled(companion: Companion): Boolean = runCatching {
        context.packageManager.getApplicationInfo(companion.packageName, 0)
    }.isSuccess

    fun isSocksReachable(companion: Companion, port: Int? = companion.socksPort): Boolean {
        val targetPort = port ?: return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", targetPort), 650)
                true
            }
        }.getOrDefault(false)
    }

    fun open(companion: Companion) {
        val launch = context.packageManager.getLaunchIntentForPackage(companion.packageName)
        val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${companion.packageName}"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${companion.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(web) }
        }
    }

    fun bridgeLines(bridges: List<TorBridge>): String = bridges
        .filter { it.enabled && it.line.isNotBlank() }
        .joinToString("\n") { bridge -> "${bridge.type.scheme} ${bridge.line}" }
}
