package com.example.data

import android.os.Build
import com.example.model.LanDevice
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class LanScanProgress(
    val subnetCidr: String,
    val scannedCount: Int,
    val totalCount: Int,
    val devices: List<LanDevice>,
    val completed: Boolean,
    val durationMs: Long? = null,
    val error: String? = null,
)

class LanScannerRepository {

    private val commonPorts = listOf(80, 443, 22, 445, 53, 8080)

    fun scanSubnet(
        localIpHint: String,
        gatewayIpHint: String,
    ): Flow<LanScanProgress> = flow {
        val startTime = System.currentTimeMillis()
        val resolvedLocalIp = resolveIpv4Address(localIpHint)
        if (resolvedLocalIp == null) {
            emit(
                LanScanProgress(
                    subnetCidr = "---.---.---.0/24",
                    scannedCount = 0,
                    totalCount = 254,
                    devices = emptyList(),
                    completed = true,
                    error = "No se encontró una interfaz IPv4 local activa. Verifica tu conexión Wi-Fi.",
                ),
            )
            return@flow
        }

        val prefix = resolvedLocalIp.substringBeforeLast('.')
        val subnetCidr = "$prefix.0/24"
        val validGateway = gatewayIpHint.takeIf { it.startsWith("$prefix.") }

        val discoveredMap = ConcurrentHashMap<String, LanDevice>()
        val ssdpHints = ConcurrentHashMap<String, String>()

        // Immediately register local device
        discoveredMap[resolvedLocalIp] = LanDevice(
            ipAddress = resolvedLocalIp,
            hostname = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            responseTimeMs = 0L,
            openPorts = emptyList(),
            isGateway = resolvedLocalIp == validGateway,
            isLocalDevice = true,
            discoveryMethod = "Interfaz local",
        )

        emit(
            LanScanProgress(
                subnetCidr = subnetCidr,
                scannedCount = 0,
                totalCount = 254,
                devices = sortDevices(discoveredMap.values.toList()),
                completed = false,
            ),
        )

        // Probe UDP SSDP / mDNS passively for extra device hints without touching /proc/net/arp
        val ssdpJob = coroutineScope {
            val discoveryAsync = async(Dispatchers.IO) {
                collectSsdpHints(ssdpHints)
            }
            val semaphore = Semaphore(48)
            val scannedCounter = AtomicInteger(0)
            val hostRange = (1..254).toList()

            // Process in batches so UI receives smooth real-time updates
            for (chunk in hostRange.chunked(24)) {
                val jobs = chunk.map { lastOctet ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val targetIp = "$prefix.$lastOctet"
                            if (targetIp != resolvedLocalIp) {
                                probeHost(
                                    ip = targetIp,
                                    isGateway = targetIp == validGateway,
                                    ssdpHints = ssdpHints,
                                )?.let { device ->
                                    discoveredMap[targetIp] = device
                                }
                            }
                            scannedCounter.incrementAndGet()
                        }
                    }
                }
                jobs.awaitAll()
                emit(
                    LanScanProgress(
                        subnetCidr = subnetCidr,
                        scannedCount = scannedCounter.get(),
                        totalCount = 254,
                        devices = sortDevices(discoveredMap.values.toList()),
                        completed = false,
                    ),
                )
            }
            discoveryAsync.await()
        }

        // Enrich any device with SSDP hints gathered during scan
        ssdpHints.forEach { (ip, hint) ->
            discoveredMap[ip]?.let { existing ->
                if (existing.hostname.isNullOrBlank()) {
                    discoveredMap[ip] = existing.copy(hostname = hint)
                }
            }
        }

        val elapsed = System.currentTimeMillis() - startTime
        emit(
            LanScanProgress(
                subnetCidr = subnetCidr,
                scannedCount = 254,
                totalCount = 254,
                devices = sortDevices(discoveredMap.values.toList()),
                completed = true,
                durationMs = elapsed,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun probeHost(
        ip: String,
        isGateway: Boolean,
        ssdpHints: Map<String, String>,
    ): LanDevice? {
        val address = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return null
        val startNs = System.nanoTime()

        val reachableByIcmp = runCatching { address.isReachable(280) }.getOrDefault(false)
        var bestRttMs = if (reachableByIcmp) {
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } else {
            Long.MAX_VALUE
        }

        val openPorts = mutableListOf<Int>()
        var rstResponded = false

        for (port in commonPorts) {
            val portStart = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), 180)
                    openPorts += port
                    val rtt = ((System.nanoTime() - portStart) / 1_000_000L).coerceAtLeast(1L)
                    if (rtt < bestRttMs) bestRttMs = rtt
                }
            } catch (_: ConnectException) {
                // Fast TCP RST indicates an active IP stack on the LAN
                val rtt = ((System.nanoTime() - portStart) / 1_000_000L).coerceAtLeast(1L)
                if (rtt < 160L) {
                    rstResponded = true
                    if (rtt < bestRttMs) bestRttMs = rtt
                }
            } catch (_: Exception) {
                // Timeout or unreachable
            }
        }

        val hasSsdp = ssdpHints.containsKey(ip)
        val isAlive = reachableByIcmp || openPorts.isNotEmpty() || rstResponded || hasSsdp || isGateway
        if (!isAlive) return null

        val resolvedName = runCatching {
            val canonical = address.canonicalHostName
            if (canonical != ip && canonical.isNotBlank()) canonical else null
        }.getOrNull() ?: ssdpHints[ip]

        val methods = buildList {
            if (reachableByIcmp) add("ICMP")
            if (openPorts.isNotEmpty()) add("TCP ${openPorts.joinToString(",")}")
            else if (rstResponded) add("TCP RST")
            if (hasSsdp) add("SSDP")
            if (isEmpty() && isGateway) add("Gateway")
        }.joinToString(" · ")

        return LanDevice(
            ipAddress = ip,
            hostname = resolvedName,
            responseTimeMs = if (bestRttMs == Long.MAX_VALUE) 1L else bestRttMs,
            openPorts = openPorts,
            isGateway = isGateway,
            isLocalDevice = false,
            discoveryMethod = methods,
        )
    }

    private fun collectSsdpHints(hints: ConcurrentHashMap<String, String>) {
        runCatching {
            val searchMsg = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 1\r\n" +
                    "ST: ssdp:all\r\n\r\n"
                ).toByteArray()

            DatagramSocket().use { socket ->
                socket.soTimeout = 1000
                val group = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(searchMsg, searchMsg.size, group, 1900))
                val buf = ByteArray(1024)
                val deadline = System.currentTimeMillis() + 1100L
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val sourceIp = packet.address.hostAddress ?: continue
                        val payload = String(packet.data, 0, packet.length)
                        val serverLine = payload.lineSequence()
                            .firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }
                            ?.substringAfter(':')
                            ?.trim()
                        if (!serverLine.isNullOrBlank()) {
                            hints.putIfAbsent(sourceIp, serverLine.take(40))
                        } else {
                            hints.putIfAbsent(sourceIp, "Dispositivo UPnP/SSDP")
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }
    }

    private fun resolveIpv4Address(hint: String): String? {
        if (hint.count { it == '.' } == 3 && !hint.contains('-')) {
            return hint
        }
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }

    private fun sortDevices(devices: List<LanDevice>): List<LanDevice> {
        return devices.sortedWith(
            compareByDescending<LanDevice> { it.isGateway }
                .thenByDescending { it.isLocalDevice }
                .thenBy { it.ipAddress.substringAfterLast('.').toIntOrNull() ?: 999 },
        )
    }
}
