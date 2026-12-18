package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiDiagnosticUiState
import com.example.data.ConnectionMitigationManager
import com.example.data.DnsBenchmarkRepository
import com.example.data.FirewallRepository
import com.example.data.FirewallRuntimeBus
import com.example.data.KnownDevicesRepository
import com.example.data.LanScannerRepository
import com.example.data.LocalizedSpeedException
import com.example.data.NetPulseMonitorCoordinator
import com.example.data.NetworkAddressUtils
import com.example.data.NetworkAiAnalyzer
import com.example.data.PathMtuRepository
import com.example.data.ShieldSecurityRepository
import com.example.data.SpeedTestRepository
import com.example.data.StabilityReportFormatter
import com.example.data.TracerouteEngine
import com.example.data.TrafficMonitorDataSource
import com.example.data.TrafficUsageHistoryRepository
import com.example.data.WifiChannelAnalyzer
import com.example.i18n.AppLanguage
import com.example.model.CaptivePortalUiState
import com.example.model.CaptivePortalVerdict
import com.example.model.ChannelScanUiState
import com.example.model.DnsBenchmarkUiState
import com.example.model.DnsLeakUiState
import com.example.model.DnsLeakVerdict
import com.example.model.FirewallAppFilter
import com.example.model.FirewallUiState
import com.example.model.HistoricalTrafficUiState
import com.example.model.LanDevice
import com.example.model.LanScannerUiState
import com.example.model.LocalizedText
import com.example.model.MitigationUiState
import com.example.model.PathMtuCompatibility
import com.example.model.PathMtuUiState
import com.example.model.PortScanUiState
import com.example.model.ReportExportFormat
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestUiState
import com.example.model.StabilityTargetPreset
import com.example.model.StabilityUiState
import com.example.model.TlsAuditUiState
import com.example.model.TracerouteUiState
import com.example.model.TrafficHistoryRange
import com.example.model.TrafficUiState
import com.example.model.WifiTelemetryState
import com.example.service.NetPulseFirewallService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NetPulseViewModel(application: Application) : AndroidViewModel(application) {

    init {
        NetPulseMonitorCoordinator.ensureInitialized(application)
    }

    private val wifiMonitor = NetPulseMonitorCoordinator.wifiMonitor
    private val stabilityEngine = NetPulseMonitorCoordinator.stabilityEngine
    private val channelAnalyzer = WifiChannelAnalyzer(application)
    private val lanScanner = LanScannerRepository()
    private val knownDevicesRepo = KnownDevicesRepository(application)
    private val trafficMonitor = TrafficMonitorDataSource(viewModelScope)
    private val tracerouteEngine = TracerouteEngine()
    private val dnsBenchmarkRepo = DnsBenchmarkRepository()
    private val speedTestRepo = SpeedTestRepository()
    private val mitigationManager = ConnectionMitigationManager(application, viewModelScope)
    private val shieldSecurityRepo = ShieldSecurityRepository()
    private val pathMtuRepo = PathMtuRepository()
    private val trafficUsageHistoryRepo = TrafficUsageHistoryRepository()
    private val firewallRepo = FirewallRepository(application)
    private val aiAnalyzer = NetworkAiAnalyzer()

    val language: StateFlow<AppLanguage> = NetPulseMonitorCoordinator.language
    val wifiState: StateFlow<WifiTelemetryState> = wifiMonitor.state
    val trafficState: StateFlow<TrafficUiState> = trafficMonitor.state
    val stabilityState: StateFlow<StabilityUiState> = stabilityEngine.state
    val mitigationState: StateFlow<MitigationUiState> = mitigationManager.state

    private val _channelState = MutableStateFlow(ChannelScanUiState())
    val channelState: StateFlow<ChannelScanUiState> = _channelState.asStateFlow()

    private val _lanState = MutableStateFlow(LanScannerUiState())
    val lanState: StateFlow<LanScannerUiState> = _lanState.asStateFlow()

    private val _portScanState = MutableStateFlow(PortScanUiState())
    val portScanState: StateFlow<PortScanUiState> = _portScanState.asStateFlow()

    private val _tracerouteState = MutableStateFlow(TracerouteUiState())
    val tracerouteState: StateFlow<TracerouteUiState> = _tracerouteState.asStateFlow()

    private val _dnsState = MutableStateFlow(DnsBenchmarkUiState())
    val dnsState: StateFlow<DnsBenchmarkUiState> = _dnsState.asStateFlow()

    private val _pathMtuState = MutableStateFlow(PathMtuUiState())
    val pathMtuState: StateFlow<PathMtuUiState> = _pathMtuState.asStateFlow()

    private val _dnsLeakState = MutableStateFlow(DnsLeakUiState())
    val dnsLeakState: StateFlow<DnsLeakUiState> = _dnsLeakState.asStateFlow()

    private val _tlsAuditState = MutableStateFlow(TlsAuditUiState())
    val tlsAuditState: StateFlow<TlsAuditUiState> = _tlsAuditState.asStateFlow()

    private val _captivePortalState = MutableStateFlow(CaptivePortalUiState())
    val captivePortalState: StateFlow<CaptivePortalUiState> = _captivePortalState.asStateFlow()

    private val _historicalTrafficState = MutableStateFlow(HistoricalTrafficUiState())
    val historicalTrafficState: StateFlow<HistoricalTrafficUiState> = _historicalTrafficState.asStateFlow()

    private val _firewallState = MutableStateFlow(
        FirewallUiState(
            isEnabled = firewallRepo.isFirewallEnabled() && FirewallRuntimeBus.isVpnActive.value,
            isVpnActive = FirewallRuntimeBus.isVpnActive.value,
            isLoadingApps = true,
            blockedCount = firewallRepo.getBlockedPackages().size,
        ),
    )
    val firewallState: StateFlow<FirewallUiState> = _firewallState.asStateFlow()

    private val _speedState = MutableStateFlow(SpeedTestUiState())
    val speedState: StateFlow<SpeedTestUiState> = _speedState.asStateFlow()

    private val _aiState = MutableStateFlow<AiDiagnosticUiState>(AiDiagnosticUiState.Idle)
    val aiState: StateFlow<AiDiagnosticUiState> = _aiState.asStateFlow()

    private var lanScanJob: Job? = null
    private var portScanJob: Job? = null
    private var tracerouteJob: Job? = null
    private var dnsJob: Job? = null
    private var pathMtuJob: Job? = null
    private var dnsLeakJob: Job? = null
    private var tlsAuditJob: Job? = null
    private var captivePortalJob: Job? = null
    private var historicalTrafficJob: Job? = null
    private var firewallAppsJob: Job? = null
    private var speedTestJob: Job? = null
    private var aiJob: Job? = null

    init {
        trafficMonitor.start()
        refreshTroubleshootingWizard()
        refreshHistoricalTrafficUsage()
        refreshFirewallApps()
        observeFirewallRuntime()
        if (wifiState.value.hasLocationPermission) {
            scanWifiChannels()
        }

        // Keep LAN subnet CIDR and Shield declared DNS / DoT status synced with active telemetry
        viewModelScope.launch {
            wifiState.collect { wifi ->
                val derived = NetworkAddressUtils.deriveSubnetCidr(wifi.localIp)
                if (derived != NetworkAddressUtils.UNKNOWN_SUBNET_PLACEHOLDER &&
                    !_lanState.value.isScanning &&
                    (_lanState.value.subnetCidr == NetworkAddressUtils.UNKNOWN_SUBNET_PLACEHOLDER || _lanState.value.devices.isEmpty())
                ) {
                    _lanState.update { it.copy(subnetCidr = derived) }
                }
                _dnsLeakState.update { current ->
                    current.copy(
                        declaredDnsServers = wifi.dnsServers,
                        isPrivateDnsActive = wifi.isPrivateDnsActive,
                        privateDnsServerName = wifi.privateDnsServerName,
                    )
                }
            }
        }
    }

    fun setLanguage(lang: AppLanguage) {
        NetPulseMonitorCoordinator.setLanguage(lang)
        refreshTroubleshootingWizard()
    }

    fun onPermissionsOrLocationUpdated() {
        wifiMonitor.refreshPermissionAndLocationState()
        if (wifiState.value.hasLocationPermission && !_channelState.value.hasScannedOnce) {
            scanWifiChannels()
        }
        refreshHistoricalTrafficUsage()
        refreshTroubleshootingWizard()
    }

    fun scanWifiChannels() {
        if (_channelState.value.isScanning) return
        _channelState.update { it.copy(isScanning = true, errorMessage = null) }
        val wifi = wifiState.value
        viewModelScope.launch {
            val result = channelAnalyzer.analyzeChannels(
                currentChannel = wifi.channelNumber,
                connectedBssid = wifi.bssid,
                connectedSsid = wifi.ssid,
            )
            _channelState.value = result
            refreshTroubleshootingWizard()
        }
    }

    fun dismissBandSwitchAlert() {
        wifiMonitor.dismissBandSwitchAlert()
    }

    fun startLanScan() {
        lanScanJob?.cancel()
        val wifi = wifiState.value
        val networkKey = currentNetworkTrustKey(wifi)
        _lanState.update {
            it.copy(
                isScanning = true,
                scannedCount = 0,
                errorMessage = null,
                lastScanDurationMs = null,
            )
        }
        lanScanJob = viewModelScope.launch {
            lanScanner.scanSubnet(
                localIpHint = wifi.localIp,
                gatewayIpHint = wifi.gatewayIp,
                dnsServers = wifi.dnsServers,
            ).catch { e ->
                _lanState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = LocalizedText(
                            es = e.localizedMessage ?: "Error al escanear la subred.",
                            en = e.localizedMessage ?: "Failed to scan local subnet.",
                        ),
                    )
                }
            }.collect { progress ->
                val (taggedDevices, alerts, knownCount) = if (progress.completed) {
                    knownDevicesRepo.evaluateAndTagDevices(networkKey, progress.devices)
                } else {
                    Triple(progress.devices, _lanState.value.anomalyAlerts, _lanState.value.knownCount)
                }
                _lanState.update {
                    it.copy(
                        isScanning = !progress.completed,
                        subnetCidr = progress.subnetCidr,
                        scannedCount = progress.scannedCount,
                        totalCount = progress.totalCount,
                        devices = taggedDevices,
                        knownCount = knownCount,
                        newDevicesCount = taggedDevices.count { d -> d.isNewDevice },
                        anomalyAlerts = alerts,
                        lastScanDurationMs = progress.durationMs,
                        errorMessage = progress.error,
                    )
                }
            }
        }
    }

    fun trustAllLanDevices() {
        val devices = _lanState.value.devices
        if (devices.isEmpty()) return
        val key = currentNetworkTrustKey(wifiState.value)
        val saved = knownDevicesRepo.trustAllCurrent(key, devices)
        _lanState.update { state ->
            state.copy(
                devices = state.devices.map { it.copy(isNewDevice = false) },
                knownCount = saved,
                newDevicesCount = 0,
                anomalyAlerts = emptyList(),
            )
        }
    }

    fun cancelLanScan() {
        lanScanJob?.cancel()
        lanScanJob = null
        _lanState.update { it.copy(isScanning = false) }
    }

    fun openDevicePortScan(device: LanDevice) {
        portScanJob?.cancel()
        _portScanState.value = PortScanUiState(
            targetDevice = device,
            isScanning = true,
            scannedPorts = 0,
            totalPorts = 10,
            findings = emptyList(),
            highestRisk = device.riskLevel,
        )
        portScanJob = viewModelScope.launch {
            lanScanner.scanDevicePorts(device.ipAddress)
                .catch {
                    _portScanState.update { it.copy(isScanning = false) }
                }
                .collect { progress ->
                    _portScanState.update {
                        it.copy(
                            isScanning = !progress.completed,
                            scannedPorts = progress.scannedPorts,
                            totalPorts = progress.totalPorts,
                            findings = progress.findings,
                            highestRisk = progress.highestRisk ?: it.highestRisk,
                        )
                    }
                    if (progress.completed) {
                        val updatedRisk = progress.highestRisk
                        val openPortNumbers = progress.findings.map { it.port }
                        _lanState.update { lan ->
                            lan.copy(
                                devices = lan.devices.map { d ->
                                    if (d.ipAddress == device.ipAddress) {
                                        d.copy(
                                            openPorts = if (openPortNumbers.isNotEmpty()) openPortNumbers else d.openPorts,
                                            riskLevel = updatedRisk,
                                        )
                                    } else {
                                        d
                                    }
                                },
                            )
                        }
                    }
                }
        }
    }

    fun dismissPortScan() {
        portScanJob?.cancel()
        portScanJob = null
        _portScanState.value = PortScanUiState()
    }

    fun resetTrafficSession() {
        trafficMonitor.resetSession()
    }

    fun selectStabilityPreset(preset: StabilityTargetPreset) {
        stabilityEngine.selectPreset(preset)
    }

    fun updateStabilityCustomHost(host: String) {
        stabilityEngine.updateCustomHost(host)
    }

    fun updateStabilityInterval(intervalMs: Int) {
        stabilityEngine.updateIntervalMs(intervalMs)
    }

    fun setMicrocutAlertsEnabled(enabled: Boolean) {
        stabilityEngine.setMicrocutAlertsEnabled(enabled)
    }

    fun setBackgroundMonitoringEnabled(enabled: Boolean): Boolean {
        val ctx = getApplication<Application>()
        return if (enabled) {
            NetPulseMonitorCoordinator.startBackgroundMonitoring(
                context = ctx,
                gatewayIp = wifiState.value.gatewayIp,
            )
        } else {
            NetPulseMonitorCoordinator.stopBackgroundServiceOnly(ctx)
            true
        }
    }

    fun toggleStabilityTest() {
        val ctx = getApplication<Application>()
        if (stabilityState.value.isRunning) {
            NetPulseMonitorCoordinator.stopAllMonitoring(ctx)
            refreshTroubleshootingWizard()
        } else {
            val started = stabilityEngine.start(wifiState.value.gatewayIp)
            if (started && stabilityState.value.keepRunningInBackground) {
                NetPulseMonitorCoordinator.startBackgroundMonitoring(
                    context = ctx,
                    gatewayIp = wifiState.value.gatewayIp,
                )
            }
        }
    }

    fun clearStabilityHistory() {
        stabilityEngine.clearHistory()
        refreshTroubleshootingWizard()
    }

    fun buildStabilityReportContent(format: ReportExportFormat): String {
        val isEnglish = language.value == AppLanguage.EN
        val st = stabilityState.value
        val samples = stabilityEngine.getExportSamplesSnapshot()
        val wifi = wifiState.value
        return when (format) {
            ReportExportFormat.CSV -> StabilityReportFormatter.buildCsv(
                samples = samples,
                isEnglish = isEnglish,
            )
            ReportExportFormat.TXT -> StabilityReportFormatter.buildTxtSummary(
                state = st,
                samples = samples,
                wifi = wifi,
                isEnglish = isEnglish,
            )
        }
    }

    suspend fun writeReportToUri(
        uri: Uri,
        format: ReportExportFormat,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val content = buildStabilityReportContent(format)
            val resolver = getApplication<Application>().contentResolver
            resolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                writer.write(content)
            } ?: error("Output stream unavailable")
            Unit
        }
    }

    suspend fun createShareableReportUri(
        format: ReportExportFormat,
    ): Result<Pair<Uri, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val app = getApplication<Application>()
            val reportsDir = File(app.cacheDir, "reports").apply { mkdirs() }
            val fileName = StabilityReportFormatter.defaultFileName(format)
            val outFile = File(reportsDir, fileName)
            val content = buildStabilityReportContent(format)
            outFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                app,
                "${app.packageName}.fileprovider",
                outFile,
            )
            uri to fileName
        }
    }

    fun updateTracerouteTarget(target: String) {
        _tracerouteState.update { it.copy(targetInput = target, errorMessage = null) }
    }

    fun startTraceroute() {
        tracerouteJob?.cancel()
        val target = _tracerouteState.value.targetInput
        _tracerouteState.update {
            it.copy(
                isRunning = true,
                hops = emptyList(),
                resolvedIp = null,
                usedTcpFallback = false,
                lossDiagnosticSummary = null,
                firstLossHopTtl = null,
                errorMessage = null,
            )
        }
        tracerouteJob = viewModelScope.launch {
            tracerouteEngine.traceRoute(target, wifiState.value.gatewayIp)
                .catch { e ->
                    _tracerouteState.update {
                        it.copy(
                            isRunning = false,
                            errorMessage = LocalizedText(
                                es = e.localizedMessage ?: "Error en Traceroute.",
                                en = e.localizedMessage ?: "Traceroute error.",
                            ),
                        )
                    }
                }
                .collect { update ->
                    _tracerouteState.update {
                        it.copy(
                            resolvedIp = update.resolvedIp ?: it.resolvedIp,
                            isRunning = !update.completed,
                            hops = update.hops,
                            usedTcpFallback = update.usedTcpFallback,
                            lossDiagnosticSummary = update.summary,
                            firstLossHopTtl = update.firstLossHopTtl,
                            errorMessage = update.error,
                        )
                    }
                    if (update.completed) {
                        refreshTroubleshootingWizard()
                    }
                }
        }
    }

    fun cancelTraceroute() {
        tracerouteJob?.cancel()
        tracerouteJob = null
        _tracerouteState.update { it.copy(isRunning = false) }
    }

    fun updateDnsBenchmarkDomain(domain: String) {
        _dnsState.update { it.copy(testDomain = domain, errorMessage = null) }
    }

    fun runDnsBenchmark() {
        dnsJob?.cancel()
        _dnsState.update { it.copy(isRunning = true, errorMessage = null) }
        dnsJob = viewModelScope.launch {
            runCatching {
                dnsBenchmarkRepo.runBenchmark(
                    domain = _dnsState.value.testDomain,
                    currentWifiDns = wifiState.value.dnsServers,
                )
            }.onSuccess { summary ->
                _dnsState.update {
                    it.copy(
                        isRunning = false,
                        results = summary.results,
                        recommendation = summary.recommendation,
                    )
                }
                refreshTroubleshootingWizard()
            }.onFailure { e ->
                    _dnsState.update {
                        it.copy(
                            isRunning = false,
                            errorMessage = LocalizedText(
                                es = e.localizedMessage ?: "Error al evaluar servidores DNS.",
                                en = e.localizedMessage ?: "Failed to benchmark DNS resolvers.",
                            ),
                        )
                    }
                }
            }
        }

    fun updatePathMtuTarget(target: String) {
        _pathMtuState.update { it.copy(targetHostInput = target, errorMessage = null) }
    }

    fun startPathMtuTest() {
        pathMtuJob?.cancel()
        val target = _pathMtuState.value.targetHostInput
        pathMtuJob = viewModelScope.launch {
            pathMtuRepo.runPathMtuTest(target)
                .catch { e ->
                    _pathMtuState.update {
                        it.copy(
                            isRunning = false,
                            compatibility = PathMtuCompatibility.UNREACHABLE,
                            errorMessage = LocalizedText(
                                es = e.localizedMessage ?: "Error al ejecutar prueba Path MTU.",
                                en = e.localizedMessage ?: "Failed to run Path MTU test.",
                            ),
                        )
                    }
                }
                .collect { state ->
                    _pathMtuState.value = state
                }
        }
    }

    fun cancelPathMtuTest() {
        pathMtuJob?.cancel()
        pathMtuJob = null
        _pathMtuState.update { it.copy(isRunning = false, currentTestingPayload = null) }
    }

    fun toggleWifiLock(enabled: Boolean) {
        mitigationManager.setWifiLockEnabled(enabled)
        refreshTroubleshootingWizard()
    }

    fun toggleKeepAlive(enabled: Boolean) {
        mitigationManager.setKeepAliveEnabled(enabled) { wifiState.value.gatewayIp }
    }

    fun refreshLinkAndSockets() {
        mitigationManager.refreshLinkAndCache {
            speedTestRepo.evictConnectionPool()
            wifiMonitor.refreshPermissionAndLocationState()
            refreshTroubleshootingWizard()
        }
    }

    fun refreshTroubleshootingWizard() {
        mitigationManager.refreshRecommendations(
            wifi = wifiState.value,
            channels = _channelState.value,
            dns = _dnsState.value,
            stability = stabilityState.value,
            traceroute = _tracerouteState.value,
            isEnglish = language.value == AppLanguage.EN,
        )
    }

    fun runDnsLeakAudit() {
        dnsLeakJob?.cancel()
        val wifi = wifiState.value
        _dnsLeakState.update {
            it.copy(
                isRunning = true,
                declaredDnsServers = wifi.dnsServers,
                isPrivateDnsActive = wifi.isPrivateDnsActive,
                privateDnsServerName = wifi.privateDnsServerName,
                errorMessage = null,
            )
        }
        dnsLeakJob = viewModelScope.launch {
            runCatching {
                shieldSecurityRepo.runDnsLeakAudit(wifi)
            }.onSuccess { result ->
                _dnsLeakState.value = result
            }.onFailure { e ->
                _dnsLeakState.update {
                    it.copy(
                        isRunning = false,
                        verdict = DnsLeakVerdict.ERROR,
                        errorMessage = LocalizedText(
                            es = e.localizedMessage ?: "Error al ejecutar la auditoría DNS.",
                            en = e.localizedMessage ?: "Failed to run DNS leak audit.",
                        ),
                    )
                }
            }
        }
    }

    fun updateTlsHosts(primaryHost: String, secondaryHost: String) {
        _tlsAuditState.update {
            it.copy(
                primaryHostInput = primaryHost,
                secondaryHostInput = secondaryHost,
                errorMessage = null,
            )
        }
    }

    fun runTlsIntegrityAudit() {
        tlsAuditJob?.cancel()
        val current = _tlsAuditState.value
        _tlsAuditState.update { it.copy(isRunning = true, errorMessage = null) }
        tlsAuditJob = viewModelScope.launch {
            runCatching {
                shieldSecurityRepo.runTlsIntegrityCheck(
                    primaryInput = current.primaryHostInput,
                    secondaryInput = current.secondaryHostInput,
                )
            }.onSuccess { auditResult ->
                _tlsAuditState.value = auditResult
            }.onFailure { e ->
                    _tlsAuditState.update {
                        it.copy(
                            isRunning = false,
                            errorMessage = LocalizedText(
                                es = e.localizedMessage ?: "Error al verificar certificados SSL/TLS.",
                                en = e.localizedMessage ?: "Failed to verify SSL/TLS certificates.",
                            ),
                        )
                    }
                }
            }
        }

    fun runCaptivePortalCheck() {
        captivePortalJob?.cancel()
        _captivePortalState.update { it.copy(isRunning = true, errorMessage = null) }
        captivePortalJob = viewModelScope.launch {
            runCatching {
                shieldSecurityRepo.runCaptivePortalAndProxyCheck(getApplication())
            }.onSuccess { result ->
                _captivePortalState.value = result
            }.onFailure { e ->
                _captivePortalState.update {
                    it.copy(
                        isRunning = false,
                        verdict = CaptivePortalVerdict.OFFLINE_OR_ERROR,
                        errorMessage = LocalizedText(
                            es = e.localizedMessage ?: "Error al comprobar portal cautivo o proxy.",
                            en = e.localizedMessage ?: "Failed to check captive portal or proxy.",
                        ),
                    )
                }
            }
        }
    }

    fun selectTrafficHistoryRange(range: TrafficHistoryRange) {
        _historicalTrafficState.update { it.copy(selectedRange = range) }
        refreshHistoricalTrafficUsage()
    }

    fun refreshHistoricalTrafficUsage() {
        historicalTrafficJob?.cancel()
        val selectedRange = _historicalTrafficState.value.selectedRange
        val hasPerm = trafficUsageHistoryRepo.hasUsageStatsPermission(getApplication())
        if (!hasPerm) {
            _historicalTrafficState.update {
                it.copy(
                    hasUsagePermission = false,
                    isLoading = false,
                    errorMessage = null,
                )
            }
            return
        }
        _historicalTrafficState.update { it.copy(hasUsagePermission = true, isLoading = true, errorMessage = null) }
        historicalTrafficJob = viewModelScope.launch {
            val result = trafficUsageHistoryRepo.queryComparativeUsage(getApplication(), selectedRange)
            _historicalTrafficState.value = result
        }
    }

    private fun observeFirewallRuntime() {
        viewModelScope.launch {
            FirewallRuntimeBus.isVpnActive.collect { active ->
                _firewallState.update {
                    it.copy(
                        isVpnActive = active,
                        isEnabled = active || (firewallRepo.isFirewallEnabled() && active),
                    )
                }
            }
        }
        viewModelScope.launch {
            FirewallRuntimeBus.externalPauseNotice.collect { notice ->
                if (notice != null) {
                    _firewallState.update { it.copy(statusMessage = notice) }
                }
            }
        }
    }

    fun refreshFirewallApps() {
        firewallAppsJob?.cancel()
        _firewallState.update { it.copy(isLoadingApps = true) }
        firewallAppsJob = viewModelScope.launch {
            val blocked = firewallRepo.getBlockedPackages()
            val apps = firewallRepo.loadInstalledApps(blocked)
            _firewallState.update {
                it.copy(
                    isLoadingApps = false,
                    apps = apps,
                    blockedCount = blocked.size,
                )
            }
        }
    }

    fun updateFirewallSearch(query: String) {
        _firewallState.update { it.copy(searchQuery = query) }
    }

    fun selectFirewallFilter(filter: FirewallAppFilter) {
        _firewallState.update { it.copy(selectedFilter = filter) }
    }

    fun notifyNeedBlockedAppForFirewall() {
        _firewallState.update {
            it.copy(
                isEnabled = false,
                isVpnActive = false,
                statusMessage = LocalizedText(
                    es = "Bloquea al menos 1 app en la lista antes de activar el firewall.",
                    en = "Block at least 1 app in the list before enabling the firewall.",
                ),
            )
        }
    }

    fun onVpnPermissionDenied() {
        firewallRepo.setFirewallEnabled(false)
        _firewallState.update {
            it.copy(
                isEnabled = false,
                isVpnActive = false,
                statusMessage = LocalizedText(
                    es = "Permiso VPN rechazado por el usuario. No se pudo activar el firewall.",
                    en = "VPN permission was denied by the user. Firewall could not be enabled.",
                ),
            )
        }
    }

    fun enableFirewallAfterPermission() {
        val blocked = firewallRepo.getBlockedPackages()
        if (blocked.isEmpty()) {
            disableFirewall()
            notifyNeedBlockedAppForFirewall()
            return
        }
        FirewallRuntimeBus.setExternalPauseNotice(null)
        firewallRepo.setFirewallEnabled(true)
        _firewallState.update {
            it.copy(
                isEnabled = true,
                statusMessage = null,
            )
        }
        val app = getApplication<Application>()
        ContextCompat.startForegroundService(app, NetPulseFirewallService.createStartOrRebuildIntent(app))
    }

    fun disableFirewall() {
        firewallRepo.setFirewallEnabled(false)
        FirewallRuntimeBus.setExternalPauseNotice(null)
        _firewallState.update {
            it.copy(
                isEnabled = false,
                isVpnActive = false,
                statusMessage = null,
            )
        }
        val app = getApplication<Application>()
        if (FirewallRuntimeBus.isVpnActive.value) {
            app.startService(NetPulseFirewallService.createStopIntent(app))
        } else {
            app.stopService(NetPulseFirewallService.createStopIntent(app))
        }
    }

    fun toggleFirewallAppBlocked(packageName: String, blocked: Boolean) {
        val updatedBlocked = firewallRepo.getBlockedPackages().toMutableSet()
        if (blocked) {
            updatedBlocked.add(packageName)
        } else {
            updatedBlocked.remove(packageName)
        }
        firewallRepo.setBlockedPackages(updatedBlocked)

        _firewallState.update { current ->
            val updatedApps = current.apps.map { entry ->
                if (entry.packageName == packageName) entry.copy(isBlocked = blocked) else entry
            }
            current.copy(
                apps = updatedApps,
                blockedCount = updatedBlocked.size,
                statusMessage = null,
            )
        }

        val app = getApplication<Application>()
        if (updatedBlocked.isEmpty()) {
            if (firewallRepo.isFirewallEnabled() || FirewallRuntimeBus.isVpnActive.value) {
                disableFirewall()
            }
        } else if (firewallRepo.isFirewallEnabled() || FirewallRuntimeBus.isVpnActive.value) {
            ContextCompat.startForegroundService(app, NetPulseFirewallService.createStartOrRebuildIntent(app))
        }
    }

    fun updateSpeedEndpoints(downloadUrl: String, uploadUrl: String) {
        _speedState.update {
            it.copy(
                downloadUrl = downloadUrl.trim(),
                uploadUrl = uploadUrl.trim(),
            )
        }
    }

    fun resetSpeedEndpointsToDefault() {
        _speedState.update {
            it.copy(
                downloadUrl = "https://speed.cloudflare.com/__down?bytes=50000000",
                uploadUrl = "https://speed.cloudflare.com/__up",
            )
        }
    }

    fun startSpeedTest() {
        speedTestJob?.cancel()
        val current = _speedState.value
        val gatewayHint = wifiState.value.gatewayIp
        _speedState.update {
            it.copy(
                phase = SpeedTestPhase.PING,
                isRunning = true,
                progressFraction = 0.02f,
                liveSpeedMbps = 0.0,
                pingMs = null,
                downloadMbps = null,
                uploadMbps = null,
                speedHistoryMbps = emptyList(),
                bufferbloat = null,
                errorMessage = null,
            )
        }

        speedTestJob = viewModelScope.launch {
            speedTestRepo.runSpeedTest(
                downloadUrl = current.downloadUrl,
                uploadUrl = current.uploadUrl,
                durationSeconds = current.testDurationSeconds,
                gatewayIp = gatewayHint,
            ).catch { e ->
                val localized = if (e is LocalizedSpeedException) {
                    e.localized
                } else {
                    LocalizedText(
                        es = e.localizedMessage ?: "Error de red durante el test de velocidad.",
                        en = e.localizedMessage ?: "Network error during speed test.",
                    )
                }
                _speedState.update {
                    it.copy(
                        phase = SpeedTestPhase.ERROR,
                        isRunning = false,
                        errorMessage = localized,
                    )
                }
            }.collect { progress ->
                _speedState.update { st ->
                    val history = if (progress.phase == SpeedTestPhase.DOWNLOAD || progress.phase == SpeedTestPhase.UPLOAD) {
                        (st.speedHistoryMbps + progress.liveSpeedMbps).takeLast(50)
                    } else {
                        st.speedHistoryMbps
                    }
                    st.copy(
                        phase = progress.phase,
                        isRunning = progress.phase != SpeedTestPhase.COMPLETED && progress.phase != SpeedTestPhase.ERROR,
                        progressFraction = progress.progressFraction,
                        liveSpeedMbps = progress.liveSpeedMbps,
                        pingMs = progress.pingMs ?: st.pingMs,
                        downloadMbps = progress.downloadMbps ?: st.downloadMbps,
                        uploadMbps = progress.uploadMbps ?: st.uploadMbps,
                        speedHistoryMbps = history,
                        bufferbloat = progress.bufferbloat ?: st.bufferbloat,
                        errorMessage = progress.errorMessage,
                    )
                }
            }
        }
    }

    fun cancelSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        _speedState.update {
            it.copy(
                phase = SpeedTestPhase.IDLE,
                isRunning = false,
                progressFraction = 0f,
                liveSpeedMbps = 0.0,
            )
        }
    }

    fun analyzeCurrentNetworkWithAi(customQuestion: String? = null) {
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            aiAnalyzer.streamDiagnosis(
                wifi = wifiState.value,
                lan = lanState.value,
                stability = stabilityState.value,
                speed = speedState.value,
                userQuestion = customQuestion,
            ).collect { state ->
                _aiState.value = state
            }
        }
    }

    fun resetAiAnalysis() {
        aiJob?.cancel()
        aiJob = null
        _aiState.value = AiDiagnosticUiState.Idle
    }

    private fun currentNetworkTrustKey(wifi: WifiTelemetryState): String {
        val subnet = if (NetworkAddressUtils.isValidUsableIpv4(wifi.localIp)) {
            wifi.localIp.substringBeforeLast('.')
        } else {
            "unknown_subnet"
        }
        return "${wifi.ssid}_$subnet"
    }

    override fun onCleared() {
        super.onCleared()
        // Notice: When background foreground service is active, do NOT stop wifiMonitor or stabilityEngine!
        if (!stabilityState.value.isBackgroundServiceActive) {
            stabilityEngine.stop()
        }
        trafficMonitor.stop()
        mitigationManager.releaseAll()
        lanScanJob?.cancel()
        portScanJob?.cancel()
        tracerouteJob?.cancel()
        dnsJob?.cancel()
        pathMtuJob?.cancel()
        dnsLeakJob?.cancel()
        tlsAuditJob?.cancel()
        captivePortalJob?.cancel()
        historicalTrafficJob?.cancel()
        firewallAppsJob?.cancel()
        speedTestJob?.cancel()
        aiJob?.cancel()
    }
}
