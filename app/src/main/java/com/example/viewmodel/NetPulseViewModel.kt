package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LanScannerRepository
import com.example.data.SpeedTestRepository
import com.example.data.StabilityProbeEngine
import com.example.data.TrafficMonitorDataSource
import com.example.data.WifiMonitorDataSource
import com.example.model.LanScannerUiState
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestUiState
import com.example.model.StabilityTargetPreset
import com.example.model.StabilityUiState
import com.example.model.TrafficUiState
import com.example.model.WifiTelemetryState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NetPulseViewModel(application: Application) : AndroidViewModel(application) {

    private val wifiMonitor = WifiMonitorDataSource(application, viewModelScope)
    private val lanScanner = LanScannerRepository()
    private val trafficMonitor = TrafficMonitorDataSource(viewModelScope)
    private val stabilityEngine = StabilityProbeEngine(viewModelScope)
    private val speedTestRepo = SpeedTestRepository()

    val wifiState: StateFlow<WifiTelemetryState> = wifiMonitor.state
    val trafficState: StateFlow<TrafficUiState> = trafficMonitor.state
    val stabilityState: StateFlow<StabilityUiState> = stabilityEngine.state

    private val _lanState = MutableStateFlow(LanScannerUiState())
    val lanState: StateFlow<LanScannerUiState> = _lanState.asStateFlow()

    private val _speedState = MutableStateFlow(SpeedTestUiState())
    val speedState: StateFlow<SpeedTestUiState> = _speedState.asStateFlow()

    private var lanScanJob: Job? = null
    private var speedTestJob: Job? = null

    init {
        wifiMonitor.start()
        trafficMonitor.start()
    }

    fun onPermissionsOrLocationUpdated() {
        wifiMonitor.refreshPermissionAndLocationState()
    }

    fun startLanScan() {
        lanScanJob?.cancel()
        val wifi = wifiState.value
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
            ).catch { e ->
                _lanState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = e.localizedMessage ?: "Error al escanear la subred.",
                    )
                }
            }.collect { progress ->
                _lanState.update {
                    it.copy(
                        isScanning = !progress.completed,
                        subnetCidr = progress.subnetCidr,
                        scannedCount = progress.scannedCount,
                        totalCount = progress.totalCount,
                        devices = progress.devices,
                        lastScanDurationMs = progress.durationMs,
                        errorMessage = progress.error,
                    )
                }
            }
        }
    }

    fun cancelLanScan() {
        lanScanJob?.cancel()
        lanScanJob = null
        _lanState.update { it.copy(isScanning = false) }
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

    fun toggleStabilityTest() {
        if (stabilityState.value.isRunning) {
            stabilityEngine.stop()
        } else {
            stabilityEngine.start(wifiState.value.gatewayIp)
        }
    }

    fun clearStabilityHistory() {
        stabilityEngine.clearHistory()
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
                errorMessage = null,
            )
        }

        speedTestJob = viewModelScope.launch {
            speedTestRepo.runSpeedTest(
                downloadUrl = current.downloadUrl,
                uploadUrl = current.uploadUrl,
                durationSeconds = current.testDurationSeconds,
            ).catch { e ->
                _speedState.update {
                    it.copy(
                        phase = SpeedTestPhase.ERROR,
                        isRunning = false,
                        errorMessage = e.localizedMessage ?: "Error de red durante el test de velocidad.",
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

    override fun onCleared() {
        super.onCleared()
        wifiMonitor.stop()
        trafficMonitor.stop()
        stabilityEngine.stop()
        lanScanJob?.cancel()
        speedTestJob?.cancel()
    }
}
