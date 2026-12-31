package com.zapdroid.app.data

/**
 * Zapret 1 (nfqws/tpws) ve Zapret 2 (nfqws2/Lua) strateji katalogları.
 * Root gerektiren NFQUEUE paket bayrakları yerine, Android VpnService TUN
 * üzerinde eşdeğer soket-seviyesi desync (split / disorder / fake / tlsrec)
 * uygulanır. Host filtreleri Discord, Roblox ve özel listelerle eşleşir.
 */
object Strategies {

    private val DISCORD_ROBLOX = listOf(
        "discord.com", "discord.gg", "discordapp.com", "discordapp.net",
        "roblox.com", "rbxcdn.com", "roblox.net"
    )

    val ZAPRET_1 = listOf(
        DesyncStrategy(
            id = "z1-split-sni", name = "Split SNI + Fake TLS",
            engine = ZapretEngine.ZAPRET_1,
            description = "ClientHello SNI hizasında bölme ve düşük TTL'li sahte TLS paketi (klasik nfqws).",
            splitMarkers = listOf("sni", "host"),
            fakeCount = 1, fakeTtl = 3,
            tlsPadding = 0,
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Discord", "Roblox", "Önerilen")
        ),
        DesyncStrategy(
            id = "z1-disorder-sni", name = "Disorder SNI",
            engine = ZapretEngine.ZAPRET_1,
            description = "İlk parçayı geciktirip ikinci parçayı önce gönderir (tpws --disorder).",
            splitMarkers = listOf("sniext+1"),
            disorder = true, fakeCount = 1, fakeTtl = 2,
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Discord", "Roblox")
        ),
        DesyncStrategy(
            id = "z1-multisplit", name = "Multisplit + TLS Record",
            engine = ZapretEngine.ZAPRET_1,
            description = "Çoklu parçalama ve TLS kayıt sınırı zorlama (agresif DPI).",
            splitMarkers = listOf("midsld", "sniext+2", "endhost"),
            tlsRecordFragment = 5, fakeCount = 2, fakeTtl = 4,
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Agresif")
        ),
        DesyncStrategy(
            id = "z1-fake-two", name = "2x Fake + OOB",
            engine = ZapretEngine.ZAPRET_1,
            description = "İki sahte ClientHello ile DPI durum makinesini bozar.",
            splitMarkers = listOf("host+1"),
            fakeCount = 2, fakeTtl = 2, disorder = true,
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Discord")
        ),
        DesyncStrategy(
            id = "z1-tlsrec-pad", name = "TLSRec + ClientHello Padding",
            engine = ZapretEngine.ZAPRET_1,
            description = "TLS kayıt parçalama ve ClientHello uzunluk doldurma.",
            splitMarkers = listOf("endsld"),
            tlsRecordFragment = 16, tlsPadding = 64, fakeCount = 1,
            hostFilter = emptyList(),
            tags = listOf("Genel", "ECH dostu")
        )
    )

    val ZAPRET_2 = listOf(
        DesyncStrategy(
            id = "z2-flowseal-main", name = "Flowseal Main (Lua)",
            engine = ZapretEngine.ZAPRET_2,
            description = "Zapret 2 varsayılan Lua profili: multisplit + fake_data + QUIC Initial.",
            splitMarkers = listOf("sniext+1", "midsld"),
            fakeCount = 2, fakeTtl = 3, quicFake = true,
            fakePayload = "fake:tls_client_hello",
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Discord", "Roblox", "Önerilen")
        ),
        DesyncStrategy(
            id = "z2-discord-voice", name = "Discord Voice & QUIC",
            engine = ZapretEngine.ZAPRET_2,
            description = "UDP/QUIC Initial fake ve Discord gateway/voice için TLS desync.",
            splitMarkers = listOf("sni", "host"),
            fakeCount = 1, fakeTtl = 2, quicFake = true,
            fakePayload = "fake:quic_initial",
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Discord", "Ses", "QUIC")
        ),
        DesyncStrategy(
            id = "z2-ech-padding", name = "ECH-Ready Padding + Split",
            engine = ZapretEngine.ZAPRET_2,
            description = "ECH GREASE / ClientHello padding ile SNI gizleme ve kayıt bölme.",
            splitMarkers = listOf("sniext+4"),
            tlsPadding = 128, tlsRecordFragment = 12, fakeCount = 1, fakeTtl = 5,
            hostFilter = emptyList(),
            tags = listOf("ECH", "Gizlilik")
        ),
        DesyncStrategy(
            id = "z2-aggressive-udp", name = "Aggressive TCP+UDP Fake",
            engine = ZapretEngine.ZAPRET_2,
            description = "Yüksek sayıda sahte TLS/QUIC datagramı ve disorder.",
            splitMarkers = listOf("sld", "midsld", "endsld"),
            disorder = true, fakeCount = 3, fakeTtl = 2, quicFake = true,
            hostFilter = DISCORD_ROBLOX,
            tags = listOf("Agresif", "Roblox")
        ),
        DesyncStrategy(
            id = "z2-stealth", name = "Stealth Fragmented Hello",
            engine = ZapretEngine.ZAPRET_2,
            description = "Düşük profilli 8 baytlık TLS kayıt parçaları ve GREASE.",
            splitMarkers = listOf("sniext+1"),
            tlsRecordFragment = 8, tlsPadding = 32, fakeCount = 0,
            hostFilter = emptyList(),
            tags = listOf("Stealth")
        )
    )

    val ALL: List<DesyncStrategy> get() = ZAPRET_1 + ZAPRET_2

    fun forEngine(engine: ZapretEngine): List<DesyncStrategy> =
        if (engine == ZapretEngine.ZAPRET_1) ZAPRET_1 else ZAPRET_2

    fun byId(id: String): DesyncStrategy? = ALL.firstOrNull { it.id == id }

    fun bestFor(engine: ZapretEngine): DesyncStrategy = forEngine(engine).first()
}
