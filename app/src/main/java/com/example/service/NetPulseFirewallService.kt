package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.FirewallRepository
import com.example.data.FirewallRuntimeBus
import com.example.data.NetPulseMonitorCoordinator
import com.example.i18n.AppLanguage
import com.example.i18n.stringsFor
import com.example.model.LocalizedText
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NetPulseFirewallService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null

    private var drainJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        NetPulseMonitorCoordinator.ensureInitialized(applicationContext)
        createFirewallNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NetPulseMonitorCoordinator.ensureInitialized(applicationContext)
        val repo = FirewallRepository(applicationContext)
        val blockedPackages = filterInstalledPackages(repo.getBlockedPackages())
        val language = NetPulseMonitorCoordinator.language.value

        startForegroundCompat(buildNotification(blockedPackages.size, language))

        if (intent?.action == ACTION_STOP) {
            stopFirewallCleanly(
                repo = repo,
                pauseNotice = null,
            )
            return START_NOT_STICKY
        }

        if (!repo.isFirewallEnabled() || blockedPackages.isEmpty()) {
            stopFirewallCleanly(
                repo = repo,
                pauseNotice = null,
            )
            return START_NOT_STICKY
        }

        val established = rebuildSelectiveBlackholeTunnel(blockedPackages)
        if (!established) {
            stopFirewallCleanly(
                repo = repo,
                pauseNotice = LocalizedText(
                    es = "No se pudo iniciar la interfaz VPN. Concede el permiso VPN o cierra otra VPN activa.",
                    en = "Could not establish VPN interface. Grant VPN permission or disconnect any active VPN.",
                ),
            )
            return START_NOT_STICKY
        }

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(FIREWALL_NOTIFICATION_ID, buildNotification(blockedPackages.size, language))
        FirewallRuntimeBus.setVpnActive(true)
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        val repo = FirewallRepository(applicationContext)
        stopFirewallCleanly(
            repo = repo,
            pauseNotice = LocalizedText(
                es = "Firewall pausado: otra VPN o el sistema revocó el túnel activo.",
                en = "Firewall paused: another VPN or the system revoked the active tunnel.",
            ),
        )
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTunnelResources()
        FirewallRuntimeBus.setVpnActive(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun rebuildSelectiveBlackholeTunnel(blockedPackages: Set<String>): Boolean {
        val builder = Builder()
            .setSession(SESSION_NAME)
            .setMtu(1500)
            .addAddress(BLACKHOLE_IPV4_ADDRESS, 32)
            .addRoute("0.0.0.0", 0)
            .addAddress(BLACKHOLE_IPV6_ADDRESS, 128)
            .addRoute("::", 0)
            .addDnsServer(BLACKHOLE_DNS_IPV4)

        var addedCount = 0
        for (pkg in blockedPackages) {
            if (pkg == packageName) continue
            try {
                builder.addAllowedApplication(pkg)
                addedCount++
            } catch (_: PackageManager.NameNotFoundException) {
                // Skip uninstalled package cleanly
            }
        }

        if (addedCount == 0) {
            return false
        }

        val previousInterface = vpnInterface
        val newInterface = try {
            builder.establish()
        } catch (_: Exception) {
            null
        }

        if (newInterface == null) {
            return false
        }

        drainJob?.cancel()
        drainJob = null
        vpnInterface = newInterface
        closeDescriptorSafely(previousInterface)

        drainJob = serviceScope.launch {
            drainBlackholePackets(newInterface)
        }
        return true
    }

    private fun drainBlackholePackets(pfd: ParcelFileDescriptor) {
        val buffer = ByteArray(4096)
        try {
            FileInputStream(pfd.fileDescriptor).use { input ->
                while (serviceScope.isActive && vpnInterface === pfd) {
                    val read = input.read(buffer)
                    if (read < 0) break
                }
            }
        } catch (_: IOException) {
            // Expected when interface is closed/rebuilt
        } catch (_: Exception) {
            // Safe teardown
        }
    }

    private fun stopFirewallCleanly(
        repo: FirewallRepository,
        pauseNotice: LocalizedText?,
    ) {
        repo.setFirewallEnabled(false)
        closeTunnelResources()
        FirewallRuntimeBus.setVpnActive(false)
        if (pauseNotice != null) {
            FirewallRuntimeBus.setExternalPauseNotice(pauseNotice)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTunnelResources() {
        drainJob?.cancel()
        drainJob = null
        val current = vpnInterface
        vpnInterface = null
        closeDescriptorSafely(current)
    }

    private fun closeDescriptorSafely(pfd: ParcelFileDescriptor?) {
        if (pfd == null) return
        try {
            pfd.close()
        } catch (_: IOException) {
            // Ignore close errors during teardown
        }
    }

    private fun filterInstalledPackages(rawPackages: Set<String>): Set<String> {
        val pm = packageManager
        return rawPackages.filterTo(LinkedHashSet()) { pkg ->
            if (pkg == packageName) return@filterTo false
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                FIREWALL_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(FIREWALL_NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        blockedCount: Int,
        language: AppLanguage,
    ): Notification {
        val isEnglish = language == AppLanguage.EN
        val strings = stringsFor(language)

        val contentLine = if (isEnglish) {
            "$blockedCount ${strings.firewallBlockedCountSuffix} · 0 ms overhead on allowed apps"
        } else {
            "$blockedCount ${strings.firewallBlockedCountSuffix} · 0 ms overhead en apps permitidas"
        }

        val stopIntent = Intent(this, NetPulseFirewallService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_FIREWALL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(strings.firewallNotifTitle)
            .setContentText(contentLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                strings.firewallNotifStopAction,
                stopPendingIntent,
            )
            .build()
    }

    private fun createFirewallNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_FIREWALL_ID,
            getString(R.string.notification_channel_firewall_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_firewall_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START_OR_REBUILD = "com.example.action.FIREWALL_REBUILD"
        const val ACTION_STOP = "com.example.action.FIREWALL_STOP"

        private const val SESSION_NAME = "NetPulse Local Firewall"
        private const val BLACKHOLE_IPV4_ADDRESS = "10.215.173.1"
        private const val BLACKHOLE_DNS_IPV4 = "10.215.173.2"
        private const val BLACKHOLE_IPV6_ADDRESS = "fd00:dead:beef::1"

        private const val CHANNEL_FIREWALL_ID = "netpulse_firewall_channel"
        private const val FIREWALL_NOTIFICATION_ID = 4201
        private const val OPEN_REQUEST_CODE = 201
        private const val STOP_REQUEST_CODE = 202

        fun createStartOrRebuildIntent(context: Context): Intent =
            Intent(context, NetPulseFirewallService::class.java).apply {
                action = ACTION_START_OR_REBUILD
            }

        fun createStopIntent(context: Context): Intent =
            Intent(context, NetPulseFirewallService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
