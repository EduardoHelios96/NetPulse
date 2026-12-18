package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.NetPulseMonitorCoordinator
import com.example.i18n.AppLanguage
import com.example.i18n.stringsFor
import com.example.model.StabilityUiState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NetPulseMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorLoopJob: Job? = null
    private var lastProcessedSequence: Int = 0
    private var lastAlertTimestampMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        NetPulseMonitorCoordinator.ensureInitialized(applicationContext)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NetPulseMonitorCoordinator.ensureInitialized(applicationContext)

        if (intent?.action == ACTION_STOP) {
            NetPulseMonitorCoordinator.stabilityEngine.setKeepRunningInBackground(false)
            NetPulseMonitorCoordinator.stabilityEngine.setBackgroundServiceActive(false)
            NetPulseMonitorCoordinator.stabilityEngine.stop()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val engine = NetPulseMonitorCoordinator.stabilityEngine
        val language = NetPulseMonitorCoordinator.language.value
        val initialNotification = buildLiveNotification(engine.state.value, language)
        startForegroundCompat(initialNotification)
        engine.setBackgroundServiceActive(true)
        engine.setKeepRunningInBackground(true)

        if (!engine.state.value.isRunning) {
            engine.start(NetPulseMonitorCoordinator.wifiMonitor.state.value.gatewayIp)
        }

        startNotificationUpdateLoop()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorLoopJob?.cancel()
        monitorLoopJob = null
        serviceScope.cancel()
        NetPulseMonitorCoordinator.stabilityEngine.setBackgroundServiceActive(false)
        NetPulseMonitorCoordinator.stabilityEngine.setKeepRunningInBackground(false)
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                LIVE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(LIVE_NOTIFICATION_ID, notification)
        }
    }

    private fun startNotificationUpdateLoop() {
        if (monitorLoopJob?.isActive == true) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        monitorLoopJob = serviceScope.launch {
            while (isActive) {
                val engine = NetPulseMonitorCoordinator.stabilityEngine
                val state = engine.state.value
                val lang = NetPulseMonitorCoordinator.language.value

                if (canPostNotifications()) {
                    manager.notify(LIVE_NOTIFICATION_ID, buildLiveNotification(state, lang))
                }

                checkMicrocutAlert(state, lang, manager)
                delay(1200L)
            }
        }
    }

    private fun checkMicrocutAlert(
        state: StabilityUiState,
        language: AppLanguage,
        manager: NotificationManager,
    ) {
        if (!state.microcutAlertsEnabled || state.sentCount <= lastProcessedSequence) return
        lastProcessedSequence = state.sentCount

        val latest = state.samples.lastOrNull() ?: return
        val severeSpike = latest.latencyMs != null && latest.latencyMs > 200.0
        val highLoss = state.sentCount >= 5 && state.packetLossPercent >= 5.0 && latest.isLost
        if (!severeSpike && !highLoss) return

        val now = System.currentTimeMillis()
        if (now - lastAlertTimestampMs < ALERT_COOLDOWN_MS) return
        lastAlertTimestampMs = now

        triggerGentleVibration()
        if (!canPostNotifications()) return

        val isEnglish = language == AppLanguage.EN
        val strings = stringsFor(language)
        val detail = if (highLoss) {
            if (isEnglish) {
                "Packet loss reached ${String.format(Locale.US, "%.1f%%", state.packetLossPercent)} on ${state.resolvedPrimaryHost}."
            } else {
                "La pérdida alcanzó ${String.format(Locale.US, "%.1f%%", state.packetLossPercent)} en ${state.resolvedPrimaryHost}."
            }
        } else {
            val spikeMs = String.format(Locale.US, "%.0f", latest.latencyMs ?: 0.0)
            if (isEnglish) {
                "Severe latency spike ($spikeMs ms) detected on ${state.resolvedPrimaryHost}."
            } else {
                "Pico de latencia grave ($spikeMs ms) detectado en ${state.resolvedPrimaryHost}."
            }
        }

        val alertNotification = NotificationCompat.Builder(this, CHANNEL_ALERT_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(strings.alertNotificationTitle)
            .setContentText(detail)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(createOpenAppPendingIntent())
            .build()

        manager.notify(ALERT_NOTIFICATION_ID, alertNotification)
    }

    private fun triggerGentleVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (vibrator.hasVibrator()) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(140L, VibrationEffect.DEFAULT_AMPLITUDE),
                )
            }
        }
    }

    private fun buildLiveNotification(
        state: StabilityUiState,
        language: AppLanguage,
    ): Notification {
        val isEnglish = language == AppLanguage.EN
        val strings = stringsFor(language)

        val pingText = state.currentLatencyMs?.let {
            String.format(Locale.US, "%.0f ms", it)
        } ?: if (state.sentCount > 0) {
            if (isEnglish) "LOST" else "CAÍDO"
        } else {
            "--"
        }
        val jitterText = String.format(Locale.US, "%.1f ms", state.jitterMs)
        val lossText = String.format(Locale.US, "%.1f%%", state.packetLossPercent)

        val metricsLine = if (isEnglish) {
            "Ping: $pingText | Jitter: $jitterText | Loss: $lossText"
        } else {
            "Ping: $pingText | Jitter: $jitterText | Pérdida: $lossText"
        }

        val targetLabel = state.resolvedSecondaryHost?.let { gw ->
            "${state.resolvedPrimaryHost} + $gw"
        } ?: state.resolvedPrimaryHost

        val stopIntent = Intent(this, NetPulseMonitorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_LIVE_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("${strings.liveNotificationTitlePrefix} · $targetLabel")
            .setContentText(metricsLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(metricsLine))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(createOpenAppPendingIntent())
            .addAction(
                android.R.drawable.ic_media_pause,
                strings.liveNotificationStopAction,
                stopPendingIntent,
            )
            .build()
    }

    private fun createOpenAppPendingIntent(): PendingIntent {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            OPEN_APP_REQUEST_CODE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_ID,
            getString(R.string.notification_channel_live_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_live_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val alertChannel = NotificationChannel(
            CHANNEL_ALERT_ID,
            getString(R.string.notification_channel_alert_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.notification_channel_alert_desc)
        }

        manager.createNotificationChannel(liveChannel)
        manager.createNotificationChannel(alertChannel)
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        const val ACTION_START = "com.example.action.START_MONITOR"
        const val ACTION_STOP = "com.example.action.STOP_MONITOR"

        private const val CHANNEL_LIVE_ID = "netpulse_live_monitor"
        private const val CHANNEL_ALERT_ID = "netpulse_microcut_alerts"
        private const val LIVE_NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_ID = 4102
        private const val OPEN_APP_REQUEST_CODE = 101
        private const val STOP_REQUEST_CODE = 102
        private const val ALERT_COOLDOWN_MS = 15_000L

        fun createBaseIntent(context: Context): Intent =
            Intent(context, NetPulseMonitorService::class.java)

        fun createStartIntent(context: Context): Intent =
            Intent(context, NetPulseMonitorService::class.java).apply {
                action = ACTION_START
            }
    }
}
