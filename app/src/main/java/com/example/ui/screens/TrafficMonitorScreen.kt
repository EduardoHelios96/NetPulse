package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.HistoricalTrafficUiState
import com.example.model.TrafficHistoryRange
import com.example.model.TrafficUiState
import com.example.ui.components.CyberCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatTile
import com.example.ui.components.TrafficRealtimeChart
import com.example.ui.components.TransparentScopeNotice
import com.example.ui.components.formatBytesPerSec
import com.example.ui.components.formatTotalBytes
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale

@Composable
fun TrafficMonitorScreen(
    state: TrafficUiState,
    historicalState: HistoricalTrafficUiState,
    onResetSession: () -> Unit,
    onSelectHistoryRange: (TrafficHistoryRange) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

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
                    title = strings.trafficPrivacyTitle,
                    body = strings.trafficPrivacyBody,
                )
            }
        }

        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.trafficMonitorTitle,
                    subtitle = strings.trafficMonitorSubtitle,
                    icon = Icons.Rounded.DataUsage,
                    trailing = {
                        OutlinedButton(
                            onClick = onResetSession,
                            modifier = Modifier.testTag("traffic_reset_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.resetCta,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.resetCta)
                        }
                    },
                )

                if (!state.isSupported) {
                    Text(
                        text = if (isEnglish) {
                            "TrafficStats is not supported on this device/kernel."
                        } else {
                            "TrafficStats no está soportado en este dispositivo/kernel."
                        },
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
                                    contentDescription = if (isEnglish) "Download Rx" else "Descarga Rx",
                                    tint = telemetry.cyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isEnglish) "DOWNLOAD (Rx)" else "DESCARGA (Rx)",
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
                                    contentDescription = if (isEnglish) "Upload Tx" else "Subida Tx",
                                    tint = telemetry.emerald,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isEnglish) "UPLOAD (Tx)" else "SUBIDA (Tx)",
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
                    text = strings.sessionSummaryTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatTile(
                        label = if (isEnglish) "PEAK Rx" else "PICO Rx",
                        value = formatBytesPerSec(state.peakRxBytesPerSec),
                        accentColor = telemetry.cyan,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = if (isEnglish) "PEAK Tx" else "PICO Tx",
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
                        label = if (isEnglish) "SESSION Rx TOTAL" else "TOTAL Rx SESIÓN",
                        value = formatTotalBytes(state.sessionTotalRxBytes),
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatTile(
                        label = if (isEnglish) "SESSION Tx TOTAL" else "TOTAL Tx SESIÓN",
                        value = formatTotalBytes(state.sessionTotalTxBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Comparative Historical Usage (Wi-Fi vs Mobile Data) via NetworkStatsManager
        item {
            ComparativeTrafficHistoryCard(
                historicalState = historicalState,
                onSelectRange = onSelectHistoryRange,
                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                modifier = Modifier.widthIn(max = 760.dp),
            )
        }
    }
}

@Composable
private fun ComparativeTrafficHistoryCard(
    historicalState: HistoricalTrafficUiState,
    onSelectRange: (TrafficHistoryRange) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    CyberCard(modifier = modifier.testTag("historical_traffic_card")) {
        SectionHeader(
            title = strings.historicalTrafficTitle,
            subtitle = strings.historicalTrafficSubtitle,
            icon = Icons.Rounded.BarChart,
        )

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            TrafficHistoryRange.entries.forEachIndexed { idx, range ->
                SegmentedButton(
                    selected = historicalState.selectedRange == range,
                    onClick = { onSelectRange(range) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = idx,
                        count = TrafficHistoryRange.entries.size,
                    ),
                    modifier = Modifier.testTag("history_range_${range.name.lowercase()}"),
                ) {
                    Text(range.localized(isEnglish), maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!historicalState.hasUsagePermission) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = telemetry.amber.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, telemetry.amber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = strings.usagePermissionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = telemetry.amber,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.usagePermissionBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenUsageAccessSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("grant_usage_access_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = telemetry.amber),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.grantUsageAccessCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        } else if (historicalState.isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = telemetry.cyan,
                )
            }
        } else {
            historicalState.errorMessage?.let { err ->
                Text(
                    text = err.get(isEnglish),
                    style = MaterialTheme.typography.bodySmall,
                    color = telemetry.red,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            val combinedBytes = historicalState.wifiTotalBytes + historicalState.mobileTotalBytes

            if (combinedBytes == 0L) {
                Text(
                    text = strings.noHistoricalTrafficNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                // Comparative horizontal stacked bar
                val wifiWeight = (historicalState.wifiPercent / 100f).coerceIn(0f, 1f)
                val mobileWeight = (historicalState.mobilePercent / 100f).coerceIn(0f, 1f)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    if (wifiWeight > 0.005f) {
                        Box(
                            modifier = Modifier
                                .weight(wifiWeight)
                                .fillMaxHeight()
                                .background(telemetry.cyan),
                        )
                    }
                    if (mobileWeight > 0.005f) {
                        Box(
                            modifier = Modifier
                                .weight(mobileWeight)
                                .fillMaxHeight()
                                .background(telemetry.amber),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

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
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = telemetry.cyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${strings.wifiUsageLabel} (${String.format(Locale.US, "%.1f%%", historicalState.wifiPercent)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = telemetry.cyan,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatTotalBytes(historicalState.wifiTotalBytes),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Rx ${formatTotalBytes(historicalState.wifiRxBytes)} · Tx ${formatTotalBytes(historicalState.wifiTxBytes)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                CyberCard(
                    modifier = Modifier.weight(1f),
                    borderColor = telemetry.amber.copy(alpha = 0.45f),
                    containerColor = telemetry.amber.copy(alpha = 0.06f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SignalCellularAlt,
                            contentDescription = null,
                            tint = telemetry.amber,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${strings.mobileUsageLabel} (${String.format(Locale.US, "%.1f%%", historicalState.mobilePercent)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = telemetry.amber,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatTotalBytes(historicalState.mobileTotalBytes),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Rx ${formatTotalBytes(historicalState.mobileRxBytes)} · Tx ${formatTotalBytes(historicalState.mobileTxBytes)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${strings.totalUsageCombinedLabel}: ${formatTotalBytes(combinedBytes)}",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

