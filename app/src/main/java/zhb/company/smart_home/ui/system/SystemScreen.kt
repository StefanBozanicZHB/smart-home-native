package zhb.company.smart_home.ui.system

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import zhb.company.smart_home.ui.settings.SettingsViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import zhb.company.smart_home.BuildConfig
import zhb.company.smart_home.R
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.NodeStatus
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.CompactRow
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.StatusChip
import zhb.company.smart_home.ui.components.Tone
import zhb.company.smart_home.ui.components.animatedItem
import zhb.company.smart_home.ui.theme.AppTheme
import zhb.company.smart_home.ui.settings.ConnectionsList
import zhb.company.smart_home.ui.settings.ConnectionsState
import zhb.company.smart_home.ui.settings.ConnectionsViewModel
import zhb.company.smart_home.ui.settings.NodeRow
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.ui.history.HistoryAutoLoad
import zhb.company.smart_home.ui.history.HistoryState
import zhb.company.smart_home.ui.history.HistoryViewModel
import zhb.company.smart_home.ui.history.AvailabilityCard
import zhb.company.smart_home.ui.history.loggerStatusText

/** Nodes (status, signal, firmware), broker connection, Raspberry Pi health and the entry to settings. */
@Composable
fun SystemScreen(
    onOpenNode: (String) -> Unit,
    onBack: () -> Unit,
    onOpenVoice: () -> Unit = {},
    onOpenRpi: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenDoorKey: () -> Unit = {},
    onSignedOut: () -> Unit = {},
    viewModel: ConnectionsViewModel = koinViewModel(),
    rpiViewModel: RpiStatusViewModel = koinViewModel(),
    repository: SmartHomeRepository = koinInject(),
    historyViewModel: HistoryViewModel = koinViewModel(),
    settingsViewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by historyViewModel.state.collectAsStateWithLifecycle()
    HistoryAutoLoad(historyViewModel, setOf(HistoryPeriod.MONTH), withMeta = true)
    val connection by repository.connectionState.collectAsStateWithLifecycle()
    RpiAutoRefresh(rpiViewModel)
    val rpi by rpiViewModel.state.collectAsStateWithLifecycle()
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val doorKeyPaired by settingsViewModel.doorKeyPaired.collectAsStateWithLifecycle()
    var confirmSignOut by remember { mutableStateOf(false) }
    val email by settingsViewModel.email.collectAsStateWithLifecycle()

    SystemContent(
        state = state,
        connected = connection is MqttConnectionState.Connected,
        onOpenSettings = onOpenSettings,
        onOpenDoorKey = onOpenDoorKey.takeUnless { settings.wallMode },
        onOpenNode = onOpenNode,
        onOpenVoice = onOpenVoice,
        onOpenRpi = onOpenRpi,
        onBack = onBack,
        history = history,
        email = email,
        onSignOut = { confirmSignOut = true },
        rpi = rpi,
    )
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_sign_out_text))
                    if (doorKeyPaired) Text(stringResource(R.string.settings_sign_out_door))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    settingsViewModel.signOut(onDone = onSignedOut)
                }) { Text(stringResource(R.string.settings_sign_out), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.settings_sign_out_cancel)) } },
        )
    }
}

@Composable
private fun SystemContent(
    state: ConnectionsState,
    connected: Boolean,
    onOpenSettings: () -> Unit,
    onOpenDoorKey: (() -> Unit)? = null,
    onOpenNode: (String) -> Unit = {},
    onOpenVoice: () -> Unit = {},
    onOpenRpi: () -> Unit = {},
    onBack: () -> Unit = {},
    history: HistoryState = HistoryState(),
    email: String? = null,
    onSignOut: () -> Unit = {},
    rpi: RpiUiState = RpiUiState(),
) {
    val nodes = state.nodes
    val online = nodes.count { it.status == NodeStatus.ONLINE }
    val nodeLabels = remember(nodes) { nodes.map { it.nodeId to NodeLabels.of(it.nodeId) } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("system-1") {
            ScreenHeader(title = stringResource(R.string.system_title), horizontalPadding = 0.dp, onBack = onBack) {
                StatusChip(
                    stringResource(R.string.system_online_count, online, nodes.size),
                    if (online == nodes.size) Tone.ACTIVE else Tone.WARNING,
                )
            }
        }
        animatedItem("system-2") { CompactRow(Icons.Outlined.Settings, stringResource(R.string.system_settings), onClick = onOpenSettings) }
        onOpenDoorKey?.let { open ->
            animatedItem("system-door-key") { CompactRow(Icons.Outlined.Nfc, stringResource(R.string.system_door_key), onClick = open) }
        }
        animatedItem("system-voice") { CompactRow(Icons.Outlined.Mic, stringResource(R.string.system_voice), onClick = onOpenVoice) }
        animatedItem("system-3") {
            DashboardCard {
                CardHeader(Icons.Outlined.Dns, stringResource(if (connected) R.string.system_broker_connected else R.string.system_broker_disconnected)) {
                    StatusChip(
                        stringResource(if (connected) R.string.home_connected else R.string.home_disconnected),
                        if (connected) Tone.ACTIVE else Tone.DANGER,
                    )
                }
                loggerStatusText(history.meta)?.let { (text, ok) ->
                    Text(
                        text,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else AppTheme.status.warning,
                    )
                }
            }
        }
        animatedItem("system-rpi") { RpiStatusCard(rpi, onClick = onOpenRpi) }
        animatedItem("system-4") {
            DashboardCard {
                CardHeader(Icons.Outlined.Memory, stringResource(R.string.system_nodes))
                ConnectionsList(ConnectionsState(nodes), onNodeClick = onOpenNode)
            }
        }
        // Nodes the RPi logger has no availability history for are left out by the card.
        animatedItem("system-5") { AvailabilityCard(history, nodeLabels) }
        // Sign-out at the very bottom, away from everyday controls; it asks first.
        animatedItem("system-sign-out") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.settings_sign_out), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp))
                }
                email?.let {
                    Text(
                        stringResource(R.string.system_signed_in_as, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    stringResource(R.string.system_app_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "System", heightDp = 1100)
@androidx.compose.ui.tooling.preview.Preview(name = "System - font 200%", heightDp = 2000, fontScale = 2f)
@Composable
private fun SystemPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface {
            SystemContent(
                ConnectionsState(
                    listOf(
                        NodeRow("node1", NodeLabels.of("node1"), NodeStatus.ONLINE, null),
                        NodeRow("node2", NodeLabels.of("node2"), NodeStatus.ONLINE, null),
                        NodeRow("node3", NodeLabels.of("node3"), NodeStatus.UNKNOWN, null),
                        NodeRow("node4", NodeLabels.of("node4"), NodeStatus.ONLINE, null),
                    ),
                ),
                connected = true,
                onOpenSettings = {},
                rpi = previewRpiState(),
            )
        }
    }
}
