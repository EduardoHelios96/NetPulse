package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpeedometerGauge
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale

@Composable
fun SpeedTestScreen(
    state: SpeedTestUiState,
    onStartTest: () -> Unit,
    onCancelTest: () -> Unit,
    onUpdateEndpoints: (String, String) -> Unit,
    onResetEndpoints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    var showConfigDialog by remember { mutableStateOf(false) }

    val phaseAccent = when (state.phase) {
        SpeedTestPhase.DOWNLOAD -> telemetry.cyan
        SpeedTestPhase.UPLOAD -> telemetry.emerald
        SpeedTestPhase.PING -> telemetry.amber
        SpeedTestPhase.COMPLETED -> telemetry.emerald
        SpeedTestPhase.ERROR -> telemetry.red
        SpeedTestPhase.IDLE -> telemetry.cyan
    }

    if (showConfigDialog) {
        var dlInput by remember(state.downloadUrl) { mutableStateOf(state.downloadUrl) }
        var ulInput by remember(state.uploadUrl) { mutableStateOf(state.uploadUrl) }

        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            title = { Text("Endpoints del Test HTTP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Por defecto se usan los servidores públicos de Cloudflare Speed Test.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = dlInput,
                        onValueChange = { dlInput = it },
                        label = { Text("URL Descarga (GET)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ulInput,
                        onValueChange = { ulInput = it },
                        label = { Text("URL Subida (POST)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateEndpoints(dlInput, ulInput)
                        showConfigDialog = false
                    },
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onResetEndpoints()
                            showConfigDialog = false
                        },
                    ) {
                        Text("Restablecer")
                    }
                    TextButton(onClick = { showConfigDialog = false }) {
                        Text("Cancelar")
                    }
                }
            },
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("speed_test_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = "Test de Velocidad HTTP Streaming",
                    subtitle = "Medición real (${state.testDurationSeconds} s descarga / ${state.testDurationSeconds} s subida)",
                    icon = Icons.Rounded.Speed,
                    trailing = {
                        IconButton(
                            onClick = { if (!state.isRunning) showConfigDialog = true },
                            enabled = !state.isRunning,
                            modifier = Modifier.testTag("speed_config_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Configurar endpoints",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )

                SpeedometerGauge(
                    speedMbps = state.liveSpeedMbps,
                    phaseLabel = state.phase.label,
                    accentColor = phaseAccent,
                )

                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = phaseAccent,
                    trackColor = telemetry.gridLine,
                )

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                if (state.isRunning) {
                    OutlinedButton(
                        onClick = onCancelTest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_cancel_button"),
                        border = BorderStroke(1.dp, telemetry.red),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            tint = telemetry.red,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancelar prueba", color = telemetry.red)
                    }
                } else {
                    Button(
                        onClick = onStartTest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_start_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.phase == SpeedTestPhase.COMPLETED) "Repetir test de velocidad" else "Iniciar test de velocidad",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text(
                    text = "Resultados de rendimiento",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = "PING PREVIO",
                        value = state.pingMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--",
                        accentColor = telemetry.amber,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "DESCARGA",
                        value = state.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "--",
                        accentColor = telemetry.cyan,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = "SUBIDA",
                        value = state.uploadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "--",
                        accentColor = telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Servidor: ${state.downloadUrl.substringAfter("://").substringBefore("/")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
