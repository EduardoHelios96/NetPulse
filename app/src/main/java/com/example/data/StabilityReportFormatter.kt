package com.example.data

import android.os.Build
import com.example.model.AnomalyType
import com.example.model.ReportExportFormat
import com.example.model.SampleStatus
import com.example.model.StabilityExportSample
import com.example.model.StabilityUiState
import com.example.model.WifiTelemetryState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object StabilityReportFormatter {

    private val fileStampFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val humanTimestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun defaultFileName(
        format: ReportExportFormat,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val stamp = fileStampFormat.format(Date(timestampMs))
        return "NetPulse_Report_$stamp.${format.extension}"
    }

    fun formatTimestamp(timestampMs: Long): String = humanTimestampFormat.format(Date(timestampMs))

    fun buildCsv(
        samples: List<StabilityExportSample>,
        isEnglish: Boolean,
    ): String {
        val sb = StringBuilder(samples.size * 64 + 128)
        if (isEnglish) {
            sb.appendLine("Timestamp,Target,Ping_ms,Jitter_ms,Status,RSSI_dBm,WiFi_Channel")
        } else {
            sb.appendLine("Timestamp,Objetivo,Ping_ms,Jitter_ms,Estado,RSSI_dBm,Canal_WiFi")
        }
        for (sample in samples) {
            val pingField = sample.latencyMs?.let { String.format(Locale.US, "%.2f", it) } ?: ""
            val jitterField = String.format(Locale.US, "%.2f", sample.jitterMs)
            val rssiField = if (sample.rssiDbm > -126) sample.rssiDbm.toString() else ""
            val channelField = sample.wifiChannel?.toString() ?: ""
            sb.append(csvEscape(sample.timestampIso)).append(',')
                .append(csvEscape(sample.targetHost)).append(',')
                .append(pingField).append(',')
                .append(jitterField).append(',')
                .append(sample.status.name).append(',')
                .append(rssiField).append(',')
                .append(channelField)
                .append('\n')
        }
        return sb.toString()
    }

    fun buildTxtSummary(
        state: StabilityUiState,
        samples: List<StabilityExportSample>,
        wifi: WifiTelemetryState,
        isEnglish: Boolean,
        generatedAtMs: Long = System.currentTimeMillis(),
        deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})",
    ): String {
        val firstTs = samples.firstOrNull()?.timestampMs ?: state.startedAtMs ?: generatedAtMs
        val lastTs = samples.lastOrNull()?.timestampMs ?: generatedAtMs
        val durationSec = ((lastTs - firstTs).coerceAtLeast(0L)) / 1000.0
        val anomalies = samples.filter { it.status != SampleStatus.OK }

        val sb = StringBuilder(2048)
        if (isEnglish) {
            sb.appendLine("============================================================")
            sb.appendLine("NETPULSE ANALYZER — TECHNICAL STABILITY & MICROCUT REPORT")
            sb.appendLine("============================================================")
            sb.appendLine("Generated at    : ${formatTimestamp(generatedAtMs)}")
            sb.appendLine("Device          : $deviceLabel")
            sb.appendLine("Wi-Fi SSID      : ${wifi.ssidDisplay.get(true)}")
            sb.appendLine("Wi-Fi BSSID     : ${wifi.bssid}")
            sb.appendLine("Wi-Fi Band/Ch   : ${wifi.bandLabel} / Ch ${wifi.channelNumber ?: "--"} (${wifi.rssiDbm} dBm)")
            sb.appendLine("Local IP        : ${wifi.localIp}/${wifi.subnetPrefixLength}")
            sb.appendLine("Gateway         : ${wifi.gatewayIp}")
            sb.appendLine("Probe Target    : ${state.resolvedPrimaryHost}" + (state.resolvedSecondaryHost?.let { " + Router ($it)" } ?: ""))
            sb.appendLine("Test Window     : ${formatTimestamp(firstTs)} -> ${formatTimestamp(lastTs)}")
            sb.appendLine("Duration        : ${formatDuration(durationSec)}")
            sb.appendLine("Sample Interval : ${state.intervalMs} ms")
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("SUMMARY METRICS")
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("Total Sent      : ${state.sentCount}")
            sb.appendLine("Total Lost      : ${state.lostCount} (${String.format(Locale.US, "%.2f", state.packetLossPercent)}%)")
            sb.appendLine("Ping Min/Avg/Max: ${fmtMs(state.minLatencyMs)} / ${String.format(Locale.US, "%.2f ms", state.avgLatencyMs)} / ${fmtMs(state.maxLatencyMs)}")
            sb.appendLine("Average Jitter  : ${String.format(Locale.US, "%.2f ms", state.jitterMs)}")
            state.secondaryPacketLossPercent?.let { secLoss ->
                sb.appendLine("Router Loss     : ${String.format(Locale.US, "%.2f%%", secLoss)} (${state.resolvedSecondaryHost ?: "--"})")
            }
            state.periodicAlert?.let { alert ->
                sb.appendLine("Periodic Pattern: ${alert.headline.en}")
                sb.appendLine("Root Cause Note : ${alert.diagnosisDetail.en}")
            }
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("TIMESTAMPED DROPS & SPIKES > 150 MS (${anomalies.size} events in buffer)")
            sb.appendLine("------------------------------------------------------------")
            if (anomalies.isEmpty()) {
                if (state.anomalyHistory.isEmpty()) {
                    sb.appendLine("No packet drops or high-latency spikes recorded.")
                } else {
                    state.anomalyHistory.forEach { ev ->
                        val kind = if (ev.type == AnomalyType.PACKET_LOSS) "TIMEOUT" else "SPIKE (${fmtMs(ev.latencyMs)})"
                        sb.appendLine("[${ev.timestampLabel}] ${ev.targetHost} | $kind")
                    }
                }
            } else {
                for (item in anomalies) {
                    val pingInfo = item.latencyMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "TIMEOUT"
                    val chInfo = item.wifiChannel?.let { "Ch $it" } ?: "Ch --"
                    val rssiInfo = if (item.rssiDbm > -126) "${item.rssiDbm} dBm" else "-- dBm"
                    val secInfo = item.secondaryLost?.let { lost ->
                        if (lost) " | Router: LOST" else " | Router: OK"
                    } ?: ""
                    sb.appendLine("[${item.timestampIso}] #${item.sequence} ${item.targetHost} | ${item.status.name} ($pingInfo) | $rssiInfo ($chInfo)$secInfo")
                }
            }
        } else {
            sb.appendLine("============================================================")
            sb.appendLine("NETPULSE ANALYZER — REPORTE TÉCNICO DE ESTABILIDAD Y MICROCORTES")
            sb.appendLine("============================================================")
            sb.appendLine("Generado        : ${formatTimestamp(generatedAtMs)}")
            sb.appendLine("Dispositivo     : $deviceLabel")
            sb.appendLine("SSID Wi-Fi      : ${wifi.ssidDisplay.get(false)}")
            sb.appendLine("BSSID Wi-Fi     : ${wifi.bssid}")
            sb.appendLine("Banda / Canal   : ${wifi.bandLabel} / Canal ${wifi.channelNumber ?: "--"} (${wifi.rssiDbm} dBm)")
            sb.appendLine("IP Local        : ${wifi.localIp}/${wifi.subnetPrefixLength}")
            sb.appendLine("Gateway         : ${wifi.gatewayIp}")
            sb.appendLine("Objetivo Sondeo : ${state.resolvedPrimaryHost}" + (state.resolvedSecondaryHost?.let { " + Router ($it)" } ?: ""))
            sb.appendLine("Ventana Prueba  : ${formatTimestamp(firstTs)} -> ${formatTimestamp(lastTs)}")
            sb.appendLine("Duración        : ${formatDuration(durationSec)}")
            sb.appendLine("Intervalo       : ${state.intervalMs} ms")
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("MÉTRICAS DE RESUMEN")
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("Paquetes Enviad.: ${state.sentCount}")
            sb.appendLine("Paquetes Perdid.: ${state.lostCount} (${String.format(Locale.US, "%.2f", state.packetLossPercent)}%)")
            sb.appendLine("Ping Min/Pro/Max: ${fmtMs(state.minLatencyMs)} / ${String.format(Locale.US, "%.2f ms", state.avgLatencyMs)} / ${fmtMs(state.maxLatencyMs)}")
            sb.appendLine("Jitter Promedio : ${String.format(Locale.US, "%.2f ms", state.jitterMs)}")
            state.secondaryPacketLossPercent?.let { secLoss ->
                sb.appendLine("Pérdida Router  : ${String.format(Locale.US, "%.2f%%", secLoss)} (${state.resolvedSecondaryHost ?: "--"})")
            }
            state.periodicAlert?.let { alert ->
                sb.appendLine("Patrón Periódico: ${alert.headline.es}")
                sb.appendLine("Diagnóstico     : ${alert.diagnosisDetail.es}")
            }
            sb.appendLine("------------------------------------------------------------")
            sb.appendLine("LISTA DETALLADA DE CAÍDAS Y PICOS > 150 MS (${anomalies.size} eventos)")
            sb.appendLine("------------------------------------------------------------")
            if (anomalies.isEmpty()) {
                if (state.anomalyHistory.isEmpty()) {
                    sb.appendLine("Sin paquetes perdidos ni picos > 150 ms registrados.")
                } else {
                    state.anomalyHistory.forEach { ev ->
                        val kind = if (ev.type == AnomalyType.PACKET_LOSS) "TIMEOUT" else "PICO (${fmtMs(ev.latencyMs)})"
                        sb.appendLine("[${ev.timestampLabel}] ${ev.targetHost} | $kind")
                    }
                }
            } else {
                for (item in anomalies) {
                    val pingInfo = item.latencyMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "TIMEOUT"
                    val chInfo = item.wifiChannel?.let { "Canal $it" } ?: "Canal --"
                    val rssiInfo = if (item.rssiDbm > -126) "${item.rssiDbm} dBm" else "-- dBm"
                    val secInfo = item.secondaryLost?.let { lost ->
                        if (lost) " | Router: CAÍDO" else " | Router: OK"
                    } ?: ""
                    sb.appendLine("[${item.timestampIso}] #${item.sequence} ${item.targetHost} | ${item.status.name} ($pingInfo) | $rssiInfo ($chInfo)$secInfo")
                }
            }
        }
        return sb.toString()
    }

    private fun fmtMs(value: Double?): String =
        value?.let { String.format(Locale.US, "%.2f ms", it) } ?: "--"

    private fun formatDuration(totalSec: Double): String {
        val secInt = totalSec.toLong().coerceAtLeast(0L)
        val hours = secInt / 3600L
        val mins = (secInt % 3600L) / 60L
        val secs = secInt % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%02dh %02dm %02ds", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02dm %02ds", mins, secs)
        }
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n')
        return if (!needsQuotes) value else "\"${value.replace("\"", "\"\"")}\""
    }
}
