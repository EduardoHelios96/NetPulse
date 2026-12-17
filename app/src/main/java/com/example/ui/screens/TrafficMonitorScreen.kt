package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.TrafficUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatTile
import com.example.ui.components.TrafficRealtimeChart
import com.example.ui.components.TransparentScopeNotice
import com.example.ui.components.formatBytesPerSec
import com.example.ui.components.formatTotalBytes
import com.example.ui.theme.LocalTelemetryColors

@Composable
fun TrafficMonitorScreen(
    state: TrafficUiState,
    onResetSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("traffic_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                TransparentScopeNotice(
                    title = stringResource(R.string.traffic_privacy_title),
                    body = stringResource(R.string.traffic_privacy_body),
                )
            }
        }

        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Tráfico del Dispositivo (Tiempo Real)",
                    subtitle = "Muestreo cada 1 s vía android.net.TrafficStats",
                    icon = Icons.Rounded.DataUsage,
                    trailing = {
                        OutlinedButton(
                            onClick = onResetSession,
                            modifier = Modifier.testTag("traffic_reset_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reiniciar contadores",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reiniciar")
                        }
                    },
                )

                if (!state.isSupported) {
                    Text(
                        text = "TrafficStats no está soportado en este dispositivo/kernel.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = telemetry.red,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CyberCard(
                            modifier = Modifier.weight(1f),
                            borderColor = telemetry.cyan.copy(alpha = 0.45f),
                            containerColor = telemetry.cyan.copy(alpha = 0.06f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Descarga Rx",
                                    tint = telemetry.cyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "DESCARGA (Rx)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = telemetry.cyan,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = formatBytesPerSec(state.currentRxBytesPerSec),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        CyberCard(
                            modifier = Modifier.weight(1f),
                            borderColor = telemetry.emerald.copy(alpha = 0.45f),
                            containerColor = telemetry.emerald.copy(alpha = 0.06f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Subida Tx",
                                    tint = telemetry.emerald,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "SUBIDA (Tx)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = telemetry.emerald,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = formatBytesPerSec(state.currentTxBytesPerSec),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    TrafficRealtimeChart(samples = state.samples)
                }
            }
        }

        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text(
                    text = "Resumen de sesión local",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = "PICO Rx",
                        value = formatBytesPerSec(state.peakRxBytesPerSec),
                        accentColor = telemetry.cyan,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "PICO Tx",
                        value = formatBytesPerSec(state.peakTxBytesPerSec),
                        accentColor = telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = "TOTAL Rx SESIÓN",
                        value = formatTotalBytes(state.sessionTotalRxBytes),
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "TOTAL Tx SESIÓN",
                        value = formatTotalBytes(state.sessionTotalTxBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
