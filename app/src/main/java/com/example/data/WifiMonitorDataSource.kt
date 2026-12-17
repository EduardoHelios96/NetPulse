package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.model.DiagnosticSeverity
import com.example.model.SignalQuality
import com.example.model.WifiEventLog
import com.example.model.WifiIssue
import com.example.model.WifiTelemetryState
import java.net.Inet4Address
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WifiMonitorDataSource(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _state = MutableStateFlow(WifiTelemetryState())
    val state: StateFlow<WifiTelemetryState> = _state.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var tickerJob: Job? = null
    private var lastKnownIp: String? = null
    private var lastKnownGateway: String? = null
    private var lastKnownBssid: String? = null
    private var lastKnownSsid: String? = null
    private var wasWifiConnected: Boolean = false
    private var lastWifiInfo: WifiInfo? = null
    private var lastLinkProperties: LinkProperties? = null

    fun start() {
        refreshPermissionAndLocationState()
        registerCallback()
        startTicker()
    }

    fun stop() {
        tickerJob?.cancel()
        tickerJob = null
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }

    fun refreshPermissionAndLocationState() {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val locationEnabled = isLocationServiceEnabled()
        _state.update {
            it.copy(
                hasLocationPermission = hasFine && hasNearby,
                isLocationServiceEnabled = locationEnabled,
            )
        }
        evaluateCurrentNetwork()
    }

    private fun isLocationServiceEnabled(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            locationManager.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun registerCallback() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }

        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    scope.launch(Dispatchers.IO) {
                        val caps = connectivityManager.getNetworkCapabilities(network)
                        val props = connectivityManager.getLinkProperties(network)
                        handleNetworkSnapshot(caps, props)
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    scope.launch(Dispatchers.IO) {
                        val props = connectivityManager.getLinkProperties(network) ?: lastLinkProperties
                        handleNetworkSnapshot(networkCapabilities, props)
                    }
                }

                override fun onLinkPropertiesChanged(
                    network: Network,
                    linkProperties: LinkProperties,
                ) {
                    scope.launch(Dispatchers.IO) {
                        lastLinkProperties = linkProperties
                        val caps = connectivityManager.getNetworkCapabilities(network)
                        handleNetworkSnapshot(caps, linkProperties)
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch(Dispatchers.IO) {
                        handleWifiLost()
                    }
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch(Dispatchers.IO) {
                        val caps = connectivityManager.getNetworkCapabilities(network)
                        val props = connectivityManager.getLinkProperties(network)
                        handleNetworkSnapshot(caps, props)
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    scope.launch(Dispatchers.IO) {
                        val props = connectivityManager.getLinkProperties(network) ?: lastLinkProperties
                        handleNetworkSnapshot(networkCapabilities, props)
                    }
                }

                override fun onLinkPropertiesChanged(
                    network: Network,
                    linkProperties: LinkProperties,
                ) {
                    scope.launch(Dispatchers.IO) {
                        lastLinkProperties = linkProperties
                        val caps = connectivityManager.getNetworkCapabilities(network)
                        handleNetworkSnapshot(caps, linkProperties)
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch(Dispatchers.IO) {
                        handleWifiLost()
                    }
                }
            }
        }

        networkCallback = callback
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        runCatching {
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                evaluateCurrentNetwork()
                delay(1200L)
            }
        }
    }

    private fun evaluateCurrentNetwork() {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val props = activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        handleNetworkSnapshot(caps, props)
    }

    private fun handleNetworkSnapshot(
        caps: NetworkCapabilities?,
        linkProperties: LinkProperties?,
    ) {
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        if (!isWifi) {
            if (wasWifiConnected) {
                handleWifiLost()
            } else {
                _state.update {
                    it.copy(
                        isConnected = false,
                        isWifiTransport = false,
                        signalQuality = SignalQuality.DISCONNECTED,
                        issues = buildDiagnostics(
                            isConnected = false,
                            rssiDbm = -127,
                            rssiHistory = it.rssiHistory,
                            frequencyMhz = 0,
                            channelNumber = null,
                            linkSpeedMbps = 0,
                            dhcpRenewals = it.dhcpRenewalsCount,
                            disconnects = it.disconnectsCount,
                        ),
                    )
                }
            }
            return
        }

        val wifiInfoFromCaps: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            caps.transportInfo as? WifiInfo
        } else {
            null
        }
        val effectiveWifiInfo = wifiInfoFromCaps ?: lastWifiInfo ?: getLegacyWifiInfo()
        if (wifiInfoFromCaps != null) {
            lastWifiInfo = wifiInfoFromCaps
        }
        if (linkProperties != null) {
            lastLinkProperties = linkProperties
        }

        val liveRssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            caps.signalStrength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED &&
            caps.signalStrength > -126
        ) {
            caps.signalStrength
        } else {
            effectiveWifiInfo?.rssi ?: -127
        }

        val rawSsid = effectiveWifiInfo?.ssid?.trim('"')
        val cleanSsid = when {
            rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>" -> {
                if (!_state.value.hasLocationPermission) {
                    "Permiso requerido"
                } else if (!isLocationServiceEnabled()) {
                    "Ubicación desactivada"
                } else {
                    "Red Wi-Fi oculta / desconocida"
                }
            }
            else -> rawSsid
        }

        val cleanBssid = effectiveWifiInfo?.bssid?.takeIf {
            it.isNotBlank() && it != "02:00:00:00:00:00"
        } ?: "--:--:--:--:--:--"

        val linkSpeed = effectiveWifiInfo?.linkSpeed ?: 0
        val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            effectiveWifiInfo?.rxLinkSpeedMbps?.takeIf { it > 0 }
        } else null
        val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            effectiveWifiInfo?.txLinkSpeedMbps?.takeIf { it > 0 }
        } else null
        val freqMhz = effectiveWifiInfo?.frequency ?: 0

        val effectiveProps = linkProperties ?: lastLinkProperties
        val ipv4LinkAddress = effectiveProps?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }
        val localIp = ipv4LinkAddress?.address?.hostAddress ?: getLegacyLocalIp()
        val prefixLength = ipv4LinkAddress?.prefixLength ?: 24
        val gatewayIp = effectiveProps?.routes
            ?.firstOrNull { it.gateway is Inet4Address }
            ?.gateway
            ?.hostAddress
            ?: getLegacyGatewayIp()
        val dnsServers = effectiveProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            .orEmpty()
            .ifEmpty { getLegacyDnsServers() }

        val channel = frequencyToChannel(freqMhz)
        val band = frequencyToBandLabel(freqMhz)
        val quality = classifyRssi(liveRssi)

        val nowMs = System.currentTimeMillis()
        val nowLabel = timeFormat.format(Date(nowMs))

        var dhcpRenewals = _state.value.dhcpRenewalsCount
        val logs = _state.value.eventLog.toMutableList()

        if (!wasWifiConnected) {
            logs.add(
                0,
                WifiEventLog(
                    timestampMs = nowMs,
                    timestampLabel = nowLabel,
                    message = "Conectado a $cleanSsid ($localIp)",
                    severity = DiagnosticSeverity.OK,
                ),
            )
        } else {
            if (lastKnownIp != null && localIp != "---.---.---.---" && lastKnownIp != localIp) {
                dhcpRenewals++
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = "Renovación DHCP: IP cambió de $lastKnownIp a $localIp",
                        severity = DiagnosticSeverity.WARNING,
                    ),
                )
            }
            if (lastKnownGateway != null && gatewayIp != "---.---.---.---" && lastKnownGateway != gatewayIp) {
                dhcpRenewals++
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = "Cambio de Gateway: $lastKnownGateway → $gatewayIp",
                        severity = DiagnosticSeverity.WARNING,
                    ),
                )
            }
            if (lastKnownBssid != null &&
                cleanBssid != "--:--:--:--:--:--" &&
                lastKnownBssid != cleanBssid &&
                lastKnownSsid == cleanSsid
            ) {
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = "Roaming BSSID detectado: $lastKnownBssid → $cleanBssid",
                        severity = DiagnosticSeverity.INFO,
                    ),
                )
            }
        }

        wasWifiConnected = true
        if (localIp != "---.---.---.---") lastKnownIp = localIp
        if (gatewayIp != "---.---.---.---") lastKnownGateway = gatewayIp
        if (cleanBssid != "--:--:--:--:--:--") lastKnownBssid = cleanBssid
        lastKnownSsid = cleanSsid

        val updatedHistory = if (liveRssi > -126) {
            (_state.value.rssiHistory + liveRssi).takeLast(60)
        } else {
            _state.value.rssiHistory
        }

        val issues = buildDiagnostics(
            isConnected = true,
            rssiDbm = liveRssi,
            rssiHistory = updatedHistory,
            frequencyMhz = freqMhz,
            channelNumber = channel,
            linkSpeedMbps = linkSpeed,
            dhcpRenewals = dhcpRenewals,
            disconnects = _state.value.disconnectsCount,
        )

        _state.update {
            it.copy(
                isConnected = true,
                isWifiTransport = true,
                hasLocationPermission = it.hasLocationPermission,
                isLocationServiceEnabled = isLocationServiceEnabled(),
                ssid = cleanSsid,
                bssid = cleanBssid,
                localIp = localIp,
                subnetPrefixLength = prefixLength,
                gatewayIp = gatewayIp,
                dnsServers = dnsServers,
                linkSpeedMbps = linkSpeed,
                rxLinkSpeedMbps = rxSpeed,
                txLinkSpeedMbps = txSpeed,
                frequencyMhz = freqMhz,
                bandLabel = band,
                channelNumber = channel,
                rssiDbm = liveRssi,
                signalQuality = quality,
                rssiHistory = updatedHistory,
                dhcpRenewalsCount = dhcpRenewals,
                issues = issues,
                eventLog = logs.take(30),
            )
        }
    }

    private fun handleWifiLost() {
        val wasConnectedBefore = wasWifiConnected
        wasWifiConnected = false
        lastWifiInfo = null
        lastLinkProperties = null
        val nowMs = System.currentTimeMillis()
        val nowLabel = timeFormat.format(Date(nowMs))

        _state.update { current ->
            val newDisconnects = if (wasConnectedBefore) current.disconnectsCount + 1 else current.disconnectsCount
            val updatedLogs = if (wasConnectedBefore) {
                (listOf(
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = "Pérdida de enlace Wi-Fi detectada",
                        severity = DiagnosticSeverity.CRITICAL,
                    ),
                ) + current.eventLog).take(30)
            } else {
                current.eventLog
            }
            current.copy(
                isConnected = false,
                isWifiTransport = false,
                rssiDbm = -127,
                signalQuality = SignalQuality.DISCONNECTED,
                disconnectsCount = newDisconnects,
                eventLog = updatedLogs,
                issues = buildDiagnostics(
                    isConnected = false,
                    rssiDbm = -127,
                    rssiHistory = current.rssiHistory,
                    frequencyMhz = 0,
                    channelNumber = null,
                    linkSpeedMbps = 0,
                    dhcpRenewals = current.dhcpRenewalsCount,
                    disconnects = newDisconnects,
                ),
            )
        }
    }

    private fun buildDiagnostics(
        isConnected: Boolean,
        rssiDbm: Int,
        rssiHistory: List<Int>,
        frequencyMhz: Int,
        channelNumber: Int?,
        linkSpeedMbps: Int,
        dhcpRenewals: Int,
        disconnects: Int,
    ): List<WifiIssue> {
        val nowLabel = timeFormat.format(Date())
        if (!isConnected) {
            return listOf(
                WifiIssue(
                    id = "disconnected",
                    title = "Sin enlace Wi-Fi activo",
                    detail = "Conéctate a una red Wi-Fi para inspeccionar canal, RSSI, puerta de enlace y estabilidad.",
                    severity = DiagnosticSeverity.CRITICAL,
                    timestampLabel = nowLabel,
                ),
            )
        }

        val issues = mutableListOf<WifiIssue>()

        if (rssiDbm in -125..-82) {
            issues += WifiIssue(
                id = "rssi_critical",
                title = "Señal crítica ($rssiDbm dBm)",
                detail = "Alta probabilidad de pérdida de paquetes y microcortes. Acércate al router o usa un repetidor.",
                severity = DiagnosticSeverity.CRITICAL,
                timestampLabel = nowLabel,
            )
        } else if (rssiDbm in -81..-73) {
            issues += WifiIssue(
                id = "rssi_weak",
                title = "Señal débil ($rssiDbm dBm)",
                detail = "La atenuación puede reducir el ancho de banda y elevar la latencia bajo carga.",
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (rssiHistory.size >= 5) {
            val recentWindow = rssiHistory.takeLast(6)
            val maxRssi = recentWindow.maxOrNull() ?: rssiDbm
            val minRssi = recentWindow.minOrNull() ?: rssiDbm
            val delta = maxRssi - minRssi
            if (delta >= 12) {
                issues += WifiIssue(
                    id = "rssi_drop",
                    title = "Variación brusca de señal (Δ $delta dB)",
                    detail = "Se detectaron oscilaciones rápidas de RSSI ($minRssi a $maxRssi dBm), señal típica de interferencia o roaming inestable.",
                    severity = DiagnosticSeverity.WARNING,
                    timestampLabel = nowLabel,
                )
            }
        }

        if (frequencyMhz in 2400..2500) {
            if (channelNumber != null && channelNumber !in listOf(1, 6, 11)) {
                issues += WifiIssue(
                    id = "channel_overlap",
                    title = "Canal 2.4 GHz solapado (Ch $channelNumber)",
                    detail = "El canal $channelNumber sufre interferencia de canales adyacentes. Configura el router en canal 1, 6 u 11 o cambia a 5 GHz.",
                    severity = DiagnosticSeverity.WARNING,
                    timestampLabel = nowLabel,
                )
            } else {
                issues += WifiIssue(
                    id = "band_24",
                    title = "Conectado en banda 2.4 GHz",
                    detail = "Mayor alcance pero banda congestionada. Si experimentas microcortes, prioriza SSID en 5 GHz o 6 GHz.",
                    severity = DiagnosticSeverity.INFO,
                    timestampLabel = nowLabel,
                )
            }
        }

        if (linkSpeedMbps in 1..54) {
            issues += WifiIssue(
                id = "low_link_speed",
                title = "Velocidad de enlace baja ($linkSpeedMbps Mbps)",
                detail = "La modulación PHY actual limita el rendimiento real y puede saturarse ante picos de tráfico.",
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (dhcpRenewals > 0) {
            issues += WifiIssue(
                id = "dhcp_events",
                title = "Renovaciones DHCP detectadas ($dhcpRenewals)",
                detail = "Se detectaron cambios de IP/Gateway durante la sesión, posible causa de cortes breves periódicos.",
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (disconnects > 0) {
            issues += WifiIssue(
                id = "disconnects",
                title = "Desconexiones registradas ($disconnects)",
                detail = "El enlace Wi-Fi se cayó $disconnects ${if (disconnects == 1) "vez" else "veces"} durante el monitoreo.",
                severity = DiagnosticSeverity.CRITICAL,
                timestampLabel = nowLabel,
            )
        }

        if (issues.isEmpty()) {
            issues += WifiIssue(
                id = "all_good",
                title = "Enlace Wi-Fi saludable",
                detail = "Potencia de señal estable, canal óptimo y sin renovaciones DHCP o caídas registradas.",
                severity = DiagnosticSeverity.OK,
                timestampLabel = nowLabel,
            )
        }

        return issues
    }

    @Suppress("DEPRECATION")
    private fun getLegacyWifiInfo(): WifiInfo? {
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            runCatching { wifiManager.connectionInfo }.getOrNull()
        } else {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getLegacyLocalIp(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return "---.---.---.---"
        val ipInt = runCatching { wifiManager.connectionInfo.ipAddress }.getOrDefault(0)
        return if (ipInt != 0) intToIpv4(ipInt) else "---.---.---.---"
    }

    @Suppress("DEPRECATION")
    private fun getLegacyGatewayIp(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return "---.---.---.---"
        val gwInt = runCatching { wifiManager.dhcpInfo.gateway }.getOrDefault(0)
        return if (gwInt != 0) intToIpv4(gwInt) else "---.---.---.---"
    }

    @Suppress("DEPRECATION")
    private fun getLegacyDnsServers(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return emptyList()
        val dhcp = runCatching { wifiManager.dhcpInfo }.getOrNull() ?: return emptyList()
        return listOf(dhcp.dns1, dhcp.dns2)
            .filter { it != 0 }
            .map(::intToIpv4)
    }

    private fun intToIpv4(ip: Int): String {
        return "${ip and 0xFF}.${ip shr 8 and 0xFF}.${ip shr 16 and 0xFF}.${ip shr 24 and 0xFF}"
    }

    companion object {
        fun classifyRssi(rssi: Int): SignalQuality = when {
            rssi <= -126 -> SignalQuality.DISCONNECTED
            rssi >= -55 -> SignalQuality.EXCELLENT
            rssi >= -67 -> SignalQuality.GOOD
            rssi >= -75 -> SignalQuality.FAIR
            rssi >= -83 -> SignalQuality.WEAK
            else -> SignalQuality.CRITICAL
        }

        fun frequencyToBandLabel(freqMhz: Int): String = when (freqMhz) {
            in 2400..2500 -> "2.4 GHz"
            in 4900..5899 -> "5 GHz"
            in 5925..7125 -> "6 GHz"
            else -> "--"
        }

        fun frequencyToChannel(freqMhz: Int): Int? = when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz in 5160..5885 -> (freqMhz - 5000) / 5
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> null
        }
    }
}
