package com.example.data

import com.example.model.AnomalyType
import com.example.model.FaultScope
import com.example.model.LocalizedText
import com.example.model.PeriodicDiagnosticAlert
import com.example.model.StabilityAnomalyEvent
import com.example.model.StabilityTargetPreset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

object PeriodicDropAnalyzer {

    fun analyze(
        events: List<StabilityAnomalyEvent>,
        preset: StabilityTargetPreset,
        primaryHost: String,
        secondaryHost: String?,
    ): PeriodicDiagnosticAlert? {
        if (events.size < 3) return null

        val sorted = events.sortedBy { it.timestampMs }
        val lossOnly = sorted.filter { it.type == AnomalyType.PACKET_LOSS }
        val candidates = if (clusterEpisodes(lossOnly).size >= 3) lossOnly else sorted
        val episodes = clusterEpisodes(candidates)
        if (episodes.size < 3) return null

        val intervalsSec = episodes.zipWithNext { a, b ->
            (b.timestampMs - a.timestampMs) / 1000.0
        }.filter { it in 5.0..180.0 }

        if (intervalsSec.size < 2) return null

        val recentIntervals = intervalsSec.takeLast(6)
        val meanSec = recentIntervals.average()
        val variance = recentIntervals.map { (it - meanSec).pow(2) }.average()
        val stdDev = sqrt(variance)
        val maxDeviation = recentIntervals.maxOf { abs(it - meanSec) }
        val toleranceSec = maxOf(4.0, meanSec * 0.25)

        if (maxDeviation > toleranceSec) return null

        val recentEpisodes = episodes.takeLast(recentIntervals.size + 1)
        val scope = determineFaultScope(preset, recentEpisodes)

        val formattedPeriod = String.format(Locale.US, "%.1f", meanSec)
        val formattedStdDev = String.format(Locale.US, "%.1f", stdDev)
        val headline = LocalizedText(
            es = "Patrón periódico detectado: anomalías cada ~$formattedPeriod s",
            en = "Periodic pattern detected: anomalies every ~$formattedPeriod s",
        )

        val detail = when (scope) {
            FaultScope.WIFI_LOCAL -> {
                if (preset == StabilityTargetPreset.DUAL && secondaryHost != null) {
                    LocalizedText(
                        es = "Tanto el router ($secondaryHost) como Internet ($primaryHost) fallaron al mismo tiempo. El problema ocurre entre el móvil y el router (Wi-Fi local, ahorro energético o renovación DHCP).",
                        en = "Both router ($secondaryHost) and Internet ($primaryHost) dropped simultaneously. Issue is between device and router (local Wi-Fi, power save, or DHCP renewal).",
                    )
                } else {
                    LocalizedText(
                        es = "Las caídas ocurren directamente contra la puerta de enlace ($primaryHost). El fallo está entre el dispositivo y el router (Wi-Fi / canal / DHCP).",
                        en = "Drops occur directly against gateway ($primaryHost). Fault is between device and router (Wi-Fi / channel / DHCP).",
                    )
                }
            }
            FaultScope.ISP_EXTERNAL -> LocalizedText(
                es = "El router ($secondaryHost) permaneció estable (0% caída simultánea) mientras $primaryHost falló cada ~$formattedPeriod s. El fallo ocurre fuera del router (ISP, módem o enlace WAN).",
                en = "Router ($secondaryHost) stayed stable (0% simultaneous loss) while $primaryHost failed every ~$formattedPeriod s. Fault is upstream of router (ISP, modem, or WAN link).",
            )
            FaultScope.UNDETERMINED -> LocalizedText(
                es = "Se detectaron ${recentEpisodes.size} eventos regulares contra $primaryHost (±$formattedStdDev s). Usa el modo 'Dual: Router + 1.1.1.1' para aislar Wi-Fi vs ISP.",
                en = "${recentEpisodes.size} regular events detected against $primaryHost (±$formattedStdDev s). Use 'Dual: Router + 1.1.1.1' to isolate Wi-Fi vs ISP.",
            )
        }

        return PeriodicDiagnosticAlert(
            detected = true,
            averageIntervalSec = meanSec,
            jitterIntervalSec = stdDev,
            eventCount = recentEpisodes.size,
            faultScope = scope,
            headline = headline,
            diagnosisDetail = detail,
        )
    }

    private fun clusterEpisodes(events: List<StabilityAnomalyEvent>): List<StabilityAnomalyEvent> {
        if (events.isEmpty()) return emptyList()
        val episodes = mutableListOf<StabilityAnomalyEvent>()
        var currentEpisode = events.first()
        var anySecondaryLost = currentEpisode.secondaryLost == true

        for (i in 1 until events.size) {
            val next = events[i]
            if (next.timestampMs - currentEpisode.timestampMs <= 3500L) {
                if (next.secondaryLost == true) anySecondaryLost = true
            } else {
                episodes += currentEpisode.copy(
                    secondaryLost = if (currentEpisode.secondaryLost != null) anySecondaryLost else null,
                )
                currentEpisode = next
                anySecondaryLost = next.secondaryLost == true
            }
        }
        episodes += currentEpisode.copy(
            secondaryLost = if (currentEpisode.secondaryLost != null) anySecondaryLost else null,
        )
        return episodes
    }

    private fun determineFaultScope(
        preset: StabilityTargetPreset,
        episodes: List<StabilityAnomalyEvent>,
    ): FaultScope {
        return when (preset) {
            StabilityTargetPreset.GATEWAY -> FaultScope.WIFI_LOCAL
            StabilityTargetPreset.DUAL -> {
                val withSecondaryInfo = episodes.filter { it.secondaryLost != null }
                if (withSecondaryInfo.isEmpty()) {
                    FaultScope.UNDETERMINED
                } else {
                    val gatewayAlsoDropped = withSecondaryInfo.count { it.secondaryLost == true }
                    if (gatewayAlsoDropped >= (withSecondaryInfo.size + 1) / 2) {
                        FaultScope.WIFI_LOCAL
                    } else {
                        FaultScope.ISP_EXTERNAL
                    }
                }
            }
            StabilityTargetPreset.CLOUDFLARE,
            StabilityTargetPreset.GOOGLE,
            StabilityTargetPreset.CUSTOM,
            -> FaultScope.UNDETERMINED
        }
    }
}
