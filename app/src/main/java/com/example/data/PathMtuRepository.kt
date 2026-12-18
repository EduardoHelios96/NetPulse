package com.example.data

import com.example.model.LocalizedText
import com.example.model.PathMtuCompatibility
import com.example.model.PathMtuProbeResult
import com.example.model.PathMtuUiState
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class PathMtuRepository {

    fun runPathMtuTest(targetInput: String): Flow<PathMtuUiState> = flow {
        val sanitizedHost = sanitizeTarget(targetInput)
        if (sanitizedHost == null) {
            emit(
                PathMtuUiState(
                    targetHostInput = targetInput,
                    isRunning = false,
                    compatibility = PathMtuCompatibility.UNREACHABLE,
                    errorMessage = LocalizedText(
                        es = "Ingresa una IP o dominio válido (ej. 1.1.1.1 o cloudflare.com).",
                        en = "Enter a valid IP or domain (e.g. 1.1.1.1 or cloudflare.com).",
                    ),
                ),
            )
            return@flow
        }

        val probes = mutableListOf<PathMtuProbeResult>()
        emit(
            PathMtuUiState(
                targetHostInput = sanitizedHost,
                isRunning = true,
                currentTestingPayload = PAYLOAD_SIZES_DESCENDING.first(),
                compatibility = PathMtuCompatibility.READY,
                probes = emptyList(),
            ),
        )

        var dfUnsupportedDetected = false

        for (payload in PAYLOAD_SIZES_DESCENDING) {
            currentCoroutineContext().ensureActive()
            emit(
                PathMtuUiState(
                    targetHostInput = sanitizedHost,
                    isRunning = true,
                    currentTestingPayload = payload,
                    compatibility = PathMtuCompatibility.READY,
                    probes = probes.toList(),
                ),
            )

            val outcome = executeSingleDfPing(sanitizedHost, payload)
            if (outcome.dfFlagUnsupported) {
                dfUnsupportedDetected = true
                break
            }

            probes.add(outcome.probeResult)
            val currentMaxMtu = probes.firstOrNull { it.success }?.mtuBytes
            val currentMaxPayload = probes.firstOrNull { it.success }?.payloadSizeBytes

            emit(
                PathMtuUiState(
                    targetHostInput = sanitizedHost,
                    isRunning = true,
                    currentTestingPayload = payload,
                    discoveredMaxMtu = currentMaxMtu,
                    discoveredMaxPayload = currentMaxPayload,
                    standardLabel = currentMaxMtu?.let { standardLabelForMtu(it) },
                    compatibility = PathMtuCompatibility.SUPPORTED,
                    probes = probes.toList(),
                ),
            )
        }

        if (dfUnsupportedDetected) {
            val plainPingLatency = executePlainPingReachability(sanitizedHost)
            val reachNote = if (plainPingLatency != null) {
                LocalizedText(
                    es = "El binario /system/bin/ping de este dispositivo no soporta '-M do' (Don't Fragment). Conectividad ICMP básica verificada (${String.format(Locale.US, "%.1f ms", plainPingLatency)}).",
                    en = "This device's /system/bin/ping binary does not support '-M do' (Don't Fragment). Basic ICMP reachability succeeded (${String.format(Locale.US, "%.1f ms", plainPingLatency)}).",
                )
            } else {
                LocalizedText(
                    es = "El binario /system/bin/ping de este dispositivo/emulador no soporta '-M do' (Don't Fragment) o bloquea ICMP.",
                    en = "This device/emulator /system/bin/ping binary does not support '-M do' (Don't Fragment) or blocks ICMP.",
                )
            }
            emit(
                PathMtuUiState(
                    targetHostInput = sanitizedHost,
                    isRunning = false,
                    currentTestingPayload = null,
                    discoveredMaxMtu = null,
                    discoveredMaxPayload = null,
                    standardLabel = LocalizedText(
                        es = "Flag DF no soportado",
                        en = "DF flag unsupported",
                    ),
                    compatibility = PathMtuCompatibility.DF_FLAG_UNSUPPORTED,
                    probes = probes.toList(),
                    recommendation = reachNote,
                ),
            )
            return@flow
        }

        val maxProbe = probes.firstOrNull { it.success }
        val finalCompatibility = if (maxProbe != null) {
            PathMtuCompatibility.SUPPORTED
        } else {
            PathMtuCompatibility.UNREACHABLE
        }
        val recommendation = classifyMtuRecommendation(
            maxMtu = maxProbe?.mtuBytes,
            compatibility = finalCompatibility,
            target = sanitizedHost,
        )

        emit(
            PathMtuUiState(
                targetHostInput = sanitizedHost,
                isRunning = false,
                currentTestingPayload = null,
                discoveredMaxMtu = maxProbe?.mtuBytes,
                discoveredMaxPayload = maxProbe?.payloadSizeBytes,
                standardLabel = maxProbe?.mtuBytes?.let { standardLabelForMtu(it) },
                compatibility = finalCompatibility,
                probes = probes.toList(),
                recommendation = recommendation,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private data class SinglePingOutcome(
        val probeResult: PathMtuProbeResult,
        val dfFlagUnsupported: Boolean,
    )

    private fun executeSingleDfPing(targetHost: String, payloadSize: Int): SinglePingOutcome {
        val mtu = computeMtuBytes(payloadSize)
        var process: Process? = null
        return try {
            val pb = ProcessBuilder(
                "/system/bin/ping",
                "-M",
                "do",
                "-s",
                payloadSize.toString(),
                "-c",
                "1",
                "-W",
                "2",
                targetHost,
            ).redirectErrorStream(true)

            val startNs = System.nanoTime()
            process = pb.start()
            val finished = process.waitFor(PROCESS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return SinglePingOutcome(
                    probeResult = PathMtuProbeResult(
                        payloadSizeBytes = payloadSize,
                        mtuBytes = mtu,
                        success = false,
                        latencyMs = null,
                        fragmentedOrTooBig = false,
                        detail = LocalizedText(
                            es = "Timeout (> 2 s) — posible descarte de paquetes grandes",
                            en = "Timeout (> 2 s) — large packets may be dropped",
                        ),
                    ),
                    dfFlagUnsupported = false,
                )
            }

            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.exitValue()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

            if (isUnsupportedDfFlagOutput(output, exitCode)) {
                return SinglePingOutcome(
                    probeResult = PathMtuProbeResult(
                        payloadSizeBytes = payloadSize,
                        mtuBytes = mtu,
                        success = false,
                        latencyMs = null,
                        detail = LocalizedText("No soportado", "Unsupported"),
                    ),
                    dfFlagUnsupported = true,
                )
            }

            val latency = extractPingTimeMs(output)
            val isSuccess = (exitCode == 0 && latency != null) ||
                (exitCode == 0 && output.contains("1 received", ignoreCase = true))
            val fragmented = isFragmentationFailureOutput(output)

            val detail = when {
                isSuccess -> LocalizedText(
                    es = "Sin fragmentación (${String.format(Locale.US, "%.1f ms", latency ?: elapsedMs)})",
                    en = "Unfragmented (${String.format(Locale.US, "%.1f ms", latency ?: elapsedMs)})",
                )
                fragmented -> LocalizedText(
                    es = "Excede MTU / Fragmentación necesaria (DF)",
                    en = "Exceeds MTU / Fragmentation needed (DF)",
                )
                else -> LocalizedText(
                    es = "Paquete perdido o descartado en ruta",
                    en = "Packet lost or dropped on path",
                )
            }

            SinglePingOutcome(
                probeResult = PathMtuProbeResult(
                    payloadSizeBytes = payloadSize,
                    mtuBytes = mtu,
                    success = isSuccess,
                    latencyMs = if (isSuccess) (latency ?: elapsedMs) else null,
                    fragmentedOrTooBig = fragmented,
                    detail = detail,
                ),
                dfFlagUnsupported = false,
            )
        } catch (e: IOException) {
            SinglePingOutcome(
                probeResult = PathMtuProbeResult(
                    payloadSizeBytes = payloadSize,
                    mtuBytes = mtu,
                    success = false,
                    latencyMs = null,
                    detail = LocalizedText(
                        es = "Error de ejecución ICMP: ${e.localizedMessage ?: "IOException"}",
                        en = "ICMP execution error: ${e.localizedMessage ?: "IOException"}",
                    ),
                ),
                dfFlagUnsupported = true,
            )
        } catch (e: SecurityException) {
            SinglePingOutcome(
                probeResult = PathMtuProbeResult(
                    payloadSizeBytes = payloadSize,
                    mtuBytes = mtu,
                    success = false,
                    latencyMs = null,
                    detail = LocalizedText(
                        es = "Ejecución de ping restringida: ${e.localizedMessage ?: "SecurityException"}",
                        en = "Ping execution restricted: ${e.localizedMessage ?: "SecurityException"}",
                    ),
                ),
                dfFlagUnsupported = true,
            )
        } finally {
            process?.destroy()
        }
    }

    private fun executePlainPingReachability(targetHost: String): Double? {
        var process: Process? = null
        return try {
            val pb = ProcessBuilder(
                "/system/bin/ping",
                "-c",
                "1",
                "-W",
                "2",
                targetHost,
            ).redirectErrorStream(true)
            val startNs = System.nanoTime()
            process = pb.start()
            if (!process.waitFor(PROCESS_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                return null
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (process.exitValue() == 0) {
                extractPingTimeMs(output) ?: ((System.nanoTime() - startNs) / 1_000_000.0)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            process?.destroy()
        }
    }

    companion object {
        val PAYLOAD_SIZES_DESCENDING = listOf(1472, 1464, 1452, 1440, 1400, 1360, 1280)
        private const val IP_ICMP_HEADER_BYTES = 28
        private const val PROCESS_TIMEOUT_MS = 2800L
        private val PING_TIME_REGEX = Regex("""time[=<]([\d.]+)\s*ms""", RegexOption.IGNORE_CASE)

        fun extractPingTimeMs(output: String): Double? =
            PING_TIME_REGEX.find(output)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        fun computeMtuBytes(payloadBytes: Int): Int = payloadBytes + IP_ICMP_HEADER_BYTES

        fun sanitizeTarget(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isBlank() || trimmed.length > 128) return null
            if (!Regex("^[a-zA-Z0-9.:-]+$").matches(trimmed)) return null
            return trimmed
        }

        fun isUnsupportedDfFlagOutput(output: String, exitCode: Int): Boolean {
            if (exitCode == 0) return false
            val lower = output.lowercase(Locale.US)
            return lower.contains("invalid option") ||
                lower.contains("unknown option") ||
                lower.contains("bad argument") ||
                lower.contains("usage: ping") ||
                lower.contains("unrecognized option") ||
                (exitCode == 2 && lower.contains("-m"))
        }

        fun isFragmentationFailureOutput(output: String): Boolean {
            val lower = output.lowercase(Locale.US)
            return lower.contains("frag needed") ||
                lower.contains("message too long") ||
                lower.contains("packet too big") ||
                lower.contains("emsgsize") ||
                lower.contains("mtu=") ||
                lower.contains("df set")
        }

        fun standardLabelForMtu(mtuBytes: Int): LocalizedText = when {
            mtuBytes >= 1500 -> LocalizedText("Ethernet estándar (1500 B)", "Standard Ethernet (1500 B)")
            mtuBytes >= 1492 -> LocalizedText("PPPoE / Fibra DSL (1492 B)", "PPPoE / DSL (1492 B)")
            mtuBytes >= 1468 -> LocalizedText("Túnel ligero / GRE (1468–1480 B)", "Lightweight tunnel (1468–1480 B)")
            mtuBytes >= 1428 -> LocalizedText("VPN / WireGuard / CGNAT (1428 B)", "VPN / WireGuard / CGNAT (1428 B)")
            else -> LocalizedText("MTU reducido / Encapsulado ($mtuBytes B)", "Reduced MTU / Encapsulated ($mtuBytes B)")
        }

        fun classifyMtuRecommendation(
            maxMtu: Int?,
            compatibility: PathMtuCompatibility,
            target: String,
        ): LocalizedText {
            if (compatibility == PathMtuCompatibility.DF_FLAG_UNSUPPORTED) {
                return LocalizedText(
                    es = "El binario ping de este kernel no expone la opción -M do. Ejecuta el test en un dispositivo físico Android estándar para verificar el Path MTU real.",
                    en = "This kernel's ping binary does not expose -M do. Run the test on a standard physical Android device to measure true Path MTU.",
                )
            }
            if (maxMtu == null || compatibility == PathMtuCompatibility.UNREACHABLE) {
                return LocalizedText(
                    es = "No se obtuvo respuesta ICMP desde $target en ninguno de los tamaños probados. Es posible que el servidor o firewall descarte paquetes ICMP Echo o que la red esté sin salida.",
                    en = "No ICMP reply received from $target across any payload size. The target/firewall may block ICMP Echo or the network may be offline.",
                )
            }
            return when {
                maxMtu >= 1500 -> LocalizedText(
                    es = "Path MTU óptimo de 1500 bytes (Ethernet estándar). No se detectó fragmentación ni pérdida en paquetes grandes hacia $target.",
                    en = "Optimal 1500-byte Path MTU (Standard Ethernet). No fragmentation or large-packet loss detected toward $target.",
                )
                maxMtu == 1492 -> LocalizedText(
                    es = "Path MTU máximo de 1492 bytes (típico de enlaces PPPoE). Si el router mantiene MTU=1500 sin MSS Clamping, algunas webs o juegos pueden sufrir bloqueos o microcortes.",
                    en = "Max Path MTU is 1492 bytes (typical PPPoE). If your router forces MTU=1500 without MSS clamping, web pages or streams may stall.",
                )
                else -> LocalizedText(
                    es = "Fragmentación / techo MTU detectado en $maxMtu bytes. Ajusta el MTU del router (ej. 1492 para PPPoE o 1420 para túneles VPN) o activa MSS Clamping para evitar microcortes en paquetes grandes.",
                    en = "Fragmentation / MTU ceiling detected at $maxMtu bytes. Lower your router MTU (e.g. 1492 for PPPoE or 1420 for VPN) or enable MSS Clamping to prevent stalls.",
                )
            }
        }
    }
}
