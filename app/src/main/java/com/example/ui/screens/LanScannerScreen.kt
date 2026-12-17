package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.LanDevice
import com.example.model.LanScannerUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors

@Composable
fun LanScannerScreen(
    state: LanScannerUiState,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("lan_scanner_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Escáner de Subred LAN /24",
                    subtitle = "Descubrimiento paralelo sin root (ICMP, sockets TCP y SSDP)",
                    icon = Icons.Rounded.Radar,
                    trailing = {
                        StatusPill(
                            label = "${state.devices.size} activos",
                            color = telemetry.cyan,
                        )
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Subred objetivo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.subnetCidr,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleLarge,
                            color = telemetry.cyan,
                        )
                        state.lastScanDurationMs?.let { ms ->
                            Text(
                                text = "Último barrido en ${ms / 1000.0} s",
                                style = MaterialTheme.typography.bodySmall,
                                color = telemetry.emerald,
                            )
                        }
                    }

                    if (state.isScanning) {
                        OutlinedButton(
                            onClick = onCancelScan,
                            modifier = Modifier.testTag("lan_cancel_button"),
                            border = BorderStroke(1.dp, telemetry.red),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                tint = telemetry.red,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Detener", color = telemetry.red)
                        }
                    } else {
                        Button(
                            onClick = onStartScan,
                            modifier = Modifier.testTag("lan_scan_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Escanear LAN",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (state.isScanning) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val progress = (state.scannedCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = telemetry.cyan,
                        trackColor = telemetry.gridLine,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Sondeando hosts ${state.scannedCount} / ${state.totalCount}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                }
            }
        }

        if (state.devices.isEmpty() && !state.isScanning) {
            item {
                CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = telemetry.cyan.copy(alpha = 0.7f),
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Pulsa 'Escanear LAN' para detectar dispositivos",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Prueba alcanzabilidad IPv4 y puertos TCP comunes (80, 443, 22, 445, 53, 8080) sin usar /proc/net/arp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(state.devices, key = { it.ipAddress }) { device ->
            LanDeviceCard(
                device = device,
                modifier = Modifier.widthIn(max = 760.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanDeviceCard(
    device: LanDevice,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val accent = when {
        device.isGateway -> telemetry.emerald
        device.isLocalDevice -> telemetry.cyan
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val icon = when {
        device.isGateway -> Icons.Rounded.Router
        device.isLocalDevice -> Icons.Rounded.PhoneAndroid
        else -> Icons.Rounded.Devices
    }

    CyberCard(
        modifier = modifier.testTag("lan_device_${device.ipAddress}"),
        borderColor = if (device.isGateway || device.isLocalDevice) accent.copy(alpha = 0.55f) else telemetry.cardBorder,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.14f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = device.ipAddress,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (device.isGateway) {
                            StatusPill(label = "ROUTER", color = telemetry.emerald)
                        }
                        if (device.isLocalDevice) {
                            StatusPill(label = "ESTE EQUIPO", color = telemetry.cyan)
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = device.hostname ?: "Hostname no resuelto",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (device.hostname != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = device.discoveryMethod,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${device.responseTimeMs} ms",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (device.responseTimeMs <= 15) telemetry.emerald else telemetry.amber,
                )
                Text(
                    text = "RTT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (device.openPorts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                device.openPorts.forEach { port ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = telemetry.cyan.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, telemetry.cyan.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = portLabel(port),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = telemetry.cyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun portLabel(port: Int): String = when (port) {
    80 -> "80 HTTP"
    443 -> "443 HTTPS"
    22 -> "22 SSH"
    445 -> "445 SMB"
    53 -> "53 DNS"
    8080 -> "8080 ALT"
    else -> port.toString()
}
