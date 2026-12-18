package com.example.data

import android.content.Context
import com.example.model.DiagnosticSeverity
import com.example.model.LanAnomalyAlert
import com.example.model.LanDevice
import com.example.model.LocalizedText
import org.json.JSONArray
import org.json.JSONObject

data class KnownNetworkSnapshot(
    val knownIps: Set<String>,
    val knownGatewayIp: String?,
    val knownGatewayPorts: Set<Int>,
)

class KnownDevicesRepository(context: Context) {

    private val prefs = context.getSharedPreferences("netpulse_known_lan", Context.MODE_PRIVATE)

    fun evaluateAndTagDevices(
        networkKey: String,
        discovered: List<LanDevice>,
    ): Triple<List<LanDevice>, List<LanAnomalyAlert>, Int> {
        val cleanKey = networkKey.ifBlank { "default_lan" }
        val snapshot = loadSnapshot(cleanKey)
        val alerts = mutableListOf<LanAnomalyAlert>()

        val currentGateway = discovered.firstOrNull { it.isGateway }
        val isFirstBaseline = snapshot.knownIps.isEmpty()

        val taggedDevices = discovered.map { device ->
            val isNew = !isFirstBaseline && !snapshot.knownIps.contains(device.ipAddress)
            device.copy(isNewDevice = isNew)
        }

        if (isFirstBaseline && discovered.isNotEmpty()) {
            saveSnapshot(cleanKey, discovered)
            return Triple(taggedDevices, emptyList(), discovered.size)
        }

        val newDevices = taggedDevices.filter { it.isNewDevice }
        if (newDevices.isNotEmpty()) {
            val preview = newDevices.take(3).joinToString(", ") {
                it.hostname?.let { h -> "${it.ipAddress} ($h)" } ?: it.ipAddress
            }
            alerts += LanAnomalyAlert(
                title = LocalizedText(
                    es = "${newDevices.size} dispositivo(s) nuevo(s) detectado(s)",
                    en = "${newDevices.size} new device(s) detected",
                ),
                detail = LocalizedText(
                    es = "Equipos no registrados previamente en $cleanKey: $preview",
                    en = "Previously unseen hosts on $cleanKey: $preview",
                ),
                severity = DiagnosticSeverity.WARNING,
            )
        }

        if (currentGateway != null && snapshot.knownGatewayIp != null) {
            if (currentGateway.ipAddress != snapshot.knownGatewayIp) {
                alerts += LanAnomalyAlert(
                    title = LocalizedText(
                        es = "Cambio de Gateway detectado",
                        en = "Gateway IP change detected",
                    ),
                    detail = LocalizedText(
                        es = "La puerta de enlace cambió de ${snapshot.knownGatewayIp} a ${currentGateway.ipAddress}. Verifica si cambiaste de router o si existe posible spoofing.",
                        en = "Gateway changed from ${snapshot.knownGatewayIp} to ${currentGateway.ipAddress}. Verify router changes or potential ARP spoofing.",
                    ),
                    severity = DiagnosticSeverity.CRITICAL,
                )
            } else {
                val newlyOpenedGatewayPorts = currentGateway.openPorts.filter {
                    it !in snapshot.knownGatewayPorts && it in listOf(21, 22, 23, 8080)
                }
                if (newlyOpenedGatewayPorts.isNotEmpty()) {
                    alerts += LanAnomalyAlert(
                        title = LocalizedText(
                            es = "Comportamiento anómalo en el Router",
                            en = "Anomalous Router port exposure",
                        ),
                        detail = LocalizedText(
                            es = "El Gateway (${currentGateway.ipAddress}) expuso nuevos puertos: ${newlyOpenedGatewayPorts.joinToString(", ")}.",
                            en = "Gateway (${currentGateway.ipAddress}) exposed new ports: ${newlyOpenedGatewayPorts.joinToString(", ")}.",
                        ),
                        severity = DiagnosticSeverity.CRITICAL,
                    )
                }
            }
        }

        return Triple(taggedDevices, alerts, snapshot.knownIps.size)
    }

    fun trustAllCurrent(networkKey: String, devices: List<LanDevice>): Int {
        val cleanKey = networkKey.ifBlank { "default_lan" }
        saveSnapshot(cleanKey, devices)
        return devices.size
    }

    private fun loadSnapshot(networkKey: String): KnownNetworkSnapshot {
        val raw = prefs.getString("net_$networkKey", null)
            ?: return KnownNetworkSnapshot(emptySet(), null, emptySet())
        return runCatching {
            val obj = JSONObject(raw)
            val ipsArray = obj.optJSONArray("ips") ?: JSONArray()
            val ips = buildSet {
                for (i in 0 until ipsArray.length()) {
                    add(ipsArray.getString(i))
                }
            }
            val gwIp = obj.optString("gatewayIp").takeIf { it.isNotBlank() }
            val gwPortsArr = obj.optJSONArray("gatewayPorts") ?: JSONArray()
            val gwPorts = buildSet {
                for (i in 0 until gwPortsArr.length()) {
                    add(gwPortsArr.getInt(i))
                }
            }
            KnownNetworkSnapshot(ips, gwIp, gwPorts)
        }.getOrElse { KnownNetworkSnapshot(emptySet(), null, emptySet()) }
    }

    private fun saveSnapshot(networkKey: String, devices: List<LanDevice>) {
        val gw = devices.firstOrNull { it.isGateway }
        val obj = JSONObject().apply {
            put("ips", JSONArray(devices.map { it.ipAddress }))
            put("gatewayIp", gw?.ipAddress ?: "")
            put("gatewayPorts", JSONArray(gw?.openPorts ?: emptyList<Int>()))
        }
        prefs.edit().putString("net_$networkKey", obj.toString()).apply()
    }
}
