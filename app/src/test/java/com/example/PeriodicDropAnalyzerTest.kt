package com.example

import com.example.data.PeriodicDropAnalyzer
import com.example.data.WifiMonitorDataSource
import com.example.model.AnomalyType
import com.example.model.FaultScope
import com.example.model.SignalQuality
import com.example.model.StabilityAnomalyEvent
import com.example.model.StabilityTargetPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodicDropAnalyzerTest {

    @Test
    fun detectsPeriodic30SecondDropsInDualModeAsWifiFaultWhenGatewayAlsoDrops() {
        val base = 1_700_000_000_000L
        val events = listOf(
            StabilityAnomalyEvent(base, "10:00:00.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = true),
            StabilityAnomalyEvent(base + 750L, "10:00:00.750", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = true),
            StabilityAnomalyEvent(base + 30_000L, "10:00:30.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = true),
            StabilityAnomalyEvent(base + 60_500L, "10:01:00.500", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = true),
            StabilityAnomalyEvent(base + 90_100L, "10:01:30.100", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = true),
        )

        val alert = PeriodicDropAnalyzer.analyze(
            events = events,
            preset = StabilityTargetPreset.DUAL,
            primaryHost = "1.1.1.1",
            secondaryHost = "192.168.1.1",
        )

        assertNotNull(alert)
        assertTrue(alert!!.detected)
        assertEquals(FaultScope.WIFI_LOCAL, alert.faultScope)
        assertEquals(30.0, alert.averageIntervalSec, 1.0)
    }

    @Test
    fun detectsPeriodic30SecondDropsInDualModeAsIspFaultWhenGatewayRemainsStable() {
        val base = 1_700_000_000_000L
        val events = listOf(
            StabilityAnomalyEvent(base, "10:00:00.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = false),
            StabilityAnomalyEvent(base + 29_800L, "10:00:29.800", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = false),
            StabilityAnomalyEvent(base + 60_100L, "10:01:00.100", "1.1.1.1", AnomalyType.PACKET_LOSS, null, secondaryLost = false),
        )

        val alert = PeriodicDropAnalyzer.analyze(
            events = events,
            preset = StabilityTargetPreset.DUAL,
            primaryHost = "1.1.1.1",
            secondaryHost = "192.168.1.1",
        )

        assertNotNull(alert)
        assertEquals(FaultScope.ISP_EXTERNAL, alert!!.faultScope)
    }

    @Test
    fun ignoresRandomNonPeriodicGlitches() {
        val base = 1_700_000_000_000L
        val events = listOf(
            StabilityAnomalyEvent(base, "10:00:00.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null),
            StabilityAnomalyEvent(base + 10_000L, "10:00:10.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null),
            StabilityAnomalyEvent(base + 65_000L, "10:01:05.000", "1.1.1.1", AnomalyType.PACKET_LOSS, null),
        )

        val alert = PeriodicDropAnalyzer.analyze(
            events = events,
            preset = StabilityTargetPreset.CLOUDFLARE,
            primaryHost = "1.1.1.1",
            secondaryHost = null,
        )

        assertNull(alert)
    }

    @Test
    fun frequencyAndRssiHelpersMapAccurately() {
        assertEquals("2.4 GHz", WifiMonitorDataSource.frequencyToBandLabel(2437))
        assertEquals(6, WifiMonitorDataSource.frequencyToChannel(2437))
        assertEquals("5 GHz", WifiMonitorDataSource.frequencyToBandLabel(5180))
        assertEquals(36, WifiMonitorDataSource.frequencyToChannel(5180))
        assertEquals(SignalQuality.EXCELLENT, WifiMonitorDataSource.classifyRssi(-48))
        assertEquals(SignalQuality.CRITICAL, WifiMonitorDataSource.classifyRssi(-88))
    }
}
