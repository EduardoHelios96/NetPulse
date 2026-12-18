package com.example.data

import com.example.model.DnsProviderResult
import com.example.model.LocalizedText
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class DnsBenchmarkSummary(
    val results: List<DnsProviderResult>,
    val recommendation: LocalizedText,
)

class DnsBenchmarkRepository {

    suspend fun runBenchmark(
        domain: String,
        currentWifiDns: List<String>,
    ): DnsBenchmarkSummary = withContext(Dispatchers.IO) {
        val cleanDomain = domain.trim().ifBlank { "cloudflare.com" }
        val ipv4WifiDns = currentWifiDns.firstOrNull { NetworkAddressUtils.isValidUsableIpv4(it) }

        val targets = buildList {
            if (ipv4WifiDns != null) {
                add(Triple(LocalizedText("DNS Actual Wi-Fi", "Current Wi-Fi DNS"), ipv4WifiDns, true))
            }
            if (ipv4WifiDns != "1.1.1.1") add(Triple(LocalizedText("Cloudflare", "Cloudflare"), "1.1.1.1", false))
            if (ipv4WifiDns != "8.8.8.8") add(Triple(LocalizedText("Google DNS", "Google DNS"), "8.8.8.8", false))
            if (ipv4WifiDns != "9.9.9.9") add(Triple(LocalizedText("Quad9", "Quad9"), "9.9.9.9", false))
        }

        val rawResults = coroutineScope {
            targets.map { (name, ip, isCurrent) ->
                async(Dispatchers.IO) {
                    benchmarkSingleResolver(name, ip, isCurrent, cleanDomain, trials = 3)
                }
            }.awaitAll()
        }

        val fastestValid = rawResults
            .filter { it.avgLatencyMs != null }
            .minByOrNull { it.avgLatencyMs!! }

        val ranked = rawResults
            .map { result ->
                result.copy(isFastest = fastestValid != null && result.dnsIp == fastestValid.dnsIp)
            }
            .sortedWith(compareBy<DnsProviderResult> { it.avgLatencyMs ?: Double.MAX_VALUE })

        val recommendation = buildRecommendation(ranked, fastestValid)
        DnsBenchmarkSummary(results = ranked, recommendation = recommendation)
    }

    private fun benchmarkSingleResolver(
        name: LocalizedText,
        dnsIp: String,
        isCurrent: Boolean,
        domain: String,
        trials: Int,
    ): DnsProviderResult {
        val latencies = mutableListOf<Double>()
        repeat(trials) {
            queryUdpDnsLatencyMs(dnsIp, domain)?.let { latencies += it }
        }
        return DnsProviderResult(
            providerName = name,
            dnsIp = dnsIp,
            isCurrentWifiDns = isCurrent,
            avgLatencyMs = if (latencies.isNotEmpty()) latencies.average() else null,
            minLatencyMs = latencies.minOrNull(),
            successCount = latencies.size,
            totalTrials = trials,
        )
    }

    private fun queryUdpDnsLatencyMs(dnsIp: String, domain: String): Double? {
        return runCatching {
            val txId = Random.nextInt(1, 65535)
            val queryBytes = buildDnsQueryPacket(txId, domain)
            val serverAddr = InetAddress.getByName(dnsIp)

            DatagramSocket().use { socket ->
                socket.soTimeout = 1500
                val sendPacket = DatagramPacket(queryBytes, queryBytes.size, serverAddr, 53)
                val recvBuf = ByteArray(512)
                val recvPacket = DatagramPacket(recvBuf, recvBuf.size)

                val startNs = System.nanoTime()
                socket.send(sendPacket)
                socket.receive(recvPacket)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

                if (recvPacket.length >= 12) {
                    val respTxId = ((recvBuf[0].toInt() and 0xFF) shl 8) or (recvBuf[1].toInt() and 0xFF)
                    if (respTxId == txId) elapsedMs else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun buildRecommendation(
        ranked: List<DnsProviderResult>,
        fastest: DnsProviderResult?,
    ): LocalizedText {
        if (fastest?.avgLatencyMs == null) {
            return LocalizedText(
                es = "Ningún servidor DNS respondió al puerto UDP 53. Verifica la conectividad de red.",
                en = "No DNS resolver responded on UDP port 53. Check network connectivity.",
            )
        }
        val current = ranked.firstOrNull { it.isCurrentWifiDns }
        if (current?.avgLatencyMs == null) {
            val fastMs = String.format(Locale.US, "%.1f", fastest.avgLatencyMs)
            return LocalizedText(
                es = "${fastest.providerName.es} (${fastest.dnsIp}) respondió en $fastMs ms.",
                en = "${fastest.providerName.en} (${fastest.dnsIp}) responded in $fastMs ms.",
            )
        }
        val curMs = String.format(Locale.US, "%.1f", current.avgLatencyMs)
        val fastMs = String.format(Locale.US, "%.1f", fastest.avgLatencyMs)
        if (current.dnsIp == fastest.dnsIp) {
            return LocalizedText(
                es = "Tu DNS actual (${current.dnsIp}) ya es el más rápido ($curMs ms).",
                en = "Your current DNS (${current.dnsIp}) is already the fastest ($curMs ms).",
            )
        }
        val diff = current.avgLatencyMs - fastest.avgLatencyMs
        val diffMs = String.format(Locale.US, "%.1f", diff)
        return if (diff >= 5.0) {
            LocalizedText(
                es = "${fastest.providerName.es} (${fastest.dnsIp}) es $diffMs ms más rápido que tu DNS Wi-Fi actual ($curMs ms). Considera configurarlo como DNS Privado o en el router.",
                en = "${fastest.providerName.en} (${fastest.dnsIp}) is $diffMs ms faster than your current Wi-Fi DNS ($curMs ms). Consider setting it in Private DNS or your router.",
            )
        } else {
            LocalizedText(
                es = "Tu DNS actual ($curMs ms) tiene un rendimiento equivalente al mejor (${fastest.providerName.es}: $fastMs ms).",
                en = "Your current DNS ($curMs ms) matches the fastest resolver (${fastest.providerName.en}: $fastMs ms).",
            )
        }
    }

    companion object {
        fun buildDnsQueryPacket(transactionId: Int, domain: String): ByteArray {
            val out = ByteArrayOutputStream()
            out.write((transactionId shr 8) and 0xFF)
            out.write(transactionId and 0xFF)
            out.write(0x01)
            out.write(0x00)
            out.write(0x00)
            out.write(0x01)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)

            val labels = domain.trim('.').split('.').filter { it.isNotEmpty() }
            for (label in labels) {
                val bytes = label.toByteArray(Charsets.US_ASCII)
                out.write(bytes.size.coerceAtMost(63))
                out.write(bytes, 0, bytes.size.coerceAtMost(63))
            }
            out.write(0x00)
            out.write(0x00)
            out.write(0x01)
            out.write(0x00)
            out.write(0x01)
            return out.toByteArray()
        }
    }
}
