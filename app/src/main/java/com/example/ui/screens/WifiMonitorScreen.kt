package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.NetworkAddressUtils
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.ChannelScanUiState
import com.example.model.DiagnosticSeverity
import com.example.model.WifiSecurityType
import com.example.model.WifiTelemetryState
import com.example.ui.components.CyberCard
import com.example.ui.components.PermissionBanner
import com.example.ui.components.RssiSignalGauge
import com.example.ui.components.RssiSparklineChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryStatTile
import com.example.ui.components.WifiChannelSpectrumChart
import com.example.ui.components.severityColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors

@Composable
fun WifiMonitorScreen(
    state: WifiTelemetryState,
    channelState: ChannelScanUiState,
    onScanChannels: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN
    var selectedBandIs24 by rememberSaveable(state.bandLabel) {
        mutableStateOf(state.bandLabel != "5 GHz")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("wifi_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                PermissionBanner(
                    hasLocationPermission = state.hasLocationPermission,
                    isLocationServiceEnabled = state.isLocationServiceEnabled,
                    onRequestPermissions = onRequestPermissions,
                    onOpenLocationSettings = onOpenLocationSettings,
                    onOpenAppSettings = onOpenAppSettings,
                )

                // Hero Signal & SSID Card
                CyberCard(
                    modifier = Modifier.testTag("wifi_hero_card"),
                    borderColor = if (state.isConnected) telemetry.cyan.copy(alpha = 0.45f) else telemetry.red.copy(alpha = 0.5f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            StatusPill(
                                label = if (state.isConnected) "${strings.wifiActivePrefix} · ${state.bandLabel}" else strings.wifiDisconnected,
                                color = if (state.isConnected) telemetry.emerald else telemetry.red,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = state.ssidDisplay.get(isEnglish),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "BSSID ${state.bssid}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val channelText = state.channelNumber?.let {
                                if (isEnglish) "Channel $it (${state.frequencyMhz} MHz)" else "Canal $it (${state.frequencyMhz} MHz)"
                            } ?: if (isEnglish) "Frequency --" else "Frecuencia --"
                            Text(
                                text = channelText,
                                style = MaterialTheme.typography.bodySmall,
                                color = telemetry.cyan,
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        RssiSignalGauge(
                            rssiDbm = state.rssiDbm,
                            quality = state.signalQuality,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = strings.rssiHistoryLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    RssiSparklineChart(history = state.rssiHistory)
                }
            }
        }

        // Wi-Fi Security Audit Card
        if (state.isConnected) {
            item {
                val secColor = severityColor(state.securityType.severity)
                val secIcon = if (state.securityType == WifiSecurityType.OPEN || state.securityType == WifiSecurityType.WEP) {
                    Icons.Rounded.LockOpen
                } else {
                    Icons.Rounded.Lock
                }
                val secNote = state.securityAuditNote.get(isEnglish)
                CyberCard(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .testTag("wifi_security_audit_card"),
                    borderColor = secColor.copy(alpha = 0.55f),
                    containerColor = secColor.copy(alpha = 0.07f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = secIcon,
                            contentDescription = strings.securityAuditTitle,
                            tint = secColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.securityAuditTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = state.securityType.localized(isEnglish),
                                style = MaterialTheme.typography.titleMedium,
                                color = secColor,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (secNote.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = secNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Network Addressing & Link Speed Grid
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                CyberCard(modifier = Modifier.testTag("wifi_telemetry_grid_card")) {
                    SectionHeader(
                        title = strings.linkParamsTitle,
                        subtitle = strings.linkParamsSubtitle,
                        icon = if (state.isConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val hasValidGateway = NetworkAddressUtils.isValidUsableIpv4(state.gatewayIp)
                        val gatewayDisplay = when {
                            !hasValidGateway -> strings.gatewayUnavailableLabel
                            state.isGatewayEstimated -> "${state.gatewayIp} ${strings.gatewayEstimatedSuffix}"
                            else -> state.gatewayIp
                        }
                        TelemetryStatTile(
                            label = strings.localIpLabel,
                            value = "${state.localIp}/${state.subnetPrefixLength}",
                            accentColor = telemetry.cyan,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = strings.gatewayLabel,
                            value = gatewayDisplay,
                            accentColor = if (hasValidGateway) telemetry.emerald else telemetry.amber,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val speedLabel = buildString {
                            append(if (state.linkSpeedMbps > 0) "${state.linkSpeedMbps} Mbps" else "--")
                            if (state.rxLinkSpeedMbps != null && state.txLinkSpeedMbps != null) {
                                append(" (${state.rxLinkSpeedMbps}/${state.txLinkSpeedMbps})")
                            }
                        }
                        TelemetryStatTile(
                            label = strings.linkSpeedLabel,
                            value = speedLabel,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = strings.dnsServersLabel,
                            value = if (state.dnsServers.isEmpty()) "--" else state.dnsServers.joinToString("\n"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatTile(
                            label = strings.dhcpRenewalsLabel,
                            value = state.dhcpRenewalsCount.toString(),
                            accentColor = if (state.dhcpRenewalsCount > 0) telemetry.amber else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = strings.disconnectsLabel,
                            value = state.disconnectsCount.toString(),
                            accentColor = if (state.disconnectsCount > 0) telemetry.red else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Wi-Fi Channel Spectrum & Congestion Monitor
        item {
            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("wifi_channel_monitor_card"),
            ) {
                SectionHeader(
                    title = strings.channelMonitorTitle,
                    subtitle = strings.channelMonitorSubtitle,
                    icon = Icons.Rounded.Analytics,
                    trailing = {
                        Button(
                            onClick = onScanChannels,
                            enabled = !channelState.isScanning,
                            modifier = Modifier.testTag("scan_channels_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                        ) {
                            if (channelState.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text(
                                    text = strings.scanChannelsCta,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    },
                )

                channelState.errorMessage?.let { err ->
                    Text(
                        text = err.get(isEnglish),
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.amber,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Compact band selector: 2.4 GHz | 5 GHz
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("channel_band_selector"),
                ) {
                    SegmentedButton(
                        selected = selectedBandIs24,
                        onClick = { selectedBandIs24 = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("band_24_tab"),
                    ) {
                        Text("2.4 GHz", maxLines = 1)
                    }
                    SegmentedButton(
                        selected = !selectedBandIs24,
                        onClick = { selectedBandIs24 = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("band_5_tab"),
                    ) {
                        Text("5 GHz", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val selectedBandLabel = if (selectedBandIs24) "2.4 GHz" else "5 GHz"
                val bandAps = channelState.apSpectrumItems.filter { it.bandLabel == selectedBandLabel }
                val activeChannelInBand = state.channelNumber?.takeIf { ch ->
                    if (selectedBandIs24) ch in 1..14 else ch >= 36
                }
                val recommendedForBand = if (selectedBandIs24) {
                    channelState.recommended24GhzChannel
                } else {
                    channelState.recommended5GhzChannel
                }

                WifiChannelSpectrumChart(
                    is24Ghz = selectedBandIs24,
                    apItems = bandAps,
                    currentChannel = activeChannelInBand,
                    recommendedChannel = recommendedForBand,
                    emptyNoticeText = strings.channelSpectrumEmptyNotice,
                    modifier = Modifier.testTag("wifi_channel_spectrum_chart"),
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Compact legend + AP count
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(telemetry.cyan),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = strings.channelLegendConnected,
                                style = MaterialTheme.typography.labelSmall,
                                color = telemetry.cyan,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(telemetry.amber),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = strings.channelLegendNeighbors,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = "${bandAps.size} APs",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = "${strings.recommendedChannelLabel} 2.4 GHz",
                        value = channelState.recommended24GhzChannel?.let { "Ch $it" } ?: "--",
                        accentColor = telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "${strings.recommendedChannelLabel} 5 GHz",
                        value = channelState.recommended5GhzChannel?.let { "Ch $it" } ?: "--",
                        accentColor = telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val recommendationLine = if (selectedBandIs24) {
                    channelState.recommendation24Ghz?.get(isEnglish) ?: strings.channelSpectrumEmptyNotice
                } else {
                    channelState.recommendation5Ghz?.get(isEnglish) ?: strings.channelSpectrumEmptyNotice
                }
                Text(
                    text = recommendationLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (channelState.currentChannelCongested && selectedBandIs24) {
                        telemetry.amber
                    } else {
                        telemetry.emerald
                    },
                    modifier = Modifier.testTag("channel_recommendation_text"),
                )
            }
        }

        // Automatic Wi-Fi Problem Detector
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.wifiDetectorTitle,
                    subtitle = strings.wifiDetectorSubtitle,
                    icon = Icons.Rounded.Router,
                )
            }
        }

        items(state.issues, key = { it.id }) { issue ->
            val color = severityColor(issue.severity)
            val icon = when (issue.severity) {
                DiagnosticSeverity.OK -> Icons.Rounded.CheckCircle
                DiagnosticSeverity.INFO -> Icons.Rounded.Info
                DiagnosticSeverity.WARNING -> Icons.Rounded.Warning
                DiagnosticSeverity.CRITICAL -> Icons.Rounded.Error
            }
            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("wifi_issue_${issue.id}"),
                borderColor = color.copy(alpha = 0.5f),
                containerColor = color.copy(alpha = 0.07f),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = icon,
                        contentDescription = issue.severity.name,
                        tint = color,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = issue.title.get(isEnglish),
                                style = MaterialTheme.typography.titleMedium,
                                color = color,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = issue.timestampLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = issue.detail.get(isEnglish),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Event Log
        if (state.eventLog.isNotEmpty()) {
            item {
                CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Text(
                        text = strings.eventLogTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    state.eventLog.take(8).forEachIndexed { index, event ->
                        val color = severityColor(event.severity)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = event.timestampLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = event.message.get(isEnglish),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (index < minOf(state.eventLog.lastIndex, 7)) {
                            HorizontalDivider(color = telemetry.gridLine)
                        }
                    }
                }
            }
        }
    }
}
