package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.i18n.AppLanguage
import com.example.i18n.LanguagePreferenceStore
import com.example.service.NetPulseMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NetPulseMonitorCoordinator {

    private val lock = Any()
    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var initialized = false

    lateinit var wifiMonitor: WifiMonitorDataSource
        private set

    lateinit var stabilityEngine: StabilityProbeEngine
        private set

    private lateinit var languageStore: LanguagePreferenceStore
    private val _language = MutableStateFlow(AppLanguage.ES)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appCtx = context.applicationContext
            languageStore = LanguagePreferenceStore(appCtx)
            _language.value = languageStore.loadLanguage()
            wifiMonitor = WifiMonitorDataSource(appCtx, processScope)
            wifiMonitor.start()
            stabilityEngine = StabilityProbeEngine(processScope) {
                wifiMonitor.state.value
            }
            initialized = true
        }
    }

    fun setLanguage(lang: AppLanguage) {
        if (initialized) {
            languageStore.saveLanguage(lang)
        }
        _language.value = lang
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun startBackgroundMonitoring(
        context: Context,
        gatewayIp: String,
    ): Boolean {
        ensureInitialized(context)
        if (!hasNotificationPermission(context)) {
            return false
        }
        val started = if (stabilityEngine.state.value.isRunning) {
            true
        } else {
            stabilityEngine.start(gatewayIp)
        }
        if (!started) {
            return false
        }
        stabilityEngine.setKeepRunningInBackground(true)
        ContextCompat.startForegroundService(
            context.applicationContext,
            NetPulseMonitorService.createStartIntent(context.applicationContext),
        )
        return true
    }

    fun stopBackgroundServiceOnly(context: Context) {
        ensureInitialized(context)
        stabilityEngine.setKeepRunningInBackground(false)
        stabilityEngine.setBackgroundServiceActive(false)
        runCatching {
            context.applicationContext.stopService(
                NetPulseMonitorService.createBaseIntent(context.applicationContext),
            )
        }
    }

    fun stopAllMonitoring(context: Context) {
        ensureInitialized(context)
        stabilityEngine.stop()
        stopBackgroundServiceOnly(context)
    }
}
