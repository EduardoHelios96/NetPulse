package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.CaptivePortalUiState
import com.example.model.CaptivePortalVerdict
import com.example.model.DiagnosticSeverity
import com.example.model.DnsLeakUiState
import com.example.model.DnsLeakVerdict
import com.example.model.FirewallAppFilter
import com.example.model.FirewallUiState
import com.example.model.MitigationUiState
import com.example.model.TlsAuditUiState
import com.example.model.TlsTrustStatus
import com.example.ui.components.CyberCard
import com.example.ui.components.LocalFirewallCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TransparentScopeNotice
import com.example.ui.components.severityColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale

@Composable
fun MitigationScreen(
    state: MitigationUiState,
    dnsLeakState: DnsLeakUiState,
    tlsAuditState: TlsAuditUiState,
    captivePortalState: CaptivePortalUiState,
    firewallState: FirewallUiState,
    onToggleWifiLock: (Boolean) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onRefreshLink: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onRunDnsLeakAudit: () -> Unit,
    onUpdateTlsHosts: (String, String) -> Unit,
    onRunTlsAudit: () -> Unit,
    onRunCaptivePortalCheck: () -> Unit,
    onToggleFirewallMaster: (Boolean) -> Unit,
    onFirewallSearchChange: (String) -> Unit,
    onFirewallFilterChange: (FirewallAppFilter) -> Unit,
    onToggleFirewallAppBlocked: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mitigation_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Non-root transparency notice
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                TransparentScopeNotice(
                    title = strings.noRootTransparencyTitle,
                    body = strings.noRootTransparencyBody,
                )
            }
        }

        // Active Stabilizer Card (WifiLock + Keep-Alive)
        item {
            CyberCard(
                modifier = Modifier.widthIn(max = 760.dp),
                borderColor = if (state.wifiLockActive) telemetry.emerald.copy(alpha = 0.55f) else telemetry.cardBorder,
            ) {
                SectionHeader(
                    title = strings.mitigationTitle,
                    subtitle = strings.mitigationSubtitle,
                    icon = Icons.Rounded.Shield,
                    trailing = {
                        StatusPill(
                            label = if (state.wifiLockActive) {
                                if (isEnglish) "LOCK ACTIVE" else "LOCK ACTIVO"
                            } else {
                                if (isEnglish) "STANDBY" else "EN ESPERA"
                            },
                            color = if (state.wifiLockActive) telemetry.emerald else telemetry.textMuted,
                        )
                    },
                )

                // Low Latency WifiLock row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = if (state.wifiLockActive) telemetry.emerald else telemetry.cyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.lowLatencyModeTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.lowLatencyModeDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.wifiLockModeLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.wifiLockActive) telemetry.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.wifiLockActive,
                        onCheckedChange = onToggleWifiLock,
                        modifier = Modifier.testTag("mitigation_wifilock_switch"),
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = telemetry.gridLine,
                )

                // Lightweight Keep-Alive row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.NetworkPing,
                                contentDescription = null,
                                tint = if (state.keepAliveActive) telemetry.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.keepAliveTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.keepAliveDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.keepAliveActive || state.keepAliveHeartbeatsSent > 0) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val latLabel = state.lastKeepAliveLatencyMs?.let {
                                String.format(Locale.US, " · %.1f ms", it)
                            } ?: ""
                            Text(
                                text = if (isEnglish) {
                                    "Heartbeats: ${state.keepAliveHeartbeatsSent}$latLabel"
                                } else {
                                    "Pulsos enviados: ${state.keepAliveHeartbeatsSent}$latLabel"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = telemetry.cyan,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.keepAliveActive,
                        onCheckedChange = onToggleKeepAlive,
                        modifier = Modifier.testTag("mitigation_keepalive_switch"),
                    )
                }
            }
        }

        // Link & Socket Refresh Card
        item {
            CyberCard(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.linkRefreshTitle,
                    subtitle = strings.linkRefreshDesc,
                    icon = Icons.Rounded.Refresh,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRefreshLink,
                        enabled = !state.isRefreshingLink,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mitigation_refresh_link_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                    ) {
                        if (state.isRefreshingLink) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.linkRefreshCta,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                state.lastLinkRefreshLabel?.let { time ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isEnglish) "Last link refresh: $time" else "Último refresco de enlace: $time",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = telemetry.emerald,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenNetworkSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mitigation_open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.openDnsSettingsCta)
                }
            }
        }

        // DNS Leak Audit Card
        item {
            val verdictColor = when (dnsLeakState.verdict) {
                DnsLeakVerdict.NO_LEAK_PRIVATE_DNS -> telemetry.emerald
                DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK -> telemetry.amber
                DnsLeakVerdict.ERROR -> telemetry.red
                DnsLeakVerdict.IDLE -> telemetry.textMuted
            }
            val verdictLabel = when (dnsLeakState.verdict) {
                DnsLeakVerdict.NO_LEAK_PRIVATE_DNS -> if (isEnglish) "PRIVATE DNS OK" else "SIN FUGA / DoT"
                DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK -> if (isEnglish) "ISP / UDP 53 RISK" else "POSIBLE FUGA ISP"
                DnsLeakVerdict.ERROR -> if (isEnglish) "ERROR" else "SIN RESPUESTA"
                DnsLeakVerdict.IDLE -> if (isEnglish) "READY" else "LISTO"
            }

            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("shield_dns_leak_card"),
                borderColor = if (dnsLeakState.verdict == DnsLeakVerdict.IDLE) telemetry.cardBorder else verdictColor.copy(alpha = 0.55f),
            ) {
                SectionHeader(
                    title = strings.dnsLeakCardTitle,
                    subtitle = strings.dnsLeakCardSubtitle,
                    icon = Icons.Rounded.Policy,
                    trailing = {
                        StatusPill(label = verdictLabel, color = verdictColor)
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.declaredDnsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (dnsLeakState.declaredDnsServers.isEmpty()) {
                                "--"
                            } else {
                                dnsLeakState.declaredDnsServers.joinToString(", ")
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = telemetry.cyan,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.privateDnsDotLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val dotText = if (dnsLeakState.isPrivateDnsActive) {
                            val host = dnsLeakState.privateDnsServerName?.takeIf { it.isNotBlank() }
                            if (host != null) "${strings.privateDnsActiveText} ($host)" else strings.privateDnsActiveText
                        } else {
                            strings.privateDnsInactiveText
                        }
                        Text(
                            text = dotText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (dnsLeakState.isPrivateDnsActive) telemetry.emerald else telemetry.amber,
                        )
                    }
                }

                if (dnsLeakState.detectedPublicIp != null || dnsLeakState.detectedEdgeLocation != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val edgeSuffix = dnsLeakState.detectedEdgeLocation?.let { " · Edge $it" }.orEmpty()
                    Text(
                        text = if (isEnglish) {
                            "Public Trace IP: ${dnsLeakState.detectedPublicIp ?: "--"}$edgeSuffix"
                        } else {
                            "IP de trazo público: ${dnsLeakState.detectedPublicIp ?: "--"}$edgeSuffix"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                dnsLeakState.diagnosticSummary?.takeIf { it.es.isNotBlank() }?.let { summary ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = verdictColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = summary.get(isEnglish),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                dnsLeakState.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = err.get(isEnglish),
                        style = MaterialTheme.typography.bodySmall,
                        color = telemetry.red,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRunDnsLeakAudit,
                    enabled = !dnsLeakState.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shield_run_dns_leak_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                ) {
                    if (dnsLeakState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.runDnsLeakCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (!dnsLeakState.isPrivateDnsActive || dnsLeakState.verdict == DnsLeakVerdict.ISP_EXPOSED_POSSIBLE_LEAK) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, telemetry.cardBorder),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = strings.dnsLeakGuideTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = telemetry.cyan,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.dnsLeakGuideBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // SSL/TLS Integrity Checker (Anti-MitM) Card
        item {
            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("shield_tls_audit_card"),
            ) {
                SectionHeader(
                    title = strings.tlsAuditCardTitle,
                    subtitle = strings.tlsAuditCardSubtitle,
                    icon = Icons.Rounded.Lock,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = tlsAuditState.primaryHostInput,
                        onValueChange = { onUpdateTlsHosts(it, tlsAuditState.secondaryHostInput) },
                        label = { Text(strings.tlsPrimaryHostLabel, maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shield_tls_host1_input"),
                    )
                    OutlinedTextField(
                        value = tlsAuditState.secondaryHostInput,
                        onValueChange = { onUpdateTlsHosts(tlsAuditState.primaryHostInput, it) },
                        label = { Text(strings.tlsSecondaryHostLabel, maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shield_tls_host2_input"),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRunTlsAudit,
                    enabled = !tlsAuditState.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shield_run_tls_audit_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                ) {
                    if (tlsAuditState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.runTlsAuditCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (tlsAuditState.results.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tlsAuditState.results.forEach { res ->
                            val statusColor = when (res.trustStatus) {
                                TlsTrustStatus.TRUSTED -> telemetry.emerald
                                TlsTrustStatus.UNTRUSTED_OR_MITM -> telemetry.red
                                TlsTrustStatus.CONNECTION_ERROR -> telemetry.amber
                            }
                            val badgeLabel = when (res.trustStatus) {
                                TlsTrustStatus.TRUSTED -> strings.tlsTrustedBadge
                                TlsTrustStatus.UNTRUSTED_OR_MITM -> strings.tlsUntrustedBadge
                                TlsTrustStatus.CONNECTION_ERROR -> strings.tlsErrorBadge
                            }
                            val statusIcon = when (res.trustStatus) {
                                TlsTrustStatus.TRUSTED -> Icons.Rounded.VerifiedUser
                                TlsTrustStatus.UNTRUSTED_OR_MITM -> Icons.Rounded.GppBad
                                TlsTrustStatus.CONNECTION_ERROR -> Icons.Rounded.Warning
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = statusColor.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = statusIcon,
                                                contentDescription = null,
                                                tint = statusColor,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = res.hostUrl,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        StatusPill(label = badgeLabel, color = statusColor)
                                    }

                                    if (res.issuerOrganization != null || res.expiresAtLabel != null || res.protocolVersion != null) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            res.issuerOrganization?.let { issuer ->
                                                Column(modifier = Modifier.weight(1.3f)) {
                                                    Text(
                                                        text = strings.tlsIssuerLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = issuer,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = telemetry.cyan,
                                                    )
                                                }
                                            }
                                            res.expiresAtLabel?.let { exp ->
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = strings.tlsExpiresLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = exp,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (res.isExpiringSoon) telemetry.amber else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                            res.protocolVersion?.let { proto ->
                                                Column(modifier = Modifier.weight(0.7f)) {
                                                    Text(
                                                        text = strings.tlsProtocolLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = proto,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = telemetry.emerald,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = res.detailMessage.get(isEnglish),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Captive Portal & Proxy/MITM Scanner Card
        item {
            val portalColor = when (captivePortalState.verdict) {
                CaptivePortalVerdict.CLEAN_DIRECT -> telemetry.emerald
                CaptivePortalVerdict.CAPTIVE_PORTAL_DETECTED -> telemetry.amber
                CaptivePortalVerdict.PROXY_ROUTED -> telemetry.red
                CaptivePortalVerdict.OFFLINE_OR_ERROR -> telemetry.red
                CaptivePortalVerdict.IDLE -> telemetry.textMuted
            }
            val portalBadge = when (captivePortalState.verdict) {
                CaptivePortalVerdict.CLEAN_DIRECT -> if (isEnglish) "DIRECT 204" else "DIRECTO 204"
                CaptivePortalVerdict.CAPTIVE_PORTAL_DETECTED -> if (isEnglish) "CAPTIVE PORTAL" else "PORTAL CAUTIVO"
                CaptivePortalVerdict.PROXY_ROUTED -> if (isEnglish) "PROXY ACTIVE" else "PROXY ACTIVO"
                CaptivePortalVerdict.OFFLINE_OR_ERROR -> if (isEnglish) "OFFLINE" else "SIN RESPUESTA"
                CaptivePortalVerdict.IDLE -> if (isEnglish) "READY" else "LISTO"
            }

            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("shield_captive_portal_card"),
                borderColor = if (captivePortalState.verdict == CaptivePortalVerdict.IDLE) {
                    telemetry.cardBorder
                } else {
                    portalColor.copy(alpha = 0.55f)
                },
            ) {
                SectionHeader(
                    title = strings.captivePortalCardTitle,
                    subtitle = strings.captivePortalCardSubtitle,
                    icon = Icons.Rounded.Public,
                    trailing = {
                        StatusPill(label = portalBadge, color = portalColor)
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.systemProxyLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = captivePortalState.proxyHostPort ?: strings.noProxyConfiguredText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (captivePortalState.proxyHostPort != null) telemetry.amber else telemetry.emerald,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.httpProbeCodeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val codeDisplay = captivePortalState.httpStatusCode?.let { "HTTP $it" } ?: "--"
                        Text(
                            text = codeDisplay,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = when (captivePortalState.httpStatusCode) {
                                204 -> telemetry.emerald
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> telemetry.amber
                            },
                        )
                    }
                }

                captivePortalState.redirectLocation?.let { loc ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${strings.redirectTargetLabel}: ${captivePortalState.redirectDomain ?: loc}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = telemetry.amber,
                    )
                    if (captivePortalState.redirectDomain != null && loc != captivePortalState.redirectDomain) {
                        Text(
                            text = loc,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                captivePortalState.diagnosticSummary?.takeIf { it.es.isNotBlank() }?.let { summary ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = portalColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, portalColor.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = summary.get(isEnglish),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRunCaptivePortalCheck,
                    enabled = !captivePortalState.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shield_run_captive_portal_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = telemetry.cyan),
                ) {
                    if (captivePortalState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.runCaptivePortalCta,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // Local Per-App Firewall (No Root VpnService)
        item {
            LocalFirewallCard(
                state = firewallState,
                onToggleMaster = onToggleFirewallMaster,
                onSearchChange = onFirewallSearchChange,
                onSelectFilter = onFirewallFilterChange,
                onToggleAppBlocked = onToggleFirewallAppBlocked,
                modifier = Modifier.widthIn(max = 760.dp),
            )
        }

        // Interactive Troubleshooting Wizard Section
        item {
            Column(modifier = Modifier.widthIn(max = 760.dp)) {
                SectionHeader(
                    title = strings.wizardTitle,
                    subtitle = strings.wizardSubtitle,
                    icon = Icons.Rounded.Build,
                )
            }
        }

        items(state.recommendations, key = { it.id }) { rec ->
            val color = severityColor(rec.severity)
            val icon = when (rec.severity) {
                DiagnosticSeverity.OK -> Icons.Rounded.CheckCircle
                DiagnosticSeverity.INFO -> Icons.Rounded.Info
                DiagnosticSeverity.WARNING -> Icons.Rounded.Warning
                DiagnosticSeverity.CRITICAL -> Icons.Rounded.Error
            }
            CyberCard(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .testTag("wizard_rec_${rec.id}"),
                borderColor = color.copy(alpha = 0.5f),
                containerColor = color.copy(alpha = 0.06f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = rec.causeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = color,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = rec.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = rec.actionHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = telemetry.cyan,
                )
            }
        }
    }
}
