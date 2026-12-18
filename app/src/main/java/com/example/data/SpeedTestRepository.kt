package com.example.data

import com.example.model.BufferbloatGrade
import com.example.model.BufferbloatResult
import com.example.model.LocalizedText
import com.example.model.SpeedTestPhase
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

data class SpeedTestProgress(
    val phase: SpeedTestPhase,
    val progressFraction: Float,
    val liveSpeedMbps: Double,
    val pingMs: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val bufferbloat: BufferbloatResult? = null,
    val errorMessage: LocalizedText? = null,
)

class LocalizedSpeedException(val localized: LocalizedText) : IOException(localized.es)

class SpeedTestRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun evictConnectionPool() {
        client.connectionPool.evictAll()
    }

    fun runSpeedTest(
        downloadUrl: String,
        uploadUrl: String,
        durationSeconds: Int = 10,
        gatewayIp: String? = null,
    ): Flow<SpeedTestProgress> = channelFlow {
        val durationNs = durationSeconds * 1_000_000_000L
        val validGateway = gatewayIp?.trim()?.takeIf { NetworkAddressUtils.isValidUsableIpv4(it) }

        // Phase 1: Baseline Ping (test host + 1.1.1.1 + optional Gateway)
        send(SpeedTestProgress(phase = SpeedTestPhase.PING, progressFraction = 0.05f, liveSpeedMbps = 0.0))
        val pingMs = measureBaselinePing(downloadUrl)
            ?: throw LocalizedSpeedException(
                LocalizedText(
                    es = "No se pudo conectar al servidor de prueba ($downloadUrl).",
                    en = "Could not connect to test server ($downloadUrl).",
                ),
            )

        val idleCloudflareMs = measureProbeMedian("1.1.1.1", count = 3) ?: pingMs
        val idleGatewayMs = validGateway?.let { measureProbeMedian(it, count = 2) }

        val dlProbeSamples = CopyOnWriteArrayList<Double>()
        val dlGatewaySamples = CopyOnWriteArrayList<Double>()
        val ulProbeSamples = CopyOnWriteArrayList<Double>()
        val ulGatewaySamples = CopyOnWriteArrayList<Double>()

        send(
            SpeedTestProgress(
                phase = SpeedTestPhase.DOWNLOAD,
                progressFraction = 0f,
                liveSpeedMbps = 0.0,
                pingMs = pingMs,
                bufferbloat = buildBufferbloatResult(
                    baselinePingMs = idleCloudflareMs,
                    downloadSamples = emptyList(),
                    uploadSamples = emptyList(),
                    gatewayBaselineMs = idleGatewayMs,
                    gatewayDownloadSamples = emptyList(),
                    gatewayUploadSamples = emptyList(),
                    isMeasuring = true,
                ),
            ),
        )

        // Phase 2: Download Test (10 s HTTP streaming) + parallel 500 ms Bufferbloat ping monitor
        var downloadBytesTotal = 0L
        val dlStartNs = System.nanoTime()
        var lastEmitNs = dlStartNs
        val buffer = ByteArray(32 * 1024)

        val dlMonitorJob = launch(Dispatchers.IO) {
            while (isActive) {
                val cycleStart = System.currentTimeMillis()
                coroutineScope {
                    val wanDeferred = async { measureProbeRttMs("1.1.1.1", timeoutMs = 650) }
                    val gwDeferred = validGateway?.let { gw ->
                        async { measureProbeRttMs(gw, timeoutMs = 450) }
                    }
                    wanDeferred.await()?.let { dlProbeSamples.add(it) }
                    gwDeferred?.await()?.let { dlGatewaySamples.add(it) }
                }
                val elapsed = System.currentTimeMillis() - cycleStart
                delay((500L - elapsed).coerceAtLeast(80L))
            }
        }

        try {
            while (isActive && (System.nanoTime() - dlStartNs) < durationNs) {
                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw LocalizedSpeedException(
                            LocalizedText(
                                es = "Error HTTP ${response.code} en prueba de descarga.",
                                en = "HTTP error ${response.code} during download test.",
                            ),
                        )
                    }
                    val stream = response.body?.byteStream()
                        ?: throw LocalizedSpeedException(
                            LocalizedText(
                                es = "Respuesta vacía del servidor de descarga.",
                                en = "Empty response from download server.",
                            ),
                        )

                    stream.use { input ->
                        while (isActive) {
                            val elapsedNs = System.nanoTime() - dlStartNs
                            if (elapsedNs >= durationNs) break

                            val read = input.read(buffer)
                            if (read == -1) break
                            downloadBytesTotal += read

                            val nowNs = System.nanoTime()
                            if (nowNs - lastEmitNs >= 180_000_000L) {
                                val sec = (nowNs - dlStartNs).coerceAtLeast(1L) / 1_000_000_000.0
                                val mbps = (downloadBytesTotal * 8.0) / (sec * 1_000_000.0)
                                val frac = ((nowNs - dlStartNs).toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
                                trySend(
                                    SpeedTestProgress(
                                        phase = SpeedTestPhase.DOWNLOAD,
                                        progressFraction = frac,
                                        liveSpeedMbps = mbps,
                                        pingMs = pingMs,
                                        bufferbloat = buildBufferbloatResult(
                                            baselinePingMs = idleCloudflareMs,
                                            downloadSamples = dlProbeSamples.toList(),
                                            uploadSamples = emptyList(),
                                            gatewayBaselineMs = idleGatewayMs,
                                            gatewayDownloadSamples = dlGatewaySamples.toList(),
                                            gatewayUploadSamples = emptyList(),
                                            isMeasuring = true,
                                        ),
                                    ),
                                )
                                lastEmitNs = nowNs
                            }
                        }
                    }
                }
            }
        } finally {
            dlMonitorJob.cancelAndJoin()
        }

        val totalDlSec = ((System.nanoTime() - dlStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
        val finalDownloadMbps = (downloadBytesTotal * 8.0) / (totalDlSec * 1_000_000.0)

        send(
            SpeedTestProgress(
                phase = SpeedTestPhase.UPLOAD,
                progressFraction = 0f,
                liveSpeedMbps = 0.0,
                pingMs = pingMs,
                downloadMbps = finalDownloadMbps,
                bufferbloat = buildBufferbloatResult(
                    baselinePingMs = idleCloudflareMs,
                    downloadSamples = dlProbeSamples.toList(),
                    uploadSamples = emptyList(),
                    gatewayBaselineMs = idleGatewayMs,
                    gatewayDownloadSamples = dlGatewaySamples.toList(),
                    gatewayUploadSamples = emptyList(),
                    isMeasuring = true,
                ),
            ),
        )

        // Phase 3: Upload Test (10 s HTTP streaming) + parallel 500 ms Bufferbloat ping monitor
        val uploadBytesTotal = AtomicLong(0L)
        val ulStartNs = System.nanoTime()
        val ulLastEmitNs = AtomicLong(ulStartNs)
        val uploadSliceSize = 512_000L
        val uploadChunk = Random.nextBytes(32 * 1024)

        val ulMonitorJob = launch(Dispatchers.IO) {
            while (isActive) {
                val cycleStart = System.currentTimeMillis()
                coroutineScope {
                    val wanDeferred = async { measureProbeRttMs("1.1.1.1", timeoutMs = 650) }
                    val gwDeferred = validGateway?.let { gw ->
                        async { measureProbeRttMs(gw, timeoutMs = 450) }
                    }
                    wanDeferred.await()?.let { ulProbeSamples.add(it) }
                    gwDeferred?.await()?.let { ulGatewaySamples.add(it) }
                }
                val elapsed = System.currentTimeMillis() - cycleStart
                delay((500L - elapsed).coerceAtLeast(80L))
            }
        }

        try {
            while (isActive && (System.nanoTime() - ulStartNs) < durationNs) {
                val streamingBody = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = uploadSliceSize

                    override fun writeTo(sink: BufferedSink) {
                        var writtenForSlice = 0L
                        while (writtenForSlice < uploadSliceSize) {
                            val toWrite = minOf(uploadChunk.size.toLong(), uploadSliceSize - writtenForSlice).toInt()
                            sink.write(uploadChunk, 0, toWrite)
                            writtenForSlice += toWrite
                            val total = uploadBytesTotal.addAndGet(toWrite.toLong())

                            val nowNs = System.nanoTime()
                            val prevEmit = ulLastEmitNs.get()
                            if (nowNs - prevEmit >= 180_000_000L && ulLastEmitNs.compareAndSet(prevEmit, nowNs)) {
                                val sec = (nowNs - ulStartNs).coerceAtLeast(1L) / 1_000_000_000.0
                                val mbps = (total * 8.0) / (sec * 1_000_000.0)
                                val frac = ((nowNs - ulStartNs).toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
                                trySend(
                                    SpeedTestProgress(
                                        phase = SpeedTestPhase.UPLOAD,
                                        progressFraction = frac,
                                        liveSpeedMbps = mbps,
                                        pingMs = pingMs,
                                        downloadMbps = finalDownloadMbps,
                                        bufferbloat = buildBufferbloatResult(
                                            baselinePingMs = idleCloudflareMs,
                                            downloadSamples = dlProbeSamples.toList(),
                                            uploadSamples = ulProbeSamples.toList(),
                                            gatewayBaselineMs = idleGatewayMs,
                                            gatewayDownloadSamples = dlGatewaySamples.toList(),
                                            gatewayUploadSamples = ulGatewaySamples.toList(),
                                            isMeasuring = true,
                                        ),
                                    ),
                                )
                            }
                        }
                        sink.flush()
                    }
                }

                val request = Request.Builder()
                    .url(uploadUrl)
                    .header("Cache-Control", "no-cache")
                    .post(streamingBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw LocalizedSpeedException(
                            LocalizedText(
                                es = "Error HTTP ${response.code} en prueba de subida.",
                                en = "HTTP error ${response.code} during upload test.",
                            ),
                        )
                    }
                }
            }
        } finally {
            ulMonitorJob.cancelAndJoin()
        }

        val totalUlSec = ((System.nanoTime() - ulStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
        val finalUploadMbps = (uploadBytesTotal.get() * 8.0) / (totalUlSec * 1_000_000.0)
        val finalBufferbloat = buildBufferbloatResult(
            baselinePingMs = idleCloudflareMs,
            downloadSamples = dlProbeSamples.toList(),
            uploadSamples = ulProbeSamples.toList(),
            gatewayBaselineMs = idleGatewayMs,
            gatewayDownloadSamples = dlGatewaySamples.toList(),
            gatewayUploadSamples = ulGatewaySamples.toList(),
            isMeasuring = false,
        )

        send(
            SpeedTestProgress(
                phase = SpeedTestPhase.COMPLETED,
                progressFraction = 1f,
                liveSpeedMbps = finalUploadMbps,
                pingMs = pingMs,
                downloadMbps = finalDownloadMbps,
                uploadMbps = finalUploadMbps,
                bufferbloat = finalBufferbloat,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun measureBaselinePing(urlString: String): Double? {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port != -1) uri.port else if (uri.scheme == "https") 443 else 80
        return measureTcpMedian(host, port, count = 5, timeoutMs = 2500)
    }

    private fun measureProbeMedian(host: String, count: Int): Double? {
        val samples = mutableListOf<Double>()
        repeat(count) {
            measureProbeRttMs(host, timeoutMs = 800)?.let { samples += it }
        }
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        return sorted[sorted.size / 2]
    }

    private fun measureProbeRttMs(host: String, timeoutMs: Int): Double? {
        val icmp = icmpPingMs(host, timeoutMs)
        if (icmp != null) return icmp
        val ports = if (host == "1.1.1.1") listOf(443, 53, 80) else listOf(80, 443, 53)
        for (port in ports) {
            val tcp = measureTcpSingle(host, port, timeoutMs.coerceAtMost(500))
            if (tcp != null) return tcp
        }
        return null
    }

    private fun icmpPingMs(host: String, timeoutMs: Int): Double? {
        return runCatching {
            val startNs = System.nanoTime()
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            val output = process.inputStream.bufferedReader().readText()
            if (process.exitValue() == 0) {
                PING_TIME_REGEX.find(output)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?: ((System.nanoTime() - startNs) / 1_000_000.0)
            } else {
                null
            }
        }.getOrNull()
    }

    private fun measureTcpMedian(host: String, port: Int, count: Int, timeoutMs: Int): Double? {
        val samples = mutableListOf<Double>()
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
        repeat(count) {
            runCatching {
                val startNs = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                }
                samples += ((System.nanoTime() - startNs) / 1_000_000.0)
            }
        }
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        return sorted[sorted.size / 2]
    }

    private fun measureTcpSingle(host: String, port: Int, timeoutMs: Int): Double? {
        return runCatching {
            val address = InetAddress.getByName(host)
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), timeoutMs)
            }
            ((System.nanoTime() - startNs) / 1_000_000.0).coerceAtLeast(0.2)
        }.getOrNull()
    }

    companion object {
        private val PING_TIME_REGEX = Regex("""time=([0-9]+(?:\.[0-9]+)?)\s*ms""")

        fun buildBufferbloatResult(
            baselinePingMs: Double,
            downloadSamples: List<Double>,
            uploadSamples: List<Double>,
            gatewayBaselineMs: Double? = null,
            gatewayDownloadSamples: List<Double> = emptyList(),
            gatewayUploadSamples: List<Double> = emptyList(),
            isMeasuring: Boolean = false,
        ): BufferbloatResult {
            val dlAvg = downloadSamples.takeIf { it.isNotEmpty() }?.average()
            val dlPeak = downloadSamples.maxOrNull()
            val dlAdded = dlAvg?.let { (it - baselinePingMs).coerceAtLeast(0.0) }

            val ulAvg = uploadSamples.takeIf { it.isNotEmpty() }?.average()
            val ulPeak = uploadSamples.maxOrNull()
            val ulAdded = ulAvg?.let { (it - baselinePingMs).coerceAtLeast(0.0) }

            val worstAdded = maxOf(dlAdded ?: 0.0, ulAdded ?: 0.0)
            val grade = BufferbloatGrade.fromAddedLatencyMs(worstAdded)

            val gwDlAvg = gatewayDownloadSamples.takeIf { it.isNotEmpty() }?.average()
            val gwUlAvg = gatewayUploadSamples.takeIf { it.isNotEmpty() }?.average()

            val diagnostic = when {
                isMeasuring -> LocalizedText(
                    es = "Sondeando latencia continua a 1.1.1.1 cada 500 ms bajo tráfico intenso...",
                    en = "Probing continuous latency to 1.1.1.1 every 500 ms under active load...",
                )
                dlAdded == null && ulAdded == null -> LocalizedText(
                    es = "No se recibieron suficientes respuestas ICMP/TCP bajo carga para evaluar el bufferbloat.",
                    en = "Insufficient ICMP/TCP latency replies under load to grade bufferbloat.",
                )
                grade == BufferbloatGrade.A_PLUS || grade == BufferbloatGrade.A -> LocalizedText(
                    es = "Excelente control de colas: la latencia apenas aumenta bajo carga máxima (+${String.format(Locale.US, "%.1f", worstAdded)} ms). Apto para llamadas, streaming y gaming sin microcortes.",
                    en = "Excellent queue control: latency barely inflates under peak load (+${String.format(Locale.US, "%.1f", worstAdded)} ms). Ideal for calls, streaming, and gaming.",
                )
                grade == BufferbloatGrade.B -> LocalizedText(
                    es = "Bufferbloat moderado (+${String.format(Locale.US, "%.1f", worstAdded)} ms). Puede haber leves picos de jitter cuando otra app descarga archivos pesados.",
                    en = "Moderate bufferbloat (+${String.format(Locale.US, "%.1f", worstAdded)} ms). Minor jitter spikes may occur during heavy concurrent transfers.",
                )
                else -> LocalizedText(
                    es = "Saturación de cola detectada (+${String.format(Locale.US, "%.1f", worstAdded)} ms bajo carga). Activa QoS / SQM (CAKE o fq_codel) en tu router para eliminar microcortes y picos de ping.",
                    en = "Queue saturation (bufferbloat) detected (+${String.format(Locale.US, "%.1f", worstAdded)} ms under load). Enable QoS / SQM (CAKE or fq_codel) on your router to prevent lag spikes.",
                )
            }

            return BufferbloatResult(
                baselinePingMs = baselinePingMs,
                downloadAvgPingMs = dlAvg,
                downloadPeakPingMs = dlPeak,
                downloadAddedMs = dlAdded,
                uploadAvgPingMs = ulAvg,
                uploadPeakPingMs = ulPeak,
                uploadAddedMs = ulAdded,
                gatewayBaselineMs = gatewayBaselineMs,
                gatewayDownloadAvgMs = gwDlAvg,
                gatewayUploadAvgMs = gwUlAvg,
                grade = grade,
                diagnosticMessage = diagnostic,
                isMeasuring = isMeasuring,
            )
        }
    }
}
