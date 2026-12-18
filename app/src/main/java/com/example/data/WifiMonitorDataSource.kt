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
import com.example.model.LocalizedText
import com.example.model.SignalQuality
import com.example.model.WifiBandTransitionEvent
import com.example.model.WifiEventLog
import com.example.model.WifiIssue
import com.example.model.WifiSecurityType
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
    private val exactTimeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var tickerJob: Job? = null
    private var alertExpiryJob: Job? = null
    private var lastKnownIp: String? = null
    private var lastKnownGateway: String? = null
    private var lastKnownBssid: String? = null
    private var lastKnownSsid: String? = null
    private var lastKnownBand: String? = null
    private var lastKnownChannel: Int? = null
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
        alertExpiryJob?.cancel()
        alertExpiryJob = null
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }

    fun dismissBandSwitchAlert() {
        alertExpiryJob?.cancel()
        alertExpiryJob = null
        _state.update { it.copy(activeBandSwitchAlert = null) }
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
        val ssidDisplay = when {
            rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>" -> {
                if (!_state.value.hasLocationPermission) {
                    LocalizedText("Permiso requerido", "Permission required")
                } else if (!isLocationServiceEnabled()) {
                    LocalizedText("Ubicación desactivada", "Location disabled")
                } else {
                    LocalizedText("Red Wi-Fi oculta / desconocida", "Hidden / unknown Wi-Fi")
                }
            }
            else -> LocalizedText(rawSsid, rawSsid)
        }
        val cleanSsid = ssidDisplay.es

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
            ?.firstOrNull { it.address is Inet4Address && NetworkAddressUtils.isValidUsableIpv4(it.address.hostAddress) }
        val localIp = ipv4LinkAddress?.address?.hostAddress
            ?: getLegacyLocalIp().takeIf { NetworkAddressUtils.isValidUsableIpv4(it) }
            ?: NetworkAddressUtils.findActiveDeviceIpv4()
            ?: NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER
        val prefixLength = ipv4LinkAddress?.prefixLength ?: 24

        val dnsServers = effectiveProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.filter { NetworkAddressUtils.isValidUsableIpv4(it) || it.contains(':') }
            ?.distinct()
            .orEmpty()
            .ifEmpty { getLegacyDnsServers() }

        val privateDnsActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            effectiveProps?.isPrivateDnsActive == true
        } else {
            false
        }
        val privateDnsHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            effectiveProps?.privateDnsServerName?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val routeGateways = buildList {
            effectiveProps?.routes
                ?.filter { it.isDefaultRoute }
                ?.mapNotNull { (it.gateway as? Inet4Address)?.hostAddress }
                ?.let { addAll(it) }
            effectiveProps?.routes
                ?.mapNotNull { (it.gateway as? Inet4Address)?.hostAddress }
                ?.let { addAll(it) }
            add(getLegacyGatewayIp())
        }

        val gatewayResolution = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = routeGateways,
            dnsServers = dnsServers,
            localIp = localIp,
        )
        val gatewayIp = gatewayResolution.gatewayIp

        val channel = frequencyToChannel(freqMhz)
        val band = frequencyToBandLabel(freqMhz)
        val quality = classifyRssi(liveRssi)

        val nowMs = System.currentTimeMillis()
        val nowLabel = timeFormat.format(Date(nowMs))
        val exactNowLabel = exactTimeFormat.format(Date(nowMs))

        var dhcpRenewals = _state.value.dhcpRenewalsCount
        val logs = _state.value.eventLog.toMutableList()
        var bandTransitions = _state.value.bandTransitions
        var activeAlert = _state.value.activeBandSwitchAlert

        if (!wasWifiConnected) {
            logs.add(
                0,
                WifiEventLog(
                    timestampMs = nowMs,
                    timestampLabel = nowLabel,
                    message = LocalizedText(
                        es = "Conectado a ${ssidDisplay.es} ($localIp)",
                        en = "Connected to ${ssidDisplay.en} ($localIp)",
                    ),
                    severity = DiagnosticSeverity.OK,
                ),
            )
        } else {
            if (lastKnownIp != null && NetworkAddressUtils.isValidUsableIpv4(localIp) && lastKnownIp != localIp) {
                dhcpRenewals++
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = LocalizedText(
                            es = "Renovación DHCP: IP cambió de $lastKnownIp a $localIp",
                            en = "DHCP renewal: IP changed from $lastKnownIp to $localIp",
                        ),
                        severity = DiagnosticSeverity.WARNING,
                    ),
                )
            }
            if (lastKnownGateway != null && NetworkAddressUtils.isValidUsableIpv4(gatewayIp) && lastKnownGateway != gatewayIp) {
                dhcpRenewals++
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = LocalizedText(
                            es = "Cambio de Gateway: $lastKnownGateway → $gatewayIp",
                            en = "Gateway changed: $lastKnownGateway → $gatewayIp",
                        ),
                        severity = DiagnosticSeverity.WARNING,
                    ),
                )
            }
            val transitionEvent = detectBandOrBssidTransition(
                timestampMs = nowMs,
                timestampLabel = exactNowLabel,
                previousBand = lastKnownBand,
                newBand = band,
                previousChannel = lastKnownChannel,
                newChannel = channel,
                previousBssid = lastKnownBssid,
                newBssid = cleanBssid,
                previousSsid = lastKnownSsid,
                newSsid = cleanSsid,
            )
            if (transitionEvent != null) {
                bandTransitions = (listOf(transitionEvent) + bandTransitions).take(15)
                activeAlert = transitionEvent
                scheduleBandAlertAutoClear(transitionEvent.id)
                logs.add(
                    0,
                    WifiEventLog(
                        timestampMs = nowMs,
                        timestampLabel = nowLabel,
                        message = transitionEvent.detail,
                        severity = if (transitionEvent.isBandSwitch) DiagnosticSeverity.WARNING else DiagnosticSeverity.INFO,
                    ),
                )
            }
        }

        wasWifiConnected = true
        if (NetworkAddressUtils.isValidUsableIpv4(localIp)) lastKnownIp = localIp
        if (NetworkAddressUtils.isValidUsableIpv4(gatewayIp)) lastKnownGateway = gatewayIp
        if (cleanBssid != "--:--:--:--:--:--") lastKnownBssid = cleanBssid
        if (band != "--") lastKnownBand = band
        if (channel != null) lastKnownChannel = channel
        lastKnownSsid = cleanSsid

        val updatedHistory = if (liveRssi > -126) {
            (_state.value.rssiHistory + liveRssi).takeLast(60)
        } else {
            _state.value.rssiHistory
        }

        val securityType = resolveWifiSecurityType(effectiveWifiInfo, cleanBssid, cleanSsid)
        val securityNote = securityAuditNoteFor(securityType)

        val issues = buildDiagnostics(
            isConnected = true,
            rssiDbm = liveRssi,
            rssiHistory = updatedHistory,
            frequencyMhz = freqMhz,
            channelNumber = channel,
            linkSpeedMbps = linkSpeed,
            dhcpRenewals = dhcpRenewals,
            disconnects = _state.value.disconnectsCount,
            securityType = securityType,
        )

        _state.update {
            it.copy(
                isConnected = true,
                isWifiTransport = true,
                hasLocationPermission = it.hasLocationPermission,
                isLocationServiceEnabled = isLocationServiceEnabled(),
                ssid = cleanSsid,
                ssidDisplay = ssidDisplay,
                bssid = cleanBssid,
                localIp = localIp,
                subnetPrefixLength = prefixLength,
                gatewayIp = gatewayIp,
                isGatewayEstimated = gatewayResolution.isEstimated,
                dnsServers = dnsServers,
                isPrivateDnsActive = privateDnsActive,
                privateDnsServerName = privateDnsHost,
                linkSpeedMbps = linkSpeed,
                rxLinkSpeedMbps = rxSpeed,
                txLinkSpeedMbps = txSpeed,
                frequencyMhz = freqMhz,
                bandLabel = band,
                channelNumber = channel,
                rssiDbm = liveRssi,
                signalQuality = quality,
                securityType = securityType,
                securityAuditNote = securityNote,
                rssiHistory = updatedHistory,
                dhcpRenewalsCount = dhcpRenewals,
                issues = issues,
                eventLog = logs.take(30),
                bandTransitions = bandTransitions,
                activeBandSwitchAlert = activeAlert,
            )
        }
    }

    private fun scheduleBandAlertAutoClear(eventId: String) {
        alertExpiryJob?.cancel()
        alertExpiryJob = scope.launch(Dispatchers.IO) {
            delay(12_000L)
            _state.update { current ->
                if (current.activeBandSwitchAlert?.id == eventId) {
                    current.copy(activeBandSwitchAlert = null)
                } else {
                    current
                }
            }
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
                        message = LocalizedText(
                            es = "Pérdida de enlace Wi-Fi detectada",
                            en = "Wi-Fi link drop detected",
                        ),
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
        securityType: WifiSecurityType = WifiSecurityType.UNKNOWN,
    ): List<WifiIssue> {
        val nowLabel = timeFormat.format(Date())
        if (!isConnected) {
            return listOf(
                WifiIssue(
                    id = "disconnected",
                    title = LocalizedText("Sin enlace Wi-Fi activo", "No active Wi-Fi link"),
                    detail = LocalizedText(
                        es = "Conéctate a una red Wi-Fi para inspeccionar canal, RSSI, puerta de enlace y estabilidad.",
                        en = "Connect to a Wi-Fi network to inspect channel, RSSI, gateway, and stability.",
                    ),
                    severity = DiagnosticSeverity.CRITICAL,
                    timestampLabel = nowLabel,
                ),
            )
        }

        val issues = mutableListOf<WifiIssue>()

        if (rssiDbm in -125..-82) {
            issues += WifiIssue(
                id = "rssi_critical",
                title = LocalizedText("Señal crítica ($rssiDbm dBm)", "Critical signal ($rssiDbm dBm)"),
                detail = LocalizedText(
                    es = "Alta probabilidad de pérdida de paquetes y microcortes. Acércate al router o usa un repetidor.",
                    en = "High risk of packet loss and microcuts. Move closer to the router or use an access point.",
                ),
                severity = DiagnosticSeverity.CRITICAL,
                timestampLabel = nowLabel,
            )
        } else if (rssiDbm in -81..-73) {
            issues += WifiIssue(
                id = "rssi_weak",
                title = LocalizedText("Señal débil ($rssiDbm dBm)", "Weak signal ($rssiDbm dBm)"),
                detail = LocalizedText(
                    es = "La atenuación puede reducir el ancho de banda y elevar la latencia bajo carga.",
                    en = "Signal attenuation can reduce throughput and increase latency under load.",
                ),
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
                    title = LocalizedText(
                        es = "Variación brusca de señal (Δ $delta dB)",
                        en = "Sudden signal fluctuation (Δ $delta dB)",
                    ),
                    detail = LocalizedText(
                        es = "Se detectaron oscilaciones rápidas de RSSI ($minRssi a $maxRssi dBm), señal típica de interferencia o roaming inestable.",
                        en = "Rapid RSSI swings detected ($minRssi to $maxRssi dBm), typical of interference or unstable roaming.",
                    ),
                    severity = DiagnosticSeverity.WARNING,
                    timestampLabel = nowLabel,
                )
            }
        }

        if (frequencyMhz in 2400..2500) {
            if (channelNumber != null && channelNumber !in listOf(1, 6, 11)) {
                issues += WifiIssue(
                    id = "channel_overlap",
                    title = LocalizedText(
                        es = "Canal 2.4 GHz solapado (Ch $channelNumber)",
                        en = "Overlapping 2.4 GHz channel (Ch $channelNumber)",
                    ),
                    detail = LocalizedText(
                        es = "El canal $channelNumber sufre interferencia de canales adyacentes. Configura el router en canal 1, 6 u 11 o cambia a 5 GHz.",
                        en = "Channel $channelNumber suffers adjacent-channel interference. Set router to channel 1, 6, or 11, or switch to 5 GHz.",
                    ),
                    severity = DiagnosticSeverity.WARNING,
                    timestampLabel = nowLabel,
                )
            } else {
                issues += WifiIssue(
                    id = "band_24",
                    title = LocalizedText("Conectado en banda 2.4 GHz", "Connected on 2.4 GHz band"),
                    detail = LocalizedText(
                        es = "Mayor alcance pero banda congestionada. Si experimentas microcortes, prioriza SSID en 5 GHz o 6 GHz.",
                        en = "Wider range but crowded spectrum. If microcuts persist, prefer a 5 GHz or 6 GHz SSID.",
                    ),
                    severity = DiagnosticSeverity.INFO,
                    timestampLabel = nowLabel,
                )
            }
        }

        if (linkSpeedMbps in 1..54) {
            issues += WifiIssue(
                id = "low_link_speed",
                title = LocalizedText(
                    es = "Velocidad de enlace baja ($linkSpeedMbps Mbps)",
                    en = "Low PHY link speed ($linkSpeedMbps Mbps)",
                ),
                detail = LocalizedText(
                    es = "La modulación PHY actual limita el rendimiento real y puede saturarse ante picos de tráfico.",
                    en = "Current PHY modulation limits real throughput and may saturate under traffic bursts.",
                ),
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (dhcpRenewals > 0) {
            issues += WifiIssue(
                id = "dhcp_events",
                title = LocalizedText(
                    es = "Renovaciones DHCP detectadas ($dhcpRenewals)",
                    en = "DHCP renewals detected ($dhcpRenewals)",
                ),
                detail = LocalizedText(
                    es = "Se detectaron cambios de IP/Gateway durante la sesión, posible causa de cortes breves periódicos.",
                    en = "IP/Gateway changes occurred during the session, a potential cause of periodic brief drops.",
                ),
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (disconnects > 0) {
            issues += WifiIssue(
                id = "disconnects",
                title = LocalizedText(
                    es = "Desconexiones registradas ($disconnects)",
                    en = "Disconnects recorded ($disconnects)",
                ),
                detail = LocalizedText(
                    es = "El enlace Wi-Fi se cayó $disconnects ${if (disconnects == 1) "vez" else "veces"} durante el monitoreo.",
                    en = "The Wi-Fi link dropped $disconnects ${if (disconnects == 1) "time" else "times"} during monitoring.",
                ),
                severity = DiagnosticSeverity.CRITICAL,
                timestampLabel = nowLabel,
            )
        }

        if (securityType == WifiSecurityType.OPEN || securityType == WifiSecurityType.WEP) {
            issues += WifiIssue(
                id = "insecure_encryption",
                title = LocalizedText(
                    es = "Cifrado Wi-Fi inseguro (${securityType.labelEs})",
                    en = "Insecure Wi-Fi encryption (${securityType.labelEn})",
                ),
                detail = LocalizedText(
                    es = "El tráfico en esta red puede ser interceptado. Evita banca o contraseñas sin VPN y migra el router a WPA2/WPA3.",
                    en = "Traffic on this network can be intercepted. Avoid sensitive logins without a VPN and upgrade router security to WPA2/WPA3.",
                ),
                severity = DiagnosticSeverity.CRITICAL,
                timestampLabel = nowLabel,
            )
        } else if (securityType == WifiSecurityType.WPA) {
            issues += WifiIssue(
                id = "legacy_wpa1",
                title = LocalizedText("Cifrado WPA1/TKIP obsoleto", "Deprecated WPA1/TKIP encryption"),
                detail = LocalizedText(
                    es = "WPA1 reduce el rendimiento Wi-Fi y tiene vulnerabilidades conocidas. Actualiza el router a WPA2-AES o WPA3.",
                    en = "WPA1 throttles Wi-Fi speed and has known weaknesses. Upgrade router settings to WPA2-AES or WPA3.",
                ),
                severity = DiagnosticSeverity.WARNING,
                timestampLabel = nowLabel,
            )
        }

        if (issues.isEmpty()) {
            issues += WifiIssue(
                id = "all_good",
                title = LocalizedText("Enlace Wi-Fi saludable", "Healthy Wi-Fi link"),
                detail = LocalizedText(
                    es = "Potencia de señal estable, canal óptimo y sin renovaciones DHCP o caídas registradas.",
                    en = "Stable signal strength, clean channel conditions, and no DHCP renewals or drops logged.",
                ),
                severity = DiagnosticSeverity.OK,
                timestampLabel = nowLabel,
            )
        }

        return issues
    }

    private fun resolveWifiSecurityType(
        wifiInfo: WifiInfo?,
        bssid: String,
        ssid: String,
    ): WifiSecurityType {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
            val sec = wifiInfo.currentSecurityType
            val mapped = when (sec) {
                WifiInfo.SECURITY_TYPE_SAE -> WifiSecurityType.WPA3
                WifiInfo.SECURITY_TYPE_PSK -> WifiSecurityType.WPA2
                WifiInfo.SECURITY_TYPE_EAP,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> WifiSecurityType.ENTERPRISE
                WifiInfo.SECURITY_TYPE_WEP -> WifiSecurityType.WEP
                WifiInfo.SECURITY_TYPE_OPEN -> WifiSecurityType.OPEN
                WifiInfo.SECURITY_TYPE_OWE -> WifiSecurityType.OWE
                else -> WifiSecurityType.UNKNOWN
            }
            if (mapped != WifiSecurityType.UNKNOWN) return mapped
        }

        val scanResults = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
        val matching = scanResults.firstOrNull { sr ->
            bssid != "--:--:--:--:--:--" && sr.BSSID.equals(bssid, ignoreCase = true)
        } ?: scanResults.firstOrNull { sr ->
            @Suppress("DEPRECATION")
            val srSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                sr.wifiSsid?.toString()?.trim('"')
            } else {
                sr.SSID
            }
            srSsid == ssid
        }
        val caps = matching?.capabilities ?: return WifiSecurityType.UNKNOWN
        return parseCapabilitiesSecurity(caps)
    }

    private fun securityAuditNoteFor(type: WifiSecurityType): LocalizedText = when (type) {
        WifiSecurityType.WPA3 -> LocalizedText(
            es = "Cifrado moderno SAE con protección contra ataques de diccionario offline.",
            en = "Modern SAE encryption with protection against offline dictionary attacks.",
        )
        WifiSecurityType.WPA2 -> LocalizedText(
            es = "Cifrado estándar AES/CCMP seguro para uso doméstico y profesional.",
            en = "Standard AES/CCMP encryption suitable for home and professional networks.",
        )
        WifiSecurityType.ENTERPRISE -> LocalizedText(
            es = "Autenticación 802.1X empresarial activa.",
            en = "Enterprise 802.1X authentication active.",
        )
        WifiSecurityType.WPA -> LocalizedText(
            es = "Protocolo TKIP obsoleto; limita velocidad Wi-Fi y es vulnerable.",
            en = "Deprecated TKIP cipher; throttles Wi-Fi throughput and has weak security.",
        )
        WifiSecurityType.WEP -> LocalizedText(
            es = "Vulnerable en minutos; actualiza el router a WPA2/WPA3 urgente.",
            en = "Crackable in minutes; upgrade your router to WPA2/WPA3 immediately.",
        )
        WifiSecurityType.OPEN -> LocalizedText(
            es = "Tráfico sin cifrado en el aire; usa VPN o evita datos sensibles.",
            en = "Unencrypted over-the-air traffic; use a VPN or avoid sensitive data.",
        )
        WifiSecurityType.OWE -> LocalizedText(
            es = "Red abierta con cifrado oportunista inalámbrico.",
            en = "Open network protected with Opportunistic Wireless Encryption.",
        )
        WifiSecurityType.UNKNOWN -> LocalizedText(
            es = "Concede permisos de ubicación/Wi-Fi para auditar el cifrado.",
            en = "Grant Location/Wi-Fi permissions to audit network encryption.",
        )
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER
        val ipInt = runCatching { wifiManager.connectionInfo.ipAddress }.getOrDefault(0)
        return if (ipInt != 0) intToIpv4(ipInt) else NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER
    }

    @Suppress("DEPRECATION")
    private fun getLegacyGatewayIp(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER
        val gwInt = runCatching { wifiManager.dhcpInfo.gateway }.getOrDefault(0)
        return if (gwInt != 0) intToIpv4(gwInt) else NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER
    }

    @Suppress("DEPRECATION")
    private fun getLegacyDnsServers(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return emptyList()
        val dhcp = runCatching { wifiManager.dhcpInfo }.getOrNull() ?: return emptyList()
        return listOf(dhcp.dns1, dhcp.dns2)
            .filter { it != 0 }
            .map(::intToIpv4)
            .filter { NetworkAddressUtils.isValidUsableIpv4(it) }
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

        fun parseCapabilitiesSecurity(capabilities: String?): WifiSecurityType {
            val caps = capabilities?.uppercase(Locale.US) ?: return WifiSecurityType.UNKNOWN
            return when {
                "SAE" in caps || "WPA3" in caps -> WifiSecurityType.WPA3
                "OWE" in caps -> WifiSecurityType.OWE
                "EAP" in caps -> WifiSecurityType.ENTERPRISE
                "WPA2" in caps || "RSN" in caps -> WifiSecurityType.WPA2
                "WPA" in caps -> WifiSecurityType.WPA
                "WEP" in caps -> WifiSecurityType.WEP
                "ESS" in caps || caps.isBlank() -> WifiSecurityType.OPEN
                else -> WifiSecurityType.UNKNOWN
            }
        }

        fun detectBandOrBssidTransition(
            timestampMs: Long,
            timestampLabel: String,
            previousBand: String?,
            newBand: String,
            previousChannel: Int?,
            newChannel: Int?,
            previousBssid: String?,
            newBssid: String,
            previousSsid: String?,
            newSsid: String,
        ): WifiBandTransitionEvent? {
            val validPrevBand = previousBand?.takeIf { it != "--" }
            val validNewBand = newBand.takeIf { it != "--" }
            val isBandSwitch = validPrevBand != null && validNewBand != null && validPrevBand != validNewBand

            val validPrevBssid = previousBssid?.takeIf { it.isNotBlank() && it != "--:--:--:--:--:--" }
            val validNewBssid = newBssid.takeIf { it.isNotBlank() && it != "--:--:--:--:--:--" }
            val isBssidSwitch = validPrevBssid != null && validNewBssid != null &&
                !validPrevBssid.equals(validNewBssid, ignoreCase = true) &&
                (previousSsid == null || previousSsid == newSsid)

            if (!isBandSwitch && !isBssidSwitch) return null

            val prevChSuffix = previousChannel?.let { " (Ch $it)" }.orEmpty()
            val newChSuffix = newChannel?.let { " (Ch $it)" }.orEmpty()

            val detail = when {
                isBandSwitch && isBssidSwitch -> LocalizedText(
                    es = "Salto $validPrevBand$prevChSuffix → $validNewBand$newChSuffix · BSSID $validPrevBssid → $validNewBssid",
                    en = "Switched $validPrevBand$prevChSuffix → $validNewBand$newChSuffix · BSSID $validPrevBssid → $validNewBssid",
                )
                isBandSwitch -> LocalizedText(
                    es = "Salto de banda $validPrevBand$prevChSuffix → $validNewBand$newChSuffix",
                    en = "Band switch $validPrevBand$prevChSuffix → $validNewBand$newChSuffix",
                )
                else -> LocalizedText(
                    es = "Roaming de AP en $newBand: $validPrevBssid → $validNewBssid",
                    en = "AP roam on $newBand: $validPrevBssid → $validNewBssid",
                )
            }

            return WifiBandTransitionEvent(
                id = "${timestampMs}_${newBand}_${validNewBssid ?: "na"}",
                timestampMs = timestampMs,
                timestampLabel = timestampLabel,
                previousBand = validPrevBand ?: newBand,
                newBand = validNewBand ?: previousBand.orEmpty(),
                previousChannel = previousChannel,
                newChannel = newChannel,
                previousBssid = validPrevBssid ?: "--",
                newBssid = validNewBssid ?: "--",
                isBandSwitch = isBandSwitch,
                isBssidSwitch = isBssidSwitch,
                detail = detail,
            )
        }
    }
}
