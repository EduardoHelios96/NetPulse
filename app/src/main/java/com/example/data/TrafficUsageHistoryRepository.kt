package com.example.data

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import com.example.model.HistoricalTrafficUiState
import com.example.model.LocalizedText
import com.example.model.TrafficHistoryRange
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TrafficUsageHistoryRepository {

    fun hasUsageStatsPermission(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    suspend fun queryComparativeUsage(
        context: Context,
        range: TrafficHistoryRange,
    ): HistoricalTrafficUiState = withContext(Dispatchers.IO) {
        val granted = hasUsageStatsPermission(context)
        if (!granted) {
            return@withContext HistoricalTrafficUiState(
                hasUsagePermission = false,
                selectedRange = range,
                isLoading = false,
            )
        }

        val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
            ?: return@withContext HistoricalTrafficUiState(
                hasUsagePermission = true,
                selectedRange = range,
                isLoading = false,
                errorMessage = LocalizedText(
                    es = "NetworkStatsManager no está disponible en este dispositivo.",
                    en = "NetworkStatsManager is unavailable on this device.",
                ),
            )

        val nowMs = System.currentTimeMillis()
        val startMs = computeRangeStartMs(range, nowMs)

        try {
            @Suppress("DEPRECATION")
            val wifiBucket = nsm.querySummaryForDevice(
                ConnectivityManager.TYPE_WIFI,
                null,
                startMs,
                nowMs,
            )
            val wifiRx = wifiBucket?.rxBytes?.coerceAtLeast(0L) ?: 0L
            val wifiTx = wifiBucket?.txBytes?.coerceAtLeast(0L) ?: 0L

            var mobileRx = 0L
            var mobileTx = 0L
            try {
                @Suppress("DEPRECATION")
                val mobileBucket = nsm.querySummaryForDevice(
                    ConnectivityManager.TYPE_MOBILE,
                    null,
                    startMs,
                    nowMs,
                )
                mobileRx = mobileBucket?.rxBytes?.coerceAtLeast(0L) ?: 0L
                mobileTx = mobileBucket?.txBytes?.coerceAtLeast(0L) ?: 0L
            } catch (_: SecurityException) {
                // Some OEMs/emulators without active SIM restrict TYPE_MOBILE summary even with usage stats
            }

            buildComparisonStats(
                hasUsagePermission = true,
                range = range,
                wifiRxBytes = wifiRx,
                wifiTxBytes = wifiTx,
                mobileRxBytes = mobileRx,
                mobileTxBytes = mobileTx,
            )
        } catch (e: SecurityException) {
            HistoricalTrafficUiState(
                hasUsagePermission = false,
                selectedRange = range,
                isLoading = false,
                errorMessage = LocalizedText(
                    es = "Acceso denegado a estadísticas de uso: ${e.localizedMessage ?: "SecurityException"}",
                    en = "Usage statistics permission denied: ${e.localizedMessage ?: "SecurityException"}",
                ),
            )
        } catch (e: Exception) {
            HistoricalTrafficUiState(
                hasUsagePermission = true,
                selectedRange = range,
                isLoading = false,
                errorMessage = LocalizedText(
                    es = "No se pudo consultar el historial de red: ${e.localizedMessage ?: e.javaClass.simpleName}",
                    en = "Failed to query network usage history: ${e.localizedMessage ?: e.javaClass.simpleName}",
                ),
            )
        }
    }

    companion object {
        fun computeRangeStartMs(range: TrafficHistoryRange, nowMs: Long): Long {
            return when (range) {
                TrafficHistoryRange.TODAY -> {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = nowMs
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    cal.timeInMillis
                }
                TrafficHistoryRange.LAST_7_DAYS -> nowMs - 7L * 24L * 3600L * 1000L
            }
        }

        fun buildComparisonStats(
            hasUsagePermission: Boolean,
            range: TrafficHistoryRange,
            wifiRxBytes: Long,
            wifiTxBytes: Long,
            mobileRxBytes: Long,
            mobileTxBytes: Long,
        ): HistoricalTrafficUiState {
            val wifiTotal = wifiRxBytes.coerceAtLeast(0L) + wifiTxBytes.coerceAtLeast(0L)
            val mobileTotal = mobileRxBytes.coerceAtLeast(0L) + mobileTxBytes.coerceAtLeast(0L)
            val combined = wifiTotal + mobileTotal

            val (wifiPct, mobilePct) = if (combined > 0L) {
                val w = ((wifiTotal.toDouble() / combined.toDouble()) * 100.0).toFloat()
                val m = (100f - w).coerceAtLeast(0f)
                w to m
            } else {
                0f to 0f
            }

            return HistoricalTrafficUiState(
                hasUsagePermission = hasUsagePermission,
                selectedRange = range,
                isLoading = false,
                wifiRxBytes = wifiRxBytes.coerceAtLeast(0L),
                wifiTxBytes = wifiTxBytes.coerceAtLeast(0L),
                mobileRxBytes = mobileRxBytes.coerceAtLeast(0L),
                mobileTxBytes = mobileTxBytes.coerceAtLeast(0L),
                wifiTotalBytes = wifiTotal,
                mobileTotalBytes = mobileTotal,
                wifiPercent = wifiPct,
                mobilePercent = mobilePct,
                errorMessage = null,
            )
        }
    }
}
