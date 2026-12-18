package com.example.data

import java.net.Inet4Address
import java.net.NetworkInterface

data class GatewayResolution(
    val gatewayIp: String,
    val isEstimated: Boolean,
    val isValid: Boolean,
)

object NetworkAddressUtils {

    const val UNKNOWN_IP_PLACEHOLDER = "---.---.---.---"
    const val UNKNOWN_SUBNET_PLACEHOLDER = "---.---.---.0/24"

    private val ipv4Regex = Regex(
        "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$",
    )

    fun isValidUsableIpv4(ip: String?): Boolean {
        val candidate = ip?.trim() ?: return false
        if (candidate.isEmpty() ||
            candidate == UNKNOWN_IP_PLACEHOLDER ||
            candidate == "0.0.0.0" ||
            candidate == "255.255.255.255" ||
            candidate == "127.0.0.1"
        ) {
            return false
        }
        return ipv4Regex.matches(candidate)
    }

    fun isSameSlash24Subnet(ipA: String?, ipB: String?): Boolean {
        if (!isValidUsableIpv4(ipA) || !isValidUsableIpv4(ipB)) return false
        val a = ipA!!.trim().substringBeforeLast('.')
        val b = ipB!!.trim().substringBeforeLast('.')
        return a == b
    }

    fun deriveSubnetCidr(localIp: String?): String {
        if (!isValidUsableIpv4(localIp)) return UNKNOWN_SUBNET_PLACEHOLDER
        val prefix = localIp!!.trim().substringBeforeLast('.')
        return "$prefix.0/24"
    }

    /**
     * Resolves the effective IPv4 Gateway cleanly when Android LinkProperties reports 0.0.0.0 or null:
     * 1. First valid non-zero IPv4 route gateway.
     * 2. First IPv4 DNS server belonging to the same /24 subnet as localIp.
     * 3. Fallback /24 gateway (.1) derived from localIp (e.g. 10.0.2.16 -> 10.0.2.1).
     */
    fun resolveEffectiveGateway(
        routeGateways: List<String?>,
        dnsServers: List<String>,
        localIp: String?,
    ): GatewayResolution {
        val directGateway = routeGateways.firstOrNull { isValidUsableIpv4(it) }?.trim()
        if (directGateway != null) {
            return GatewayResolution(
                gatewayIp = directGateway,
                isEstimated = false,
                isValid = true,
            )
        }

        val cleanLocal = localIp?.trim()?.takeIf { isValidUsableIpv4(it) }
        val sameSubnetDns = if (cleanLocal != null) {
            dnsServers.firstOrNull { dns ->
                isValidUsableIpv4(dns) && dns.trim() != cleanLocal && isSameSlash24Subnet(cleanLocal, dns)
            }?.trim()
        } else {
            null
        }
        if (sameSubnetDns != null) {
            return GatewayResolution(
                gatewayIp = sameSubnetDns,
                isEstimated = true,
                isValid = true,
            )
        }

        if (cleanLocal != null) {
            val prefix = cleanLocal.substringBeforeLast('.')
            val derivedGateway = "$prefix.1"
            if (derivedGateway != cleanLocal) {
                return GatewayResolution(
                    gatewayIp = derivedGateway,
                    isEstimated = true,
                    isValid = true,
                )
            }
        }

        return GatewayResolution(
            gatewayIp = UNKNOWN_IP_PLACEHOLDER,
            isEstimated = false,
            isValid = false,
        )
    }

    fun findActiveDeviceIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && isValidUsableIpv4(it.hostAddress) }
                ?.hostAddress
        }.getOrNull()
    }
}
