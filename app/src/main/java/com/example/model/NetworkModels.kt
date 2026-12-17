package com.example.model

enum class SignalQuality(val label: String) {
    EXCELLENT("Excelente"),
    GOOD("Buena"),
    FAIR("Regular"),
    WEAK("Débil"),
    CRITICAL("Crítica"),
    DISCONNECTED("Sin conexión"),
}

enum class DiagnosticSeverity {
    OK,
    INFO,
    WARNING,
    CRITICAL,
}

data class WifiIssue(
    val id: String,
    val title: String,
    val detail: String,
    val severity: DiagnosticSeverity,
    val timestampLabel: String,
)

data class WifiEventLog(
    val timestampMs: Long,
    val timestampLabel: String,
    val message: String,
    val severity: DiagnosticSeverity,
)

data class WifiTelemetryState(
    val isConnected: Boolean = false,
    val isWifiTransport: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val isLocationServiceEnabled: Boolean = true,
    val ssid: String = "Desconocido",
    val bssid: String = "--:--:--:--:--:--",
    val localIp: String = "---.---.---.---",
    val subnetPrefixLength: Int = 24,
    val gatewayIp: String = "---.---.---.---",
    val dnsServers: List<String> = emptyList(),
    val linkSpeedMbps: Int = 0,
    val rxLinkSpeedMbps: Int? = null,
    val txLinkSpeedMbps: Int? = null,
    val frequencyMhz: Int = 0,
    val bandLabel: String = "--",
    val channelNumber: Int? = null,
    val rssiDbm: Int = -127,
    val signalQuality: SignalQuality = SignalQuality.DISCONNECTED,
    val rssiHistory: List<Int> = emptyList(),
    val dhcpRenewalsCount: Int = 0,
    val disconnectsCount: Int = 0,
    val issues: List<WifiIssue> = emptyList(),
    val eventLog: List<WifiEventLog> = emptyList(),
)

data class LanDevice(
    val ipAddress: String,
    val hostname: String?,
    val responseTimeMs: Long,
    val openPorts: List<Int>,
    val isGateway: Boolean,
    val isLocalDevice: Boolean,
    val discoveryMethod: String,
)

data class LanScannerUiState(
    val isScanning: Boolean = false,
    val subnetCidr: String = "---.---.---.0/24",
    val scannedCount: Int = 0,
    val totalCount: Int = 254,
    val devices: List<LanDevice> = emptyList(),
    val lastScanDurationMs: Long? = null,
    val errorMessage: String? = null,
)

data class TrafficSample(
    val timestampMs: Long,
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long,
)

data class TrafficUiState(
    val isSupported: Boolean = true,
    val currentRxBytesPerSec: Long = 0L,
    val currentTxBytesPerSec: Long = 0L,
    val peakRxBytesPerSec: Long = 0L,
    val peakTxBytesPerSec: Long = 0L,
    val sessionTotalRxBytes: Long = 0L,
    val sessionTotalTxBytes: Long = 0L,
    val samples: List<TrafficSample> = emptyList(),
)

enum class StabilityTargetPreset(val label: String, val host: String) {
    GATEWAY("Router (Gateway)", ""),
    CLOUDFLARE("1.1.1.1 (Cloudflare)", "1.1.1.1"),
    GOOGLE("8.8.8.8 (Google DNS)", "8.8.8.8"),
    DUAL("Dual: Router + 1.1.1.1", "DUAL"),
    CUSTOM("Personalizado", ""),
}

data class PingSample(
    val sequence: Int,
    val timestampMs: Long,
    val timestampLabel: String,
    val targetHost: String,
    val latencyMs: Double?,
    val isLost: Boolean,
    val isHighLatencySpike: Boolean,
    val secondaryLatencyMs: Double? = null,
    val secondaryLost: Boolean? = null,
)

data class StabilityAnomalyEvent(
    val timestampMs: Long,
    val timestampLabel: String,
    val targetHost: String,
    val type: AnomalyType,
    val latencyMs: Double?,
    val secondaryLost: Boolean? = null,
)

enum class AnomalyType(val label: String) {
    PACKET_LOSS("Paquete perdido"),
    HIGH_LATENCY("Pico > 150 ms"),
}

data class PeriodicDiagnosticAlert(
    val detected: Boolean,
    val averageIntervalSec: Double,
    val jitterIntervalSec: Double,
    val eventCount: Int,
    val faultScope: FaultScope,
    val headline: String,
    val diagnosisDetail: String,
)

enum class FaultScope {
    WIFI_LOCAL,
    ISP_EXTERNAL,
    UNDETERMINED,
}

data class StabilityUiState(
    val isRunning: Boolean = false,
    val selectedPreset: StabilityTargetPreset = StabilityTargetPreset.DUAL,
    val customHost: String = "1.1.1.1",
    val intervalMs: Int = 750,
    val resolvedPrimaryHost: String = "1.1.1.1",
    val resolvedSecondaryHost: String? = null,
    val samples: List<PingSample> = emptyList(),
    val anomalyHistory: List<StabilityAnomalyEvent> = emptyList(),
    val currentLatencyMs: Double? = null,
    val avgLatencyMs: Double = 0.0,
    val minLatencyMs: Double? = null,
    val maxLatencyMs: Double? = null,
    val jitterMs: Double = 0.0,
    val packetLossPercent: Double = 0.0,
    val sentCount: Int = 0,
    val lostCount: Int = 0,
    val secondaryPacketLossPercent: Double? = null,
    val secondaryCurrentLatencyMs: Double? = null,
    val periodicAlert: PeriodicDiagnosticAlert? = null,
    val errorMessage: String? = null,
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Listo para iniciar"),
    PING("Midiendo Ping previo..."),
    DOWNLOAD("Midiendo Descarga (10 s)..."),
    UPLOAD("Midiendo Subida (10 s)..."),
    COMPLETED("Prueba completada"),
    ERROR("Error en la prueba"),
}

data class SpeedTestUiState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val isRunning: Boolean = false,
    val progressFraction: Float = 0f,
    val liveSpeedMbps: Double = 0.0,
    val pingMs: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val downloadUrl: String = "https://speed.cloudflare.com/__down?bytes=50000000",
    val uploadUrl: String = "https://speed.cloudflare.com/__up",
    val testDurationSeconds: Int = 10,
    val speedHistoryMbps: List<Double> = emptyList(),
    val errorMessage: String? = null,
)
