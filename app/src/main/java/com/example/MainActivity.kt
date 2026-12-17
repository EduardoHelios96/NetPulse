package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.StatusPill
import com.example.ui.screens.LanScannerScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.StabilityTestScreen
import com.example.ui.screens.TrafficMonitorScreen
import com.example.ui.screens.WifiMonitorScreen
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.NetPulseTheme
import com.example.viewmodel.NetPulseViewModel

private enum class NetPulseDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    WIFI(R.string.nav_wifi, Icons.Rounded.Wifi, Icons.Outlined.Wifi),
    LAN(R.string.nav_lan, Icons.Rounded.Radar, Icons.Outlined.Radar),
    TRAFFIC(R.string.nav_traffic, Icons.Rounded.DataUsage, Icons.Outlined.DataUsage),
    STABILITY(R.string.nav_stability, Icons.Rounded.MonitorHeart, Icons.Outlined.MonitorHeart),
    SPEED(R.string.nav_speed, Icons.Rounded.Speed, Icons.Outlined.Speed),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val lanState by viewModel.lanState.collectAsStateWithLifecycle()
    val trafficState by viewModel.trafficState.collectAsStateWithLifecycle()
    val stabilityState by viewModel.stabilityState.collectAsStateWithLifecycle()
    val speedState by viewModel.speedState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(NetPulseDestination.WIFI) }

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

    val openAppSettings = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        context.startActivity(intent)
    }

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
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    },
                    actions = {
                        StatusPill(
                            label = if (wifiState.isConnected) "${wifiState.rssiDbm} dBm" else "OFFLINE",
                            color = if (wifiState.isConnected) telemetry.emerald else telemetry.red,
                            modifier = Modifier.padding(end = 12.dp),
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
                            val label = stringResource(dest.labelRes)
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
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }

                when (selectedTab) {
                    NetPulseDestination.WIFI -> WifiMonitorScreen(
                        state = wifiState,
                        onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                        onOpenLocationSettings = openLocationSettings,
                        onOpenAppSettings = openAppSettings,
                    )
                    NetPulseDestination.LAN -> LanScannerScreen(
                        state = lanState,
                        onStartScan = viewModel::startLanScan,
                        onCancelScan = viewModel::cancelLanScan,
                    )
                    NetPulseDestination.TRAFFIC -> TrafficMonitorScreen(
                        state = trafficState,
                        onResetSession = viewModel::resetTrafficSession,
                    )
                    NetPulseDestination.STABILITY -> StabilityTestScreen(
                        state = stabilityState,
                        gatewayIp = wifiState.gatewayIp,
                        onSelectPreset = viewModel::selectStabilityPreset,
                        onCustomHostChange = viewModel::updateStabilityCustomHost,
                        onIntervalChange = viewModel::updateStabilityInterval,
                        onToggleRun = viewModel::toggleStabilityTest,
                        onClearHistory = viewModel::clearStabilityHistory,
                    )
                    NetPulseDestination.SPEED -> SpeedTestScreen(
                        state = speedState,
                        onStartTest = viewModel::startSpeedTest,
                        onCancelTest = viewModel::cancelSpeedTest,
                        onUpdateEndpoints = viewModel::updateSpeedEndpoints,
                        onResetEndpoints = viewModel::resetSpeedEndpointsToDefault,
                    )
                }
            }
        }
    }
}
