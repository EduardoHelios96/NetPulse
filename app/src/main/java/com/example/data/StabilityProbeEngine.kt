package com.example.data

import com.example.model.AnomalyType
import com.example.model.LocalizedText
import com.example.model.PingSample
import com.example.model.SampleStatus
import com.example.model.StabilityAnomalyEvent
import com.example.model.StabilityExportSample
import com.example.model.StabilityTargetPreset
import com.example.model.StabilityUiState
import com.example.model.WifiTelemetryState
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class StabilityProbeEngine(
    private val scope: CoroutineScope,
    private val telemetrySnapshotProvider: () -> WifiTelemetryState = { WifiTelemetryState() },
) {
    private val _state = MutableStateFlow(StabilityUiState())
    val state: StateFlow<StabilityUiState> = _state.asStateFlow()

    private val exportBufferLock = Any()
    private val exportBuffer = ArrayDeque<StabilityExportSample>(MAX_EXPORT_BUFFER)

    private var probeJob: Job? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
    private val timeRegex = Regex("""time=([0-9]+(?:\.[0-9]+)?)\s*ms""")

    private enum class ProbeTransport {
        AUTO,
        ICMP,
        TCP_53,
        TCP_443,
        TCP_80,
    }

    fun selectPreset(preset: StabilityTargetPreset) {
        _state.update { it.copy(selectedPreset = preset, errorMessage = null) }
    }

    fun updateCustomHost(host: String) {
        _state.update { it.copy(customHost = host, errorMessage = null) }
    }

    fun updateIntervalMs(intervalMs: Int) {
        _state.update { it.copy(intervalMs = intervalMs.coerceIn(500, 1000)) }
    }

    fun setKeepRunningInBackground(enabled: Boolean) {
        _state.update { it.copy(keepRunningInBackground = enabled) }
    }

    fun setBackgroundServiceActive(active: Boolean) {
        _state.update { it.copy(isBackgroundServiceActive = active) }
    }

    fun setMicrocutAlertsEnabled(enabled: Boolean) {
        _state.update { it.copy(microcutAlertsEnabled = enabled) }
    }

    fun getExportSamplesSnapshot(): List<StabilityExportSample> =
        synchronized(exportBufferLock) {
            exportBuffer.toList()
        }

    fun clearHistory() {
        if (_state.value.isRunning) return
        synchronized(exportBufferLock) {
            exportBuffer.clear()
        }
        _state.update {
            it.copy(
                startedAtMs = null,
                exportSampleCount = 0,
                samples = emptyList(),
                anomalyHistory = emptyList(),
                currentLatencyMs = null,
                avgLatencyMs = 0.0,
                minLatencyMs = null,
                maxLatencyMs = null,
                jitterMs = 0.0,
                packetLossPercent = 0.0,
                sentCount = 0,
                lostCount = 0,
                secondaryPacketLossPercent = null,
                secondaryCurrentLatencyMs = null,
                periodicAlert = null,
                errorMessage = null,
            )
        }
    }

    fun start(gatewayIp: String): Boolean {
        stop()
        val snapshot = _state.value
        val validGateway = gatewayIp.trim().takeIf { NetworkAddressUtils.isValidUsableIpv4(it) }

        val (primaryHost, secondaryHost) = when (snapshot.selectedPreset) {
            StabilityTargetPreset.GATEWAY -> {
                if (validGateway == null) {
                    _state.update {
                        it.copy(
                            errorMessage = LocalizedText(
                                es = "IP de Router no disponible (0.0.0.0 o sin puerta de enlace). Elige Cloudflare 1.1.1.1 o Google 8.8.8.8.",
                                en = "Router IP unavailable (0.0.0.0 or no gateway). Select Cloudflare 1.1.1.1 or Google 8.8.8.8.",
                            ),
                        )
                    }
                    return false
                }
                validGateway to null
            }
            StabilityTargetPreset.CLOUDFLARE -> "1.1.1.1" to null
            StabilityTargetPreset.GOOGLE -> "8.8.8.8" to null
            StabilityTargetPreset.DUAL -> {
                "1.1.1.1" to validGateway
            }
            StabilityTargetPreset.CUSTOM -> {
                val custom = snapshot.customHost.trim()
                if (custom.isBlank() || custom == "0.0.0.0") {
                    _state.update {
                        it.copy(
                            errorMessage = LocalizedText(
                                es = "Ingresa una IP o dominio válido (distinto de 0.0.0.0).",
                                en = "Enter a valid IP or domain (not 0.0.0.0).",
                            ),
                        )
                    }
                    return false
                }
                custom to null
            }
        }

        synchronized(exportBufferLock) {
            exportBuffer.clear()
        }

        val sessionStartMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                isRunning = true,
                startedAtMs = sessionStartMs,
                exportSampleCount = 0,
                resolvedPrimaryHost = primaryHost,
                resolvedSecondaryHost = secondaryHost,
                samples = emptyList(),
                anomalyHistory = emptyList(),
                currentLatencyMs = null,
                avgLatencyMs = 0.0,
                minLatencyMs = null,
                maxLatencyMs = null,
                jitterMs = 0.0,
                packetLossPercent = 0.0,
                sentCount = 0,
                lostCount = 0,
                secondaryPacketLossPercent = if (secondaryHost != null) 0.0 else null,
                secondaryCurrentLatencyMs = null,
                periodicAlert = null,
                errorMessage = null,
            )
        }

        probeJob = scope.launch(Dispatchers.IO) {
            var primaryTransport = ProbeTransport.AUTO
            var secondaryTransport = ProbeTransport.AUTO
            var sequence = 0
            val rttValues = mutableListOf<Double>()
            val jitterDeltas = mutableListOf<Double>()
            var lastValidRtt: Double? = null
            var lostCount = 0
            var secondaryLostCount = 0

            while (isActive) {
                val cycleStartMs = System.currentTimeMillis()
                sequence++

                val (primaryResult, secondaryResult) = coroutineScope {
                    val pDeferred = async {
                        val res = measureHost(primaryHost, primaryTransport, timeoutMs = 850)
                        primaryTransport = res.resolvedTransport
                        res.latencyMs
                    }
                    val sDeferred = secondaryHost?.let { sHost ->
                        async {
                            val res = measureHost(sHost, secondaryTransport, timeoutMs = 650)
                            secondaryTransport = res.resolvedTransport
                            res.latencyMs
                        }
                    }
                    pDeferred.await() to sDeferred?.await()
                }

                val nowMs = System.currentTimeMillis()
                val nowLabel = timeFormat.format(Date(nowMs))
                val isLost = primaryResult == null
                val isSpike = primaryResult != null && primaryResult > 150.0
                val secondaryLost = if (secondaryHost != null) secondaryResult == null else null

                if (isLost) {
                    lostCount++
                } else if (primaryResult != null) {
                    rttValues += primaryResult
                    lastValidRtt?.let { prev ->
                        jitterDeltas += abs(primaryResult - prev)
                    }
                    lastValidRtt = primaryResult
                }

                if (secondaryLost == true) {
                    secondaryLostCount++
                }

                val sample = PingSample(
                    sequence = sequence,
                    timestampMs = nowMs,
                    timestampLabel = nowLabel,
                    targetHost = primaryHost,
                    latencyMs = primaryResult,
                    isLost = isLost,
                    isHighLatencySpike = isSpike,
                    secondaryLatencyMs = secondaryResult,
                    secondaryLost = secondaryLost,
                )

                val newAnomaly = when {
                    isLost -> StabilityAnomalyEvent(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        targetHost = primaryHost,
                        type = AnomalyType.PACKET_LOSS,
                        latencyMs = null,
                        secondaryLost = secondaryLost,
                    )
                    isSpike -> StabilityAnomalyEvent(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        targetHost = primaryHost,
                        type = AnomalyType.HIGH_LATENCY,
                        latencyMs = primaryResult,
                        secondaryLost = secondaryLost,
                    )
                    else -> null
                }

                val currentLossPct = (lostCount * 100.0) / sequence.toDouble()
                val secLossPct = secondaryHost?.let { (secondaryLostCount * 100.0) / sequence.toDouble() }
                val avgRtt = if (rttValues.isNotEmpty()) rttValues.average() else 0.0
                val minRtt = rttValues.minOrNull()
                val maxRtt = rttValues.maxOrNull()
                val jitter = if (jitterDeltas.isNotEmpty()) jitterDeltas.average() else 0.0

                val wifiSnapshot = telemetrySnapshotProvider()
                val exportSample = StabilityExportSample(
                    sequence = sequence,
                    timestampMs = nowMs,
                    timestampIso = StabilityReportFormatter.formatTimestamp(nowMs),
                    targetHost = primaryHost,
                    latencyMs = primaryResult,
                    jitterMs = jitter,
                    status = when {
                        isLost -> SampleStatus.TIMEOUT
                        isSpike -> SampleStatus.SPIKE
                        else -> SampleStatus.OK
                    },
                    rssiDbm = wifiSnapshot.rssiDbm,
                    wifiChannel = wifiSnapshot.channelNumber,
                    secondaryHost = secondaryHost,
                    secondaryLatencyMs = secondaryResult,
                    secondaryLost = secondaryLost,
                )
                val bufferedCount = synchronized(exportBufferLock) {
                    if (exportBuffer.size >= MAX_EXPORT_BUFFER) {
                        exportBuffer.removeFirst()
                    }
                    exportBuffer.addLast(exportSample)
                    exportBuffer.size
                }

                _state.update { cur ->
                    val updatedAnomalies = if (newAnomaly != null) {
                        (cur.anomalyHistory + newAnomaly).takeLast(200)
                    } else {
                        cur.anomalyHistory
                    }
                    val alert = PeriodicDropAnalyzer.analyze(
                        events = updatedAnomalies,
                        preset = cur.selectedPreset,
                        primaryHost = primaryHost,
                        secondaryHost = secondaryHost,
                    )
                    cur.copy(
                        exportSampleCount = bufferedCount,
                        samples = (cur.samples + sample).takeLast(90),
                        anomalyHistory = updatedAnomalies,
                        currentLatencyMs = primaryResult,
                        avgLatencyMs = avgRtt,
                        minLatencyMs = minRtt,
                        maxLatencyMs = maxRtt,
                        jitterMs = jitter,
                        packetLossPercent = currentLossPct,
                        sentCount = sequence,
                        lostCount = lostCount,
                        secondaryPacketLossPercent = secLossPct,
                        secondaryCurrentLatencyMs = secondaryResult,
                        periodicAlert = alert,
                    )
                }

                val interval = _state.value.intervalMs.toLong()
                val elapsed = System.currentTimeMillis() - cycleStartMs
                val remainingDelay = (interval - elapsed).coerceAtLeast(100L)
                delay(remainingDelay)
            }
        }
        return true
    }

    fun stop() {
        probeJob?.cancel()
        probeJob = null
        _state.update { it.copy(isRunning = false) }
    }

    private data class ProbeOutcome(
        val latencyMs: Double?,
        val resolvedTransport: ProbeTransport,
    )

    private fun measureHost(
        host: String,
        transport: ProbeTransport,
        timeoutMs: Int,
    ): ProbeOutcome {
        return when (transport) {
            ProbeTransport.ICMP -> ProbeOutcome(icmpPing(host, timeoutMs), ProbeTransport.ICMP)
            ProbeTransport.TCP_53 -> ProbeOutcome(tcpConnectRtt(host, 53, timeoutMs), ProbeTransport.TCP_53)
            ProbeTransport.TCP_443 -> ProbeOutcome(tcpConnectRtt(host, 443, timeoutMs), ProbeTransport.TCP_443)
            ProbeTransport.TCP_80 -> ProbeOutcome(tcpConnectRtt(host, 80, timeoutMs), ProbeTransport.TCP_80)
            ProbeTransport.AUTO -> {
                val icmp = icmpPing(host, timeoutMs)
                if (icmp != null) {
                    ProbeOutcome(icmp, ProbeTransport.ICMP)
                } else {
                    val candidates = listOf(
                        53 to ProbeTransport.TCP_53,
                        443 to ProbeTransport.TCP_443,
                        80 to ProbeTransport.TCP_80,
                    )
                    for ((port, mode) in candidates) {
                        val rtt = tcpConnectRtt(host, port, 450)
                        if (rtt != null) {
                            return ProbeOutcome(rtt, mode)
                        }
                    }
                    ProbeOutcome(null, ProbeTransport.AUTO)
                }
            }
        }
    }

    private fun icmpPing(host: String, timeoutMs: Int): Double? {
        return runCatching {
            val startNs = System.nanoTime()
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            val output = process.inputStream.bufferedReader().readText()
            if (process.exitValue() == 0) {
                val parsed = timeRegex.find(output)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                parsed ?: ((System.nanoTime() - startNs) / 1_000_000.0)
            } else {
                null
            }
        }.getOrNull()
    }

    private fun tcpConnectRtt(host: String, port: Int, timeoutMs: Int): Double? {
        return runCatching {
            val address = InetAddress.getByName(host)
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), timeoutMs)
            }
            ((System.nanoTime() - startNs) / 1_000_000.0).coerceAtLeast(0.2)
        }.getOrNull()
    }

    companion object {
        const val MAX_EXPORT_BUFFER = 3600
    }
}
