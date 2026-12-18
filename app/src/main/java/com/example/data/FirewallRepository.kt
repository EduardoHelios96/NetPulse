package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.model.FirewallAppEntry
import com.example.model.FirewallAppFilter
import com.example.model.LocalizedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

object FirewallRuntimeBus {
    private val _isVpnActive = MutableStateFlow(false)
    val isVpnActive: StateFlow<Boolean> = _isVpnActive.asStateFlow()

    private val _externalPauseNotice = MutableStateFlow<LocalizedText?>(null)
    val externalPauseNotice: StateFlow<LocalizedText?> = _externalPauseNotice.asStateFlow()

    fun setVpnActive(active: Boolean) {
        _isVpnActive.value = active
        if (active) {
            _externalPauseNotice.value = null
        }
    }

    fun setExternalPauseNotice(notice: LocalizedText?) {
        _externalPauseNotice.value = notice
    }
}

class FirewallRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getBlockedPackages(): Set<String> =
        prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it != appContext.packageName }
            ?.toSet()
            ?: emptySet()

    @Synchronized
    fun setBlockedPackages(packages: Set<String>) {
        val cleaned = packages
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != appContext.packageName }
            .toSet()
        prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, cleaned).apply()
    }

    @Synchronized
    fun isFirewallEnabled(): Boolean = prefs.getBoolean(KEY_FIREWALL_ENABLED, false)

    @Synchronized
    fun setFirewallEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FIREWALL_ENABLED, enabled).apply()
    }

    suspend fun loadInstalledApps(blockedOverride: Set<String>? = null): List<FirewallAppEntry> =
        withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            val blocked = blockedOverride ?: getBlockedPackages()
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

            val seenPackages = LinkedHashMap<String, FirewallAppEntry>()
            for (info in resolveInfos) {
                val appInfo = info.activityInfo?.applicationInfo ?: continue
                val pkg = appInfo.packageName ?: continue
                if (pkg == appContext.packageName || seenPackages.containsKey(pkg)) continue

                val label = runCatching {
                    info.loadLabel(pm)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                        ?: pm.getApplicationLabel(appInfo).toString().trim()
                }.getOrDefault(pkg)

                seenPackages[pkg] = FirewallAppEntry(
                    packageName = pkg,
                    appName = label.ifBlank { pkg },
                    isBlocked = pkg in blocked,
                )
            }

            seenPackages.values.sortedWith(
                compareBy<FirewallAppEntry> { it.appName.lowercase() }
                    .thenBy { it.packageName },
            )
        }

    companion object {
        private const val PREFS_NAME = "netpulse_firewall_prefs"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private const val KEY_FIREWALL_ENABLED = "firewall_enabled"

        fun filterApps(
            apps: List<FirewallAppEntry>,
            query: String,
            filter: FirewallAppFilter,
        ): List<FirewallAppEntry> {
            val q = query.trim()
            return apps.filter { entry ->
                val matchesFilter = when (filter) {
                    FirewallAppFilter.ALL -> true
                    FirewallAppFilter.BLOCKED -> entry.isBlocked
                    FirewallAppFilter.ALLOWED -> !entry.isBlocked
                }
                if (!matchesFilter) return@filter false
                if (q.isEmpty()) return@filter true
                entry.appName.contains(q, ignoreCase = true) ||
                    entry.packageName.contains(q, ignoreCase = true)
            }
        }
    }
}
