package com.zapdroid.app.network

import java.net.InetAddress
import java.net.UnknownHostException

object NetworkSecurity {
    /** Private, loopback, link-local and otherwise non-public addresses fail closed. */
    fun isPublicAddress(address: String): Boolean = runCatching {
        val inet = InetAddress.getByName(address)
        !inet.isAnyLocalAddress && !inet.isLoopbackAddress && !inet.isLinkLocalAddress &&
            !inet.isSiteLocalAddress && !inet.isMulticastAddress && !inet.isUniqueLocalAddress &&
            !inet.hostAddress.startsWith("100.64.") && !inet.hostAddress.startsWith("169.254.")
    }.getOrDefault(false)

    fun isPrivateIpLiteral(host: String): Boolean = runCatching {
        val inet = InetAddress.getByName(host)
        inet.isLoopbackAddress || inet.isSiteLocalAddress || inet.isLinkLocalAddress ||
            inet.isAnyLocalAddress || inet.isUniqueLocalAddress
    }.getOrDefault(false)

    fun validHost(host: String): Boolean {
        val value = host.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore(':').trimEnd('.')
        if (value.length < 3 || value.length > 253 || value.any { it.isWhitespace() }) return false
        if (value.contains("..")) return false
        return runCatching { InetAddress.getByName(value) }.isSuccess || value.contains('.')
    }
}
