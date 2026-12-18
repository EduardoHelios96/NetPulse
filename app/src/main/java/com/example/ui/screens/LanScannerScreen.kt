package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.LanScannerRepository
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.LanDevice
import com.example.model.LanScannerUiState
import com.example.model.PortRiskLevel
import com.example.model.PortScanUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.severityColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanScannerScreen(
    state: LanScannerUiState,
    portScanState: PortScanUiState,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onTrustAllDevices: () -> Unit,
    onDeviceClick: (LanDevice) -> Unit,
    onDismissPortScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    portScanState.targetDevice?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissPortScan,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("port_scanner_sheet"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = telemetry.cyan,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = strings.portScannerTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${target.ipAddress} · ${target.hostname ?: strings.portScannerSubtitle}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = telemetry.cyan,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismissPortScan,
                        modifier = Modifier.testTag("port_sheet_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.closeCta,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (portScanState.isScanning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = telemetry.cyan,
                        )
                        Text(
                            text = strings.scanningPortsLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = telemetry.cyan,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    val overallRisk = portScanState.highestRisk ?: PortRiskLevel.INFO
                    val overallColor = when (overallRisk) {
                        PortRiskLevel.CRITICAL -> telemetry.red
                        PortRiskLevel.WARNING -> telemetry.amber
                        PortRiskLevel.INFO -> telemetry.emerald
                    }
                    CyberCard(
                        borderColor = overallColor.copy(alpha = 0.55f),
                        containerColor = overallColor.copy(alpha = 0.1f),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = strings.deviceRiskLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (isEnglish) {
                                        "${portScanState.findings.size} open service(s) audited"
                                    } else {
                                        "${portScanState.findings.size} servicio(s) abierto(s) auditado(s)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            StatusPill(
                                label = overallRisk.localized(isEnglish),
                                color = overallColor,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (portScanState.findings.isEmpty()) {
                        CyberCard {
                            Text(
                                text = strings.noOpenPortsFound,
                                style = MaterialTheme.typography.bodyMedium,
                                color = telemetry.emerald,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            portScanState.findings.forEach { finding ->
                                val riskColor = when (finding.riskLevel) {
                                    PortRiskLevel.CRITICAL -> telemetry.red
                                    PortRiskLevel.WARNING -> telemetry.amber
                                    PortRiskLevel.INFO -> telemetry.emerald
                                }
                                CyberCard(
                                    borderColor = riskColor.copy(alpha = 0.55f),
                                    containerColor = riskColor.copy(alpha = 0.08f),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "TCP ${finding.port} · ${finding.serviceName}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = riskColor,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        StatusPill(
                                            label = finding.riskLevel.localized(isEnglish),
                                            color = riskColor,
                                        )
                                    }
                                    if (finding.riskLevel == PortRiskLevel.CRITICAL) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = strings.insecureServiceWarning,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = telemetry.red,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    finding.banner?.let { banner ->
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                                            border = BorderStroke(1.dp, telemetry.cardBorder),
                                        ) {
                                            Text(
                                                text = "Banner: $banner",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = telemetry.cyan,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = finding.securityAdvice.get(isEnglish),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { onDeviceClick(target) },
                    enabled = !portScanState.isScanning,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.rescanPortsCta)
                }
            }
        }
    }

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
                    title = strings.lanScannerTitle,
                    subtitle = strings.lanScannerSubtitle,
                    icon = Icons.Rounded.Radar,
                    titleStyle = MaterialTheme.typography.titleMedium,
                    titleMaxLines = 1,
                    trailing = {
                        StatusPill(
                            label = if (isEnglish) "${state.devices.size} online" else "${state.devices.size} activos",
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
                            text = strings.targetSubnetLabel,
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
                                text = if (isEnglish) "Last sweep in ${ms / 1000.0} s" else "Último barrido en ${ms / 1000.0} s",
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
                            Text(strings.stopCta, color = telemetry.red)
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
                                text = strings.scanLanCta,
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
                        text = "${strings.scanningHostsPrefix} ${state.scannedCount} / ${state.totalCount}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (state.devices.isNotEmpty() && !state.isScanning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.tapForPortScanHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = telemetry.cyan,
                        )
                        OutlinedButton(
                            onClick = onTrustAllDevices,
                            modifier = Modifier.testTag("lan_trust_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.trustAllDevicesCta)
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = err.get(isEnglish),
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                }
            }
        }

        // LAN Anomaly Alerts
        items(state.anomalyAlerts) { alert ->
            val color = severityColor(alert.severity)
            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("lan_anomaly_alert"),
                borderColor = color,
                containerColor = color.copy(alpha = 0.1f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.ReportProblem,
                        contentDescription = strings.lanAnomalyAlertTitle,
                        tint = color,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = alert.title.get(isEnglish),
                        style = MaterialTheme.typography.titleMedium,
                        color = color,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = alert.detail.get(isEnglish),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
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
                            text = strings.lanEmptyTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.lanEmptyBody,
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
                newBadgeLabel = strings.newDeviceBadge,
                isEnglish = isEnglish,
                onClick = { onDeviceClick(device) },
                modifier = Modifier.widthIn(max = 760.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanDeviceCard(
    device: LanDevice,
    newBadgeLabel: String,
    isEnglish: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val accent = when {
        device.isNewDevice -> telemetry.amber
        device.isGateway -> telemetry.emerald
        device.isLocalDevice -> telemetry.cyan
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val icon = when {
        device.isGateway -> Icons.Rounded.Router
        device.isLocalDevice -> Icons.Rounded.PhoneAndroid
        else -> Icons.Rounded.Devices
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("lan_device_${device.ipAddress}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (device.isNewDevice || device.isGateway || device.isLocalDevice) {
                accent.copy(alpha = 0.55f)
            } else {
                telemetry.cardBorder
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                                StatusPill(label = "LOCAL", color = telemetry.cyan)
                            }
                            if (device.isNewDevice) {
                                StatusPill(label = newBadgeLabel, color = telemetry.amber)
                            }
                            device.riskLevel?.let { risk ->
                                val badgeColor = when (risk) {
                                    PortRiskLevel.CRITICAL -> telemetry.red
                                    PortRiskLevel.WARNING -> telemetry.amber
                                    PortRiskLevel.INFO -> telemetry.emerald
                                }
                                StatusPill(
                                    label = risk.localized(isEnglish),
                                    color = badgeColor,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = device.hostname ?: if (isEnglish) "Hostname --" else "Host --",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (device.hostname != null) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = device.discoveryMethod.get(isEnglish),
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
                        val chipColor = when (LanScannerRepository.riskForPort(port)) {
                            PortRiskLevel.CRITICAL -> telemetry.red
                            PortRiskLevel.WARNING -> telemetry.amber
                            PortRiskLevel.INFO -> telemetry.emerald
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = chipColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, chipColor.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = portLabel(port),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = chipColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun portLabel(port: Int): String = when (port) {
    21 -> "21 FTP"
    22 -> "22 SSH"
    23 -> "23 TELNET"
    53 -> "53 DNS"
    80 -> "80 HTTP"
    443 -> "443 HTTPS"
    445 -> "445 SMB"
    554 -> "554 RTSP"
    8080 -> "8080 ALT"
    8443 -> "8443 HTTPS-ALT"
    else -> port.toString()
}
