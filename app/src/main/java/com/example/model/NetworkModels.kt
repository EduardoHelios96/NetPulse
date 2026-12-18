package com.example.model

import androidx.compose.runtime.Immutable

@Immutable
data class LocalizedText(
    val es: String,
    val en: String,
) {
    fun get(isEnglish: Boolean): String = if (isEnglish) en else es
}

enum class SignalQuality(val labelEs: String, val labelEn: String) {
    EXCELLENT("Excelente", "Excellent"),
    GOOD("Buena", "Good"),
    FAIR("Regular", "Fair"),
    WEAK("Débil", "Weak"),
    CRITICAL("Crítica", "Critical"),
    DISCONNECTED("Sin conexión", "Disconnected"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

enum class DiagnosticSeverity {
    OK,
    INFO,
    WARNING,
    CRITICAL,
}

enum class WifiSecurityType(val labelEs: String, val labelEn: String, val severity: DiagnosticSeverity) {
    WPA3("WPA3-SAE (Seguro)", "WPA3-SAE (Secure)", DiagnosticSeverity.OK),
    WPA2("WPA2-PSK (Seguro)", "WPA2-PSK (Secure)", DiagnosticSeverity.OK),
    ENTERPRISE("WPA2/WPA3 Enterprise", "WPA2/WPA3 Enterprise", DiagnosticSeverity.OK),
    WPA("WPA1/TKIP (Obsoleto)", "WPA1/TKIP (Deprecated)", DiagnosticSeverity.WARNING),
    WEP("WEP (Inseguro / Vulnerable)", "WEP (Insecure / Vulnerable)", DiagnosticSeverity.CRITICAL),
    OPEN("Red Abierta (Sin cifrado)", "Open Network (Unencrypted)", DiagnosticSeverity.CRITICAL),
    OWE("Enhanced Open (OWE)", "Enhanced Open (OWE)", DiagnosticSeverity.INFO),
    UNKNOWN("Desconocido", "Unknown", DiagnosticSeverity.INFO),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

data class WifiIssue(
    val id: String,
    val title: LocalizedText,
    val detail: LocalizedText,
    val severity: DiagnosticSeverity,
    val timestampLabel: String,
)

data class WifiEventLog(
    val timestampMs: Long,
    val timestampLabel: String,
    val message: LocalizedText,
    val severity: DiagnosticSeverity,
)

data class WifiBandTransitionEvent(
    val id: String,
    val timestampMs: Long,
    val timestampLabel: String,
    val previousBand: String,
    val newBand: String,
    val previousChannel: Int?,
    val newChannel: Int?,
    val previousBssid: String,
    val newBssid: String,
    val isBandSwitch: Boolean,
    val isBssidSwitch: Boolean,
    val detail: LocalizedText,
)

data class WifiTelemetryState(
    val isConnected: Boolean = false,
    val isWifiTransport: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val isLocationServiceEnabled: Boolean = true,
    val ssid: String = "Desconocido",
    val ssidDisplay: LocalizedText = LocalizedText("Desconocido", "Unknown"),
    val bssid: String = "--:--:--:--:--:--",
    val localIp: String = "---.---.---.---",
    val subnetPrefixLength: Int = 24,
    val gatewayIp: String = "---.---.---.---",
    val isGatewayEstimated: Boolean = false,
    val dnsServers: List<String> = emptyList(),
    val isPrivateDnsActive: Boolean = false,
    val privateDnsServerName: String? = null,
    val linkSpeedMbps: Int = 0,
    val rxLinkSpeedMbps: Int? = null,
    val txLinkSpeedMbps: Int? = null,
    val frequencyMhz: Int = 0,
    val bandLabel: String = "--",
    val channelNumber: Int? = null,
    val rssiDbm: Int = -127,
    val signalQuality: SignalQuality = SignalQuality.DISCONNECTED,
    val securityType: WifiSecurityType = WifiSecurityType.UNKNOWN,
    val securityAuditNote: LocalizedText = LocalizedText("", ""),
    val rssiHistory: List<Int> = emptyList(),
    val dhcpRenewalsCount: Int = 0,
    val disconnectsCount: Int = 0,
    val issues: List<WifiIssue> = emptyList(),
    val eventLog: List<WifiEventLog> = emptyList(),
    val bandTransitions: List<WifiBandTransitionEvent> = emptyList(),
    val activeBandSwitchAlert: WifiBandTransitionEvent? = null,
)

data class ChannelCongestionItem(
    val channel: Int,
    val bandLabel: String,
    val directApCount: Int,
    val overlappingScore: Int,
    val strongestRssiDbm: Int?,
    val isCurrentChannel: Boolean,
    val isRecommended: Boolean,
    val nearbySsids: List<String>,
)

data class ChannelApSpectrumItem(
    val ssid: String,
    val bssid: String,
    val channel: Int,
    val frequencyMhz: Int,
    val bandLabel: String,
    val rssiDbm: Int,
    val channelWidthMhz: Int = 20,
    val isConnectedNetwork: Boolean = false,
)

enum class NearbyWifiFilter(val labelEs: String, val labelEn: String) {
    ALL("Todas", "All"),
    BAND_24("2.4 GHz", "2.4 GHz"),
    BAND_5("5 GHz", "5 GHz"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

data class NearbyWifiNetwork(
    val ssidDisplay: LocalizedText,
    val isHiddenSsid: Boolean,
    val bssid: String,
    val rssiDbm: Int,
    val signalQuality: SignalQuality,
    val bandLabel: String,
    val channel: Int?,
    val frequencyMhz: Int,
    val securityType: WifiSecurityType,
    val isConnected: Boolean,
    val isStrongest: Boolean = false,
)

data class ChannelScanUiState(
    val isScanning: Boolean = false,
    val hasScannedOnce: Boolean = false,
    val totalApsDetected: Int = 0,
    val channels24Ghz: List<ChannelCongestionItem> = emptyList(),
    val channels5Ghz: List<ChannelCongestionItem> = emptyList(),
    val apSpectrumItems: List<ChannelApSpectrumItem> = emptyList(),
    val nearbyNetworks: List<NearbyWifiNetwork> = emptyList(),
    val usedCachedScanResults: Boolean = false,
    val lastScanTimeLabel: String? = null,
    val recommended24GhzChannel: Int? = null,
    val recommended5GhzChannel: Int? = null,
    val currentChannelCongested: Boolean = false,
    val recommendation24Ghz: LocalizedText? = null,
    val recommendation5Ghz: LocalizedText? = null,
    val errorMessage: LocalizedText? = null,
)

enum class PortRiskLevel(val labelEs: String, val labelEn: String) {
    INFO("BAJO", "LOW"),
    WARNING("MEDIO", "MEDIUM"),
    CRITICAL("CRÍTICO", "CRITICAL"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

data class PortFinding(
    val port: Int,
    val serviceName: String,
    val banner: String?,
    val riskLevel: PortRiskLevel,
    val securityAdvice: LocalizedText,
)

data class PortScanUiState(
    val targetDevice: LanDevice? = null,
    val isScanning: Boolean = false,
    val scannedPorts: Int = 0,
    val totalPorts: Int = 10,
    val findings: List<PortFinding> = emptyList(),
    val highestRisk: PortRiskLevel? = null,
)

data class LanDevice(
    val ipAddress: String,
    val hostname: String?,
    val responseTimeMs: Long,
    val openPorts: List<Int>,
    val isGateway: Boolean,
    val isLocalDevice: Boolean,
    val discoveryMethod: LocalizedText,
    val isNewDevice: Boolean = false,
    val riskLevel: PortRiskLevel? = null,
)

data class LanAnomalyAlert(
    val title: LocalizedText,
    val detail: LocalizedText,
    val severity: DiagnosticSeverity,
)

data class LanScannerUiState(
    val isScanning: Boolean = false,
    val subnetCidr: String = "---.---.---.0/24",
    val scannedCount: Int = 0,
    val totalCount: Int = 254,
    val devices: List<LanDevice> = emptyList(),
    val knownCount: Int = 0,
    val newDevicesCount: Int = 0,
    val anomalyAlerts: List<LanAnomalyAlert> = emptyList(),
    val lastScanDurationMs: Long? = null,
    val errorMessage: LocalizedText? = null,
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

enum class StabilityTargetPreset(val labelEs: String, val labelEn: String, val host: String) {
    GATEWAY("Router (Puerta de enlace)", "Router (Gateway)", ""),
    CLOUDFLARE("1.1.1.1 (Cloudflare)", "1.1.1.1 (Cloudflare)", "1.1.1.1"),
    GOOGLE("8.8.8.8 (Google DNS)", "8.8.8.8 (Google DNS)", "8.8.8.8"),
    DUAL("Dual: Router + 1.1.1.1", "Dual: Router + 1.1.1.1", "DUAL"),
    CUSTOM("Personalizado", "Custom", ""),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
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

enum class AnomalyType(val labelEs: String, val labelEn: String) {
    PACKET_LOSS("Paquete perdido", "Packet lost"),
    HIGH_LATENCY("Pico > 150 ms", "Spike > 150 ms"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

data class PeriodicDiagnosticAlert(
    val detected: Boolean,
    val averageIntervalSec: Double,
    val jitterIntervalSec: Double,
    val eventCount: Int,
    val faultScope: FaultScope,
    val headline: LocalizedText,
    val diagnosisDetail: LocalizedText,
)

enum class FaultScope {
    WIFI_LOCAL,
    ISP_EXTERNAL,
    UNDETERMINED,
}

enum class SampleStatus {
    OK,
    TIMEOUT,
    SPIKE,
}

enum class ReportExportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    TXT("txt", "text/plain"),
}

data class StabilityExportSample(
    val sequence: Int,
    val timestampMs: Long,
    val timestampIso: String,
    val targetHost: String,
    val latencyMs: Double?,
    val jitterMs: Double,
    val status: SampleStatus,
    val rssiDbm: Int,
    val wifiChannel: Int?,
    val secondaryHost: String? = null,
    val secondaryLatencyMs: Double? = null,
    val secondaryLost: Boolean? = null,
)

data class StabilityUiState(
    val isRunning: Boolean = false,
    val startedAtMs: Long? = null,
    val keepRunningInBackground: Boolean = false,
    val isBackgroundServiceActive: Boolean = false,
    val microcutAlertsEnabled: Boolean = true,
    val exportSampleCount: Int = 0,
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
    val errorMessage: LocalizedText? = null,
)

enum class HopCategory {
    GATEWAY,
    ISP_TRANSIT,
    DESTINATION,
    TIMEOUT,
}

data class TracerouteHop(
    val ttl: Int,
    val ipAddress: String?,
    val hostname: String?,
    val latencyMs: Double?,
    val packetLost: Boolean,
    val category: HopCategory,
    val note: LocalizedText,
)

data class TracerouteUiState(
    val targetInput: String = "1.1.1.1",
    val resolvedIp: String? = null,
    val isRunning: Boolean = false,
    val hops: List<TracerouteHop> = emptyList(),
    val usedTcpFallback: Boolean = false,
    val lossDiagnosticSummary: LocalizedText? = null,
    val firstLossHopTtl: Int? = null,
    val errorMessage: LocalizedText? = null,
)

data class DnsProviderResult(
    val providerName: LocalizedText,
    val dnsIp: String,
    val isCurrentWifiDns: Boolean,
    val avgLatencyMs: Double?,
    val minLatencyMs: Double?,
    val successCount: Int,
    val totalTrials: Int,
    val isFastest: Boolean = false,
)

data class DnsBenchmarkUiState(
    val testDomain: String = "cloudflare.com",
    val isRunning: Boolean = false,
    val results: List<DnsProviderResult> = emptyList(),
    val recommendation: LocalizedText? = null,
    val errorMessage: LocalizedText? = null,
)

data class TroubleshootingRecommendation(
    val id: String,
    val causeTitle: String,
    val detail: String,
    val actionHint: String,
    val severity: DiagnosticSeverity,
)

data class MitigationUiState(
    val wifiLockActive: Boolean = false,
    val wifiLockModeLabel: String = "WIFI_MODE_FULL_LOW_LATENCY",
    val keepAliveActive: Boolean = false,
    val keepAliveHeartbeatsSent: Int = 0,
    val lastKeepAliveLatencyMs: Double? = null,
    val isRefreshingLink: Boolean = false,
    val lastLinkRefreshLabel: String? = null,
    val recommendations: List<TroubleshootingRecommendation> = emptyList(),
)

enum class SpeedTestPhase(val labelEs: String, val labelEn: String) {
    IDLE("Listo para iniciar", "Ready to start"),
    PING("Midiendo Ping previo...", "Measuring baseline Ping..."),
    DOWNLOAD("Midiendo Descarga (10 s)...", "Measuring Download (10 s)..."),
    UPLOAD("Midiendo Subida (10 s)...", "Measuring Upload (10 s)..."),
    COMPLETED("Prueba completada", "Test completed"),
    ERROR("Error en la prueba", "Test error"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

enum class BufferbloatGrade(val label: String) {
    A_PLUS("A+"),
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    F("F"),
    ;

    companion object {
        fun fromAddedLatencyMs(addedMs: Double): BufferbloatGrade = when {
            addedMs < 5.0 -> A_PLUS
            addedMs < 30.0 -> A
            addedMs < 60.0 -> B
            addedMs < 200.0 -> C
            addedMs < 400.0 -> D
            else -> F
        }
    }
}

data class BufferbloatResult(
    val baselinePingMs: Double,
    val downloadAvgPingMs: Double? = null,
    val downloadPeakPingMs: Double? = null,
    val downloadAddedMs: Double? = null,
    val uploadAvgPingMs: Double? = null,
    val uploadPeakPingMs: Double? = null,
    val uploadAddedMs: Double? = null,
    val gatewayBaselineMs: Double? = null,
    val gatewayDownloadAvgMs: Double? = null,
    val gatewayUploadAvgMs: Double? = null,
    val grade: BufferbloatGrade = BufferbloatGrade.A_PLUS,
    val diagnosticMessage: LocalizedText = LocalizedText("", ""),
    val isMeasuring: Boolean = false,
)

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
    val bufferbloat: BufferbloatResult? = null,
    val errorMessage: LocalizedText? = null,
)

enum class DnsLeakVerdict {
    IDLE,
    NO_LEAK_PRIVATE_DNS,
    ISP_EXPOSED_POSSIBLE_LEAK,
    ERROR,
}

data class DnsLeakUiState(
    val isRunning: Boolean = false,
    val declaredDnsServers: List<String> = emptyList(),
    val isPrivateDnsActive: Boolean = false,
    val privateDnsServerName: String? = null,
    val detectedPublicIp: String? = null,
    val detectedEdgeLocation: String? = null,
    val domainTraceSucceeded: Boolean? = null,
    val verdict: DnsLeakVerdict = DnsLeakVerdict.IDLE,
    val diagnosticSummary: LocalizedText? = null,
    val errorMessage: LocalizedText? = null,
)

enum class TlsTrustStatus {
    TRUSTED,
    UNTRUSTED_OR_MITM,
    CONNECTION_ERROR,
}

data class TlsHostResult(
    val hostUrl: String,
    val trustStatus: TlsTrustStatus,
    val protocolVersion: String? = null,
    val cipherSuite: String? = null,
    val issuerOrganization: String? = null,
    val issuerDistinguishedName: String? = null,
    val expiresAtLabel: String? = null,
    val isExpiringSoon: Boolean = false,
    val detailMessage: LocalizedText,
)

data class TlsAuditUiState(
    val primaryHostInput: String = "https://1.1.1.1",
    val secondaryHostInput: String = "https://www.google.com",
    val isRunning: Boolean = false,
    val results: List<TlsHostResult> = emptyList(),
    val errorMessage: LocalizedText? = null,
)

enum class PathMtuCompatibility {
    READY,
    SUPPORTED,
    DF_FLAG_UNSUPPORTED,
    UNREACHABLE,
}

data class PathMtuProbeResult(
    val payloadSizeBytes: Int,
    val mtuBytes: Int,
    val success: Boolean,
    val latencyMs: Double?,
    val fragmentedOrTooBig: Boolean = false,
    val detail: LocalizedText,
)

data class PathMtuUiState(
    val targetHostInput: String = "1.1.1.1",
    val isRunning: Boolean = false,
    val currentTestingPayload: Int? = null,
    val discoveredMaxMtu: Int? = null,
    val discoveredMaxPayload: Int? = null,
    val standardLabel: LocalizedText? = null,
    val compatibility: PathMtuCompatibility = PathMtuCompatibility.READY,
    val probes: List<PathMtuProbeResult> = emptyList(),
    val recommendation: LocalizedText? = null,
    val errorMessage: LocalizedText? = null,
)

enum class CaptivePortalVerdict {
    IDLE,
    CLEAN_DIRECT,
    CAPTIVE_PORTAL_DETECTED,
    PROXY_ROUTED,
    OFFLINE_OR_ERROR,
}

data class CaptivePortalUiState(
    val isRunning: Boolean = false,
    val proxyHostPort: String? = null,
    val httpStatusCode: Int? = null,
    val redirectLocation: String? = null,
    val redirectDomain: String? = null,
    val verdict: CaptivePortalVerdict = CaptivePortalVerdict.IDLE,
    val diagnosticSummary: LocalizedText? = null,
    val errorMessage: LocalizedText? = null,
)

enum class TrafficHistoryRange(val labelEs: String, val labelEn: String) {
    TODAY("Hoy", "Today"),
    LAST_7_DAYS("Últimos 7 días", "Last 7 days"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

data class HistoricalTrafficUiState(
    val hasUsagePermission: Boolean = false,
    val selectedRange: TrafficHistoryRange = TrafficHistoryRange.TODAY,
    val isLoading: Boolean = false,
    val wifiRxBytes: Long = 0L,
    val wifiTxBytes: Long = 0L,
    val mobileRxBytes: Long = 0L,
    val mobileTxBytes: Long = 0L,
    val wifiTotalBytes: Long = 0L,
    val mobileTotalBytes: Long = 0L,
    val wifiPercent: Float = 0f,
    val mobilePercent: Float = 0f,
    val errorMessage: LocalizedText? = null,
)

enum class FirewallAppFilter(val labelEs: String, val labelEn: String) {
    ALL("Todas", "All"),
    BLOCKED("Bloqueadas", "Blocked"),
    ALLOWED("Permitidas", "Allowed"),
    ;

    fun localized(isEnglish: Boolean): String = if (isEnglish) labelEn else labelEs
}

@Immutable
data class FirewallAppEntry(
    val packageName: String,
    val appName: String,
    val isBlocked: Boolean,
)

data class FirewallUiState(
    val isEnabled: Boolean = false,
    val isVpnActive: Boolean = false,
    val isLoadingApps: Boolean = false,
    val searchQuery: String = "",
    val selectedFilter: FirewallAppFilter = FirewallAppFilter.ALL,
    val apps: List<FirewallAppEntry> = emptyList(),
    val blockedCount: Int = 0,
    val statusMessage: LocalizedText? = null,
)


