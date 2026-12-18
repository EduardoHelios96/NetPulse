package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import com.example.model.CaptivePortalUiState
import com.example.model.CaptivePortalVerdict
import com.example.model.DnsLeakUiState
import com.example.model.DnsLeakVerdict
import com.example.model.LocalizedText
import com.example.model.TlsAuditUiState
import com.example.model.TlsHostResult
import com.example.model.TlsTrustStatus
import com.example.model.WifiTelemetryState
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class TraceResponse(
    val publicIp: String?,
    val edgeColo: String?,
    val locationCode: String?,
)

class ShieldSecurityRepository {

    suspend fun runDnsLeakAudit(wifi: WifiTelemetryState): DnsLeakUiState = withContext(Dispatchers.IO) {
        val declared = wifi.dnsServers
        val privateActive = wifi.isPrivateDnsActive
        val privateHost = wifi.privateDnsServerName

        val (directTrace, domainTrace) = coroutineScope {
            val directDeferred = async { fetchTrace("https://1.1.1.1/cdn-cgi/trace") }
            val domainDeferred = async { fetchTrace("https://www.cloudflare.com/cdn-cgi/trace") }
            directDeferred.await() to domainDeferred.await()
        }

        val resolvedGoogleDoH = if (domainTrace == null) {
            probeHttpsEndpoint("https://dns.google/resolve?name=one.one.one.one&type=A")
        } else {
            true
        }

        val bestTrace = domainTrace ?: directTrace
        val verdict = classifyDnsLeak(
            declaredDns = declared,
            isPrivateDnsActive = privateActive,
            privateDnsHost = privateHost,
            traceAvailable = bestTrace != null || resolvedGoogleDoH,
        )

        val summary = buildDnsLeakSummary(
            verdict = verdict,
            declaredDns = declared,
            isPrivateDnsActive = privateActive,
            privateDnsHost = privateHost,
            trace = bestTrace,
            domainTraceSucceeded = domainTrace != null || resolvedGoogleDoH,
        )

        DnsLeakUiState(
            isRunning = false,
            declaredDnsServers = declared,
            isPrivateDnsActive = privateActive,
            privateDnsServerName = privateHost,
            detectedPublicIp = bestTrace?.publicIp,
            detectedEdgeLocation = listOfNotNull(bestTrace?.edgeColo, bestTrace?.locationCode)
                .joinToString(" · ")
                .ifBlank { null },
            domainTraceSucceeded = domainTrace != null || resolvedGoogleDoH,
            verdict = verdict,
            diagnosticSummary = summary,
            errorMessage = if (verdict == DnsLeakVerdict.ERROR) {
                LocalizedText(
                    es = "Sin respuesta de endpoints HTTPS públicos (timeout 4 s). Verifica tu salida a Internet.",
                    en = "No response from public HTTPS trace endpoints (4 s timeout). Check internet access.",
                )
            } else {
                null
            },
        )
    }

    suspend fun runTlsIntegrityCheck(
        primaryInput: String,
        secondaryInput: String,
    ): TlsAuditUiState = withContext(Dispatchers.IO) {
        val url1 = normalizeHttpsUrl(primaryInput, "https://1.1.1.1")
        val url2 = normalizeHttpsUrl(secondaryInput, "https://www.google.com")

        val results = coroutineScope {
            val first = async { inspectSingleHostTls(url1) }
            val second = async { inspectSingleHostTls(url2) }
            listOf(first.await(), second.await())
        }

        TlsAuditUiState(
            primaryHostInput = url1,
            secondaryHostInput = url2,
            isRunning = false,
            results = results,
            errorMessage = null,
        )
    }

    suspend fun runCaptivePortalAndProxyCheck(context: Context): CaptivePortalUiState = withContext(Dispatchers.IO) {
        coroutineScope {
            val proxyDeferred = async { readSystemHttpProxy(context) }
            val probeDeferred = async { probeCaptivePortalGenerate204() }

            val proxyHostPort = proxyDeferred.await()
            val (httpCode, locationHeader, errorMsg) = probeDeferred.await()

            classifyCaptivePortal(
                proxyHostPort = proxyHostPort,
                httpCode = httpCode,
                locationHeader = locationHeader,
                errorDetail = errorMsg,
            )
        }
    }

    private fun readSystemHttpProxy(context: Context): String? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val proxy = cm?.defaultProxy ?: return null
            val host = proxy.host?.takeIf { it.isNotBlank() } ?: return null
            if (proxy.port > 0) "$host:${proxy.port}" else host
        } catch (_: Exception) {
            null
        }
    }

    private data class CaptiveHttpProbeResult(
        val httpCode: Int?,
        val locationHeader: String?,
        val errorMessage: String?,
    )

    private fun probeCaptivePortalGenerate204(): CaptiveHttpProbeResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(CAPTIVE_PORTAL_PROBE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "NetPulseAnalyzer/1.0")
                setRequestProperty("Cache-Control", "no-cache")
            }
            connection.connect()
            val code = connection.responseCode
            val location = connection.getHeaderField("Location")?.takeIf { it.isNotBlank() }
            CaptiveHttpProbeResult(
                httpCode = code,
                locationHeader = location,
                errorMessage = null,
            )
        } catch (e: SocketTimeoutException) {
            CaptiveHttpProbeResult(null, null, e.localizedMessage ?: "Timeout (4 s)")
        } catch (e: UnknownHostException) {
            CaptiveHttpProbeResult(null, null, e.localizedMessage ?: "DNS lookup failed")
        } catch (e: IOException) {
            CaptiveHttpProbeResult(null, null, e.localizedMessage ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            CaptiveHttpProbeResult(null, null, e.localizedMessage ?: e.javaClass.simpleName)
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchTrace(urlStr: String): TraceResponse? {
        var connection: HttpsURLConnection? = null
        return try {
            connection = (URL(urlStr).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "NetPulseAnalyzer/1.0")
            }
            connection.connect()
            val code = connection.responseCode
            if (code in 200..299) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseCloudflareTrace(body)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun probeHttpsEndpoint(urlStr: String): Boolean {
        var connection: HttpsURLConnection? = null
        return try {
            connection = (URL(urlStr).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", "NetPulseAnalyzer/1.0")
            }
            connection.connect()
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun inspectSingleHostTls(urlStr: String): TlsHostResult {
        var connection: HttpsURLConnection? = null
        var negotiatedProtocol: String? = null
        var negotiatedCipher: String? = null

        return try {
            // Standard Android system default SSLSocketFactory & TrustManager only (never trust-all).
            val systemDefaultFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
            val observingFactory = SessionObservingSSLSocketFactory(
                delegate = systemDefaultFactory,
                onHandshake = { protocol, cipher ->
                    negotiatedProtocol = protocol
                    negotiatedCipher = cipher
                },
            )

            connection = (URL(urlStr).openConnection() as HttpsURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                sslSocketFactory = observingFactory
                setRequestProperty("User-Agent", "NetPulseAnalyzer/1.0")
            }

            connection.connect()
            // Force response stream header read to ensure handshake is fully finalized
            connection.responseCode

            val cert = connection.serverCertificates.firstOrNull() as? X509Certificate
            if (cert == null) {
                return TlsHostResult(
                    hostUrl = urlStr,
                    trustStatus = TlsTrustStatus.UNTRUSTED_OR_MITM,
                    protocolVersion = negotiatedProtocol,
                    detailMessage = LocalizedText(
                        es = "Advertencia: el servidor no presentó un certificado X.509 válido.",
                        en = "Warning: server did not present a valid X.509 certificate.",
                    ),
                )
            }

            val issuerDn = cert.issuerX500Principal?.name.orEmpty()
            val issuerOrg = extractIssuerOrg(issuerDn)
            val notAfter = cert.notAfter
            val expiresLabel = formatUtcDate(notAfter)
            val millisRemaining = notAfter.time - System.currentTimeMillis()
            val isExpiringSoon = millisRemaining in 0L..(30L * 24L * 3600L * 1000L)

            val detail = LocalizedText(
                es = if (isExpiringSoon) {
                    "Cadena X.509 verificada por Android (atención: el certificado expira en menos de 30 días)."
                } else {
                    "Certificado validado correctamente contra el almacén de confianza del sistema sin señales de interceptación MitM."
                },
                en = if (isExpiringSoon) {
                    "X.509 chain verified by Android (notice: certificate expires within 30 days)."
                } else {
                    "Certificate verified cleanly against Android's system trust store with no signs of MitM interception."
                },
            )

            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.TRUSTED,
                protocolVersion = negotiatedProtocol ?: "TLS",
                cipherSuite = negotiatedCipher,
                issuerOrganization = issuerOrg,
                issuerDistinguishedName = issuerDn.take(120),
                expiresAtLabel = expiresLabel,
                isExpiringSoon = isExpiringSoon,
                detailMessage = detail,
            )
        } catch (e: SSLPeerUnverifiedException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.UNTRUSTED_OR_MITM,
                protocolVersion = negotiatedProtocol,
                detailMessage = LocalizedText(
                    es = "Advertencia: identidad del certificado no coincide con el host (posible proxy o interceptación SSL): ${e.localizedMessage ?: "SSLPeerUnverified"}",
                    en = "Warning: certificate identity mismatch (possible proxy or SSL interception): ${e.localizedMessage ?: "SSLPeerUnverified"}",
                ),
            )
        } catch (e: SSLHandshakeException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.UNTRUSTED_OR_MITM,
                protocolVersion = negotiatedProtocol,
                detailMessage = LocalizedText(
                    es = "Advertencia: posible proxy corporativo, portal cautivo o interceptación SSL/MitM (${e.localizedMessage ?: "SSLHandshakeException"}).",
                    en = "Warning: possible captive portal, proxy, or SSL/MitM interception (${e.localizedMessage ?: "SSLHandshakeException"}).",
                ),
            )
        } catch (e: CertificateException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.UNTRUSTED_OR_MITM,
                protocolVersion = negotiatedProtocol,
                detailMessage = LocalizedText(
                    es = "Advertencia: certificado rechazado o no confiable (${e.localizedMessage ?: "CertificateException"}).",
                    en = "Warning: untrusted or invalid certificate (${e.localizedMessage ?: "CertificateException"}).",
                ),
            )
        } catch (e: SocketTimeoutException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.CONNECTION_ERROR,
                detailMessage = LocalizedText(
                    es = "Tiempo de espera agotado (4 s) conectando por HTTPS a $urlStr.",
                    en = "Connection timed out (4 s) establishing HTTPS to $urlStr.",
                ),
            )
        } catch (e: UnknownHostException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.CONNECTION_ERROR,
                detailMessage = LocalizedText(
                    es = "No se pudo resolver el dominio (${e.localizedMessage ?: urlStr}). Verifica DNS/Internet.",
                    en = "DNS lookup failed for host (${e.localizedMessage ?: urlStr}). Check DNS/Internet.",
                ),
            )
        } catch (e: IOException) {
            TlsHostResult(
                hostUrl = urlStr,
                trustStatus = TlsTrustStatus.CONNECTION_ERROR,
                detailMessage = LocalizedText(
                    es = "Sin conexión o error de red: ${e.localizedMessage ?: e.javaClass.simpleName}",
                    en = "Offline or network error: ${e.localizedMessage ?: e.javaClass.simpleName}",
                ),
            )
        } finally {
            connection?.disconnect()
        }
    }

    private class SessionObservingSSLSocketFactory(
        private val delegate: SSLSocketFactory,
        private val onHandshake: (protocol: String?, cipher: String?) -> Unit,
    ) : SSLSocketFactory() {

        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
            attachObserver(delegate.createSocket(s, host, port, autoClose))

        override fun createSocket(host: String?, port: Int): Socket =
            attachObserver(delegate.createSocket(host, port))

        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            attachObserver(delegate.createSocket(host, port, localHost, localPort))

        override fun createSocket(host: InetAddress?, port: Int): Socket =
            attachObserver(delegate.createSocket(host, port))

        override fun createSocket(
            address: InetAddress?,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int,
        ): Socket = attachObserver(delegate.createSocket(address, port, localAddress, localPort))

        private fun attachObserver(socket: Socket): Socket {
            if (socket is SSLSocket) {
                socket.addHandshakeCompletedListener { event ->
                    onHandshake(event.session?.protocol, event.session?.cipherSuite)
                }
            }
            return socket
        }
    }

    companion object {
        private const val TIMEOUT_MS = 4000

        fun parseCloudflareTrace(body: String): TraceResponse {
            val map = mutableMapOf<String, String>()
            body.lineSequence().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0 && idx < line.length - 1) {
                    map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
            return TraceResponse(
                publicIp = map["ip"],
                edgeColo = map["colo"],
                locationCode = map["loc"],
            )
        }

        fun classifyDnsLeak(
            declaredDns: List<String>,
            isPrivateDnsActive: Boolean,
            privateDnsHost: String?,
            traceAvailable: Boolean,
        ): DnsLeakVerdict {
            if (!traceAvailable) return DnsLeakVerdict.ERROR
            if (isPrivateDnsActive) return DnsLeakVerdict.NO_LEAK_PRIVATE_DNS
            return DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK
        }

        fun buildDnsLeakSummary(
            verdict: DnsLeakVerdict,
            declaredDns: List<String>,
            isPrivateDnsActive: Boolean,
            privateDnsHost: String?,
            trace: TraceResponse?,
            domainTraceSucceeded: Boolean,
        ): LocalizedText {
            val dnsText = if (declaredDns.isEmpty()) "--" else declaredDns.joinToString(", ")
            return when (verdict) {
                DnsLeakVerdict.NO_LEAK_PRIVATE_DNS -> {
                    val hostLabel = privateDnsHost?.takeIf { it.isNotBlank() } ?: "Automático / DoT"
                    val coloNote = trace?.edgeColo?.let { " (Edge $it)" }.orEmpty()
                    LocalizedText(
                        es = "Sin fuga aparente / DNS Privado activo ($hostLabel). Tus consultas DNS salen cifradas vía TLS (puerto 853)$coloNote.",
                        en = "No apparent leak / Private DNS active ($hostLabel). DNS queries are encrypted via TLS (port 853)$coloNote.",
                    )
                }
                DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK -> {
                    val hasLocalRouterDns = declaredDns.any {
                        it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.")
                    }
                    val domainNoteEs = if (domainTraceSucceeded) {
                        "La resolución de dominio alcanzó el nodo ${trace?.edgeColo ?: "público"}."
                    } else {
                        "Solo respondió la IP directa."
                    }
                    val domainNoteEn = if (domainTraceSucceeded) {
                        "Domain trace reached edge ${trace?.edgeColo ?: "node"}."
                    } else {
                        "Only direct IP trace responded."
                    }
                    if (hasLocalRouterDns) {
                        LocalizedText(
                            es = "Posible exposición al ISP: Android usa el DNS del router/ISP ($dnsText) sin DNS Privado (DoT). $domainNoteEs Activa DoT abajo.",
                            en = "Possible ISP exposure: Android uses router/ISP DNS ($dnsText) without Private DNS (DoT). $domainNoteEn Enable DoT below.",
                        )
                    } else {
                        LocalizedText(
                            es = "Posible exposición al ISP / red Wi-Fi: aunque declaras $dnsText, el DNS Privado (DoT) está desactivado y UDP/53 viaja en texto plano. $domainNoteEs",
                            en = "Possible ISP / Wi-Fi exposure: although $dnsText is configured, Private DNS (DoT) is off and port 53 traffic is unencrypted. $domainNoteEn",
                        )
                    }
                }
                DnsLeakVerdict.ERROR -> LocalizedText(
                    es = "No se pudo completar la verificación remota (sin Internet o timeout de 4 s). DNS declarados: $dnsText.",
                    en = "Could not complete remote check (offline or 4 s timeout). Declared DNS: $dnsText.",
                )
                DnsLeakVerdict.IDLE -> LocalizedText("", "")
            }
        }

        fun normalizeHttpsUrl(raw: String, fallback: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return fallback
            return when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.removePrefix("http://")
                else -> "https://$trimmed"
            }
        }

        fun extractIssuerOrg(issuerDn: String): String {
            if (issuerDn.isBlank()) return "Unknown CA"
            val parts = issuerDn.split(',').map { it.trim() }
            val org = parts.firstOrNull { it.startsWith("O=", ignoreCase = true) }
                ?.substringAfter('=')
                ?.trim()
                ?.removeSurrounding("\"")
            if (!org.isNullOrBlank()) return org
            val cn = parts.firstOrNull { it.startsWith("CN=", ignoreCase = true) }
                ?.substringAfter('=')
                ?.trim()
                ?.removeSurrounding("\"")
            return cn?.takeIf { it.isNotBlank() } ?: issuerDn.take(48)
        }

        private const val CAPTIVE_PORTAL_PROBE_URL = "http://connectivitycheck.gstatic.com/generate_204"

        fun extractLocationDomain(location: String?): String? {
            if (location.isNullOrBlank()) return null
            return try {
                val uri = URI(location.trim())
                uri.host?.takeIf { it.isNotBlank() } ?: location.trim().take(80)
            } catch (_: Exception) {
                location.trim().take(80)
            }
        }

        fun classifyCaptivePortal(
            proxyHostPort: String?,
            httpCode: Int?,
            locationHeader: String?,
            errorDetail: String?,
        ): CaptivePortalUiState {
            val redirectDomain = extractLocationDomain(locationHeader)
            val isRedirectOrPortalPage = httpCode in listOf(200, 301, 302, 303, 307, 308)

            val verdict = when {
                isRedirectOrPortalPage -> CaptivePortalVerdict.CAPTIVE_PORTAL_DETECTED
                !proxyHostPort.isNullOrBlank() -> CaptivePortalVerdict.PROXY_ROUTED
                httpCode == 204 -> CaptivePortalVerdict.CLEAN_DIRECT
                else -> CaptivePortalVerdict.OFFLINE_OR_ERROR
            }

            val summary = when (verdict) {
                CaptivePortalVerdict.CLEAN_DIRECT -> LocalizedText(
                    es = "Acceso directo a Internet verificado (HTTP 204). Sin portal cautivo ni proxy HTTP activo en el sistema.",
                    en = "Direct internet access verified (HTTP 204). No captive portal or active system HTTP proxy detected.",
                )
                CaptivePortalVerdict.CAPTIVE_PORTAL_DETECTED -> {
                    val destEs = redirectDomain?.let { " → redirige a '$it'" }.orEmpty()
                    val destEn = redirectDomain?.let { " → redirects to '$it'" }.orEmpty()
                    val proxyNoteEs = proxyHostPort?.let { " Además hay un proxy configurado ($it)." }.orEmpty()
                    val proxyNoteEn = proxyHostPort?.let { " System proxy ($it) is also active." }.orEmpty()
                    LocalizedText(
                        es = "Portal cautivo o redirección HTTP detectada (código $httpCode$destEs).$proxyNoteEs Inicia sesión en el portal Wi-Fi o desconfía si estás en red doméstica.",
                        en = "Captive portal or HTTP redirect detected (status $httpCode$destEn).$proxyNoteEn Sign in to the Wi-Fi portal or investigate if on a home network.",
                    )
                }
                CaptivePortalVerdict.PROXY_ROUTED -> LocalizedText(
                    es = "Tráfico enrutado mediante proxy HTTP del sistema ($proxyHostPort)${httpCode?.let { " · HTTP $it" }.orEmpty()}. Verifica que este proxy sea legítimo y no una inspección corporativa o MitM no autorizada.",
                    en = "Traffic is routed through a system HTTP proxy ($proxyHostPort)${httpCode?.let { " · HTTP $it" }.orEmpty()}. Verify this proxy is intentional and not unauthorized traffic inspection.",
                )
                CaptivePortalVerdict.OFFLINE_OR_ERROR -> LocalizedText(
                    es = "No se pudo completar la prueba HTTP 204${httpCode?.let { " (código $it)" }.orEmpty()}${errorDetail?.let { ": $it" }.orEmpty()}. Verifica conectividad o portal bloqueado.",
                    en = "Could not complete HTTP 204 check${httpCode?.let { " (status $it)" }.orEmpty()}${errorDetail?.let { ": $it" }.orEmpty()}. Verify internet connectivity.",
                )
                CaptivePortalVerdict.IDLE -> LocalizedText("", "")
            }

            return CaptivePortalUiState(
                isRunning = false,
                proxyHostPort = proxyHostPort,
                httpStatusCode = httpCode,
                redirectLocation = locationHeader,
                redirectDomain = redirectDomain,
                verdict = verdict,
                diagnosticSummary = summary,
                errorMessage = if (verdict == CaptivePortalVerdict.OFFLINE_OR_ERROR && errorDetail != null) {
                    LocalizedText(errorDetail, errorDetail)
                } else {
                    null
                },
            )
        }

        private fun formatUtcDate(date: Date): String {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return sdf.format(date)
        }
    }
}
