package com.zapdroid.app.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.zapdroid.app.MainActivity
import com.zapdroid.app.R
import com.zapdroid.app.ZapDroidApplication
import com.zapdroid.app.data.SettingsRepository
import com.zapdroid.app.data.TunnelState
import com.zapdroid.app.data.TransportMode
import com.zapdroid.app.data.ZapSettings
import com.zapdroid.app.engine.DesyncEngine
import com.zapdroid.app.engine.IpPacket
import com.zapdroid.app.engine.TcpRelayManager
import com.zapdroid.app.engine.TlsTricks
import com.zapdroid.app.engine.UdpRelayManager
import com.zapdroid.app.network.FallbackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.concurrent.thread
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class ZapVpnService : VpnService() {
    private val running = AtomicBoolean(false)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repository by lazy { SettingsRepository(this) }
    @Volatile private var settings = ZapSettings()
    private lateinit var fallback: FallbackManager
    private lateinit var desync: DesyncEngine
    private var tunnel: ParcelFileDescriptor? = null
    private var tcpRelay: TcpRelayManager? = null
    private var udpRelay: UdpRelayManager? = null
    private var reader: Thread? = null

    override fun onCreate() {
        super.onCreate()
        fallback = FallbackManager(this, { settings }, ::log)
        desync = DesyncEngine(this, { settings }, TlsTricks.EchDiscovery())
        serviceScope.launch {
            repository.flow.collect { value ->
                settings = value
                fallback.refresh()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                return START_NOT_STICKY
            }
            ACTION_START, null -> startTunnel()
        }
        return START_STICKY
    }

    private fun startTunnel() {
        if (running.get()) return
        startForegroundNotification()
        VpnStateStore.update {
            it.copy(state = TunnelState.STARTING, message = "VPN izni ve tünel hazırlanıyor")
        }
        try {
            val builder = Builder()
                .setSession("ZapDroid · ${getString(R.string.release_codename)}")
                .setMtu(1500)
                .addAddress("10.111.222.1", 32)
                .addAddress("fd00::1", 128)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                // Prevent upstream sockets made by this app/native process from
                // recursively entering its own TUN interface.
                .addDisallowedApplication(packageName)
            settings.excludedApps.forEach { builder.addDisallowedApplication(it) }
            val established = builder.establish() ?: run {
                VpnStateStore.update { it.copy(state = TunnelState.ERROR, message = "VPN izni gerekli veya başka bir VPN aktif") }
                stopForegroundNotification()
                stopSelf()
                return
            }
            tunnel = established
            val input = FileInputStream(established.fileDescriptor)
            val output = FileOutputStream(established.fileDescriptor)
            tcpRelay = TcpRelayManager(
                this,
                { packet ->
                    output.write(packet)
                    output.flush()
                    VpnStateStore.update { it.copy(sentBytes = it.sentBytes + packet.size) }
                },
                desync,
                { port -> fallback.route(port) },
                ::log
            )
            udpRelay = UdpRelayManager(
                this,
                { packet ->
                    output.write(packet)
                    output.flush()
                    VpnStateStore.update { it.copy(sentBytes = it.sentBytes + packet.size) }
                },
                desync,
                { settings },
                { port -> fallback.route(port) },
                ::log
            )
            running.set(true)
            fallback.activate(TransportMode.ZAPRET)
            VpnStateStore.update {
                it.copy(
                    state = TunnelState.ACTIVE,
                    activeTransport = fallback.activeMode,
                    activeStrategy = settings.activeStrategy.name,
                    message = "Yerel tünel aktif · ${settings.engine.label}",
                    receivedBytes = 0L,
                    sentBytes = 0L
                )
            }
            showNotification()
            reader = thread(name = "zap-tun-reader", start = true) {
                val buffer = ByteArray(65_535)
                while (running.get()) {
                    try {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val packet = IpPacket.parse(buffer.copyOf(count)) ?: continue
                        VpnStateStore.update { it.copy(receivedBytes = it.receivedBytes + count) }
                        tcpRelay?.onPacket(packet)
                        udpRelay?.onPacket(packet)
                    } catch (error: Exception) {
                        if (running.get()) log("TUN okuma hatası: ${error.message}")
                        break
                    }
                }
            }
        } catch (error: Exception) {
            log("VPN başlatılamadı: ${error.message}")
            VpnStateStore.update { it.copy(state = TunnelState.ERROR, message = error.message ?: "VPN başlatılamadı") }
            stopTunnel()
        }
    }

    private fun startForegroundNotification() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ZapVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ZapDroidApplication.CHANNEL_VPN)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_vpn_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.vpn_stop), stop)
            .build()
    }

    private fun showNotification() {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun stopForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION") stopForeground(true)
        }
    }

    private fun stopTunnel() {
        if (!running.getAndSet(false) && tunnel == null) {
            VpnStateStore.update { it.copy(state = TunnelState.STOPPED, message = "Hazır") }
            stopSelf()
            return
        }
        tcpRelay?.closeAll()
        udpRelay?.closeAll()
        tcpRelay = null
        udpRelay = null
        reader?.interrupt()
        reader = null
        runCatching { tunnel?.close() }
        tunnel = null
        fallback.stop()
        VpnStateStore.update {
            it.copy(
                state = TunnelState.STOPPED,
                activeTransport = com.zapdroid.app.data.TransportMode.ZAPRET,
                activeStrategy = "",
                message = "Hazır"
            )
        }
        stopForegroundNotification()
        stopSelf()
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        running.set(false)
        tcpRelay?.closeAll()
        udpRelay?.closeAll()
        runCatching { tunnel?.close() }
        tunnel = null
        fallback.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun log(message: String) {
        VpnStateStore.log(message)
        android.util.Log.i("ZapDroid", message)
    }

    companion object {
        const val ACTION_START = "com.zapdroid.app.action.START"
        const val ACTION_STOP = "com.zapdroid.app.action.STOP"
        const val ACTION_FALLBACK = "com.zapdroid.app.action.FALLBACK"
        const val ACTION_REFRESH = "com.zapdroid.app.action.REFRESH"
        const val EXTRA_MODE = "mode"
        private const val NOTIFICATION_ID = 4101
    }
}
