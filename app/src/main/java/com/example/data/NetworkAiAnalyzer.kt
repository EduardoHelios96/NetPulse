package com.example.data

import android.util.Log
import com.example.model.LanScannerUiState
import com.example.model.SpeedTestUiState
import com.example.model.StabilityUiState
import com.example.model.WifiTelemetryState
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "NetworkAiAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiDiagnosticUiState {
    data object Idle : AiDiagnosticUiState
    data object Loading : AiDiagnosticUiState
    data class Streaming(val text: String) : AiDiagnosticUiState
    data class Success(val text: String) : AiDiagnosticUiState
    data class Error(val message: String) : AiDiagnosticUiState
}

class NetworkAiAnalyzer {

    private val systemPrompt = content {
        text(
            "Eres un ingeniero senior experto en redes TCP/IP, diagnóstico Wi-Fi y análisis de estabilidad. " +
                "Recibirás telemetría en tiempo real de Android (Wi-Fi, LAN, estabilidad/pérdida de paquetes, " +
                "patrones periódicos y velocidad). Responde en español de forma técnica pero clara y directa: " +
                "1) Causa raíz más probable según los datos, 2) Si el fallo apunta al Wi-Fi local/router o al ISP, " +
                "y 3) 3 acciones concretas para resolverlo. No inventes datos que no estén en la telemetría.",
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt,
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    fun streamDiagnosis(
        wifi: WifiTelemetryState,
        lan: LanScannerUiState,
        stability: StabilityUiState,
        speed: SpeedTestUiState,
        userQuestion: String?,
    ): Flow<AiDiagnosticUiState> = flow {
        val prompt = buildTelemetryPrompt(wifi, lan, stability, speed, userQuestion)
        emit(AiDiagnosticUiState.Loading)

        try {
            val finalText = streamWithFallback(prompt) { partialText ->
                emit(AiDiagnosticUiState.Streaming(partialText))
            }
            if (finalText.isNotBlank()) {
                emit(AiDiagnosticUiState.Success(finalText))
            } else {
                emit(AiDiagnosticUiState.Error("El modelo devolvió una respuesta vacía."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI diagnosis timed out after fallback attempt", e)
            emit(AiDiagnosticUiState.Error("La consulta superó el tiempo límite. Inténtalo de nuevo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI diagnosis failed", e)
            emit(AiDiagnosticUiState.Error(e.localizedMessage ?: "Error al analizar la red con Gemini."))
        }
    }

    private suspend fun streamWithFallback(
        prompt: String,
        onPartial: suspend (String) -> Unit,
    ): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                collectStream(primaryModel, prompt, onPartial)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            collectStream(fallbackModel, prompt, onPartial)
        }
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        prompt: String,
        onPartial: suspend (String) -> Unit,
    ): String {
        val accumulated = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                accumulated.append(delta)
                onPartial(accumulated.toString())
            }
        }
        return accumulated.toString()
    }

    private fun buildTelemetryPrompt(
        wifi: WifiTelemetryState,
        lan: LanScannerUiState,
        stability: StabilityUiState,
        speed: SpeedTestUiState,
        userQuestion: String?,
    ): String = buildString {
        appendLine("=== TELEMETRÍA ACTUAL DE NETPULSE ANALYZER ===")
        appendLine("Wi-Fi conectado: ${wifi.isConnected}")
        appendLine("SSID: ${wifi.ssid} | BSSID: ${wifi.bssid}")
        appendLine("Banda: ${wifi.bandLabel} | Canal: ${wifi.channelNumber ?: "N/A"} (${wifi.frequencyMhz} MHz)")
        appendLine("RSSI: ${wifi.rssiDbm} dBm (${wifi.signalQuality.localized(false)}) | Link Speed: ${wifi.linkSpeedMbps} Mbps | Seguridad: ${wifi.securityType.localized(false)}")
        appendLine("IP local: ${wifi.localIp}/${wifi.subnetPrefixLength} | Gateway: ${wifi.gatewayIp} | DNS: ${wifi.dnsServers.joinToString()}")
        appendLine("Renovaciones DHCP: ${wifi.dhcpRenewalsCount} | Desconexiones: ${wifi.disconnectsCount}")
        if (wifi.issues.isNotEmpty()) {
            appendLine("Problemas Wi-Fi detectados: ${wifi.issues.joinToString(" | ") { "${it.title.es}: ${it.detail.es}" }}")
        }
        appendLine("Dispositivos activos en LAN: ${lan.devices.size} (Subred: ${lan.subnetCidr})")

        appendLine("\n=== PRUEBA DE ESTABILIDAD Y PÉRDIDA DE PAQUETES ===")
        appendLine("Objetivo: ${stability.resolvedPrimaryHost} (Secundario: ${stability.resolvedSecondaryHost ?: "N/A"}) | Intervalo: ${stability.intervalMs} ms")
        appendLine(
            "Enviados: ${stability.sentCount} | Perdidos: ${stability.lostCount} " +
                "(${String.format(Locale.US, "%.1f", stability.packetLossPercent)}%) | " +
                "Ping prom: ${String.format(Locale.US, "%.1f", stability.avgLatencyMs)} ms | " +
                "Jitter: ${String.format(Locale.US, "%.1f", stability.jitterMs)} ms",
        )
        stability.secondaryPacketLossPercent?.let {
            appendLine("Pérdida en Router secundario: ${String.format(Locale.US, "%.1f", it)}%")
        }
        stability.periodicAlert?.let { alert ->
            appendLine("ALERTA PERIÓDICA: ${alert.headline.es} — ${alert.diagnosisDetail.es}")
        }
        if (stability.anomalyHistory.isNotEmpty()) {
            val recent = stability.anomalyHistory.takeLast(8)
                .joinToString("; ") { "${it.timestampLabel} ${it.type.localized(false)}" }
            appendLine("Anomalías recientes: $recent")
        }

        appendLine("\n=== TEST DE VELOCIDAD ===")
        appendLine(
            "Ping previo: ${speed.pingMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "No medido"} | " +
                "Descarga: ${speed.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "No medido"} | " +
                "Subida: ${speed.uploadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "No medido"}",
        )

        if (!userQuestion.isNullOrBlank()) {
            appendLine("\n=== PREGUNTA DEL USUARIO ===")
            appendLine(userQuestion.trim())
        } else {
            appendLine("\nAnaliza esta telemetría y explica si hay señales de microcortes, interferencia Wi-Fi o fallos del ISP, y qué ajustes recomiendas.")
        }
    }
}
