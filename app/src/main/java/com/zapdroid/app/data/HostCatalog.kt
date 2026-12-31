package com.zapdroid.app.data

/** Discord & Roblox ve sık bloklanan diğer servislerin doğrulama hedefleri. */
object HostCatalog {

    data class Target(val host: String, val port: Int = 443, val path: String = "/", val label: String = host)

    val DISCORD = listOf(
        Target("discord.com", path = "/api/v9/users/@me", label = "discord.com (API)"),
        Target("discord.gg", path = "/", label = "discord.gg (Davet)"),
        Target("cdn.discordapp.com", path = "/", label = "cdn.discordapp.com (CDN)"),
        Target("media.discordapp.net", path = "/", label = "media.discordapp.net"),
        Target("gateway.discord.gg", path = "/", label = "gateway.discord.gg (Ses/Sozbet)"),
        Target("voice.discord.gg", path = "/", label = "voice.discord.gg (Ses)")
    )

    val ROBLOX = listOf(
        Target("www.roblox.com", path = "/", label = "roblox.com"),
        Target("api.roblox.com", path = "/", label = "api.roblox.com"),
        Target("assetdelivery.roblox.com", path = "/v1/", label = "assetdelivery.roblox.com"),
        Target("clientsettingscdn.roblox.com", path = "/", label = "clientsettingscdn.roblox.com"),
        Target("setup.rbxcdn.com", path = "/", label = "setup.rbxcdn.com"),
        Target("rbxcdn.com", path = "/", label = "rbxcdn.com")
    )

    val EXTRA = listOf(
        Target("youtube.com", path = "/", label = "YouTube"),
        Target("www.google.com", path = "/", label = "Google"),
        Target("telegram.org", path = "/", label = "Telegram"),
        Target("x.com", path = "/", label = "X / Twitter"),
        Target("instagram.com", path = "/", label = "Instagram"),
        Target("openai.com", path = "/", label = "OpenAI")
    )

    val ALL: List<Target> get() = DISCORD + ROBLOX + EXTRA

    /** Discord ve Roblox için varsayılan blok kontrolü hedefleri. */
    val DEFAULT_BLOCKCHECK: List<Target> get() = listOf(
        DISCORD[0], DISCORD[1], DISCORD[2],
        ROBLOX[0], ROBLOX[2], ROBLOX[5]
    )

    /** Ana domain ve alt domain eşleşmesi için normalize edilmiş anahtar. */
    fun registrableDomain(host: String): String {
        val lower = host.lowercase().trimEnd('.')
        val parts = lower.split('.')
        return when {
            parts.size <= 2 -> lower
            parts.takeLast(2).any { it.length <= 3 && it != "com" && it != "net" && it != "org" } ->
                parts.takeLast(3).joinToString(".")
            else -> parts.takeLast(2).joinToString(".")
        }
    }
}
