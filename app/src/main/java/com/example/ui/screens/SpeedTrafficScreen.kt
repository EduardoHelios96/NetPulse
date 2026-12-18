package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalAppStrings
import com.example.model.HistoricalTrafficUiState
import com.example.model.SpeedTestUiState
import com.example.model.TrafficHistoryRange
import com.example.model.TrafficUiState

private enum class SpeedTrafficSubTab {
    SPEED,
    TRAFFIC,
}

@Composable
fun SpeedTrafficScreen(
    speedState: SpeedTestUiState,
    trafficState: TrafficUiState,
    historicalTrafficState: HistoricalTrafficUiState,
    onStartSpeedTest: () -> Unit,
    onCancelSpeedTest: () -> Unit,
    onUpdateEndpoints: (String, String) -> Unit,
    onResetEndpoints: () -> Unit,
    onResetTrafficSession: () -> Unit,
    onSelectHistoryRange: (TrafficHistoryRange) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var activeSubTab by rememberSaveable { mutableStateOf(SpeedTrafficSubTab.SPEED) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("speed_traffic_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SpeedTrafficSubTab.entries.forEachIndexed { idx, tab ->
                val label = when (tab) {
                    SpeedTrafficSubTab.SPEED -> strings.subTabSpeed
                    SpeedTrafficSubTab.TRAFFIC -> strings.subTabTraffic
                }
                SegmentedButton(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = idx,
                        count = SpeedTrafficSubTab.entries.size,
                    ),
                    modifier = Modifier.testTag("speed_subtab_${tab.name.lowercase()}"),
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        when (activeSubTab) {
            SpeedTrafficSubTab.SPEED -> SpeedTestScreen(
                state = speedState,
                onStartTest = onStartSpeedTest,
                onCancelTest = onCancelSpeedTest,
                onUpdateEndpoints = onUpdateEndpoints,
                onResetEndpoints = onResetEndpoints,
                modifier = Modifier.weight(1f),
            )
            SpeedTrafficSubTab.TRAFFIC -> TrafficMonitorScreen(
                state = trafficState,
                historicalState = historicalTrafficState,
                onResetSession = onResetTrafficSession,
                onSelectHistoryRange = onSelectHistoryRange,
                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
