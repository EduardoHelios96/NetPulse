package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.model.ChannelApSpectrumItem
import com.example.model.ChannelCongestionItem
import com.example.model.ChannelScanUiState
import com.example.model.LocalizedText
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class WifiChannelAnalyzer(
    private val context: Context,
) {
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val scanTimeFormat = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())

    suspend fun analyzeChannels(
        currentChannel: Int?,
        connectedBssid: String? = null,
        connectedSsid: String? = null,
    ): ChannelScanUiState = withContext(Dispatchers.IO) {
        if (!hasRequiredPermissions()) {
            return@withContext ChannelScanUiState(
                hasScannedOnce = true,
                channels24Ghz = compute24GhzCongestion(emptyList(), currentChannel),
                nearbyNetworks = emptyList(),
                usedCachedScanResults = false,
                recommendation24Ghz = LocalizedText(
                    es = "Concede permisos de Ubicación / Wi-Fi cercanos para analizar el espectro.",
                    en = "Grant Location / Nearby Wi-Fi permissions to scan the wireless spectrum.",
                ),
                recommendation5Ghz = LocalizedText(
                    es = "Concede permisos de Ubicación / Wi-Fi cercanos para analizar el espectro.",
                    en = "Grant Location / Nearby Wi-Fi permissions to scan the wireless spectrum.",
                ),
                errorMessage = LocalizedText(
                    es = "Permisos de ubicación / Wi-Fi cercanos requeridos para leer canales vecinos.",
                    en = "Location / Nearby Wi-Fi permissions are required to scan neighboring channels.",
                ),
            )
        }

        val (scanResults, usedCached) = fetchScanResults()
        val scanTime = scanTimeFormat.format(java.util.Date())
        buildChannelState(
            results = scanResults,
            currentChannel = currentChannel,
            connectedBssid = connectedBssid,
            connectedSsid = connectedSsid,
            usedCachedResults = usedCached,
            lastScanTimeLabel = scanTime,
        )
    }

    private fun hasRequiredPermissions(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val nearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return fine && nearby
    }

    private suspend fun fetchScanResults(): Pair<List<ScanResult>, Boolean> {
        @Suppress("DEPRECATION")
        val scanTriggered = runCatching { wifiManager.startScan() }.getOrDefault(false)

        if (!scanTriggered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val cached = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
            return cached to true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && scanTriggered) {
            val callbackResults = withTimeoutOrNull(1800L) {
                suspendCancellableCoroutine { cont ->
                    val executor = java.util.concurrent.Executor { it.run() }
                    val cb = object : WifiManager.ScanResultsCallback() {
                        override fun onScanResultsAvailable() {
                            runCatching { wifiManager.unregisterScanResultsCallback(this) }
                            val list = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                    runCatching {
                        wifiManager.registerScanResultsCallback(executor, cb)
                        cont.invokeOnCancellation {
                            runCatching { wifiManager.unregisterScanResultsCallback(cb) }
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                }
            }
            if (!callbackResults.isNullOrEmpty()) {
                return callbackResults to false
            }
            val fallback = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
            return fallback to (callbackResults == null)
        }

        val list = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
        return list to (!scanTriggered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    }

    companion object {
        private val channels24 = (1..13).toList()
        private val nonOverlapping24 = listOf(1, 6, 11)
        private val channels5 = listOf(
            36, 40, 44, 48, 52, 56, 60, 64,
            100, 104, 108, 112, 132, 136, 140,
            149, 153, 157, 161, 165,
        )
        private val cleanNonDfs5 = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)

        fun buildChannelState(
            results: List<ScanResult>,
            currentChannel: Int?,
            connectedBssid: String? = null,
            connectedSsid: String? = null,
            usedCachedResults: Boolean = false,
            lastScanTimeLabel: String? = null,
        ): ChannelScanUiState {
            val normalizedTargetBssid = connectedBssid
                ?.takeIf { it.isNotBlank() && it != "--:--:--:--:--:--" && it != "02:00:00:00:00:00" }
                ?.lowercase()

            val spectrumItems = mutableListOf<ChannelApSpectrumItem>()
            val nearbyRaw = mutableListOf<com.example.model.NearbyWifiNetwork>()

            results.forEach { sr ->
                val ch = WifiMonitorDataSource.frequencyToChannel(sr.frequency) ?: return@forEach
                val band = WifiMonitorDataSource.frequencyToBandLabel(sr.frequency)
                if (band != "2.4 GHz" && band != "5 GHz" && band != "6 GHz") return@forEach

                @Suppress("DEPRECATION")
                val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sr.wifiSsid?.toString()?.trim('"')
                } else {
                    sr.SSID
                }?.trim().orEmpty()

                val isHidden = rawSsid.isBlank() || rawSsid == "<unknown ssid>"
                val ssidDisplay = if (isHidden) {
                    LocalizedText("Red oculta", "Hidden network")
                } else {
                    LocalizedText(rawSsid, rawSsid)
                }

                val bssid = sr.BSSID?.takeIf { it.isNotBlank() } ?: "--:--:--:--:--:--"
                val matchesBssid = normalizedTargetBssid != null &&
                    bssid.equals(normalizedTargetBssid, ignoreCase = true)
                val matchesSsidAndChannel = !isHidden &&
                    !connectedSsid.isNullOrBlank() &&
                    connectedSsid != "Desconocido" &&
                    connectedSsid != "Unknown" &&
                    rawSsid == connectedSsid &&
                    ch == currentChannel
                val isConnected = matchesBssid || matchesSsidAndChannel
                val clampedRssi = sr.level.coerceIn(-100, -20)

                if (band == "2.4 GHz" || band == "5 GHz") {
                    spectrumItems += ChannelApSpectrumItem(
                        ssid = if (isHidden) "Hidden" else rawSsid,
                        bssid = bssid,
                        channel = ch,
                        frequencyMhz = sr.frequency,
                        bandLabel = band,
                        rssiDbm = clampedRssi.coerceIn(-100, -25),
                        channelWidthMhz = mapChannelWidthMhz(sr.channelWidth),
                        isConnectedNetwork = isConnected,
                    )
                }

                nearbyRaw += com.example.model.NearbyWifiNetwork(
                    ssidDisplay = ssidDisplay,
                    isHiddenSsid = isHidden,
                    bssid = bssid,
                    rssiDbm = sr.level,
                    signalQuality = WifiMonitorDataSource.classifyRssi(sr.level),
                    bandLabel = band,
                    channel = ch,
                    frequencyMhz = sr.frequency,
                    securityType = WifiMonitorDataSource.parseCapabilitiesSecurity(sr.capabilities),
                    isConnected = isConnected,
                    isStrongest = false,
                )
            }

            return buildChannelStateFromItems(
                spectrumItems = spectrumItems,
                currentChannel = currentChannel,
                nearbyNetworks = rankNearbyNetworks(nearbyRaw),
                usedCachedScanResults = usedCachedResults,
                lastScanTimeLabel = lastScanTimeLabel,
            )
        }

        fun rankNearbyNetworks(
            networks: List<com.example.model.NearbyWifiNetwork>,
        ): List<com.example.model.NearbyWifiNetwork> {
            val sorted = networks.sortedWith(
                compareByDescending<com.example.model.NearbyWifiNetwork> { it.rssiDbm }
                    .thenByDescending { it.isConnected }
                    .thenBy { it.ssidDisplay.es },
            )
            return sorted.mapIndexed { index, item ->
                item.copy(isStrongest = index == 0)
            }
        }

        fun buildChannelStateFromItems(
            spectrumItems: List<ChannelApSpectrumItem>,
            currentChannel: Int?,
            nearbyNetworks: List<com.example.model.NearbyWifiNetwork> = emptyList(),
            usedCachedScanResults: Boolean = false,
            lastScanTimeLabel: String? = null,
        ): ChannelScanUiState {
            val entries24 = spectrumItems
                .filter { it.bandLabel == "2.4 GHz" }
                .map { Triple(it.channel, it.rssiDbm, it.ssid) }

            val items24 = compute24GhzCongestion(entries24, currentChannel)
            val rec24 = if (entries24.isNotEmpty()) {
                items24
                    .filter { it.channel in nonOverlapping24 }
                    .minWithOrNull(compareBy<ChannelCongestionItem> { it.overlappingScore }.thenBy { it.directApCount })
                    ?.channel
            } else {
                null
            }
            val finalItems24 = items24.map { it.copy(isRecommended = it.channel == rec24) }

            val items5Source = spectrumItems.filter { it.bandLabel == "5 GHz" }
            val items5 = channels5.map { ch ->
                val direct = items5Source.filter { it.channel == ch }
                ChannelCongestionItem(
                    channel = ch,
                    bandLabel = "5 GHz",
                    directApCount = direct.size,
                    overlappingScore = direct.size,
                    strongestRssiDbm = direct.maxOfOrNull { it.rssiDbm },
                    isCurrentChannel = ch == currentChannel,
                    isRecommended = false,
                    nearbySsids = direct.map { it.ssid }.distinct().take(4),
                )
            }
            val rec5 = if (items5Source.isNotEmpty()) {
                items5
                    .filter { it.channel in cleanNonDfs5 }
                    .minWithOrNull(compareBy<ChannelCongestionItem> { it.directApCount }.thenBy { it.channel })
                    ?.channel
            } else {
                null
            }
            val finalItems5 = items5.map { it.copy(isRecommended = it.channel == rec5) }

            val currentItem = (finalItems24 + finalItems5).firstOrNull { it.isCurrentChannel }
            val isCongested = currentItem != null && (currentItem.overlappingScore >= 3 || currentItem.directApCount >= 2)

            val recommendation24 = build24GhzRecommendation(
                aps24Count = entries24.size,
                currentChannel = currentChannel?.takeIf { it in 1..14 },
                currentCongestion = finalItems24.firstOrNull { it.isCurrentChannel },
                recommendedChannel = rec24,
            )

            val recommendation5 = build5GhzRecommendation(
                aps5Count = items5Source.size,
                currentChannel = currentChannel?.takeIf { it >= 36 },
                currentCongestion = finalItems5.firstOrNull { it.isCurrentChannel },
                recommendedChannel = rec5,
            )

            return ChannelScanUiState(
                isScanning = false,
                hasScannedOnce = true,
                totalApsDetected = spectrumItems.size,
                channels24Ghz = finalItems24,
                channels5Ghz = finalItems5.filter { it.directApCount > 0 || it.isCurrentChannel || it.isRecommended },
                apSpectrumItems = spectrumItems,
                nearbyNetworks = nearbyNetworks,
                usedCachedScanResults = usedCachedScanResults,
                lastScanTimeLabel = lastScanTimeLabel,
                recommended24GhzChannel = rec24,
                recommended5GhzChannel = rec5,
                currentChannelCongested = isCongested,
                recommendation24Ghz = recommendation24,
                recommendation5Ghz = recommendation5,
            )
        }

        private fun build24GhzRecommendation(
            aps24Count: Int,
            currentChannel: Int?,
            currentCongestion: ChannelCongestionItem?,
            recommendedChannel: Int?,
        ): LocalizedText {
            if (aps24Count == 0) {
                return LocalizedText(
                    es = "No se detectaron redes vecinas en 2.4 GHz en este entorno.",
                    en = "No neighboring 2.4 GHz networks detected in this environment.",
                )
            }
            val best = recommendedChannel ?: 1
            if (currentChannel != null) {
                val nonCanonical = currentChannel !in nonOverlapping24
                val neighborCount = (currentCongestion?.overlappingScore ?: 0) - 1
                if (nonCanonical || neighborCount >= 2) {
                    return LocalizedText(
                        es = "Canal $currentChannel solapado con redes vecinas; canal recomendado en 2.4 GHz: $best (canales limpios: 1, 6 u 11).",
                        en = "Channel $currentChannel overlaps with neighboring networks; recommended 2.4 GHz channel: $best (clean channels: 1, 6, or 11).",
                    )
                }
                return LocalizedText(
                    es = "Canal $currentChannel despejado en 2.4 GHz (menor congestión general en canal $best).",
                    en = "Channel $currentChannel is clear on 2.4 GHz (lowest overall congestion on channel $best).",
                )
            }
            return LocalizedText(
                es = "$aps24Count redes detectadas en 2.4 GHz; canal más limpio recomendado: $best (o 1, 6, 11).",
                en = "$aps24Count networks detected on 2.4 GHz; cleanest recommended channel: $best (or 1, 6, 11).",
            )
        }

        private fun build5GhzRecommendation(
            aps5Count: Int,
            currentChannel: Int?,
            currentCongestion: ChannelCongestionItem?,
            recommendedChannel: Int?,
        ): LocalizedText {
            if (aps5Count == 0) {
                return LocalizedText(
                    es = "No se detectaron redes vecinas en 5 GHz en este entorno.",
                    en = "No neighboring 5 GHz networks detected in this environment.",
                )
            }
            val best = recommendedChannel ?: 36
            if (currentChannel != null && (currentCongestion?.directApCount ?: 0) >= 2) {
                return LocalizedText(
                    es = "Canal $currentChannel compartido en 5 GHz; canal más libre recomendado: $best.",
                    en = "Channel $currentChannel is shared on 5 GHz; cleanest recommended channel: $best.",
                )
            }
            return LocalizedText(
                es = "$aps5Count redes detectadas en 5 GHz; canal recomendado con menor ocupación: $best.",
                en = "$aps5Count networks detected on 5 GHz; lowest-occupancy recommended channel: $best.",
            )
        }

        private fun mapChannelWidthMhz(widthEnum: Int): Int = when (widthEnum) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ,
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            else -> 20
        }

        fun compute24GhzCongestion(
            entries: List<Triple<Int, Int, String>>,
            currentChannel: Int?,
        ): List<ChannelCongestionItem> {
            val entries24 = entries.filter { it.first in 1..14 }
            return channels24.map { ch ->
                val direct = entries24.filter { it.first == ch }
                val overlapping = entries24.count { abs(it.first - ch) <= 2 }
                ChannelCongestionItem(
                    channel = ch,
                    bandLabel = "2.4 GHz",
                    directApCount = direct.size,
                    overlappingScore = overlapping,
                    strongestRssiDbm = direct.maxOfOrNull { it.second },
                    isCurrentChannel = ch == currentChannel,
                    isRecommended = false,
                    nearbySsids = direct.map { it.third }.distinct().take(4),
                )
            }
        }
    }
}
