package com.example.data

import com.example.model.AnomalyType
import com.example.model.FaultScope
import com.example.model.PeriodicDiagnosticAlert
import com.example.model.StabilityAnomalyEvent
import com.example.model.StabilityTargetPreset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

object PeriodicDropAnalyzer {

    /**
     * Groups closely-spaced failures (<= 3.5 s apart) into single outage episodes,
     * then checks whether at least 3 episodes repeat at a consistent period
     * (e.g., ~30 seconds microcuts).
     */
    fun analyze(
        events: List<StabilityAnomalyEvent>,
        preset: StabilityTargetPreset,
        primaryHost: String,
        secondaryHost: String?,
    ): PeriodicDiagnosticAlert? {
        if (events.size < 3) return null

        val sorted = events.sortedBy { it.timestampMs }
        // Prioritize packet loss episodes; if fewer than 3 losses, also include latency spikes
        val lossOnly = sorted.filter { it.type == AnomalyType.PACKET_LOSS }
        val candidates = if (clusterEpisodes(lossOnly).size >= 3) lossOnly else sorted
        val episodes = clusterEpisodes(candidates)
        if (episodes.size < 3) return null

        val intervalsSec = episodes.zipWithNext { a, b ->
            (b.timestampMs - a.timestampMs) / 1000.0
        }.filter { it in 5.0..180.0 }

        if (intervalsSec.size < 2) return null

        // Examine recent intervals (last 6 intervals) so old glitches don't mask a newly started pattern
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
        val headline = "Patrón periódico detectado: anomalías cada ~$formattedPeriod s"

        val detail = when (scope) {
            FaultScope.WIFI_LOCAL -> {
                if (preset == StabilityTargetPreset.DUAL && secondaryHost != null) {
                    "Tanto el router ($secondaryHost) como Internet ($primaryHost) fallaron al mismo tiempo. El problema ocurre entre el móvil y el router (Wi-Fi local, ahorro energético o renovación DHCP)."
                } else {
                    "Las caídas ocurren directamente contra la puerta de enlace ($primaryHost). El fallo está entre el dispositivo y el router (Wi-Fi / canal / DHCP)."
                }
            }
            FaultScope.ISP_EXTERNAL -> {
                "El router ($secondaryHost) permaneció estable (0% caída simultánea) mientras $primaryHost falló cada ~$formattedPeriod s. El fallo ocurre fuera del router (ISP, módem o enlace WAN)."
            }
            FaultScope.UNDETERMINED -> {
                "Se detectaron ${recentEpisodes.size} eventos regulares contra $primaryHost (±${String.format(Locale.US, "%.1f", stdDev)} s). Ejecuta el modo 'Dual: Router + 1.1.1.1' para aislar si el corte ocurre en tu Wi-Fi o en tu ISP."
            }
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
