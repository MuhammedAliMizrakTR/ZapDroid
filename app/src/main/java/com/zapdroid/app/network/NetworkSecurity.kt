package com.zapdroid.app.network

import java.net.InetAddress
import java.net.UnknownHostException

object NetworkSecurity {
    /** Private, loopback, link-local and otherwise non-public addresses fail closed. */
    fun isPublicAddress(address: String): Boolean = runCatching {
        val inet = InetAddress.getByName(address)
        !inet.isAnyLocalAddress && !inet.isLoopbackAddress && !inet.isLinkLocalAddress &&
            !inet.isSiteLocalAddress && !inet.isMulticastAddress && !isUniqueLocal(inet) &&
            !inet.hostAddress.startsWith("100.64.") && !inet.hostAddress.startsWith("169.254.")
    }.getOrDefault(false)

    fun isPrivateIpLiteral(host: String): Boolean = runCatching {
        val inet = InetAddress.getByName(host)
        inet.isLoopbackAddress || inet.isSiteLocalAddress || inet.isLinkLocalAddress ||
            inet.isAnyLocalAddress || isUniqueLocal(inet)
    }.getOrDefault(false)

    private fun isUniqueLocal(address: InetAddress): Boolean {
        val bytes = address.address
        // IPv6 unique-local addresses use fc00::/7 (first byte fc or fd).
        return bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC
    }

    fun validHost(host: String): Boolean {
        val value = host.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore(':').trimEnd('.')
        if (value.length < 3 || value.length > 253 || value.any { it.isWhitespace() }) return false
        if (value.contains("..")) return false
        return runCatching { InetAddress.getByName(value) }.isSuccess || value.contains('.')
    }
}
