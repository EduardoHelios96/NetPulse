package com.example.data

import android.os.Build
import com.example.model.LanDevice
import com.example.model.LocalizedText
import com.example.model.PortFinding
import com.example.model.PortRiskLevel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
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
    val error: LocalizedText? = null,
)

data class PortScanProgress(
    val scannedPorts: Int,
    val totalPorts: Int,
    val findings: List<PortFinding>,
    val completed: Boolean,
    val highestRisk: PortRiskLevel? = null,
)

class LanScannerRepository {

    private val quickDiscoveryPorts = listOf(80, 443, 22, 445, 53, 8080)
    private val deepAuditPorts = listOf(21, 22, 23, 53, 80, 443, 445, 554, 8080, 8443)

    fun scanSubnet(
        localIpHint: String,
        gatewayIpHint: String,
        dnsServers: List<String> = emptyList(),
    ): Flow<LanScanProgress> = flow {
        val startTime = System.currentTimeMillis()
        val resolvedLocalIp = resolveIpv4Address(localIpHint)
        if (resolvedLocalIp == null) {
            emit(
                LanScanProgress(
                    subnetCidr = NetworkAddressUtils.UNKNOWN_SUBNET_PLACEHOLDER,
                    scannedCount = 0,
                    totalCount = 254,
                    devices = emptyList(),
                    completed = true,
                    error = LocalizedText(
                        es = "No se encontró una interfaz IPv4 local activa. Verifica tu conexión Wi-Fi.",
                        en = "No active local IPv4 interface found. Check your Wi-Fi connection.",
                    ),
                ),
            )
            return@flow
        }

        val prefix = resolvedLocalIp.substringBeforeLast('.')
        val subnetCidr = NetworkAddressUtils.deriveSubnetCidr(resolvedLocalIp)
        val gatewayResolution = NetworkAddressUtils.resolveEffectiveGateway(
            routeGateways = listOf(gatewayIpHint),
            dnsServers = dnsServers,
            localIp = resolvedLocalIp,
        )
        val validGateway = gatewayResolution.gatewayIp.takeIf {
            NetworkAddressUtils.isValidUsableIpv4(it) && it.startsWith("$prefix.")
        }

        val discoveredMap = ConcurrentHashMap<String, LanDevice>()
        val ssdpHints = ConcurrentHashMap<String, String>()

        discoveredMap[resolvedLocalIp] = LanDevice(
            ipAddress = resolvedLocalIp,
            hostname = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            responseTimeMs = 0L,
            openPorts = emptyList(),
            isGateway = resolvedLocalIp == validGateway,
            isLocalDevice = true,
            discoveryMethod = LocalizedText("Interfaz local", "Local interface"),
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

        coroutineScope {
            val discoveryAsync = async(Dispatchers.IO) {
                collectSsdpHints(ssdpHints)
            }
            val semaphore = Semaphore(48)
            val scannedCounter = AtomicInteger(0)
            val hostRange = (1..254).toList()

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

    fun scanDevicePorts(targetIp: String): Flow<PortScanProgress> = flow {
        val findings = mutableListOf<PortFinding>()
        val completedCount = AtomicInteger(0)

        emit(
            PortScanProgress(
                scannedPorts = 0,
                totalPorts = deepAuditPorts.size,
                findings = emptyList(),
                completed = false,
            ),
        )

        val results = coroutineScope {
            deepAuditPorts.map { port ->
                async(Dispatchers.IO) {
                    val finding = probePortAndFingerprint(targetIp, port)
                    completedCount.incrementAndGet()
                    finding
                }
            }.awaitAll()
        }

        findings.addAll(results.filterNotNull().sortedBy { it.port })
        val highestRisk = assessHighestRisk(findings)
        emit(
            PortScanProgress(
                scannedPorts = deepAuditPorts.size,
                totalPorts = deepAuditPorts.size,
                findings = findings,
                completed = true,
                highestRisk = highestRisk,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun probePortAndFingerprint(ip: String, port: Int): PortFinding? {
        return runCatching {
            val address = InetAddress.getByName(ip)
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), 650)
                socket.soTimeout = 1500
                val banner = grabBanner(socket, ip, port)
                buildPortFinding(port, banner)
            }
        }.getOrNull()
    }

    private fun grabBanner(socket: Socket, ip: String, port: Int): String? {
        return runCatching {
            when (port) {
                80, 8080 -> {
                    val out = socket.getOutputStream()
                    out.write("HEAD / HTTP/1.0\r\nHost: $ip\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
                    val lines = buildList {
                        repeat(12) {
                            val line = reader.readLine() ?: return@repeat
                            if (line.isBlank()) return@repeat
                            add(line)
                        }
                    }
                    parseHttpBanner(lines)
                }
                554 -> {
                    val out = socket.getOutputStream()
                    out.write("OPTIONS * RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
                    val lines = buildList {
                        repeat(8) {
                            val line = reader.readLine() ?: return@repeat
                            if (line.isBlank()) return@repeat
                            add(line)
                        }
                    }
                    parseRtspBanner(lines)
                }
                21, 22, 23 -> {
                    val buf = ByteArray(256)
                    val read = socket.getInputStream().read(buf)
                    if (read > 0) cleanBannerBytes(buf, read) else null
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun buildPortFinding(port: Int, banner: String?): PortFinding {
        return when (port) {
            23 -> PortFinding(
                port = 23,
                serviceName = "Telnet",
                banner = banner,
                riskLevel = PortRiskLevel.CRITICAL,
                securityAdvice = LocalizedText(
                    es = "Telnet transmite credenciales y comandos en texto plano. Desactívalo y usa SSH (22).",
                    en = "Telnet sends credentials and commands in plaintext. Disable it and switch to SSH (22).",
                ),
            )
            21 -> PortFinding(
                port = 21,
                serviceName = "FTP",
                banner = banner,
                riskLevel = PortRiskLevel.CRITICAL,
                securityAdvice = LocalizedText(
                    es = "FTP carece de cifrado nativo. Migra a SFTP/FTPS o restringe el acceso en tu LAN.",
                    en = "FTP lacks native encryption. Migrate to SFTP/FTPS or restrict local LAN access.",
                ),
            )
            445 -> PortFinding(
                port = 445,
                serviceName = "SMB / File Sharing",
                banner = banner,
                riskLevel = PortRiskLevel.CRITICAL,
                securityAdvice = LocalizedText(
                    es = "Compartición SMB expuesta: desactiva SMBv1, aplica parches y exige autenticación robusta.",
                    en = "Exposed SMB file sharing: disable SMBv1, stay patched, and enforce strong credentials.",
                ),
            )
            554 -> PortFinding(
                port = 554,
                serviceName = "RTSP (Camera / Media)",
                banner = banner,
                riskLevel = PortRiskLevel.WARNING,
                securityAdvice = LocalizedText(
                    es = "Stream RTSP activo. Verifica que no permita visualización anónima y cambia claves por defecto.",
                    en = "Active RTSP media stream. Ensure authentication is enforced and default passwords changed.",
                ),
            )
            80 -> PortFinding(
                port = 80,
                serviceName = "HTTP",
                banner = banner,
                riskLevel = PortRiskLevel.WARNING,
                securityAdvice = LocalizedText(
                    es = "Interfaz web sin cifrado TLS; evita iniciar sesión desde redes no confiables y prefiere HTTPS.",
                    en = "Unencrypted HTTP web UI; avoid admin logins on untrusted networks and prefer HTTPS.",
                ),
            )
            8080 -> PortFinding(
                port = 8080,
                serviceName = "HTTP-Alt / Proxy",
                banner = banner,
                riskLevel = PortRiskLevel.WARNING,
                securityAdvice = LocalizedText(
                    es = "Servicio HTTP alternativo sin TLS en la red local; valida que sea intencional.",
                    en = "Unencrypted HTTP-Alt service on the local LAN; verify it is intentionally exposed.",
                ),
            )
            22 -> PortFinding(
                port = 22,
                serviceName = "SSH",
                banner = banner,
                riskLevel = PortRiskLevel.WARNING,
                securityAdvice = LocalizedText(
                    es = "Servicio SSH accesible en LAN. Recomendado usar llaves SSH y deshabilitar login root por clave.",
                    en = "LAN-accessible SSH shell. Prefer key-based auth and disable password root logins.",
                ),
            )
            53 -> PortFinding(
                port = 53,
                serviceName = "DNS",
                banner = banner,
                riskLevel = PortRiskLevel.INFO,
                securityAdvice = LocalizedText(
                    es = "Resolvedor DNS local estándar.",
                    en = "Standard local DNS resolver.",
                ),
            )
            443 -> PortFinding(
                port = 443,
                serviceName = "HTTPS",
                banner = banner,
                riskLevel = PortRiskLevel.INFO,
                securityAdvice = LocalizedText(
                    es = "Servicio web cifrado mediante TLS.",
                    en = "TLS-encrypted HTTPS web service.",
                ),
            )
            8443 -> PortFinding(
                port = 8443,
                serviceName = "HTTPS-Alt",
                banner = banner,
                riskLevel = PortRiskLevel.INFO,
                securityAdvice = LocalizedText(
                    es = "Panel administrativo cifrado alternativo.",
                    en = "Alternative TLS-encrypted admin interface.",
                ),
            )
            else -> PortFinding(
                port = port,
                serviceName = "TCP/$port",
                banner = banner,
                riskLevel = PortRiskLevel.INFO,
                securityAdvice = LocalizedText(
                    es = "Puerto TCP abierto.",
                    en = "Open TCP port.",
                ),
            )
        }
    }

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

        for (port in quickDiscoveryPorts) {
            val portStart = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), 180)
                    openPorts += port
                    val rtt = ((System.nanoTime() - portStart) / 1_000_000L).coerceAtLeast(1L)
                    if (rtt < bestRttMs) bestRttMs = rtt
                }
            } catch (_: ConnectException) {
                val rtt = ((System.nanoTime() - portStart) / 1_000_000L).coerceAtLeast(1L)
                if (rtt < 160L) {
                    rstResponded = true
                    if (rtt < bestRttMs) bestRttMs = rtt
                }
            } catch (_: Exception) {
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
            discoveryMethod = LocalizedText(methods, methods),
            riskLevel = assessHighestRiskForPorts(openPorts),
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
                            hints.putIfAbsent(sourceIp, "UPnP/SSDP")
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }
    }

    private fun resolveIpv4Address(hint: String): String? {
        if (NetworkAddressUtils.isValidUsableIpv4(hint)) {
            return hint.trim()
        }
        return NetworkAddressUtils.findActiveDeviceIpv4()
    }

    private fun sortDevices(devices: List<LanDevice>): List<LanDevice> {
        return devices.sortedWith(
            compareByDescending<LanDevice> { it.isGateway }
                .thenByDescending { it.isLocalDevice }
                .thenByDescending { it.isNewDevice }
                .thenBy { it.ipAddress.substringAfterLast('.').toIntOrNull() ?: 999 },
        )
    }

    companion object {
        fun riskForPort(port: Int): PortRiskLevel = when (port) {
            21, 23, 445 -> PortRiskLevel.CRITICAL
            22, 80, 554, 8080 -> PortRiskLevel.WARNING
            else -> PortRiskLevel.INFO
        }

        fun assessHighestRisk(findings: List<PortFinding>): PortRiskLevel? {
            if (findings.isEmpty()) return PortRiskLevel.INFO
            return findings.maxByOrNull { riskRank(it.riskLevel) }?.riskLevel ?: PortRiskLevel.INFO
        }

        fun assessHighestRiskForPorts(ports: List<Int>): PortRiskLevel? {
            if (ports.isEmpty()) return null
            return ports.maxOfOrNull { riskForPort(it) }
        }

        private fun riskRank(level: PortRiskLevel): Int = when (level) {
            PortRiskLevel.INFO -> 0
            PortRiskLevel.WARNING -> 1
            PortRiskLevel.CRITICAL -> 2
        }

        fun parseHttpBanner(lines: List<String>): String? {
            if (lines.isEmpty()) return null
            val server = lines.firstOrNull { it.startsWith("Server:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            if (server != null) return sanitizePrintable(server)
            return lines.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.let(::sanitizePrintable)
        }

        fun parseRtspBanner(lines: List<String>): String? {
            if (lines.isEmpty()) return null
            val server = lines.firstOrNull { it.startsWith("Server:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            if (server != null) return sanitizePrintable(server)
            return lines.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.let(::sanitizePrintable)
        }

        fun cleanBannerBytes(bytes: ByteArray, length: Int): String? {
            val sb = StringBuilder()
            var i = 0
            val safeLen = length.coerceAtMost(bytes.size)
            while (i < safeLen) {
                val b = bytes[i].toInt() and 0xFF
                // Strip 3-byte Telnet IAC option negotiation (0xFF <CMD> <OPT>)
                if (b == 0xFF && i + 2 < safeLen) {
                    i += 3
                    continue
                }
                if (b == '\r'.code || b == '\n'.code) {
                    if (sb.isNotEmpty()) break
                } else if (b in 0x20..0x7E) {
                    sb.append(b.toChar())
                }
                i++
            }
            return sb.toString().trim().take(72).ifBlank { null }
        }

        private fun sanitizePrintable(text: String): String? {
            return text.replace(Regex("[^\\x20-\\x7E]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(72)
                .ifBlank { null }
        }
    }
}
