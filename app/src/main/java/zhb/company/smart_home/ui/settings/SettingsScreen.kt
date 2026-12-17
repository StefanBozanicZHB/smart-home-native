package zhb.company.smart_home.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Tablet
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.animatedItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import zhb.company.smart_home.R
import zhb.company.smart_home.data.notifications.PushNotifications
import zhb.company.smart_home.data.notifications.QuietHours

/**
 * Settings (from the system screen), full screen: appearance, notifications and quiet hours, wall
 * display. Applied right away. The phone as the door key has its own screen ([DoorKeyScreen]);
 * sign-out and the app version are at the bottom of the system screen.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val quiet by viewModel.quietHours.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("settings-header") { ScreenHeader(title = stringResource(R.string.settings_title), horizontalPadding = 0.dp, onBack = onBack) }
        animatedItem("settings-look") {
            DashboardCard {
                CardHeader(Icons.Outlined.Palette, stringResource(R.string.settings_section_look))
                SwitchRow(stringResource(R.string.settings_dark_theme), state.darkTheme) {
                    viewModel.onIntent(SettingsIntent.ToggleDarkTheme(it))
                }
            }
        }
        animatedItem("settings-notifications") {
            DashboardCard {
                CardHeader(Icons.Outlined.Notifications, stringResource(R.string.settings_section_notifications))
                NotificationsSetting(
                    enabled = state.notifications,
                    onToggle = { viewModel.onIntent(SettingsIntent.ToggleNotifications(it)) },
                )
                if (state.notifications && !state.wallMode) quiet?.let { q -> QuietHoursSetting(q) { viewModel.onIntent(it) } }
            }
        }
        animatedItem("settings-wall") {
            DashboardCard {
                CardHeader(Icons.Outlined.Tablet, stringResource(R.string.settings_section_wall))
                SwitchRow(stringResource(R.string.settings_wall_mode), state.wallMode) {
                    viewModel.onIntent(SettingsIntent.ToggleWallMode(it))
                }
                Text(
                    stringResource(R.string.settings_wall_mode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The phone as the front door key (from the system screen): pairing this phone with Node 3, and
 * every paired phone with "Ukloni".
 */
@Composable
fun DoorKeyScreen(onBack: () -> Unit, viewModel: SettingsViewModel = koinViewModel()) {
    val context = LocalContext.current
    val canEmulate = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("door-key-header") { ScreenHeader(title = stringResource(R.string.settings_door_key), horizontalPadding = 0.dp, onBack = onBack) }
        animatedItem("door-key-this") {
            DashboardCard {
                CardHeader(Icons.Outlined.Nfc, stringResource(R.string.door_key_this_phone))
                if (canEmulate) {
                    DoorKeySetting(viewModel)
                } else {
                    Text(
                        stringResource(R.string.door_key_no_nfc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        animatedItem("door-key-phones") {
            DashboardCard { PairedPhonesList(viewModel) }
        }
    }
}

/** A label and a switch on one line, the label vertically centered on the switch. */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** On/off switch for push notifications; asks for the Android 13+ permission when turned on. */
@Composable
private fun NotificationsSetting(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    push: PushNotifications = koinInject(),
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(push.hasPermission()) }
    // Re-check after returning from the system settings screen.
    LifecycleResumeEffect(Unit) {
        granted = push.hasPermission()
        onPauseOrDispose {}
    }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    SwitchRow(stringResource(R.string.settings_notifications), enabled) {
        onToggle(it)
        if (it && !granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    if (enabled && !granted) {
        Text(
            stringResource(R.string.settings_notifications_no_permission),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = {
            // The notification settings screen exists from Android 8; older versions get app info.
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            }
            context.startActivity(intent)
        }) { Text(stringResource(R.string.settings_notifications_open_system)) }
    }
}

/** Quiet hours: switch plus from/to times, each saved as soon as it is a valid HH:MM. */
@Composable
private fun QuietHoursSetting(quiet: QuietHours, onIntent: (SettingsIntent) -> Unit) {
    fun hhmm(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
    var start by remember(quiet.startMinute) { mutableStateOf(hhmm(quiet.startMinute)) }
    var end by remember(quiet.endMinute) { mutableStateOf(hhmm(quiet.endMinute)) }
    fun save(enabled: Boolean = quiet.enabled, s: String = start, e: String = end) {
        if (QuietHours.parseTime(s) != null && QuietHours.parseTime(e) != null) {
            onIntent(SettingsIntent.SetQuietHours(enabled, s, e))
        }
    }
    SwitchRow(stringResource(R.string.settings_quiet_hours), quiet.enabled) { save(enabled = it) }
    if (quiet.enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = start,
                onValueChange = { start = it; save(s = it) },
                label = { Text(stringResource(R.string.settings_quiet_from)) },
                isError = QuietHours.parseTime(start) == null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = end,
                onValueChange = { end = it; save(e = it) },
                label = { Text(stringResource(R.string.settings_quiet_to)) },
                isError = QuietHours.parseTime(end) == null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            stringResource(R.string.settings_quiet_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * This phone as the front door key (Node 3, NFC), for phones with NFC card emulation.
 * "Upari telefon" makes a new key and opens the pairing window on the door; holding the phone to the
 * reader then hands the key over.
 */
@Composable
private fun DoorKeySetting(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val paired by viewModel.doorKeyPaired.collectAsStateWithLifecycle()
    val pairing by viewModel.doorKeyPairing.collectAsStateWithLifecycle()
    val nodeIssue by viewModel.doorKeyNodeIssue.collectAsStateWithLifecycle()
    var nfcOn by remember { mutableStateOf(NfcAdapter.getDefaultAdapter(context)?.isEnabled == true) }
    LifecycleResumeEffect(Unit) {
        nfcOn = NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
        onPauseOrDispose {}
    }
    // The name it was paired with; the device model only before the first pairing.
    val pairedName = remember(paired, pairing) { viewModel.doorKeyName() }
    var name by remember(pairedName) { mutableStateOf(pairedName ?: Build.MODEL.orEmpty()) }

    Text(
        when {
            paired && pairedName != null -> stringResource(R.string.settings_door_key_paired_as, pairedName)
            paired -> stringResource(R.string.settings_door_key_paired)
            else -> stringResource(R.string.settings_door_key_hint)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!nfcOn) {
        Text(
            stringResource(R.string.settings_door_key_nfc_off),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }) {
            Text(stringResource(R.string.settings_door_key_nfc_open))
        }
    }
    when (pairing) {
        is zhb.company.smart_home.data.door.DoorPhoneKey.Pairing.Waiting -> {
            Text(stringResource(R.string.settings_door_key_waiting), style = MaterialTheme.typography.bodyMedium)
            nodeIssue?.let {
                Text(
                    stringResource(R.string.settings_door_key_node_failed, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            TextButton(onClick = viewModel::cancelPhonePairing) { Text(stringResource(R.string.settings_door_key_cancel)) }
        }
        else -> {
            if (pairing is zhb.company.smart_home.data.door.DoorPhoneKey.Pairing.Done) {
                Text(stringResource(R.string.settings_door_key_done), style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                label = { Text(stringResource(R.string.settings_door_key_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { viewModel.startPhonePairing(name) }, enabled = nfcOn && name.isNotBlank()) {
                    Text(stringResource(if (paired) R.string.settings_door_key_pair_again else R.string.settings_door_key_pair))
                }
                if (paired) {
                    TextButton(onClick = viewModel::removePhoneKey) {
                        Text(stringResource(R.string.settings_door_key_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/**
 * Every phone paired with the front door (Node 3 keeps at most `max`), this one marked, each with
 * "Ukloni" behind a confirmation: for a lost or replaced phone, or an entry a reinstall left behind.
 */
@Composable
private fun PairedPhonesList(viewModel: SettingsViewModel) {
    val list by viewModel.pairedPhones.collectAsStateWithLifecycle()
    val issue by viewModel.phoneRemoveIssue.collectAsStateWithLifecycle()
    val thisId = remember(list) { viewModel.thisPhoneId() }
    var confirm by remember { mutableStateOf<zhb.company.smart_home.domain.door.PairedPhone?>(null) }

    val phones = list
    CardHeader(
        Icons.Outlined.PhoneAndroid,
        if (phones?.max != null) stringResource(R.string.settings_paired_phones_count, phones.phones.size, phones.max)
        else stringResource(R.string.settings_paired_phones),
    )
    when {
        phones == null -> Text(
            stringResource(R.string.settings_paired_phones_unknown),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        phones.phones.isEmpty() -> Text(
            stringResource(R.string.settings_paired_phones_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> phones.phones.forEach { phone ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(phone.name.ifBlank { stringResource(R.string.settings_paired_phone_unnamed) }, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (phone.id == thisId) stringResource(R.string.settings_paired_phone_this, phone.id.takeLast(4))
                        else stringResource(R.string.settings_paired_phone_id, phone.id.takeLast(4)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { confirm = phone }) {
                    Text(stringResource(R.string.settings_paired_phone_remove), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    issue?.let {
        Text(stringResource(R.string.settings_paired_phone_remove_failed, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    confirm?.let { phone ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.settings_paired_phone_remove_title, phone.name.ifBlank { phone.id.takeLast(4) })) },
            text = {
                Text(
                    stringResource(
                        if (phone.id == thisId) R.string.settings_paired_phone_remove_this_text else R.string.settings_paired_phone_remove_text,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removePairedPhone(phone.id)
                    confirm = null
                }) { Text(stringResource(R.string.settings_paired_phone_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.settings_sign_out_cancel)) } },
        )
    }
}
