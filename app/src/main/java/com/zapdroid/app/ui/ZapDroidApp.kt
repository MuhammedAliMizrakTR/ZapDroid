@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zapdroid.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zapdroid.app.ZapViewModel
import com.zapdroid.app.data.BridgeType
import com.zapdroid.app.data.DesyncStrategy
import com.zapdroid.app.data.DnsSelection
import com.zapdroid.app.data.SiteCheckReport
import com.zapdroid.app.data.Strategies
import com.zapdroid.app.data.StrategyScore
import com.zapdroid.app.data.TransportMode
import com.zapdroid.app.data.TorBridge
import com.zapdroid.app.data.TunnelState
import com.zapdroid.app.data.ZapSettings
import com.zapdroid.app.vpn.FallbackStatus
import com.zapdroid.app.vpn.VpnSnapshot

private enum class Tab(val label: String) {
    HOME("Ana"), ENGINES("Motorlar"), FALLBACKS("Yedekler"), CHECKS("Kontroller"), ADVANCED("Gelişmiş")
}

@Composable
fun ZapDroidApp(viewModel: ZapViewModel, onToggleVpn: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vpn by viewModel.vpn.collectAsStateWithLifecycle()
    val scores by viewModel.scores.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(Tab.HOME) }
    val tabs = Tab.entries

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { destination ->
                    NavigationBarItem(
                        selected = tab == destination,
                        onClick = { tab = destination },
                        icon = {
                            Icon(
                                imageVector = when (destination) {
                                    Tab.HOME -> Icons.Rounded.Home
                                    Tab.ENGINES -> Icons.Rounded.Bolt
                                    Tab.FALLBACKS -> Icons.Rounded.Cloud
                                    Tab.CHECKS -> Icons.Rounded.Shield
                                    Tab.ADVANCED -> Icons.Rounded.Settings
                                },
                                contentDescription = destination.label
                            )
                        },
                        label = { Text(destination.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { AppHeader(vpn) }
            when (tab) {
                Tab.HOME -> homeSection(settings, vpn, onToggleVpn, viewModel)
                Tab.ENGINES -> enginesSection(settings, scores, viewModel)
                Tab.FALLBACKS -> fallbacksSection(settings, vpn, viewModel)
                Tab.CHECKS -> checksSection(vpn, viewModel)
                Tab.ADVANCED -> advancedSection(settings, viewModel)
            }
            item { Footer() }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.homeSection(
    settings: ZapSettings,
    vpn: VpnSnapshot,
    onToggleVpn: () -> Unit,
    viewModel: ZapViewModel
) {
    item { ConnectionHero(settings, vpn, onToggleVpn) }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton(
                text = if (vpn.scanRunning) "Kontrol ediliyor" else "Blockcheck",
                modifier = Modifier.weight(1f),
                enabled = !vpn.scanRunning,
                onClick = viewModel::runBlockcheck
            )
            ActionButton(
                text = "Discord + Roblox",
                modifier = Modifier.weight(1f),
                enabled = !vpn.scanRunning,
                onClick = viewModel::checkSites
            )
        }
    }
    item { SectionTitle("Aktif profil") }
    item {
        val strategy = settings.activeStrategy
        InfoCard(title = strategy.name, subtitle = strategy.description) {
            Text("${settings.engine.label} · ${strategy.tags.joinToString(" · ")}")
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Gelen", formatBytes(vpn.receivedBytes), Modifier.weight(1f))
            StatCard("Giden", formatBytes(vpn.sentBytes), Modifier.weight(1f))
        }
    }
    if (vpn.logs.isNotEmpty()) {
        item { SectionTitle("Son etkinlik") }
        item { LogCard(vpn.logs.takeLast(4).reversed()) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.enginesSection(
    settings: ZapSettings,
    scores: List<StrategyScore>,
    viewModel: ZapViewModel
) {
    item { SectionTitle("Zapret motoru") }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.zapdroid.app.data.ZapretEngine.entries.forEach { engine ->
                FilterChip(
                    selected = settings.engine == engine,
                    onClick = { viewModel.updateSettings { it.copy(engine = engine) } },
                    label = { Text(engine.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    item {
        Text(
            settings.engine.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    item { SectionTitle("Desync profilleri") }
    items(Strategies.forEngine(settings.engine), key = { it.id }) { strategy ->
        StrategyCard(
            strategy = strategy,
            selected = settings.strategyId == strategy.id,
            onSelect = { viewModel.updateSettings { it.copy(strategyId = strategy.id) } }
        )
    }
    item {
        SettingsSwitch("Otomatik en iyi profil", settings.autoStrategy) { checked ->
            viewModel.updateSettings { current -> current.copy(autoStrategy = checked) }
        }
    }
    item {
        SettingsSwitch("Bağlantıda otomatik blockcheck", settings.autoBlockcheck) { checked ->
            viewModel.updateSettings { current -> current.copy(autoBlockcheck = checked) }
        }
    }
    if (scores.isNotEmpty()) {
        item { SectionTitle("Ölçüm sıralaması") }
        items(scores, key = { it.strategyId }) { score ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(score.strategyId, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("${score.passed}/3 · ${score.averageLatencyMs} ms", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.fallbacksSection(
    settings: ZapSettings,
    vpn: VpnSnapshot,
    viewModel: ZapViewModel
) {
    item {
        InfoCard(
            title = "Sırayla yedek aktarım",
            subtitle = "Zapret başarısız olduğunda sırasıyla DNSCrypt, WARP, Psiphon ve Orbot denenir. Kullanılamayan bir kademe sessizce düz bağlantıya düşmez."
        )
    }
    item { SectionTitle("Kademeler") }
    items(vpn.fallbacks, key = { it.mode }) { status ->
        FallbackCard(status, settings, viewModel)
    }
    if (vpn.fallbacks.isEmpty()) {
        item { Text("Yedek durumları VPN servisi başladığında yüklenir.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    item { SectionTitle("Yedek sırası") }
    item {
        Text(
            settings.fallbackOrder.joinToString(" → ") { it.label },
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.checksSection(vpn: VpnSnapshot, viewModel: ZapViewModel) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton("Discord kontrolü", Modifier.weight(1f), !vpn.scanRunning, viewModel::checkSites)
            ActionButton("Yeniden tara", Modifier.weight(1f), !vpn.scanRunning, viewModel::runBlockcheck)
        }
    }
    if (vpn.scanRunning) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
    item { SectionTitle("Discord ve Roblox") }
    if (vpn.reports.isEmpty()) {
        item {
            InfoCard(
                title = "Henüz kontrol yok",
                subtitle = "Discord ve Roblox alan adları için DNS, TCP, TLS ve HTTP sonuçlarını birlikte gösterir."
            )
        }
    } else {
        items(vpn.reports, key = { it.service }) { report -> ReportCard(report) }
    }
    item { SectionTitle("Manuel scan") }
    item {
        OutlinedTextField(
            value = vpn.manualHost,
            onValueChange = viewModel::setManualHost,
            label = { Text("Alan adı veya IP") },
            placeholder = { Text("ör. discord.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
    item {
        Button(onClick = { viewModel.manualScan(vpn.manualHost) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("DNS · TCP · TLS · HTTP tara")
        }
    }
    vpn.manualResult?.let { result ->
        item {
            InfoCard(
                title = if (result.ok) "Erişilebilir" else "Engel veya hata",
                subtitle = "${result.host} · ${result.stage.label} · ${result.latencyMs} ms\n${result.detail}"
            ) {
                Icon(
                    if (result.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                    contentDescription = null,
                    tint = if (result.ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.advancedSection(settings: ZapSettings, viewModel: ZapViewModel) {
    item { SectionTitle("İstemci TLS tricks") }
    item {
        SettingsSwitch("TLS desync ve kayıt parçalama", settings.tlsTricks) { checked ->
            viewModel.updateSettings { current -> current.copy(tlsTricks = checked) }
        }
    }
    item {
        SettingsSwitch("ECH desteği", settings.echEnabled) { checked ->
            viewModel.updateSettings { current -> current.copy(echEnabled = checked) }
        }
    }
    item {
        SettingsSwitch("GREASE ECH", settings.echGrease) { checked ->
            viewModel.updateSettings { current -> current.copy(echGrease = checked) }
        }
    }
    item {
        SettingsSwitch("JA3/JA4 çeşitlendirme", settings.ja3Randomize) { checked ->
            viewModel.updateSettings { current -> current.copy(ja3Randomize = checked) }
        }
    }
    item {
        SettingsSwitch("QUIC desync", settings.quicDesync) { checked ->
            viewModel.updateSettings { current -> current.copy(quicDesync = checked) }
        }
    }
    item {
        Text("ClientHello padding: ${settings.tlsPadding} bayt", style = MaterialTheme.typography.titleMedium)
        androidx.compose.material3.Slider(
            value = settings.tlsPadding.toFloat(),
            onValueChange = { value ->
                viewModel.updateSettings { current -> current.copy(tlsPadding = value.toInt()) }
            },
            valueRange = 0f..256f,
            steps = 7
        )
    }
    item { HorizontalDivider() }
    item { SectionTitle("Gelişmiş DNS · DNSCrypt-proxy") }
    item {
        DnsSelection.entries.forEach { selection ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = settings.dnsSelection == selection, onClick = { viewModel.updateSettings { it.copy(dnsSelection = selection) } })
                Text(selection.label, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
    if (settings.dnsSelection == DnsSelection.COUNTRY) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DE", "NL", "SE", "CH", "US", "JP").forEach { country ->
                    FilterChip(
                        selected = settings.dnsCountry == country,
                        onClick = { viewModel.updateSettings { it.copy(dnsCountry = country) } },
                        label = { Text(country) }
                    )
                }
            }
        }
    }
    if (settings.dnsSelection == DnsSelection.CUSTOM) {
        item {
            OutlinedTextField(
                value = settings.dnsCustomServers,
                onValueChange = { value ->
                    viewModel.updateSettings { current -> current.copy(dnsCustomServers = value) }
                },
                label = { Text("Resolver adları (virgülle ayır)") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    item { HorizontalDivider() }
    item { SectionTitle("Psiphon") }
    item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("AUTO", "DE", "NL", "US", "SG", "GB").forEach { country ->
                FilterChip(
                    selected = settings.psiphonCountry == country,
                    onClick = { viewModel.updateSettings { it.copy(psiphonCountry = country) } },
                    label = { Text(country) }
                )
            }
        }
    }
    item {
        OutlinedTextField(
            value = settings.psiphonSocksPort.toString(),
            onValueChange = { value ->
                viewModel.updateSettings { current ->
                    current.copy(psiphonSocksPort = value.toIntOrNull()?.coerceIn(1, 65535) ?: 1080)
                }
            },
            label = { Text("Yerel SOCKS portu") },
            singleLine = true
        )
    }
    item { HorizontalDivider() }
    item { SectionTitle("Orbot · Tor köprüleri") }
    item {
        Text("Köprü satırlarını Orbot'taki bridge ayarlarıyla eşleştirin. Boş satırlar kullanılmaz.", style = MaterialTheme.typography.bodyMedium)
    }
    items(BridgeType.entries, key = { it.name }) { type ->
        val bridge = settings.orbotBridges.firstOrNull { it.type == type } ?: TorBridge(type, "")
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            SettingsSwitch(type.label, bridge.enabled) { enabled ->
                val updated = settings.orbotBridges.filterNot { it.type == type } + TorBridge(type, bridge.line, enabled)
                viewModel.updateSettings { it.copy(orbotBridges = updated) }
            }
            OutlinedTextField(
                value = bridge.line,
                onValueChange = { line ->
                    val updated = settings.orbotBridges.filterNot { it.type == type } + TorBridge(type, line, bridge.enabled)
                    viewModel.updateSettings { it.copy(orbotBridges = updated) }
                },
                label = { Text("${type.label} bridge satırı") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    item {
        OutlinedTextField(
            value = settings.orbotSocksPort.toString(),
            onValueChange = { value ->
                viewModel.updateSettings { current ->
                    current.copy(orbotSocksPort = value.toIntOrNull()?.coerceIn(1, 65535) ?: 9050)
                }
            },
            label = { Text("Orbot SOCKS portu") },
            singleLine = true
        )
    }
    item { HorizontalDivider() }
    item { SectionTitle("Genel") }
    item {
        SettingsSwitch("Kill switch · yedek yoksa bağlantıyı kes", settings.killSwitch) { checked ->
            viewModel.updateSettings { current -> current.copy(killSwitch = checked) }
        }
    }
    item {
        SettingsSwitch("Açılışta başlat", settings.autoStartOnBoot) { checked ->
            viewModel.updateSettings { current -> current.copy(autoStartOnBoot = checked) }
        }
    }
}

@Composable
private fun AppHeader(vpn: VpnSnapshot) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF6750A4), Color(0xFF9A67EA)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFFFD84D), modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("ZapDroid", style = MaterialTheme.typography.headlineMedium)
            Text("1.0 · Ani-Girl", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StatusPill(vpn.state.label)
    }
    Spacer(Modifier.height(4.dp))
    Text("Ücretsiz · reklamsız · root gerekli değil", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ConnectionHero(settings: ZapSettings, vpn: VpnSnapshot, onToggleVpn: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF4F378B), Color(0xFF7655C8), Color(0xFF1E6B66))))
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFFFD84D), modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Text(vpn.state.label, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(10.dp))
            Text(vpn.message, color = Color(0xFFF1EAFF), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onToggleVpn,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD84D), contentColor = Color(0xFF21005D))
            ) {
                Text(if (vpn.isRunning) "VPN'i durdur" else "VPN'i başlat", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Text("${settings.engine.label} · ${settings.activeStrategy.name}", color = Color(0xFFE5D9FF))
        }
    }
}

@Composable
private fun StrategyCard(strategy: DesyncStrategy, selected: Boolean, onSelect: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(modifier = Modifier.weight(1f)) {
                Text(strategy.name, style = MaterialTheme.typography.titleMedium)
                Text(strategy.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    strategy.tags.forEach { tag ->
                        Text("#$tag", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun FallbackCard(status: FallbackStatus, settings: ZapSettings, viewModel: ZapViewModel) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(status.mode.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (status.active) StatusPill("AKTİF")
                else StatusPill(if (status.available) "HAZIR" else "KAPALI")
            }
            Spacer(Modifier.height(6.dp))
            Text(status.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.available && status.mode != TransportMode.ZAPRET) {
                    TextButton(onClick = { viewModel.requestFallback(status.mode) }) { Text("Bu kademeyi aç") }
                }
                if (status.mode != TransportMode.ZAPRET && status.mode != TransportMode.DNSCRYPT) {
                    TextButton(onClick = { viewModel.openCompanion(status.mode) }) { Text("Uygulamayı aç") }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(report: SiteCheckReport) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(report.service, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StatusPill(if (report.isBlocked) "ENGEL VAR" else "ERİŞİLEBİLİR")
            }
            Spacer(Modifier.height(8.dp))
            Text("${report.healthyCount} sağlıklı · ${report.blockedCount} engel/hata")
            report.results.forEach { result ->
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (result.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                        contentDescription = null,
                        tint = if (result.ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(result.host, fontWeight = FontWeight.SemiBold)
                        Text("${result.stage.label} · ${result.latencyMs} ms · ${result.detail}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, subtitle: String, content: (@Composable () -> Unit)? = null) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(5.dp))
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content?.invoke()
        }
    }
}

@Composable
private fun SettingsSwitch(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.height(48.dp)) { Text(text, maxLines = 2) }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun LogCard(logs: List<String>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            logs.forEach { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun StatusPill(text: String) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

@Composable
private fun Footer() {
    HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    Text(
        "ZapDroid · GPLv3 · %100 ücretsiz\nRoot gerektirmez; Android VpnService kullanılır.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

private fun formatBytes(value: Long): String = when {
    value >= 1_000_000_000 -> "%.2f GB".format(value / 1_000_000_000.0)
    value >= 1_000_000 -> "%.2f MB".format(value / 1_000_000.0)
    value >= 1_000 -> "%.1f KB".format(value / 1_000.0)
    else -> "$value B"
}
