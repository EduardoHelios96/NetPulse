package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AnomalyType
import com.example.model.FaultScope
import com.example.model.StabilityTargetPreset
import com.example.model.StabilityUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StabilityLatencyChart
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StabilityTestScreen(
    state: StabilityUiState,
    gatewayIp: String,
    onSelectPreset: (StabilityTargetPreset) -> Unit,
    onCustomHostChange: (String) -> Unit,
    onIntervalChange: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("stability_test_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Periodic 30s Microcut Diagnostic Alert Banner
        state.periodicAlert?.let { alert ->
            item {
                val alertColor = when (alert.faultScope) {
                    FaultScope.WIFI_LOCAL -> telemetry.red
                    FaultScope.ISP_EXTERNAL -> telemetry.amber
                    FaultScope.UNDETERMINED -> telemetry.cyan
                }
                CyberCard(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .testTag("periodic_diagnostic_alert"),
                    borderColor = alertColor,
                    containerColor = alertColor.copy(alpha = 0.12f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ReportProblem,
                            contentDescription = "Alerta de diagnóstico",
                            tint = alertColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "ALERTA DE DIAGNÓSTICO PERIÓDICO",
                                style = MaterialTheme.typography.labelMedium,
                                color = alertColor,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = alert.headline,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = alert.diagnosisDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Eventos analizados: ${alert.eventCount} · Desviación: ±${String.format(Locale.US, "%.1f", alert.jitterIntervalSec)} s",
                        style = MaterialTheme.typography.labelSmall,
                        color = alertColor,
                    )
                }
            }
        }

        // Configuration & Controls Card
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Monitor de Estabilidad y Microcortes",
                    subtitle = "Detecta pérdida de paquetes y caídas periódicas (ej. cada 30 s)",
                    icon = Icons.Rounded.MonitorHeart,
                    trailing = {
                        StatusPill(
                            label = if (state.isRunning) "SONDEANDO" else "EN PAUSA",
                            color = if (state.isRunning) telemetry.emerald else telemetry.textMuted,
                        )
                    },
                )

                Text(
                    text = "Objetivo de prueba",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StabilityTargetPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.selectedPreset == preset,
                            onClick = { if (!state.isRunning) onSelectPreset(preset) },
                            enabled = !state.isRunning,
                            label = {
                                val text = if (preset == StabilityTargetPreset.GATEWAY && gatewayIp.count { it == '.' } == 3) {
                                    "Router ($gatewayIp)"
                                } else {
                                    preset.label
                                }
                                Text(text)
                            },
                            modifier = Modifier.testTag("stability_preset_${preset.name.lowercase()}"),
                        )
                    }
                }

                if (state.selectedPreset == StabilityTargetPreset.CUSTOM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.customHost,
                        onValueChange = onCustomHostChange,
                        enabled = !state.isRunning,
                        singleLine = true,
                        label = { Text("IP o Host personalizado") },
                        placeholder = { Text("Ej. 192.168.1.1 o 9.9.9.9") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stability_custom_host_input"),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Intervalo de sondeo",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${state.intervalMs} ms",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleSmall,
                        color = telemetry.cyan,
                    )
                }
                Slider(
                    value = state.intervalMs.toFloat(),
                    onValueChange = { onIntervalChange(((it / 50f).toInt() * 50).coerceIn(500, 1000)) },
                    valueRange = 500f..1000f,
                    steps = 9,
                    enabled = !state.isRunning,
                    modifier = Modifier.testTag("stability_interval_slider"),
                )

                state.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onToggleRun,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stability_toggle_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isRunning) telemetry.red else telemetry.cyan,
                        ),
                    ) {
                        Icon(
                            imageVector = if (state.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (state.isRunning) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isRunning) "Detener monitoreo" else "Iniciar prueba continua",
                            color = if (state.isRunning) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (!state.isRunning && state.samples.isNotEmpty()) {
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("stability_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Limpiar historial",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Real-time Metrics & Chart Card
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = "PING ACTUAL (${state.resolvedPrimaryHost})",
                        value = state.currentLatencyMs?.let { String.format(Locale.US, "%.1f ms", it) }
                            ?: if (state.sentCount > 0) "PERDIDO" else "--",
                        accentColor = when {
                            state.sentCount == 0 -> MaterialTheme.colorScheme.onSurface
                            state.currentLatencyMs == null -> telemetry.red
                            state.currentLatencyMs > 150.0 -> telemetry.amber
                            else -> telemetry.cyan
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "JITTER",
                        value = String.format(Locale.US, "%.1f ms", state.jitterMs),
                        accentColor = if (state.jitterMs > 30.0) telemetry.amber else telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "PÉRDIDA",
                        value = String.format(Locale.US, "%.1f%%", state.packetLossPercent),
                        accentColor = when {
                            state.packetLossPercent > 2.0 -> telemetry.red
                            state.packetLossPercent > 0.0 -> telemetry.amber
                            else -> telemetry.emerald
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (state.resolvedSecondaryHost != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatTile(
                            label = "ROUTER (${state.resolvedSecondaryHost})",
                            value = state.secondaryCurrentLatencyMs?.let { String.format(Locale.US, "%.1f ms", it) }
                                ?: if (state.sentCount > 0) "PERDIDO" else "--",
                            accentColor = if (state.secondaryCurrentLatencyMs == null && state.sentCount > 0) telemetry.red else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = "PÉRDIDA ROUTER",
                            value = String.format(Locale.US, "%.1f%%", state.secondaryPacketLossPercent ?: 0.0),
                            accentColor = if ((state.secondaryPacketLossPercent ?: 0.0) > 0.0) telemetry.red else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                StabilityLatencyChart(samples = state.samples)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Paquetes enviados: ${state.sentCount} · Perdidos: ${state.lostCount} · Promedio: ${String.format(Locale.US, "%.1f", state.avgLatencyMs)} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Timestamped Anomaly History
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Registro de Caídas y Picos (> 150 ms)",
                    subtitle = "Marcas de tiempo exactas para correlación de microcortes",
                )
            }
        }

        if (state.anomalyHistory.isEmpty()) {
            item {
                CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Text(
                        text = if (state.sentCount == 0) {
                            "Inicia la prueba continua para registrar paquetes perdidos o picos > 150 ms."
                        } else {
                            "Sin anomalías detectadas hasta el momento (0 paquetes perdidos, latencia < 150 ms)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(state.anomalyHistory.reversed().take(40)) { event ->
                val color = if (event.type == AnomalyType.PACKET_LOSS) telemetry.red else telemetry.amber
                CyberCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    borderColor = color.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = event.type.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = color,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val detail = buildString {
                                append("Objetivo: ${event.targetHost}")
                                event.latencyMs?.let { append(" · ${String.format(Locale.US, "%.1f", it)} ms") }
                                event.secondaryLost?.let { secLost ->
                                    append(if (secLost) " · Router también cayó" else " · Router OK")
                                }
                            }
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = event.timestampLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}
