package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.NetworkAddressUtils
import com.example.data.StabilityReportFormatter
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.AnomalyType
import com.example.model.FaultScope
import com.example.model.ReportExportFormat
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
import kotlinx.coroutines.launch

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
    onToggleBackgroundMonitoring: (Boolean) -> Boolean,
    onToggleMicrocutAlerts: (Boolean) -> Unit,
    onWriteReportToUri: suspend (Uri, ReportExportFormat) -> Result<Unit>,
    onCreateShareReportUri: suspend (ReportExportFormat) -> Result<Pair<Uri, String>>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN
    val hasValidGateway = NetworkAddressUtils.isValidUsableIpv4(gatewayIp)

    var showNotificationDeniedWarning by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var selectedExportFormat by remember { mutableStateOf(ReportExportFormat.CSV) }
    var exportStatusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showNotificationDeniedWarning = false
            onToggleBackgroundMonitoring(true)
        } else {
            showNotificationDeniedWarning = true
        }
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = onWriteReportToUri(uri, ReportExportFormat.CSV)
                exportStatusBanner = if (res.isSuccess) {
                    true to strings.exportSuccessMessage
                } else {
                    false to "${strings.exportErrorMessage} (${res.exceptionOrNull()?.localizedMessage.orEmpty()})"
                }
                showExportDialog = false
            }
        }
    }

    val createTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = onWriteReportToUri(uri, ReportExportFormat.TXT)
                exportStatusBanner = if (res.isSuccess) {
                    true to strings.exportSuccessMessage
                } else {
                    false to "${strings.exportErrorMessage} (${res.exceptionOrNull()?.localizedMessage.orEmpty()})"
                }
                showExportDialog = false
            }
        }
    }

    fun requestBackgroundToggle(enable: Boolean) {
        if (!enable) {
            showNotificationDeniedWarning = false
            onToggleBackgroundMonitoring(false)
            return
        }
        val hasNotifPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showNotificationDeniedWarning = !onToggleBackgroundMonitoring(true)
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            modifier = Modifier.testTag("export_report_dialog"),
            title = {
                Text(
                    text = strings.exportDialogTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.exportDialogSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text(
                        text = "${strings.exportSamplesAvailablePrefix}: ${state.exportSampleCount}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = telemetry.cyan,
                    )

                    Text(
                        text = strings.exportFormatLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_format_selector"),
                    ) {
                        SegmentedButton(
                            selected = selectedExportFormat == ReportExportFormat.CSV,
                            onClick = { selectedExportFormat = ReportExportFormat.CSV },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("export_format_csv"),
                        ) {
                            Text("CSV (Excel)", maxLines = 1)
                        }
                        SegmentedButton(
                            selected = selectedExportFormat == ReportExportFormat.TXT,
                            onClick = { selectedExportFormat = ReportExportFormat.TXT },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("export_format_txt"),
                        ) {
                            Text("TXT", maxLines = 1)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    val shareRes = onCreateShareReportUri(selectedExportFormat)
                                    shareRes.onSuccess { (uri, fileName) ->
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = selectedExportFormat.mimeType
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, fileName)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(sendIntent, strings.exportShareFileCta),
                                        )
                                        showExportDialog = false
                                    }.onFailure { err ->
                                        exportStatusBanner = false to "${strings.exportErrorMessage} (${err.localizedMessage.orEmpty()})"
                                        showExportDialog = false
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.exportShareFileCta, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val fileName = StabilityReportFormatter.defaultFileName(selectedExportFormat)
                                when (selectedExportFormat) {
                                    ReportExportFormat.CSV -> createCsvLauncher.launch(fileName)
                                    ReportExportFormat.TXT -> createTxtLauncher.launch(fileName)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_save_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.exportSaveFileCta,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text(strings.closeCta)
                }
            },
        )
    }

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
                            contentDescription = strings.periodicAlertHeader,
                            tint = alertColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = strings.periodicAlertHeader,
                                style = MaterialTheme.typography.labelMedium,
                                color = alertColor,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = alert.headline.get(isEnglish),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = alert.diagnosisDetail.get(isEnglish),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isEnglish) {
                            "Events analyzed: ${alert.eventCount} · StdDev: ±${String.format(Locale.US, "%.1f", alert.jitterIntervalSec)} s"
                        } else {
                            "Eventos analizados: ${alert.eventCount} · Desviación: ±${String.format(Locale.US, "%.1f", alert.jitterIntervalSec)} s"
                        },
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
                    title = strings.stabilityTitle,
                    subtitle = strings.stabilitySubtitle,
                    icon = Icons.Rounded.MonitorHeart,
                    trailing = {
                        StatusPill(
                            label = if (state.isRunning) {
                                if (isEnglish) "PROBING" else "SONDEANDO"
                            } else {
                                if (isEnglish) "PAUSED" else "EN PAUSA"
                            },
                            color = if (state.isRunning) telemetry.emerald else telemetry.textMuted,
                        )
                    },
                )

                Text(
                    text = strings.targetLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StabilityTargetPreset.entries.forEach { preset ->
                        val chipEnabled = !state.isRunning && (preset != StabilityTargetPreset.GATEWAY || hasValidGateway)
                        FilterChip(
                            selected = state.selectedPreset == preset,
                            onClick = { if (chipEnabled) onSelectPreset(preset) },
                            enabled = chipEnabled,
                            label = {
                                val text = if (preset == StabilityTargetPreset.GATEWAY) {
                                    if (hasValidGateway) "Router ($gatewayIp)" else "Router (${strings.gatewayUnavailableLabel})"
                                } else {
                                    preset.localized(isEnglish)
                                }
                                Text(text)
                            },
                            modifier = Modifier.testTag("stability_preset_${preset.name.lowercase()}"),
                        )
                    }
                }

                if (!hasValidGateway && (state.selectedPreset == StabilityTargetPreset.GATEWAY || state.selectedPreset == StabilityTargetPreset.DUAL)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = strings.routerProbeUnavailableWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.amber,
                        modifier = Modifier.testTag("stability_invalid_gateway_notice"),
                    )
                }

                if (state.selectedPreset == StabilityTargetPreset.CUSTOM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.customHost,
                        onValueChange = onCustomHostChange,
                        enabled = !state.isRunning,
                        singleLine = true,
                        label = { Text(strings.customHostLabel) },
                        placeholder = { Text(strings.customHostPlaceholder) },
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
                        text = strings.probeIntervalLabel,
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

                HorizontalDivider(color = telemetry.gridLine)
                Spacer(modifier = Modifier.height(10.dp))

                // Background Foreground Service Control
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.keepInBackgroundTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            StatusPill(
                                label = if (state.isBackgroundServiceActive) {
                                    strings.backgroundActiveBadge
                                } else {
                                    strings.backgroundStoppedBadge
                                },
                                color = if (state.isBackgroundServiceActive) telemetry.emerald else telemetry.textMuted,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.keepInBackgroundDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.keepRunningInBackground,
                        onCheckedChange = { requestBackgroundToggle(it) },
                        modifier = Modifier.testTag("background_monitor_switch"),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Microcut Alert Control
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = if (state.microcutAlertsEnabled) telemetry.amber else telemetry.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = strings.microcutAlertToggleTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.microcutAlertToggleDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.microcutAlertsEnabled,
                        onCheckedChange = onToggleMicrocutAlerts,
                        modifier = Modifier.testTag("microcut_alert_switch"),
                    )
                }

                if (showNotificationDeniedWarning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = telemetry.amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, telemetry.amber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = strings.notificationPermissionRequired,
                            style = MaterialTheme.typography.bodySmall,
                            color = telemetry.amber,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = err.get(isEnglish),
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val canRunSelected = state.isRunning || !(state.selectedPreset == StabilityTargetPreset.GATEWAY && !hasValidGateway)
                    Button(
                        onClick = onToggleRun,
                        enabled = canRunSelected,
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
                            text = if (state.isRunning) strings.stopMonitoringCta else strings.startContinuousCta,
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
                                contentDescription = strings.clearHistoryDesc,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        exportStatusBanner = null
                        showExportDialog = true
                    },
                    enabled = state.sentCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_report_button"),
                    border = BorderStroke(
                        1.dp,
                        if (state.sentCount > 0) telemetry.cyan.copy(alpha = 0.6f) else telemetry.gridLine,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = if (state.sentCount > 0) telemetry.cyan else telemetry.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.exportSampleCount > 0) {
                            "${strings.exportReportCta} (${state.exportSampleCount})"
                        } else {
                            strings.exportReportCta
                        },
                        color = if (state.sentCount > 0) telemetry.cyan else telemetry.textMuted,
                    )
                }

                if (state.sentCount == 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.exportNoDataHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                exportStatusBanner?.let { (isSuccess, message) ->
                    Spacer(modifier = Modifier.height(8.dp))
                    val bannerColor = if (isSuccess) telemetry.emerald else telemetry.red
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bannerColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_status_banner"),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = bannerColor,
                            modifier = Modifier.padding(10.dp),
                        )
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
                        label = if (isEnglish) "PING (${state.resolvedPrimaryHost})" else "PING ACTUAL (${state.resolvedPrimaryHost})",
                        value = state.currentLatencyMs?.let { String.format(Locale.US, "%.1f ms", it) }
                            ?: if (state.sentCount > 0) (if (isEnglish) "LOST" else "PERDIDO") else "--",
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
                        label = if (isEnglish) "LOSS" else "PÉRDIDA",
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
                                ?: if (state.sentCount > 0) (if (isEnglish) "LOST" else "PERDIDO") else "--",
                            accentColor = if (state.secondaryCurrentLatencyMs == null && state.sentCount > 0) telemetry.red else telemetry.emerald,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatTile(
                            label = if (isEnglish) "ROUTER LOSS" else "PÉRDIDA ROUTER",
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
                    text = if (isEnglish) {
                        "Packets sent: ${state.sentCount} · Lost: ${state.lostCount} · Avg: ${String.format(Locale.US, "%.1f", state.avgLatencyMs)} ms"
                    } else {
                        "Paquetes enviados: ${state.sentCount} · Perdidos: ${state.lostCount} · Promedio: ${String.format(Locale.US, "%.1f", state.avgLatencyMs)} ms"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Timestamped Anomaly History
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.anomalyLogTitle,
                    subtitle = strings.anomalyLogSubtitle,
                )
            }
        }

        if (state.anomalyHistory.isEmpty()) {
            item {
                CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Text(
                        text = if (state.sentCount == 0) {
                            strings.anomalyEmptyIdle
                        } else {
                            strings.anomalyEmptyClean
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
                                text = event.type.localized(isEnglish),
                                style = MaterialTheme.typography.titleSmall,
                                color = color,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val detail = buildString {
                                append(if (isEnglish) "Target: ${event.targetHost}" else "Objetivo: ${event.targetHost}")
                                event.latencyMs?.let { append(" · ${String.format(Locale.US, "%.1f", it)} ms") }
                                event.secondaryLost?.let { secLost ->
                                    if (isEnglish) {
                                        append(if (secLost) " · Router also dropped" else " · Router OK")
                                    } else {
                                        append(if (secLost) " · Router también cayó" else " · Router OK")
                                    }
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
