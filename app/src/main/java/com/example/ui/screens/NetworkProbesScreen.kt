package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.DnsBenchmarkUiState
import com.example.model.HopCategory
import com.example.model.ReportExportFormat
import com.example.model.StabilityTargetPreset
import com.example.model.StabilityUiState
import com.example.model.TracerouteUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale

private enum class ProbeSubTab {
    STABILITY,
    TRACEROUTE,
    DNS,
}

@Composable
fun NetworkProbesScreen(
    stabilityState: StabilityUiState,
    tracerouteState: TracerouteUiState,
    dnsState: DnsBenchmarkUiState,
    gatewayIp: String,
    onSelectPreset: (StabilityTargetPreset) -> Unit,
    onCustomHostChange: (String) -> Unit,
    onIntervalChange: (Int) -> Unit,
    onToggleStabilityRun: () -> Unit,
    onClearStabilityHistory: () -> Unit,
    onToggleBackgroundMonitoring: (Boolean) -> Boolean,
    onToggleMicrocutAlerts: (Boolean) -> Unit,
    onWriteReportToUri: suspend (Uri, ReportExportFormat) -> Result<Unit>,
    onCreateShareReportUri: suspend (ReportExportFormat) -> Result<Pair<Uri, String>>,
    onTracerouteTargetChange: (String) -> Unit,
    onStartTraceroute: () -> Unit,
    onCancelTraceroute: () -> Unit,
    onDnsDomainChange: (String) -> Unit,
    onRunDnsBenchmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var activeSubTab by rememberSaveable { mutableStateOf(ProbeSubTab.STABILITY) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("network_probes_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            ProbeSubTab.entries.forEachIndexed { idx, tab ->
                val label = when (tab) {
                    ProbeSubTab.STABILITY -> strings.subTabStability
                    ProbeSubTab.TRACEROUTE -> strings.subTabTraceroute
                    ProbeSubTab.DNS -> strings.subTabDns
                }
                SegmentedButton(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = ProbeSubTab.entries.size),
                    modifier = Modifier.testTag("probes_subtab_${tab.name.lowercase()}"),
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        when (activeSubTab) {
            ProbeSubTab.STABILITY -> StabilityTestScreen(
                state = stabilityState,
                gatewayIp = gatewayIp,
                onSelectPreset = onSelectPreset,
                onCustomHostChange = onCustomHostChange,
                onIntervalChange = onIntervalChange,
                onToggleRun = onToggleStabilityRun,
                onClearHistory = onClearStabilityHistory,
                onToggleBackgroundMonitoring = onToggleBackgroundMonitoring,
                onToggleMicrocutAlerts = onToggleMicrocutAlerts,
                onWriteReportToUri = onWriteReportToUri,
                onCreateShareReportUri = onCreateShareReportUri,
                modifier = Modifier.weight(1f),
            )
            ProbeSubTab.TRACEROUTE -> TraceroutePanel(
                state = tracerouteState,
                onTargetChange = onTracerouteTargetChange,
                onStart = onStartTraceroute,
                onCancel = onCancelTraceroute,
                modifier = Modifier.weight(1f),
            )
            ProbeSubTab.DNS -> DnsBenchmarkPanel(
                state = dnsState,
                onDomainChange = onDnsDomainChange,
                onRunBenchmark = onRunDnsBenchmark,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TraceroutePanel(
    state: TracerouteUiState,
    onTargetChange: (String) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("traceroute_panel"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.tracerouteTitle,
                    subtitle = strings.tracerouteSubtitle,
                    icon = Icons.Rounded.Route,
                )

                OutlinedTextField(
                    value = state.targetInput,
                    onValueChange = onTargetChange,
                    enabled = !state.isRunning,
                    singleLine = true,
                    label = { Text(strings.tracerouteTargetLabel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("traceroute_target_input"),
                )

                Spacer(modifier = Modifier.height(10.dp))
                if (state.isRunning) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("traceroute_cancel_button"),
                        border = BorderStroke(1.dp, telemetry.red),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, tint = telemetry.red)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.stopCta, color = telemetry.red)
                    }
                } else {
                    Button(
                        onClick = onStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("traceroute_start_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.startTracerouteCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = err.get(isEnglish), style = MaterialTheme.typography.bodySmall, color = telemetry.red)
                }

                state.lossDiagnosticSummary?.let { summary ->
                    Spacer(modifier = Modifier.height(10.dp))
                    val color = if (state.firstLossHopTtl != null) telemetry.amber else telemetry.emerald
                    CyberCard(
                        borderColor = color.copy(alpha = 0.55f),
                        containerColor = color.copy(alpha = 0.08f),
                    ) {
                        Text(
                            text = summary.get(isEnglish),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        items(state.hops, key = { it.ttl }) { hop ->
            val hopColor = when (hop.category) {
                HopCategory.GATEWAY -> telemetry.emerald
                HopCategory.ISP_TRANSIT -> telemetry.cyan
                HopCategory.DESTINATION -> telemetry.emerald
                HopCategory.TIMEOUT -> telemetry.red
            }
            CyberCard(
                modifier = Modifier.widthIn(max = 760.dp),
                borderColor = hopColor.copy(alpha = 0.4f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        StatusPill(label = "TTL ${hop.ttl}", color = hopColor)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = hop.ipAddress ?: "* * *",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            hop.hostname?.let { host ->
                                Text(
                                    text = host,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = hop.note.get(isEnglish),
                                style = MaterialTheme.typography.labelSmall,
                                color = hopColor,
                            )
                        }
                    }
                    Text(
                        text = hop.latencyMs?.let { String.format(Locale.US, "%.1f ms", it) }
                            ?: if (isEnglish) "LOSS" else "PÉRDIDA",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleSmall,
                        color = hopColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun DnsBenchmarkPanel(
    state: DnsBenchmarkUiState,
    onDomainChange: (String) -> Unit,
    onRunBenchmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dns_benchmark_panel"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.dnsBenchmarkTitle,
                    subtitle = strings.dnsBenchmarkSubtitle,
                    icon = Icons.Rounded.Dns,
                )

                OutlinedTextField(
                    value = state.testDomain,
                    onValueChange = onDomainChange,
                    enabled = !state.isRunning,
                    singleLine = true,
                    label = { Text(strings.dnsDomainLabel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dns_domain_input"),
                )

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRunBenchmark,
                    enabled = !state.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dns_run_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                ) {
                    if (state.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.runDnsBenchmarkCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = err.get(isEnglish), style = MaterialTheme.typography.bodySmall, color = telemetry.red)
                }

                state.recommendation?.let { rec ->
                    Spacer(modifier = Modifier.height(10.dp))
                    CyberCard(
                        borderColor = telemetry.emerald.copy(alpha = 0.45f),
                        containerColor = telemetry.emerald.copy(alpha = 0.07f),
                    ) {
                        Text(
                            text = rec.get(isEnglish),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        items(state.results, key = { it.dnsIp }) { item ->
            val accent = when {
                item.avgLatencyMs == null -> telemetry.red
                item.isFastest -> telemetry.emerald
                item.isCurrentWifiDns -> telemetry.cyan
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            CyberCard(
                modifier = Modifier.widthIn(max = 760.dp),
                borderColor = if (item.isFastest) telemetry.emerald.copy(alpha = 0.6f) else telemetry.cardBorder,
            ) {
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
                                text = item.providerName.get(isEnglish),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (item.isFastest) {
                                StatusPill(label = strings.fastestDnsBadge, color = telemetry.emerald)
                            }
                        }
                        Text(
                            text = "${item.dnsIp}:53 · ${item.successCount}/${item.totalTrials} OK",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = item.avgLatencyMs?.let { String.format(Locale.US, "%.1f ms", it) }
                                ?: if (isEnglish) "TIMEOUT" else "SIN RESP.",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            color = accent,
                        )
                        item.minLatencyMs?.let { min ->
                            Text(
                                text = if (isEnglish) "min ${String.format(Locale.US, "%.1f", min)} ms" else "mín ${String.format(Locale.US, "%.1f", min)} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
