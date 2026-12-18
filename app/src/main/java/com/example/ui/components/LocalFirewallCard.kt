package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.FirewallRepository
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.FirewallAppEntry
import com.example.model.FirewallAppFilter
import com.example.model.FirewallUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LocalFirewallCard(
    state: FirewallUiState,
    onToggleMaster: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectFilter: (FirewallAppFilter) -> Unit,
    onToggleAppBlocked: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val strings = LocalAppStrings.current
    val isEnglish = strings.language == AppLanguage.EN

    val filteredApps = remember(state.apps, state.searchQuery, state.selectedFilter) {
        FirewallRepository.filterApps(
            apps = state.apps,
            query = state.searchQuery,
            filter = state.selectedFilter,
        )
    }

    val activeBorder = when {
        state.isVpnActive -> telemetry.emerald.copy(alpha = 0.6f)
        state.isEnabled -> telemetry.cyan.copy(alpha = 0.5f)
        else -> telemetry.cardBorder
    }

    CyberCard(
        modifier = modifier.testTag("shield_local_firewall_card"),
        borderColor = activeBorder,
    ) {
        SectionHeader(
            title = strings.firewallCardTitle,
            subtitle = strings.firewallCardSubtitle,
            icon = Icons.Rounded.VpnLock,
            trailing = {
                StatusPill(
                    label = if (state.isVpnActive || state.isEnabled) {
                        strings.firewallActiveBadge
                    } else {
                        strings.firewallStandbyBadge
                    },
                    color = if (state.isVpnActive || state.isEnabled) telemetry.emerald else telemetry.textMuted,
                )
            },
        )

        // Master Switch + Counter row
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (state.isVpnActive) telemetry.emerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
            border = BorderStroke(
                1.dp,
                if (state.isVpnActive) telemetry.emerald.copy(alpha = 0.45f) else telemetry.cardBorder,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.firewallMasterSwitchTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.firewallMasterSwitchDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    StatusPill(
                        label = "${state.blockedCount} ${strings.firewallBlockedCountSuffix}",
                        color = if (state.blockedCount > 0) telemetry.red else telemetry.cyan,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = state.isEnabled || state.isVpnActive,
                    onCheckedChange = onToggleMaster,
                    modifier = Modifier.testTag("firewall_master_switch"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Single-VPN Android transparency notice
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = telemetry.cyan.copy(alpha = 0.06f),
            border = BorderStroke(1.dp, telemetry.cyan.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = telemetry.cyan,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.firewallSingleVpnNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        state.statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = telemetry.amber.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, telemetry.amber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg.get(isEnglish),
                    style = MaterialTheme.typography.bodySmall,
                    color = telemetry.amber,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isEnglish) "Clear search" else "Limpiar búsqueda",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            placeholder = { Text(strings.firewallSearchPlaceholder, maxLines = 1) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("firewall_search_input"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            FirewallAppFilter.entries.forEachIndexed { idx, filter ->
                SegmentedButton(
                    selected = state.selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    icon = {},
                    shape = SegmentedButtonDefaults.itemShape(
                        index = idx,
                        count = FirewallAppFilter.entries.size,
                    ),
                    modifier = Modifier.testTag("firewall_filter_${filter.name.lowercase()}"),
                ) {
                    Text(
                        text = filter.localized(isEnglish),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (state.isLoadingApps) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = telemetry.cyan,
                )
            }
        } else if (filteredApps.isEmpty()) {
            Text(
                text = strings.firewallNoAppsMatch,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .testTag("firewall_app_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    FirewallAppRow(
                        app = app,
                        blockedBadgeText = strings.firewallBlockedBadge,
                        allowedBadgeText = strings.firewallAllowedBadge,
                        onToggleBlocked = { blocked -> onToggleAppBlocked(app.packageName, blocked) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FirewallAppRow(
    app: FirewallAppEntry,
    blockedBadgeText: String,
    allowedBadgeText: String,
    onToggleBlocked: (Boolean) -> Unit,
) {
    val telemetry = LocalTelemetryColors.current
    val accent = if (app.isBlocked) telemetry.red else telemetry.emerald

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                InstalledAppIcon(
                    packageName = app.packageName,
                    contentDescription = app.appName,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.packageName,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (app.isBlocked) Icons.Rounded.Block else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (app.isBlocked) blockedBadgeText else allowedBadgeText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = app.isBlocked,
                onCheckedChange = onToggleBlocked,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = telemetry.red,
                    checkedTrackColor = telemetry.red.copy(alpha = 0.35f),
                    checkedBorderColor = telemetry.red,
                ),
                modifier = Modifier.testTag("firewall_app_switch_${app.packageName}"),
            )
        }
    }
}

@Composable
private fun InstalledAppIcon(
    packageName: String,
    contentDescription: String?,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager
                    .getApplicationIcon(packageName)
                    .toBitmap(width = 96, height = 96)
                    .asImageBitmap()
            }.getOrNull()
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.Apps,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
    }
}
