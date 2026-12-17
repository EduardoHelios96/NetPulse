package com.example.data

import com.example.model.SpeedTestPhase
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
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
    val errorMessage: String? = null,
)

class SpeedTestRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun runSpeedTest(
        downloadUrl: String,
        uploadUrl: String,
        durationSeconds: Int = 10,
    ): Flow<SpeedTestProgress> = channelFlow {
        val durationNs = durationSeconds * 1_000_000_000L

        // Phase 1: Baseline Ping
        send(SpeedTestProgress(phase = SpeedTestPhase.PING, progressFraction = 0.05f, liveSpeedMbps = 0.0))
        val pingMs = measureBaselinePing(downloadUrl)
            ?: throw IOException("No se pudo conectar al servidor de prueba ($downloadUrl).")

        send(
            SpeedTestProgress(
                phase = SpeedTestPhase.DOWNLOAD,
                progressFraction = 0f,
                liveSpeedMbps = 0.0,
                pingMs = pingMs,
            ),
        )

        // Phase 2: Download Test (Fixed duration HTTP streaming)
        var downloadBytesTotal = 0L
        val dlStartNs = System.nanoTime()
        var lastEmitNs = dlStartNs
        val buffer = ByteArray(32 * 1024)

        while (isActive && (System.nanoTime() - dlStartNs) < durationNs) {
            val request = Request.Builder()
                .url(downloadUrl)
                .header("Cache-Control", "no-cache")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Error HTTP ${response.code} en prueba de descarga.")
                }
                val stream = response.body?.byteStream()
                    ?: throw IOException("Respuesta vacía del servidor de descarga.")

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
                                ),
                            )
                            lastEmitNs = nowNs
                        }
                    }
                }
            }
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
            ),
        )

        // Phase 3: Upload Test (Fixed duration HTTP streaming with 512 KB slices)
        val uploadBytesTotal = AtomicLong(0L)
        val ulStartNs = System.nanoTime()
        val ulLastEmitNs = AtomicLong(ulStartNs)
        val uploadSliceSize = 512_000L
        val uploadChunk = Random.nextBytes(32 * 1024)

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
                    throw IOException("Error HTTP ${response.code} en prueba de subida.")
                }
            }
        }

        val totalUlSec = ((System.nanoTime() - ulStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
        val finalUploadMbps = (uploadBytesTotal.get() * 8.0) / (totalUlSec * 1_000_000.0)

        send(
            SpeedTestProgress(
                phase = SpeedTestPhase.COMPLETED,
                progressFraction = 1f,
                liveSpeedMbps = finalUploadMbps,
                pingMs = pingMs,
                downloadMbps = finalDownloadMbps,
                uploadMbps = finalUploadMbps,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun measureBaselinePing(urlString: String): Double? {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port != -1) uri.port else if (uri.scheme == "https") 443 else 80

        val samples = mutableListOf<Double>()
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
        repeat(5) {
            runCatching {
                val startNs = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), 2500)
                }
                samples += ((System.nanoTime() - startNs) / 1_000_000.0)
            }
        }
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        return sorted[sorted.size / 2]
    }
}
