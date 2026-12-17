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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DiagnosticSeverity
import com.example.model.WifiTelemetryState
import com.example.ui.components.CyberCard
import com.example.ui.components.PermissionBanner
import com.example.ui.components.RssiSignalGauge
import com.example.ui.components.RssiSparklineChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryStatTile
import com.example.ui.components.severityColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors

@Composable
fun WifiMonitorScreen(
    state: WifiTelemetryState,
    onRequestPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current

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
                                label = if (state.isConnected) "WI-FI ACTIVO · ${state.bandLabel}" else "DESCONECTADO",
                                color = if (state.isConnected) telemetry.emerald else telemetry.red,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = state.ssid,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "BSSID ${state.bssid}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val channelText = state.channelNumber?.let { "Canal $it (${state.frequencyMhz} MHz)" } ?: "Frecuencia --"
                            Text(
                                text = channelText,
                                style = MaterialTheme.typography.bodySmall,
                                color = telemetry.cyan,
                            )
                        }

                        RssiSignalGauge(
                            rssiDbm = state.rssiDbm,
                            quality = state.signalQuality,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Historial RSSI en tiempo real (dBm)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    RssiSparklineChart(history = state.rssiHistory)
                }
            }
        }

        // Network Addressing & Link Speed Grid
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                CyberCard(modifier = Modifier.testTag("wifi_telemetry_grid_card")) {
                    SectionHeader(
                        title = "Parámetros de Enlace e IP",
                        subtitle = "Telemetría de red vía NetworkCallback & LinkProperties",
                        icon = if (state.isConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatTile(
                            label = "IP LOCAL",
                            value = "${state.localIp}/${state.subnetPrefixLength}",
                            accentColor = telemetry.cyan,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = "PUERTA DE ENLACE",
                            value = state.gatewayIp,
                            accentColor = telemetry.emerald,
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
                            label = "LINK SPEED (RX/TX)",
                            value = speedLabel,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = "SERVIDORES DNS",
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
                            label = "RENOVACIONES DHCP",
                            value = state.dhcpRenewalsCount.toString(),
                            accentColor = if (state.dhcpRenewalsCount > 0) telemetry.amber else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = "DESCONEXIONES",
                            value = state.disconnectsCount.toString(),
                            accentColor = if (state.disconnectsCount > 0) telemetry.red else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Automatic Wi-Fi Problem Detector
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Detector Automático de Problemas Wi-Fi",
                    subtitle = "Evaluación continua de RSSI, canal, enlace y DHCP",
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
                                text = issue.title,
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
                            text = issue.detail,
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
                        text = "Bitácora de eventos de sesión",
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
                                text = event.message,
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
