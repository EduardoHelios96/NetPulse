package com.example

import com.example.data.ConnectionMitigationManager
import com.example.data.DnsBenchmarkRepository
import com.example.data.FirewallRepository
import com.example.data.LanScannerRepository
import com.example.data.NetworkAddressUtils
import com.example.data.PathMtuRepository
import com.example.data.ShieldSecurityRepository
import com.example.data.SpeedTestRepository
import com.example.data.StabilityReportFormatter
import com.example.data.TrafficUsageHistoryRepository
import com.example.data.WifiChannelAnalyzer
import com.example.data.WifiMonitorDataSource
import com.example.model.BufferbloatGrade
import com.example.model.CaptivePortalVerdict
import com.example.model.ChannelApSpectrumItem
import com.example.model.ChannelScanUiState
import com.example.model.DnsBenchmarkUiState
import com.example.model.DnsLeakVerdict
import com.example.model.DnsProviderResult
import com.example.model.FaultScope
import com.example.model.FirewallAppEntry
import com.example.model.FirewallAppFilter
import com.example.model.LocalizedText
import com.example.model.MitigationUiState
import com.example.model.NearbyWifiNetwork
import com.example.model.PathMtuCompatibility
import com.example.model.PeriodicDiagnosticAlert
import com.example.model.PortFinding
import com.example.model.PortRiskLevel
import com.example.model.TrafficHistoryRange
import com.example.model.ReportExportFormat
import com.example.model.SampleStatus
import com.example.model.SignalQuality
import com.example.model.StabilityExportSample
import com.example.model.StabilityUiState
import com.example.model.TracerouteUiState
import com.example.model.WifiSecurityType
import com.example.model.WifiTelemetryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiagnosticsTest {

    @Test
    fun buildDnsQueryPacket_encodesRfc1035HeaderAndDomainLabels() {
        val txId = 0x4A2B
        val packet = DnsBenchmarkRepository.buildDnsQueryPacket(txId, "cloudflare.com")

        // Transaction ID matches
        assertEquals(0x4A, packet[0].toInt() and 0xFF)
        assertEquals(0x2B, packet[1].toInt() and 0xFF)
        // Standard query with RD bit set (0x0100) and 1 question
        assertEquals(0x01, packet[2].toInt() and 0xFF)
        assertEquals(0x00, packet[3].toInt() and 0xFF)
        assertEquals(0x01, packet[5].toInt() and 0xFF)
        // First label length = 10 ("cloudflare")
        assertEquals(10, packet[12].toInt() and 0xFF)
        // Ends with QTYPE=A (1) and QCLASS=IN (1)
        assertEquals(0x01, packet[packet.size - 3].toInt() and 0xFF)
        assertEquals(0x01, packet[packet.size - 1].toInt() and 0xFF)
    }

    @Test
    fun compute24GhzCongestion_countsOverlappingAdjacentChannels() {
        val entries = listOf(
            Triple(1, -55, "HomeA"),
            Triple(2, -62, "NeighborB"),
            Triple(6, -70, "CafeC"),
        )
        val result = WifiChannelAnalyzer.compute24GhzCongestion(entries, currentChannel = 1)

        val ch1 = result.first { it.channel == 1 }
        val ch3 = result.first { it.channel == 3 }
        val ch11 = result.first { it.channel == 11 }

        assertTrue(ch1.isCurrentChannel)
        assertEquals(1, ch1.directApCount)
        assertEquals(2, ch1.overlappingScore) // ch1 + ch2 overlap within +-2 channels
        assertEquals(2, ch3.overlappingScore) // ch1 and ch2 overlap channel 3
        assertEquals(0, ch11.overlappingScore)
    }

    @Test
    fun compute24GhzCongestion_channel3SeesBothCh1AndCh2() {
        val entries = listOf(
            Triple(1, -55, "HomeA"),
            Triple(2, -62, "NeighborB"),
        )
        val result = WifiChannelAnalyzer.compute24GhzCongestion(entries, currentChannel = 1)
        assertEquals(2, result.first { it.channel == 3 }.overlappingScore)
    }

    @Test
    fun buildRecommendations_flagsCongestionSlowDnsAndIspFault() {
        val wifi = WifiTelemetryState(
            isConnected = true,
            bandLabel = "2.4 GHz",
            channelNumber = 1,
            securityType = WifiSecurityType.WEP,
        )
        val channels = ChannelScanUiState(
            currentChannelCongested = true,
            recommended24GhzChannel = 11,
        )
        val dns = DnsBenchmarkUiState(
            results = listOf(
                DnsProviderResult(
                    providerName = LocalizedText("Cloudflare", "Cloudflare"),
                    dnsIp = "1.1.1.1",
                    isCurrentWifiDns = false,
                    avgLatencyMs = 12.0,
                    minLatencyMs = 10.0,
                    successCount = 3,
                    totalTrials = 3,
                    isFastest = true,
                ),
                DnsProviderResult(
                    providerName = LocalizedText("DNS del ISP", "ISP DNS"),
                    dnsIp = "192.168.1.1",
                    isCurrentWifiDns = true,
                    avgLatencyMs = 54.0,
                    minLatencyMs = 48.0,
                    successCount = 3,
                    totalTrials = 3,
                    isFastest = false,
                ),
            ),
        )
        val stability = StabilityUiState(
            packetLossPercent = 4.0,
            periodicAlert = PeriodicDiagnosticAlert(
                detected = true,
                averageIntervalSec = 30.0,
                jitterIntervalSec = 0.8,
                eventCount = 5,
                faultScope = FaultScope.ISP_EXTERNAL,
                headline = LocalizedText("Caídas cada ~30s", "Drops every ~30s"),
                diagnosisDetail = LocalizedText("ISP externo", "External ISP"),
            ),
        )
        val traceroute = TracerouteUiState(firstLossHopTtl = 3)
        val mitigation = MitigationUiState(wifiLockActive = false)

        val recs = ConnectionMitigationManager.buildRecommendations(
            wifi = wifi,
            channels = channels,
            dns = dns,
            stability = stability,
            traceroute = traceroute,
            mitigation = mitigation,
            isEnglish = true,
        )

        val ids = recs.map { it.id }.toSet()
        assertTrue("channel_congestion" in ids)
        assertTrue("slow_dns" in ids)
        assertTrue("wifi_power_save" in ids)
        assertTrue("isp_first_hop" in ids)
        assertTrue("weak_wifi_sec" in ids)
    }

    @Test
    fun resolveEffectiveGateway_rejectsZeroGatewayAndFallsBackSafely() {
        assertFalse(NetworkAddressUtils.isValidUsableIpv4("0.0.0.0"))
        assertFalse(NetworkAddressUtils.isValidUsableIpv4("---.---.---.---"))
        assertTrue(NetworkAddressUtils.isValidUsableIpv4("10.0.2.2"))

        // Fallback 1: same-/24 DNS server when route gateway is 0.0.0.0
        val dnsFallback = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = listOf("0.0.0.0"),
            dnsServers = listOf("8.8.8.8", "192.168.10.254"),
            localIp = "192.168.10.42",
        )
        assertEquals("192.168.10.254", dnsFallback.gatewayIp)
        assertTrue(dnsFallback.isEstimated)
        assertTrue(dnsFallback.isValid)

        // Fallback 2: .1 host on /24 derived from localIp when DNS is off-subnet
        val subnetFallback = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = listOf("0.0.0.0"),
            dnsServers = listOf("8.8.8.8"),
            localIp = "10.0.2.16",
        )
        assertEquals("10.0.2.1", subnetFallback.gatewayIp)
        assertTrue(subnetFallback.isEstimated)
        assertTrue(subnetFallback.isValid)
        assertEquals("10.0.2.0/24", NetworkAddressUtils.deriveSubnetCidr("10.0.2.16"))

        // Fallback 3: invalid when both gateway and localIp are unavailable
        val invalidFallback = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = listOf("0.0.0.0"),
            dnsServers = listOf("8.8.8.8"),
            localIp = "---.---.---.---",
        )
        assertFalse(invalidFallback.isValid)
        assertEquals(NetworkAddressUtils.UNKNOWN_IP_PLACEHOLDER, invalidFallback.gatewayIp)

        // Direct valid route takes priority without estimation flag
        val direct = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = listOf("0.0.0.0", "192.168.1.1"),
            dnsServers = listOf("192.168.1.1"),
            localIp = "192.168.1.15",
        )
        assertEquals("192.168.1.1", direct.gatewayIp)
        assertFalse(direct.isEstimated)
        assertTrue(direct.isValid)
    }

    @Test
    fun bufferbloatGrade_mapsAddedLatencyThresholdsAccurately() {
        assertEquals(BufferbloatGrade.A_PLUS, BufferbloatGrade.fromAddedLatencyMs(0.0))
        assertEquals(BufferbloatGrade.A_PLUS, BufferbloatGrade.fromAddedLatencyMs(4.9))
        assertEquals(BufferbloatGrade.A, BufferbloatGrade.fromAddedLatencyMs(5.0))
        assertEquals(BufferbloatGrade.A, BufferbloatGrade.fromAddedLatencyMs(29.9))
        assertEquals(BufferbloatGrade.B, BufferbloatGrade.fromAddedLatencyMs(30.0))
        assertEquals(BufferbloatGrade.B, BufferbloatGrade.fromAddedLatencyMs(59.9))
        assertEquals(BufferbloatGrade.C, BufferbloatGrade.fromAddedLatencyMs(60.0))
        assertEquals(BufferbloatGrade.C, BufferbloatGrade.fromAddedLatencyMs(199.9))
        assertEquals(BufferbloatGrade.D, BufferbloatGrade.fromAddedLatencyMs(200.0))
        assertEquals(BufferbloatGrade.D, BufferbloatGrade.fromAddedLatencyMs(399.9))
        assertEquals(BufferbloatGrade.F, BufferbloatGrade.fromAddedLatencyMs(400.0))
        assertEquals(BufferbloatGrade.F, BufferbloatGrade.fromAddedLatencyMs(850.0))
    }

    @Test
    fun buildBufferbloatResult_computesAddedLatencyGradeAndQosAdvice() {
        val severe = SpeedTestRepository.buildBufferbloatResult(
            baselinePingMs = 15.0,
            downloadSamples = listOf(80.0, 100.0, 120.0), // avg 100 -> +85 ms (Grade C)
            uploadSamples = listOf(220.0, 260.0), // avg 240 -> +225 ms (Grade D)
            gatewayBaselineMs = 2.0,
            gatewayDownloadSamples = listOf(12.0, 16.0),
            gatewayUploadSamples = listOf(30.0, 40.0),
            isMeasuring = false,
        )

        assertEquals(BufferbloatGrade.D, severe.grade)
        assertEquals(85.0, severe.downloadAddedMs ?: -1.0, 0.01)
        assertEquals(120.0, severe.downloadPeakPingMs ?: -1.0, 0.01)
        assertEquals(225.0, severe.uploadAddedMs ?: -1.0, 0.01)
        assertEquals(260.0, severe.uploadPeakPingMs ?: -1.0, 0.01)
        assertTrue(severe.diagnosticMessage.es.contains("QoS", ignoreCase = true))
        assertTrue(severe.diagnosticMessage.en.contains("QoS", ignoreCase = true))

        val clean = SpeedTestRepository.buildBufferbloatResult(
            baselinePingMs = 14.0,
            downloadSamples = listOf(16.0, 17.0),
            uploadSamples = listOf(15.0, 16.0),
            isMeasuring = false,
        )
        assertEquals(BufferbloatGrade.A_PLUS, clean.grade)
        assertTrue(clean.diagnosticMessage.es.contains("Excelente"))
        assertTrue(clean.diagnosticMessage.en.contains("Excellent"))
    }

    @Test
    fun buildChannelStateFromItems_handlesEmptyAndCrowdedSpectrumGracefully() {
        val emptyState = WifiChannelAnalyzer.buildChannelStateFromItems(
            spectrumItems = emptyList(),
            currentChannel = 6,
        )
        assertTrue(emptyState.hasScannedOnce)
        assertEquals(0, emptyState.totalApsDetected)
        assertEquals(13, emptyState.channels24Ghz.size)
        assertNull(emptyState.errorMessage)
        assertNotNull(emptyState.recommendation24Ghz)
        assertNotNull(emptyState.recommendation5Ghz)
        assertTrue(emptyState.recommendation24Ghz?.es.orEmpty().contains("No se detectaron redes vecinas"))
        assertTrue(emptyState.recommendation5Ghz?.en.orEmpty().contains("No neighboring 5 GHz networks"))

        val crowded = WifiChannelAnalyzer.buildChannelStateFromItems(
            spectrumItems = listOf(
                ChannelApSpectrumItem("MyWifi", "aa:bb:cc:dd:ee:01", 3, 2422, "2.4 GHz", -48, 20, true),
                ChannelApSpectrumItem("Neighbor1", "aa:bb:cc:dd:ee:02", 1, 2412, "2.4 GHz", -60, 20, false),
                ChannelApSpectrumItem("Neighbor2", "aa:bb:cc:dd:ee:03", 4, 2427, "2.4 GHz", -65, 20, false),
                ChannelApSpectrumItem("Mesh5G", "aa:bb:cc:dd:ee:04", 36, 5180, "5 GHz", -52, 80, false),
                ChannelApSpectrumItem("Mesh5G_B", "aa:bb:cc:dd:ee:05", 36, 5180, "5 GHz", -68, 80, false),
            ),
            currentChannel = 3,
        )
        assertEquals(5, crowded.totalApsDetected)
        assertEquals(11, crowded.recommended24GhzChannel)
        assertEquals(40, crowded.recommended5GhzChannel)
        assertNotNull(crowded.recommendation24Ghz)
        assertTrue(crowded.recommendation24Ghz?.es.orEmpty().contains("Canal 3 solapado"))
        assertTrue(crowded.recommendation24Ghz?.en.orEmpty().contains("Channel 3 overlaps"))
    }

    @Test
    fun stabilityReportFormatter_generatesBilingualCsvAndTechnicalTxtSummary() {
        val samples = listOf(
            StabilityExportSample(
                sequence = 1,
                timestampMs = 1_734_510_000_000L,
                timestampIso = "2026-12-18 01:20:00.000",
                targetHost = "1.1.1.1",
                latencyMs = 18.4,
                jitterMs = 1.2,
                status = SampleStatus.OK,
                rssiDbm = -54,
                wifiChannel = 36,
            ),
            StabilityExportSample(
                sequence = 2,
                timestampMs = 1_734_510_001_000L,
                timestampIso = "2026-12-18 01:20:01.000",
                targetHost = "1.1.1.1",
                latencyMs = null,
                jitterMs = 1.2,
                status = SampleStatus.TIMEOUT,
                rssiDbm = -56,
                wifiChannel = 36,
                secondaryHost = "192.168.1.1",
                secondaryLatencyMs = 2.1,
                secondaryLost = false,
            ),
            StabilityExportSample(
                sequence = 3,
                timestampMs = 1_734_510_002_000L,
                timestampIso = "2026-12-18 01:20:02.000",
                targetHost = "1.1.1.1",
                latencyMs = 215.6,
                jitterMs = 45.0,
                status = SampleStatus.SPIKE,
                rssiDbm = -58,
                wifiChannel = 36,
            ),
        )

        val csvEs = StabilityReportFormatter.buildCsv(samples, isEnglish = false)
        assertTrue(csvEs.startsWith("Timestamp,Objetivo,Ping_ms,Jitter_ms,Estado,RSSI_dBm,Canal_WiFi"))
        assertTrue(csvEs.contains("2026-12-18 01:20:00.000,1.1.1.1,18.40,1.20,OK,-54,36"))
        assertTrue(csvEs.contains("2026-12-18 01:20:01.000,1.1.1.1,,1.20,TIMEOUT,-56,36"))
        assertTrue(csvEs.contains("2026-12-18 01:20:02.000,1.1.1.1,215.60,45.00,SPIKE,-58,36"))

        val csvEn = StabilityReportFormatter.buildCsv(samples, isEnglish = true)
        assertTrue(csvEn.startsWith("Timestamp,Target,Ping_ms,Jitter_ms,Status,RSSI_dBm,WiFi_Channel"))

        val wifi = WifiTelemetryState(
            isConnected = true,
            ssidDisplay = LocalizedText("MiFibra_5G", "MiFibra_5G"),
            bssid = "aa:bb:cc:dd:ee:ff",
            localIp = "192.168.1.44",
            subnetPrefixLength = 24,
            gatewayIp = "192.168.1.1",
            bandLabel = "5 GHz",
            channelNumber = 36,
            rssiDbm = -54,
        )
        val stability = StabilityUiState(
            startedAtMs = 1_734_510_000_000L,
            resolvedPrimaryHost = "1.1.1.1",
            resolvedSecondaryHost = "192.168.1.1",
            intervalMs = 750,
            sentCount = 3,
            lostCount = 1,
            packetLossPercent = 33.33,
            minLatencyMs = 18.4,
            avgLatencyMs = 117.0,
            maxLatencyMs = 215.6,
            jitterMs = 45.0,
        )

        val txtEs = StabilityReportFormatter.buildTxtSummary(
            state = stability,
            samples = samples,
            wifi = wifi,
            isEnglish = false,
            generatedAtMs = 1_734_510_005_000L,
            deviceLabel = "Pixel 9 (Android 15)",
        )
        assertTrue(txtEs.contains("MiFibra_5G"))
        assertTrue(txtEs.contains("192.168.1.1"))
        assertTrue(txtEs.contains("TIMEOUT"))
        assertTrue(txtEs.contains("SPIKE (215.6 ms)"))
        assertTrue(txtEs.contains("Router: OK"))

        val txtEn = StabilityReportFormatter.buildTxtSummary(
            state = stability,
            samples = samples,
            wifi = wifi,
            isEnglish = true,
            generatedAtMs = 1_734_510_005_000L,
            deviceLabel = "Pixel 9 (Android 15)",
        )
        assertTrue(txtEn.contains("TECHNICAL STABILITY & MICROCUT REPORT"))
        assertTrue(txtEn.contains("Total Lost"))

        assertTrue(StabilityReportFormatter.defaultFileName(ReportExportFormat.CSV).endsWith(".csv"))
        assertTrue(StabilityReportFormatter.defaultFileName(ReportExportFormat.TXT).endsWith(".txt"))
    }

    @Test
    fun lanBannerGrabbingAndRiskScoring_parsesBannersAndAssignsExactRiskTiers() {
        assertEquals(PortRiskLevel.CRITICAL, LanScannerRepository.riskForPort(23))
        assertEquals(PortRiskLevel.CRITICAL, LanScannerRepository.riskForPort(21))
        assertEquals(PortRiskLevel.CRITICAL, LanScannerRepository.riskForPort(445))
        assertEquals(PortRiskLevel.WARNING, LanScannerRepository.riskForPort(22))
        assertEquals(PortRiskLevel.WARNING, LanScannerRepository.riskForPort(80))
        assertEquals(PortRiskLevel.WARNING, LanScannerRepository.riskForPort(554))
        assertEquals(PortRiskLevel.WARNING, LanScannerRepository.riskForPort(8080))
        assertEquals(PortRiskLevel.INFO, LanScannerRepository.riskForPort(443))
        assertEquals(PortRiskLevel.INFO, LanScannerRepository.riskForPort(8443))
        assertEquals(PortRiskLevel.INFO, LanScannerRepository.riskForPort(53))

        val httpServer = LanScannerRepository.parseHttpBanner(
            listOf("HTTP/1.1 200 OK", "Server: nginx/1.24.0 (Ubuntu)", "Connection: close"),
        )
        assertEquals("nginx/1.24.0 (Ubuntu)", httpServer)

        val rtspServer = LanScannerRepository.parseRtspBanner(
            listOf("RTSP/1.0 200 OK", "CSeq: 1", "Server: Hikvision-Webs/2.0"),
        )
        assertEquals("Hikvision-Webs/2.0", rtspServer)

        // Strip Telnet IAC option sequences (0xFF 0xFD 0x18) before greeting text
        val rawTelnet = byteArrayOf(
            0xFF.toByte(),
            0xFD.toByte(),
            0x18,
            0xFF.toByte(),
            0xFB.toByte(),
            0x01,
        ) + "MikroTik RouterOS 7.12\r\nLogin:".toByteArray(Charsets.US_ASCII)
        assertEquals("MikroTik RouterOS 7.12", LanScannerRepository.cleanBannerBytes(rawTelnet, rawTelnet.size))

        val highest = LanScannerRepository.assessHighestRisk(
            listOf(
                PortFinding(443, "HTTPS", "nginx", PortRiskLevel.INFO, LocalizedText("", "")),
                PortFinding(22, "SSH", "OpenSSH_8.9p1", PortRiskLevel.WARNING, LocalizedText("", "")),
                PortFinding(23, "Telnet", "BusyBox", PortRiskLevel.CRITICAL, LocalizedText("", "")),
            ),
        )
        assertEquals(PortRiskLevel.CRITICAL, highest)
        assertEquals(PortRiskLevel.WARNING, LanScannerRepository.assessHighestRiskForPorts(listOf(443, 80)))
    }

    @Test
    fun shieldSecurityRepository_parsesTraceClassifiesDnsLeakAndExtractsX509Issuer() {
        val trace = ShieldSecurityRepository.parseCloudflareTrace(
            "fl=29f123\nh=1.1.1.1\nip=203.0.113.45\nts=1734510000\nloc=ES\ncolo=MAD\n",
        )
        assertEquals("203.0.113.45", trace.publicIp)
        assertEquals("MAD", trace.edgeColo)
        assertEquals("ES", trace.locationCode)

        assertEquals(
            DnsLeakVerdict.NO_LEAK_PRIVATE_DNS,
            ShieldSecurityRepository.classifyDnsLeak(
                declaredDns = listOf("192.168.1.1"),
                isPrivateDnsActive = true,
                privateDnsHost = "1dot1dot1dot1.cloudflare-dns.com",
                traceAvailable = true,
            ),
        )
        assertEquals(
            DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK,
            ShieldSecurityRepository.classifyDnsLeak(
                declaredDns = listOf("192.168.1.1"),
                isPrivateDnsActive = false,
                privateDnsHost = null,
                traceAvailable = true,
            ),
        )
        assertEquals(
            DnsLeakVerdict.ERROR,
            ShieldSecurityRepository.classifyDnsLeak(
                declaredDns = emptyList(),
                isPrivateDnsActive = false,
                privateDnsHost = null,
                traceAvailable = false,
            ),
        )

        assertEquals(
            "Google Trust Services",
            ShieldSecurityRepository.extractIssuerOrg("CN=WR2, O=Google Trust Services, C=US"),
        )
        assertEquals(
            "Let's Encrypt",
            ShieldSecurityRepository.extractIssuerOrg("C=US, O=Let's Encrypt, CN=R10"),
        )
        assertEquals(
            "https://1.1.1.1",
            ShieldSecurityRepository.normalizeHttpsUrl("http://1.1.1.1", "https://1.1.1.1"),
        )
        assertEquals(
            "https://example.org",
            ShieldSecurityRepository.normalizeHttpsUrl("example.org", "https://1.1.1.1"),
        )
    }

    @Test
    fun nearbyWifiRanking_sortsByRssiDescendingMarksStrongestAndParsesSecurity() {
        assertEquals(WifiSecurityType.WPA3, WifiMonitorDataSource.parseCapabilitiesSecurity("[WPA2-PSK-CCMP][WPA3-SAE-CCMP][ESS]"))
        assertEquals(WifiSecurityType.WPA2, WifiMonitorDataSource.parseCapabilitiesSecurity("[WPA2-PSK-CCMP][ESS]"))
        assertEquals(WifiSecurityType.WEP, WifiMonitorDataSource.parseCapabilitiesSecurity("[WEP][ESS]"))
        assertEquals(WifiSecurityType.OPEN, WifiMonitorDataSource.parseCapabilitiesSecurity("[ESS]"))

        val raw = listOf(
            NearbyWifiNetwork(
                ssidDisplay = LocalizedText("Guest_24", "Guest_24"),
                isHiddenSsid = false,
                bssid = "aa:bb:cc:dd:ee:01",
                rssiDbm = -74,
                signalQuality = SignalQuality.FAIR,
                bandLabel = "2.4 GHz",
                channel = 6,
                frequencyMhz = 2437,
                securityType = WifiSecurityType.WPA2,
                isConnected = false,
            ),
            NearbyWifiNetwork(
                ssidDisplay = LocalizedText("Home_5G", "Home_5G"),
                isHiddenSsid = false,
                bssid = "aa:bb:cc:dd:ee:02",
                rssiDbm = -46,
                signalQuality = SignalQuality.EXCELLENT,
                bandLabel = "5 GHz",
                channel = 36,
                frequencyMhz = 5180,
                securityType = WifiSecurityType.WPA3,
                isConnected = true,
            ),
            NearbyWifiNetwork(
                ssidDisplay = LocalizedText("Red oculta", "Hidden network"),
                isHiddenSsid = true,
                bssid = "aa:bb:cc:dd:ee:03",
                rssiDbm = -61,
                signalQuality = SignalQuality.GOOD,
                bandLabel = "5 GHz",
                channel = 149,
                frequencyMhz = 5745,
                securityType = WifiSecurityType.OPEN,
                isConnected = false,
            ),
        )

        val ranked = WifiChannelAnalyzer.rankNearbyNetworks(raw)
        assertEquals(listOf(-46, -61, -74), ranked.map { it.rssiDbm })
        assertTrue(ranked[0].isStrongest)
        assertTrue(ranked[0].isConnected)
        assertFalse(ranked[1].isStrongest)
        assertFalse(ranked[2].isStrongest)
    }

    @Test
    fun detectBandOrBssidTransition_logsBandJumpsAndRoamsWithTimestamp() {
        val jump = WifiMonitorDataSource.detectBandOrBssidTransition(
            timestampMs = 1_734_510_000_250L,
            timestampLabel = "01:58:14.250",
            previousBand = "2.4 GHz",
            newBand = "5 GHz",
            previousChannel = 6,
            newChannel = 36,
            previousBssid = "aa:bb:cc:11:22:33",
            newBssid = "aa:bb:cc:11:22:34",
            previousSsid = "MiFibra",
            newSsid = "MiFibra",
        )
        assertNotNull(jump)
        assertTrue(jump!!.isBandSwitch)
        assertTrue(jump.isBssidSwitch)
        assertEquals("01:58:14.250", jump.timestampLabel)
        assertTrue(jump.detail.es.contains("2.4 GHz"))
        assertTrue(jump.detail.en.contains("5 GHz"))

        val stable = WifiMonitorDataSource.detectBandOrBssidTransition(
            timestampMs = 1_734_510_001_000L,
            timestampLabel = "01:58:15.000",
            previousBand = "5 GHz",
            newBand = "5 GHz",
            previousChannel = 36,
            newChannel = 36,
            previousBssid = "aa:bb:cc:11:22:34",
            newBssid = "aa:bb:cc:11:22:34",
            previousSsid = "MiFibra",
            newSsid = "MiFibra",
        )
        assertNull(stable)
    }

    @Test
    fun pathMtuRepository_detectsUnsupportedDfFlagFragmentationAndClassifiesMtu() {
        assertEquals(1500, PathMtuRepository.computeMtuBytes(1472))
        assertEquals(1492, PathMtuRepository.computeMtuBytes(1464))

        assertTrue(PathMtuRepository.isUnsupportedDfFlagOutput("ping: invalid option -- M", 2))
        assertFalse(PathMtuRepository.isUnsupportedDfFlagOutput("64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=12.4 ms", 0))
        assertTrue(PathMtuRepository.isFragmentationFailureOutput("From 192.168.1.1 icmp_seq=1 Frag needed and DF set (mtu = 1492)"))

        val rec1500 = PathMtuRepository.classifyMtuRecommendation(1500, PathMtuCompatibility.SUPPORTED, "1.1.1.1")
        assertTrue(rec1500.es.contains("1500"))
        assertTrue(rec1500.en.contains("1500"))

        val rec1492 = PathMtuRepository.classifyMtuRecommendation(1492, PathMtuCompatibility.SUPPORTED, "1.1.1.1")
        assertTrue(rec1492.es.contains("PPPoE"))
        assertTrue(rec1492.en.contains("PPPoE"))

        val rec1420 = PathMtuRepository.classifyMtuRecommendation(1428, PathMtuCompatibility.SUPPORTED, "1.1.1.1")
        assertTrue(rec1420.es.contains("Fragmentación"))
        assertTrue(rec1420.en.contains("Fragmentation"))
    }

    @Test
    fun classifyCaptivePortal_identifiesClean204RedirectAndSystemProxy() {
        val clean = ShieldSecurityRepository.classifyCaptivePortal(
            proxyHostPort = null,
            httpCode = 204,
            locationHeader = null,
            errorDetail = null,
        )
        assertEquals(CaptivePortalVerdict.CLEAN_DIRECT, clean.verdict)

        val portal = ShieldSecurityRepository.classifyCaptivePortal(
            proxyHostPort = null,
            httpCode = 302,
            locationHeader = "https://wifi-login.hotel-portal.com/auth?ap=1",
            errorDetail = null,
        )
        assertEquals(CaptivePortalVerdict.CAPTIVE_PORTAL_DETECTED, portal.verdict)
        assertEquals("wifi-login.hotel-portal.com", portal.redirectDomain)

        val proxy = ShieldSecurityRepository.classifyCaptivePortal(
            proxyHostPort = "192.168.1.50:8888",
            httpCode = 204,
            locationHeader = null,
            errorDetail = null,
        )
        assertEquals(CaptivePortalVerdict.PROXY_ROUTED, proxy.verdict)
        assertEquals("192.168.1.50:8888", proxy.proxyHostPort)
    }

    @Test
    fun trafficUsageHistoryRepository_computesPercentagesAndTimeWindows() {
        val stats = TrafficUsageHistoryRepository.buildComparisonStats(
            hasUsagePermission = true,
            range = TrafficHistoryRange.LAST_7_DAYS,
            wifiRxBytes = 700L * 1024L * 1024L,
            wifiTxBytes = 100L * 1024L * 1024L,
            mobileRxBytes = 150L * 1024L * 1024L,
            mobileTxBytes = 50L * 1024L * 1024L,
        )
        assertEquals(800L * 1024L * 1024L, stats.wifiTotalBytes)
        assertEquals(200L * 1024L * 1024L, stats.mobileTotalBytes)
        assertEquals(80f, stats.wifiPercent, 0.01f)
        assertEquals(20f, stats.mobilePercent, 0.01f)

        val now = 1_734_510_000_000L
        val sevenDaysStart = TrafficUsageHistoryRepository.computeRangeStartMs(TrafficHistoryRange.LAST_7_DAYS, now)
        assertEquals(7L * 24L * 3600L * 1000L, now - sevenDaysStart)

        val todayStart = TrafficUsageHistoryRepository.computeRangeStartMs(TrafficHistoryRange.TODAY, now)
        assertTrue(todayStart <= now)
    }

    @Test
    fun firewallRepository_filtersAppsByQueryAndBlockState() {
        val sampleApps = listOf(
            FirewallAppEntry("com.android.chrome", "Chrome", isBlocked = false),
            FirewallAppEntry("com.instagram.android", "Instagram", isBlocked = true),
            FirewallAppEntry("com.whatsapp", "WhatsApp", isBlocked = false),
            FirewallAppEntry("com.zhiliaoapp.musically", "TikTok", isBlocked = true),
        )

        assertEquals(4, FirewallRepository.filterApps(sampleApps, "", FirewallAppFilter.ALL).size)
        assertEquals(
            listOf("com.instagram.android", "com.zhiliaoapp.musically"),
            FirewallRepository.filterApps(sampleApps, "", FirewallAppFilter.BLOCKED).map { it.packageName },
        )
        assertEquals(
            listOf("com.android.chrome", "com.whatsapp"),
            FirewallRepository.filterApps(sampleApps, "", FirewallAppFilter.ALLOWED).map { it.packageName },
        )
        assertEquals(
            listOf("com.instagram.android"),
            FirewallRepository.filterApps(sampleApps, "insta", FirewallAppFilter.BLOCKED).map { it.packageName },
        )
        assertEquals(
            listOf("com.zhiliaoapp.musically"),
            FirewallRepository.filterApps(sampleApps, "musically", FirewallAppFilter.ALL).map { it.packageName },
        )
    }
}
