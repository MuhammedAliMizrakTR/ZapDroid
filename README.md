# ZapDroid 1.0 “Ani-Girl”

ZapDroid, reklam veya ücretli özellik içermeyen, açık kaynaklı bir Android VPN ve ağ tanı aracıdır. Root istemez; bağlantı Android’in **VpnService** izniyle kurulur. Arayüz Material 3 Expressive renk, şekil ve hareket dilini kullanır.

## Öne çıkanlar

- Zapret 1 ve Zapret 2 profil setleri arasında seçim
- TLS ClientHello/HTTP bölme, disorder, sahte paket, TLS kayıt parçalama ve QUIC desync profilleri
- ECH/GREASE, ClientHello padding ve JA3/JA4 çeşitlendirme kontrolleri
- Otomatik blockcheck ve manuel DNS/TCP/TLS/HTTP taraması
- Discord ve Roblox için ayrı alan adı raporları
- DNSCrypt-proxy yapılandırması: en yakın resolver, ülke veya özel resolver listesi
- Sıralı yedek aktarım: Zapret → DNSCrypt-proxy → Cloudflare WARP → Psiphon → Orbot/Tor
- Orbot için Vanilla, obfs4, WebTunnel, Snowflake, Meek ve Lyrebird bridge alanları
- Lightning + Android robotu adaptive icon, koyu/aydınlık tema
- `%100 ücretsiz`, reklamsız ve GPLv3

## Sistem gereksinimleri

- Android 8.0 (API 26) veya newer
- İlk bağlantıda Android’in VPN izin ekranı
- Derleme için JDK 17, Android SDK Platform 37 ve Gradle 9.3.1

## Derleme

```bash
# Opsiyonel native DNSCrypt bileşenleri (CI bu adımı otomatik yapar)
bash scripts/fetch-dnscrypt.sh

# Testler ve debug APK
./gradlew testDebugUnitTest assembleDebug
```

APK çıktısı `app/build/outputs/apk/` altındadır. `scripts/fetch-dnscrypt.sh`, resmi DNSCrypt 2.1.22 Android arşivlerini SHA-256 değerlerine karşı doğrular ve üretilemeyen ikili dosyaları Git’e eklemez. Native bileşen olmadan da uygulama derlenir; DNSCrypt kademesi “bileşen eksik” olarak raporlanır.

## Kullanım

1. **VPN’i başlat** düğmesine dokunun ve Android izin ekranını onaylayın.
2. **Motorlar** sekmesinden Zapret 1/2 ve desync profilini seçin.
3. **Kontroller** sekmesinde blockcheck, Discord/Roblox raporu veya manuel alan adı taraması çalıştırın.
4. **Yedekler** sekmesinde aktif kademeyi ve companion uygulamasının durumunu izleyin.
5. **Gelişmiş** sekmesinde TLS/ECH, DNS, Psiphon ve Tor bridge ayarlarını düzenleyin.

Uygulama kendi UID’sini TUN rotalarından çıkarır; böylece upstream soketleri tünele geri dönmez. Kill switch etkinse kullanılmayan yedek kademesi sessizce düz bağlantıya düşmez.

## Önemli teknik sınırlar

Bu sürümün root gerektirmeyen mimarisi NFQUEUE/Lua çekirdeğini taklit etmez. Zapret profilleri, Android TUN üzerinden socket/TLS seviyesinde uyarlanmış desync davranışlarıdır; kök erişimi gerektiren özgün `nfqws`/`nfqws2` Lua motorlarıyla birebir aynı değildir. Gerçek ECH şifrelemesi, cihazın TLS yığını ve sunucunun ECHConfigList desteğine bağlıdır; GREASE ECH bir gizlilik sinyalidir, tam ECH handshake garantisi değildir.

DNSCrypt-proxy native executable, APK’nın read-only `nativeLibraryDir` alanına paketlenir ve writable klasörden çalıştırılmaz. WARP, Psiphon ve Orbot için otomatik tünel aktarımı, ilgili native motor veya companion uygulamasının yerel SOCKS5 servisini gerektirir. Companion uygulaması kurulu olsa bile SOCKS servisi çalışmıyorsa kademeler **hazır** olarak işaretlenmez. Psiphon ülke seçimi companion uygulamasında da eşleştirilmelidir. Bu sınırlamalar, bir yedek kademe başarısız olduğunda trafiğin fark edilmeden düz bağlantıya düşmemesi için bilinçli olarak fail-closed davranır.

## Gizlilik

ZapDroid reklam SDK’sı, analiz servisi veya ücretli API içermez. Varsayılan Zapret trafiği üçüncü taraf bir proxy sunucusuna gönderilmez. DNSCrypt resolver listesi resmi DNSCrypt projesinin GitHub kaynağından indirilebilir; companion uygulamaları kendi gizlilik politikalarına tabidir. Uygulama günlükleri yalnızca cihazda tutulur.

## Lisans ve üçüncü taraf bileşenler

Proje GPLv3 lisanslıdır. DNSCrypt-proxy, WireGuard/WARP, Psiphon ve Tor/Orbot bileşenlerinin kendi lisans ve hizmet koşulları geçerlidir. Ayrıntılar için `THIRD_PARTY_NOTICES.md` dosyasına bakın.

## Sürüm

**1.0 — Ani-Girl** · `applicationId: com.zapdroid.app` · `versionCode: 1`
