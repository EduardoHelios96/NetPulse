package com.example.data

import com.example.model.HopCategory
import com.example.model.LocalizedText
import com.example.model.TracerouteHop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

data class TracerouteUpdate(
    val resolvedIp: String? = null,
    val hops: List<TracerouteHop> = emptyList(),
    val usedTcpFallback: Boolean = false,
    val completed: Boolean = false,
    val firstLossHopTtl: Int? = null,
    val summary: LocalizedText? = null,
    val error: LocalizedText? = null,
)

class TracerouteEngine {

    private val validHostRegex = Regex("^[a-zA-Z0-9][a-zA-Z0-9.-]{0,251}[a-zA-Z0-9]$|^[0-9]{1,3}(\\.[0-9]{1,3}){3}$")
    private val fromIpRegex = Regex("""From\s+(?:[^\s(]+\s+\()?([0-9]+\.[0-9]+\.[0-9]+\.[0-9]+)\)?""", RegexOption.IGNORE_CASE)
    private val pingTimeRegex = Regex("""time=([0-9]+(?:\.[0-9]+)?)\s*ms""")

    fun traceRoute(
        targetHost: String,
        gatewayIp: String,
        maxHops: Int = 16,
    ): Flow<TracerouteUpdate> = flow {
        val cleanHost = targetHost.trim()
        if (!validHostRegex.matches(cleanHost) || cleanHost == "0.0.0.0") {
            emit(
                TracerouteUpdate(
                    completed = true,
                    error = LocalizedText(
                        es = "Host o IP inválido. Usa un dominio o IPv4 válido sin espacios ni símbolos.",
                        en = "Invalid host or IP. Enter a valid domain or IPv4 without spaces or symbols.",
                    ),
                ),
            )
            return@flow
        }

        val targetIp = runCatching { InetAddress.getByName(cleanHost).hostAddress }.getOrNull()
        if (targetIp.isNullOrBlank()) {
            emit(
                TracerouteUpdate(
                    completed = true,
                    error = LocalizedText(
                        es = "No se pudo resolver DNS para '$cleanHost'.",
                        en = "Could not resolve DNS for '$cleanHost'.",
                    ),
                ),
            )
            return@flow
        }

        val hops = mutableListOf<TracerouteHop>()
        emit(TracerouteUpdate(resolvedIp = targetIp, hops = emptyList(), completed = false))

        var reachedDestination = false
        var consecutiveIcmpTimeouts = 0
        var usedFallback = false

        for (ttl in 1..maxHops) {
            if (!currentCoroutineContext().isActive) break

            val hopResult = probeIcmpHop(ttl, targetIp, gatewayIp)
            hops += hopResult

            if (hopResult.packetLost) {
                consecutiveIcmpTimeouts++
            } else {
                consecutiveIcmpTimeouts = 0
            }

            if (hopResult.category == HopCategory.DESTINATION) {
                reachedDestination = true
                emit(TracerouteUpdate(resolvedIp = targetIp, hops = hops.toList(), completed = false))
                break
            }

            emit(TracerouteUpdate(resolvedIp = targetIp, hops = hops.toList(), completed = false))

            if (ttl == 3 && hops.all { it.packetLost }) {
                usedFallback = true
                val fallbackHops = buildTcpFallbackPath(targetIp, cleanHost, gatewayIp)
                hops.clear()
                hops.addAll(fallbackHops)
                reachedDestination = fallbackHops.any { it.category == HopCategory.DESTINATION && !it.packetLost }
                break
            }
            if (consecutiveIcmpTimeouts >= 5) break
        }

        val firstLoss = hops.firstOrNull { it.packetLost }?.ttl
        val summary = buildSummary(hops, firstLoss, reachedDestination, usedFallback)

        emit(
            TracerouteUpdate(
                resolvedIp = targetIp,
                hops = hops.toList(),
                usedTcpFallback = usedFallback,
                completed = true,
                firstLossHopTtl = firstLoss,
                summary = summary,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun probeIcmpHop(
        ttl: Int,
        targetIp: String,
        gatewayIp: String,
    ): TracerouteHop {
        val output = runPingCommand(ttl, targetIp)
        if (output == null) {
            return TracerouteHop(
                ttl = ttl,
                ipAddress = null,
                hostname = null,
                latencyMs = null,
                packetLost = true,
                category = HopCategory.TIMEOUT,
                note = LocalizedText("* * * Tiempo de espera agotado", "* * * Request timed out"),
            )
        }

        val timeMs = pingTimeRegex.find(output)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val isTtlExceeded = output.contains("Time to live exceeded", ignoreCase = true) ||
            output.contains("TTL expired", ignoreCase = true)

        if (!isTtlExceeded && timeMs != null) {
            val host = runCatching {
                InetAddress.getByName(targetIp).canonicalHostName.takeIf { it != targetIp }
            }.getOrNull()
            return TracerouteHop(
                ttl = ttl,
                ipAddress = targetIp,
                hostname = host,
                latencyMs = timeMs,
                packetLost = false,
                category = HopCategory.DESTINATION,
                note = LocalizedText("Destino alcanzado", "Destination reached"),
            )
        }

        val hopIp = fromIpRegex.find(output)?.groupValues?.getOrNull(1)
        if (!hopIp.isNullOrBlank()) {
            val measuredRtt = timeMs ?: measureHopRtt(hopIp)
            val isGateway = hopIp == gatewayIp || (ttl == 1 && isPrivateIpv4(hopIp))
            val host = runCatching {
                InetAddress.getByName(hopIp).canonicalHostName.takeIf { it != hopIp }
            }.getOrNull()
            return TracerouteHop(
                ttl = ttl,
                ipAddress = hopIp,
                hostname = host,
                latencyMs = measuredRtt,
                packetLost = false,
                category = if (isGateway) HopCategory.GATEWAY else HopCategory.ISP_TRANSIT,
                note = if (isGateway) {
                    LocalizedText("Router / Puerta de enlace", "Router / Gateway")
                } else {
                    LocalizedText("Salto de operador / tránsito", "ISP / transit hop")
                },
            )
        }

        return TracerouteHop(
            ttl = ttl,
            ipAddress = null,
            hostname = null,
            latencyMs = null,
            packetLost = true,
            category = HopCategory.TIMEOUT,
            note = LocalizedText("* * * Sin respuesta ICMP en este salto", "* * * No ICMP reply at this hop"),
        )
    }

    private fun runPingCommand(ttl: Int, targetIp: String): String? {
        return runCatching {
            val process = ProcessBuilder(
                "/system/bin/ping",
                "-c",
                "1",
                "-W",
                "1",
                "-t",
                ttl.toString(),
                targetIp,
            )
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(1400L, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            process.inputStream.bufferedReader().readText()
        }.getOrNull()
    }

    private fun measureHopRtt(hopIp: String): Double? {
        val icmpOut = runPingCommand(64, hopIp)
        val parsed = icmpOut?.let { pingTimeRegex.find(it)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
        if (parsed != null) return parsed
        return tcpProbeRtt(hopIp, listOf(80, 443, 53))
    }

    private fun buildTcpFallbackPath(
        targetIp: String,
        targetHost: String,
        gatewayIp: String,
    ): List<TracerouteHop> {
        val list = mutableListOf<TracerouteHop>()
        if (NetworkAddressUtils.isValidUsableIpv4(gatewayIp)) {
            val gwRtt = tcpProbeRtt(gatewayIp, listOf(80, 443, 53))
                ?: runCatching {
                    val s = System.nanoTime()
                    val ok = InetAddress.getByName(gatewayIp).isReachable(500)
                    if (ok) (System.nanoTime() - s) / 1_000_000.0 else null
                }.getOrNull()

            list += TracerouteHop(
                ttl = 1,
                ipAddress = gatewayIp,
                hostname = "Gateway",
                latencyMs = gwRtt,
                packetLost = gwRtt == null,
                category = if (gwRtt != null) HopCategory.GATEWAY else HopCategory.TIMEOUT,
                note = if (gwRtt != null) {
                    LocalizedText("Gateway OK vía TCP/ICMP (TTL filtrado)", "Gateway OK via TCP/ICMP (TTL filtered)")
                } else {
                    LocalizedText("Pérdida en Router Local", "Local Router timeout")
                },
            )
        }

        val destRtt = tcpProbeRtt(targetIp, listOf(443, 53, 80))
        list += TracerouteHop(
            ttl = if (list.isEmpty()) 1 else 2,
            ipAddress = targetIp,
            hostname = targetHost.takeIf { it != targetIp },
            latencyMs = destRtt,
            packetLost = destRtt == null,
            category = if (destRtt != null) HopCategory.DESTINATION else HopCategory.TIMEOUT,
            note = if (destRtt != null) {
                LocalizedText("Destino TCP alcanzable", "Destination reachable via TCP")
            } else {
                LocalizedText("Pérdida hacia destino / ISP", "Upstream / destination timeout")
            },
        )
        return list
    }

    private fun tcpProbeRtt(ip: String, ports: List<Int>): Double? {
        val addr = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return null
        for (port in ports) {
            val rtt = runCatching {
                val startNs = System.nanoTime()
                Socket().use { it.connect(InetSocketAddress(addr, port), 800) }
                ((System.nanoTime() - startNs) / 1_000_000.0).coerceAtLeast(0.3)
            }.getOrNull()
            if (rtt != null) return rtt
        }
        return null
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        return ip.startsWith("192.168.") ||
            ip.startsWith("10.") ||
            (ip.startsWith("172.") && (ip.split(".").getOrNull(1)?.toIntOrNull() in 16..31))
    }

    private fun buildSummary(
        hops: List<TracerouteHop>,
        firstLossTtl: Int?,
        reached: Boolean,
        fallback: Boolean,
    ): LocalizedText {
        val fallbackTagEs = if (fallback) " (Modo TCP fallback por filtro ICMP)" else ""
        val fallbackTagEn = if (fallback) " (TCP fallback mode due to ICMP filtering)" else ""
        if (firstLossTtl == null && reached) {
            val maxHop = hops.lastOrNull()
            val ms = maxHop?.latencyMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            return LocalizedText(
                es = "Ruta completa sin pérdida de paquetes en ${hops.size} saltos ($ms al destino)$fallbackTagEs.",
                en = "Full route with zero packet loss across ${hops.size} hops ($ms to target)$fallbackTagEn.",
            )
        }
        val firstLossHop = hops.firstOrNull { it.ttl == firstLossTtl }
        return when {
            firstLossTtl == 1 -> LocalizedText(
                es = "Pérdida detectada en el Salto 1 (Router Local / Wi-Fi). Revisa señal o reinicia el router$fallbackTagEs.",
                en = "Packet loss started at Hop 1 (Local Router / Wi-Fi). Check signal or reboot router$fallbackTagEn.",
            )
            firstLossTtl == 2 -> LocalizedText(
                es = "Router local OK; pérdida iniciada en el Salto 2 (primer salto del ISP / módem)$fallbackTagEs.",
                en = "Local router OK; loss starts at Hop 2 (ISP first hop / modem)$fallbackTagEn.",
            )
            firstLossTtl != null -> LocalizedText(
                es = "Pérdida detectada en el Salto $firstLossTtl (${firstLossHop?.note?.es ?: "Tránsito ISP"})$fallbackTagEs.",
                en = "Packet loss detected at Hop $firstLossTtl (${firstLossHop?.note?.en ?: "ISP Transit"})$fallbackTagEn.",
            )
            else -> LocalizedText(
                es = "La traza finalizó sin alcanzar el destino final$fallbackTagEs.",
                en = "Trace completed without reaching target host$fallbackTagEn.",
            )
        }
    }
}
