package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import com.example.model.ChannelScanUiState
import com.example.model.DiagnosticSeverity
import com.example.model.DnsBenchmarkUiState
import com.example.model.FaultScope
import com.example.model.MitigationUiState
import com.example.model.StabilityUiState
import com.example.model.TracerouteUiState
import com.example.model.TroubleshootingRecommendation
import com.example.model.WifiSecurityType
import com.example.model.WifiTelemetryState
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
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

class ConnectionMitigationManager(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val lockMode: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
    } else {
        @Suppress("DEPRECATION")
        WifiManager.WIFI_MODE_FULL_HIGH_PERF
    }

    private val lockModeLabel: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "WIFI_MODE_FULL_LOW_LATENCY"
    } else {
        "WIFI_MODE_FULL_HIGH_PERF"
    }

    private var wifiLock: WifiManager.WifiLock? = null
    private var keepAliveJob: Job? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private val _state = MutableStateFlow(
        MitigationUiState(wifiLockModeLabel = lockModeLabel),
    )
    val state: StateFlow<MitigationUiState> = _state.asStateFlow()

    fun setWifiLockEnabled(enabled: Boolean) {
        runCatching {
            if (enabled) {
                if (wifiLock == null) {
                    @Suppress("DEPRECATION")
                    wifiLock = wifiManager.createWifiLock(lockMode, "NetPulseAnalyzer:LowLatency").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
                _state.update { it.copy(wifiLockActive = wifiLock?.isHeld == true) }
            } else {
                if (wifiLock?.isHeld == true) {
                    wifiLock?.release()
                }
                _state.update { it.copy(wifiLockActive = false) }
            }
        }.onFailure {
            _state.update { it.copy(wifiLockActive = false) }
        }
    }

    fun setKeepAliveEnabled(enabled: Boolean, gatewayIpProvider: () -> String) {
        keepAliveJob?.cancel()
        keepAliveJob = null
        if (!enabled) {
            _state.update { it.copy(keepAliveActive = false) }
            return
        }

        _state.update {
            it.copy(
                keepAliveActive = true,
                keepAliveHeartbeatsSent = 0,
                lastKeepAliveLatencyMs = null,
            )
        }
        keepAliveJob = scope.launch(Dispatchers.IO) {
            var count = 0
            while (isActive) {
                val gw = gatewayIpProvider()
                val target = if (NetworkAddressUtils.isValidUsableIpv4(gw)) gw.trim() else "1.1.1.1"
                val port = if (target == "1.1.1.1") 53 else 80
                val rtt = probeLightweightHeartbeat(target, port)
                count++
                _state.update {
                    it.copy(
                        keepAliveHeartbeatsSent = count,
                        lastKeepAliveLatencyMs = rtt ?: it.lastKeepAliveLatencyMs,
                    )
                }
                delay(5000L)
            }
        }
    }

    fun refreshLinkAndCache(onRevalidateRequested: () -> Unit) {
        if (_state.value.isRefreshingLink) return
        _state.update { it.copy(isRefreshingLink = true) }

        scope.launch(Dispatchers.IO) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    connectivityManager.bindProcessToNetwork(null)
                    connectivityManager.reportNetworkConnectivity(network, true)
                }
            }
            runCatching {
                connectivityManager.requestNetwork(request, callback)
                delay(1200L)
            }
            runCatching {
                connectivityManager.unregisterNetworkCallback(callback)
            }
            onRevalidateRequested()
            val label = timeFormat.format(Date())
            _state.update {
                it.copy(
                    isRefreshingLink = false,
                    lastLinkRefreshLabel = label,
                )
            }
        }
    }

    fun refreshRecommendations(
        wifi: WifiTelemetryState,
        channels: ChannelScanUiState,
        dns: DnsBenchmarkUiState,
        stability: StabilityUiState,
        traceroute: TracerouteUiState,
        isEnglish: Boolean,
    ) {
        val list = buildRecommendations(
            wifi = wifi,
            channels = channels,
            dns = dns,
            stability = stability,
            traceroute = traceroute,
            mitigation = _state.value,
            isEnglish = isEnglish,
        )
        _state.update { it.copy(recommendations = list) }
    }

    fun releaseAll() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
        _state.update { it.copy(wifiLockActive = false, keepAliveActive = false) }
    }

    private fun probeLightweightHeartbeat(host: String, port: Int): Double? {
        return runCatching {
            val addr = InetAddress.getByName(host)
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(addr, port), 800)
            }
            ((System.nanoTime() - start) / 1_000_000.0).coerceAtLeast(0.2)
        }.getOrNull()
    }

    companion object {
        fun buildRecommendations(
            wifi: WifiTelemetryState,
            channels: ChannelScanUiState,
            dns: DnsBenchmarkUiState,
            stability: StabilityUiState,
            traceroute: TracerouteUiState,
            mitigation: MitigationUiState,
            isEnglish: Boolean,
        ): List<TroubleshootingRecommendation> {
            val recs = mutableListOf<TroubleshootingRecommendation>()

            if (channels.currentChannelCongested) {
                val recCh = if (wifi.bandLabel == "5 GHz") {
                    channels.recommended5GhzChannel
                } else {
                    channels.recommended24GhzChannel
                }
                recs += TroubleshootingRecommendation(
                    id = "channel_congestion",
                    causeTitle = if (isEnglish) "Channel Congestion" else "Congestión de canal",
                    detail = if (isEnglish) {
                        "Your current channel (${wifi.channelNumber ?: "--"} on ${wifi.bandLabel}) overlaps with neighboring networks."
                    } else {
                        "Tu canal actual (${wifi.channelNumber ?: "--"} en ${wifi.bandLabel}) tiene solapamiento con redes vecinas."
                    },
                    actionHint = if (isEnglish) {
                        "Set your router to channel ${recCh ?: "36/149 (5 GHz)"} or switch to 5 GHz."
                    } else {
                        "Cambia el router al canal ${recCh ?: "36/149 (5 GHz)"} o prioriza la banda 5 GHz."
                    },
                    severity = DiagnosticSeverity.WARNING,
                )
            }

            val currentDns = dns.results.firstOrNull { it.isCurrentWifiDns }?.avgLatencyMs
            val fastestDns = dns.results.firstOrNull { it.isFastest }
            if (currentDns != null && fastestDns?.avgLatencyMs != null &&
                !fastestDns.isCurrentWifiDns && (currentDns - fastestDns.avgLatencyMs) >= 10.0
            ) {
                recs += TroubleshootingRecommendation(
                    id = "slow_dns",
                    causeTitle = if (isEnglish) "Slow Wi-Fi DNS" else "DNS lento",
                    detail = if (isEnglish) {
                        "Current DNS responds in ${String.format(Locale.US, "%.1f", currentDns)} ms vs ${fastestDns.providerName.get(true)} (${String.format(Locale.US, "%.1f", fastestDns.avgLatencyMs)} ms)."
                    } else {
                        "El DNS actual responde en ${String.format(Locale.US, "%.1f", currentDns)} ms frente a ${fastestDns.providerName.get(false)} (${String.format(Locale.US, "%.1f", fastestDns.avgLatencyMs)} ms)."
                    },
                    actionHint = if (isEnglish) {
                        "Configure Android Private DNS (e.g. one.one.one.one) or set ${fastestDns.dnsIp} in your router DHCP."
                    } else {
                        "Configura DNS Privado en Android (ej. one.one.one.one) o asigna ${fastestDns.dnsIp} en el DHCP del router."
                    },
                    severity = DiagnosticSeverity.WARNING,
                )
            }

            if (!mitigation.wifiLockActive &&
                (stability.packetLossPercent > 0.5 || stability.periodicAlert != null || wifi.disconnectsCount > 0)
            ) {
                recs += TroubleshootingRecommendation(
                    id = "wifi_power_save",
                    causeTitle = if (isEnglish) "Wi-Fi Power Saving" else "Ahorro de batería Wi-Fi",
                    detail = if (isEnglish) {
                        "Periodic drops or packet loss detected while Low Latency WifiLock is disabled."
                    } else {
                        "Se detectaron caídas o pérdida de paquetes con el modo WifiLock Baja Latencia desactivado."
                    },
                    actionHint = if (isEnglish) {
                        "Enable 'Low Latency / Anti-Microcut Mode' above and disable battery optimization for critical apps."
                    } else {
                        "Activa 'Modo Baja Latencia / Anti-Microcortes' arriba para evitar suspensión del chip Wi-Fi."
                    },
                    severity = DiagnosticSeverity.WARNING,
                )
            }

            val ispHopLoss = traceroute.firstLossHopTtl != null && traceroute.firstLossHopTtl >= 2
            val dualIspFault = stability.periodicAlert?.faultScope == FaultScope.ISP_EXTERNAL
            if (ispHopLoss || dualIspFault) {
                recs += TroubleshootingRecommendation(
                    id = "isp_first_hop",
                    causeTitle = if (isEnglish) "Loss at ISP First Hop" else "Pérdida en el primer salto del ISP",
                    detail = if (isEnglish) {
                        "Local router responds cleanly while packet loss starts beyond the gateway (ISP / WAN)."
                    } else {
                        "El router local responde bien, pero las pérdidas comienzan tras la puerta de enlace (ISP / módem)."
                    },
                    actionHint = if (isEnglish) {
                        "Restart ONT/modem, check coaxial/fiber attenuation, or contact your ISP with timestamped logs."
                    } else {
                        "Reinicia el módem/ONT, revisa el cableado WAN o reporta los timestamps de caída a tu ISP."
                    },
                    severity = DiagnosticSeverity.CRITICAL,
                )
            }

            if (wifi.securityType == WifiSecurityType.OPEN || wifi.securityType == WifiSecurityType.WEP) {
                recs += TroubleshootingRecommendation(
                    id = "weak_wifi_sec",
                    causeTitle = if (isEnglish) "Insecure Wi-Fi Encryption" else "Cifrado Wi-Fi inseguro",
                    detail = wifi.securityType.localized(isEnglish),
                    actionHint = if (isEnglish) {
                        "Upgrade router encryption to WPA2-AES or WPA3-SAE immediately."
                    } else {
                        "Cambia la seguridad del router a WPA2-AES o WPA3-SAE de inmediato."
                    },
                    severity = DiagnosticSeverity.CRITICAL,
                )
            }

            if (recs.isEmpty()) {
                recs += TroubleshootingRecommendation(
                    id = "system_nominal",
                    causeTitle = if (isEnglish) "No critical device bottlenecks" else "Sin cuellos de botella críticos",
                    detail = if (isEnglish) {
                        "Run Channel Scan, DNS Benchmark, Traceroute, or Stability Probe to surface specific bottlenecks."
                    } else {
                        "Ejecuta Monitor de Canales, DNS Bench, Traceroute o Estabilidad para auditar tu ruta en detalle."
                    },
                    actionHint = if (isEnglish) {
                        "Keep Low Latency Mode enabled during calls, gaming, or continuous diagnostics."
                    } else {
                        "Mantén activo el Modo Baja Latencia durante sesiones críticas o diagnóstico continuo."
                    },
                    severity = DiagnosticSeverity.OK,
                )
            }

            return recs
        }
    }
}
