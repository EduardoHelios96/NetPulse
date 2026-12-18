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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NetworkCheck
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
import androidx.compose.material3.Surface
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
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.BufferbloatGrade
import com.example.model.BufferbloatResult
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpeedometerGauge
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.JetBrainsMonoFontFamily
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
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN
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
            title = { Text(if (isEnglish) "HTTP Test Endpoints" else "Endpoints del Test HTTP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isEnglish) {
                            "Defaults to Cloudflare Speed Test public endpoints."
                        } else {
                            "Por defecto se usan los servidores públicos de Cloudflare Speed Test."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = dlInput,
                        onValueChange = { dlInput = it },
                        label = { Text(if (isEnglish) "Download URL (GET)" else "URL Descarga (GET)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ulInput,
                        onValueChange = { ulInput = it },
                        label = { Text(if (isEnglish) "Upload URL (POST)" else "URL Subida (POST)") },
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
                    Text(if (isEnglish) "Save" else "Guardar")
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
                        Text(strings.resetCta)
                    }
                    TextButton(onClick = { showConfigDialog = false }) {
                        Text(if (isEnglish) "Cancel" else "Cancelar")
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
                    title = strings.speedTestTitle,
                    subtitle = if (isEnglish) {
                        "Real streaming measurement (${state.testDurationSeconds} s down / ${state.testDurationSeconds} s up)"
                    } else {
                        "Medición real (${state.testDurationSeconds} s descarga / ${state.testDurationSeconds} s subida)"
                    },
                    icon = Icons.Rounded.Speed,
                    trailing = {
                        IconButton(
                            onClick = { if (!state.isRunning) showConfigDialog = true },
                            enabled = !state.isRunning,
                            modifier = Modifier.testTag("speed_config_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = if (isEnglish) "Configure endpoints" else "Configurar endpoints",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )

                SpeedometerGauge(
                    speedMbps = state.liveSpeedMbps,
                    phaseLabel = state.phase.localized(isEnglish),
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
                        text = err.get(isEnglish),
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
                        Text(strings.cancelTestCta, color = telemetry.red)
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
                            text = if (state.phase == SpeedTestPhase.COMPLETED) {
                                strings.repeatSpeedTestCta
                            } else {
                                strings.startSpeedTestCta
                            },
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
                    text = strings.speedResultsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = strings.baselinePingLabel,
                        value = state.pingMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--",
                        accentColor = telemetry.amber,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = strings.downloadLabel,
                        value = state.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "--",
                        accentColor = telemetry.cyan,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = strings.uploadLabel,
                        value = state.uploadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "--",
                        accentColor = telemetry.emerald,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${if (isEnglish) "Server" else "Servidor"}: ${state.downloadUrl.substringAfter("://").substringBefore("/")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        state.bufferbloat?.let { bb ->
            item {
                BufferbloatResultCard(
                    result = bb,
                    isEnglish = isEnglish,
                    modifier = Modifier.widthIn(max = 760.dp),
                )
            }
        }
    }
}

@Composable
private fun BufferbloatResultCard(
    result: BufferbloatResult,
    isEnglish: Boolean,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current

    val gradeColor = when (result.grade) {
        BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> telemetry.emerald
        BufferbloatGrade.B -> telemetry.cyan
        BufferbloatGrade.C -> telemetry.amber
        BufferbloatGrade.D, BufferbloatGrade.F -> telemetry.red
    }
    val badgeColor = if (result.isMeasuring) telemetry.cyan else gradeColor

    CyberCard(
        modifier = modifier.testTag("bufferbloat_result_card"),
        borderColor = badgeColor.copy(alpha = 0.55f),
    ) {
        SectionHeader(
            title = strings.bufferbloatTitle,
            subtitle = strings.bufferbloatSubtitle,
            icon = Icons.Rounded.NetworkCheck,
            titleStyle = MaterialTheme.typography.titleMedium,
            trailing = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.65f)),
                    modifier = Modifier.testTag("bufferbloat_grade_badge"),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = strings.bufferbloatGradeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                        )
                        Text(
                            text = if (result.isMeasuring && result.downloadAddedMs == null) "..." else result.grade.label,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                        )
                    }
                }
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TelemetryStatTile(
                label = strings.bufferbloatIdleLabel,
                value = String.format(Locale.US, "%.1f ms", result.baselinePingMs),
                accentColor = telemetry.cyan,
                modifier = Modifier.weight(1f),
            )
            TelemetryStatTile(
                label = strings.bufferbloatDownloadAddedLabel,
                value = result.downloadAddedMs?.let { added ->
                    val peakStr = result.downloadPeakPingMs?.let { p ->
                        if (isEnglish) "\npeak ${String.format(Locale.US, "%.0f", p)} ms"
                        else "\npico ${String.format(Locale.US, "%.0f", p)} ms"
                    } ?: ""
                    "+${String.format(Locale.US, "%.1f", added)} ms$peakStr"
                } ?: "--",
                accentColor = result.downloadAddedMs?.let {
                    when (BufferbloatGrade.fromAddedLatencyMs(it)) {
                        BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> telemetry.emerald
                        BufferbloatGrade.B -> telemetry.cyan
                        BufferbloatGrade.C -> telemetry.amber
                        BufferbloatGrade.D, BufferbloatGrade.F -> telemetry.red
                    }
                } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TelemetryStatTile(
                label = strings.bufferbloatUploadAddedLabel,
                value = result.uploadAddedMs?.let { added ->
                    val peakStr = result.uploadPeakPingMs?.let { p ->
                        if (isEnglish) "\npeak ${String.format(Locale.US, "%.0f", p)} ms"
                        else "\npico ${String.format(Locale.US, "%.0f", p)} ms"
                    } ?: ""
                    "+${String.format(Locale.US, "%.1f", added)} ms$peakStr"
                } ?: "--",
                accentColor = result.uploadAddedMs?.let {
                    when (BufferbloatGrade.fromAddedLatencyMs(it)) {
                        BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> telemetry.emerald
                        BufferbloatGrade.B -> telemetry.cyan
                        BufferbloatGrade.C -> telemetry.amber
                        BufferbloatGrade.D, BufferbloatGrade.F -> telemetry.red
                    }
                } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

        if (result.gatewayBaselineMs != null && (result.gatewayDownloadAvgMs != null || result.gatewayUploadAvgMs != null)) {
            Spacer(modifier = Modifier.height(8.dp))
            val gwBase = String.format(Locale.US, "%.1f", result.gatewayBaselineMs)
            val gwDl = result.gatewayDownloadAvgMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            val gwUl = result.gatewayUploadAvgMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            Text(
                text = if (isEnglish) {
                    "Local Gateway ping — Idle: $gwBase ms · Down: $gwDl · Up: $gwUl"
                } else {
                    "Ping Gateway local — Reposo: $gwBase ms · Descarga: $gwDl · Subida: $gwUl"
                },
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = badgeColor.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (result.isMeasuring && result.diagnosticMessage.es.isBlank()) {
                    strings.bufferbloatMeasuringHint
                } else {
                    result.diagnosticMessage.get(isEnglish)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
