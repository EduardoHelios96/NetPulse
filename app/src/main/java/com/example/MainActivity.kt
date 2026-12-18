package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.configureAppCheck
import com.example.i18n.AppLanguage
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor
import com.example.ui.components.AiDiagnosticSheet
import com.example.ui.components.StatusPill
import com.example.ui.screens.LanScannerScreen
import com.example.ui.screens.MitigationScreen
import com.example.ui.screens.NetworkProbesScreen
import com.example.ui.screens.SpeedTrafficScreen
import com.example.ui.screens.WifiMonitorScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.NetPulseTheme
import com.example.viewmodel.NetPulseViewModel

private enum class NetPulseDestination(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    WIFI(Icons.Rounded.Wifi, Icons.Outlined.Wifi),
    LAN(Icons.Rounded.Radar, Icons.Outlined.Radar),
    PROBES(Icons.Rounded.MonitorHeart, Icons.Outlined.MonitorHeart),
    MITIGATION(Icons.Rounded.Shield, Icons.Outlined.Shield),
    SPEED(Icons.Rounded.Speed, Icons.Outlined.Speed),
    ;

    fun label(strings: AppStrings): String = when (this) {
        WIFI -> strings.navWifi
        LAN -> strings.navLan
        PROBES -> strings.navProbes
        MITIGATION -> strings.navMitigation
        SPEED -> strings.navSpeed
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            NetPulseTheme {
                NetPulseAnalyzerApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetPulseAnalyzerApp(
    viewModel: NetPulseViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val telemetry = LocalTelemetryColors.current

    val language by viewModel.language.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val channelState by viewModel.channelState.collectAsStateWithLifecycle()
    val lanState by viewModel.lanState.collectAsStateWithLifecycle()
    val portScanState by viewModel.portScanState.collectAsStateWithLifecycle()
    val stabilityState by viewModel.stabilityState.collectAsStateWithLifecycle()
    val tracerouteState by viewModel.tracerouteState.collectAsStateWithLifecycle()
    val dnsState by viewModel.dnsState.collectAsStateWithLifecycle()
    val pathMtuState by viewModel.pathMtuState.collectAsStateWithLifecycle()
    val mitigationState by viewModel.mitigationState.collectAsStateWithLifecycle()
    val dnsLeakState by viewModel.dnsLeakState.collectAsStateWithLifecycle()
    val tlsAuditState by viewModel.tlsAuditState.collectAsStateWithLifecycle()
    val captivePortalState by viewModel.captivePortalState.collectAsStateWithLifecycle()
    val trafficState by viewModel.trafficState.collectAsStateWithLifecycle()
    val historicalTrafficState by viewModel.historicalTrafficState.collectAsStateWithLifecycle()
    val firewallState by viewModel.firewallState.collectAsStateWithLifecycle()
    val speedState by viewModel.speedState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    val appStrings = stringsFor(language)

    var selectedTab by rememberSaveable { mutableStateOf(NetPulseDestination.WIFI) }
    var showAiSheet by rememberSaveable { mutableStateOf(false) }

    val requiredPermissions = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }.toTypedArray()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionsOrLocationUpdated()
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.enableFirewallAfterPermission()
        } else {
            viewModel.onVpnPermissionDenied()
        }
    }

    LaunchedEffect(Unit) {
        if (!wifiState.hasLocationPermission) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onPermissionsOrLocationUpdated()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openLocationSettings = {
        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }

    val openWifiSettings = {
        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    val openAppSettings = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        context.startActivity(intent)
    }

    val openUsageAccessSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
            )
        }.onFailure {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        Unit
    }

    CompositionLocalProvider(LocalAppStrings provides appStrings) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.MonitorHeart,
                                    contentDescription = null,
                                    tint = telemetry.cyan,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            OutlinedButton(
                                onClick = {
                                    val next = if (language == AppLanguage.ES) AppLanguage.EN else AppLanguage.ES
                                    viewModel.setLanguage(next)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("language_toggle_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                border = BorderStroke(1.dp, telemetry.cardBorder),
                            ) {
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(
                                            SpanStyle(
                                                color = if (language == AppLanguage.ES) telemetry.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (language == AppLanguage.ES) FontWeight.Bold else FontWeight.Normal,
                                            ),
                                        ) {
                                            append("ES")
                                        }
                                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                            append(" | ")
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = if (language == AppLanguage.EN) telemetry.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (language == AppLanguage.EN) FontWeight.Bold else FontWeight.Normal,
                                            ),
                                        ) {
                                            append("EN")
                                        }
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }

                            IconButton(
                                onClick = { showAiSheet = true },
                                modifier = Modifier.testTag("ai_diagnose_topbar_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = appStrings.aiDiagnoseDesc,
                                    tint = telemetry.cyan,
                                )
                            }

                            StatusPill(
                                label = if (wifiState.isConnected) "${wifiState.rssiDbm} dBm" else appStrings.offlineLabel,
                                color = if (wifiState.isConnected) telemetry.emerald else telemetry.red,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            NetPulseDestination.entries.forEach { dest ->
                                val selected = selectedTab == dest
                                val label = dest.label(appStrings)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            NetPulseDestination.entries.forEach { dest ->
                                val selected = selectedTab == dest
                                val label = dest.label(appStrings)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = label,
                                        )
                                    },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    when (selectedTab) {
                        NetPulseDestination.WIFI -> WifiMonitorScreen(
                            state = wifiState,
                            channelState = channelState,
                            onScanChannels = viewModel::scanWifiChannels,
                            onDismissBandSwitchAlert = viewModel::dismissBandSwitchAlert,
                            onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                            onOpenLocationSettings = openLocationSettings,
                            onOpenAppSettings = openAppSettings,
                        )
                        NetPulseDestination.LAN -> LanScannerScreen(
                            state = lanState,
                            portScanState = portScanState,
                            onStartScan = viewModel::startLanScan,
                            onCancelScan = viewModel::cancelLanScan,
                            onTrustAllDevices = viewModel::trustAllLanDevices,
                            onDeviceClick = viewModel::openDevicePortScan,
                            onDismissPortScan = viewModel::dismissPortScan,
                        )
                        NetPulseDestination.PROBES -> NetworkProbesScreen(
                            stabilityState = stabilityState,
                            tracerouteState = tracerouteState,
                            dnsState = dnsState,
                            pathMtuState = pathMtuState,
                            gatewayIp = wifiState.gatewayIp,
                            onSelectPreset = viewModel::selectStabilityPreset,
                            onCustomHostChange = viewModel::updateStabilityCustomHost,
                            onIntervalChange = viewModel::updateStabilityInterval,
                            onToggleStabilityRun = viewModel::toggleStabilityTest,
                            onClearStabilityHistory = viewModel::clearStabilityHistory,
                            onToggleBackgroundMonitoring = viewModel::setBackgroundMonitoringEnabled,
                            onToggleMicrocutAlerts = viewModel::setMicrocutAlertsEnabled,
                            onWriteReportToUri = viewModel::writeReportToUri,
                            onCreateShareReportUri = viewModel::createShareableReportUri,
                            onTracerouteTargetChange = viewModel::updateTracerouteTarget,
                            onStartTraceroute = viewModel::startTraceroute,
                            onCancelTraceroute = viewModel::cancelTraceroute,
                            onDnsDomainChange = viewModel::updateDnsBenchmarkDomain,
                            onRunDnsBenchmark = viewModel::runDnsBenchmark,
                            onPathMtuTargetChange = viewModel::updatePathMtuTarget,
                            onStartPathMtuTest = viewModel::startPathMtuTest,
                            onCancelPathMtuTest = viewModel::cancelPathMtuTest,
                        )
                        NetPulseDestination.MITIGATION -> MitigationScreen(
                            state = mitigationState,
                            dnsLeakState = dnsLeakState,
                            tlsAuditState = tlsAuditState,
                            captivePortalState = captivePortalState,
                            firewallState = firewallState,
                            onToggleWifiLock = viewModel::toggleWifiLock,
                            onToggleKeepAlive = viewModel::toggleKeepAlive,
                            onRefreshLink = viewModel::refreshLinkAndSockets,
                            onOpenNetworkSettings = openWifiSettings,
                            onRunDnsLeakAudit = viewModel::runDnsLeakAudit,
                            onUpdateTlsHosts = viewModel::updateTlsHosts,
                            onRunTlsAudit = viewModel::runTlsIntegrityAudit,
                            onRunCaptivePortalCheck = viewModel::runCaptivePortalCheck,
                            onToggleFirewallMaster = { enable ->
                                if (!enable) {
                                    viewModel.disableFirewall()
                                } else if (firewallState.blockedCount == 0) {
                                    viewModel.notifyNeedBlockedAppForFirewall()
                                } else {
                                    val prepareIntent = VpnService.prepare(context)
                                    if (prepareIntent != null) {
                                        vpnPermissionLauncher.launch(prepareIntent)
                                    } else {
                                        viewModel.enableFirewallAfterPermission()
                                    }
                                }
                            },
                            onFirewallSearchChange = viewModel::updateFirewallSearch,
                            onFirewallFilterChange = viewModel::selectFirewallFilter,
                            onToggleFirewallAppBlocked = viewModel::toggleFirewallAppBlocked,
                        )
                        NetPulseDestination.SPEED -> SpeedTrafficScreen(
                            speedState = speedState,
                            trafficState = trafficState,
                            historicalTrafficState = historicalTrafficState,
                            onStartSpeedTest = viewModel::startSpeedTest,
                            onCancelSpeedTest = viewModel::cancelSpeedTest,
                            onUpdateEndpoints = viewModel::updateSpeedEndpoints,
                            onResetEndpoints = viewModel::resetSpeedEndpointsToDefault,
                            onResetTrafficSession = viewModel::resetTrafficSession,
                            onSelectHistoryRange = viewModel::selectTrafficHistoryRange,
                            onOpenUsageAccessSettings = openUsageAccessSettings,
                        )
                    }
                }
            }
        }

        if (showAiSheet) {
            AiDiagnosticSheet(
                aiState = aiState,
                onAnalyze = viewModel::analyzeCurrentNetworkWithAi,
                onDismiss = { showAiSheet = false },
            )
        }
    }
}
