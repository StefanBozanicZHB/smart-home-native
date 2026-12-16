package zhb.company.smart_home.ui.door

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoorFront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import zhb.company.smart_home.R
import zhb.company.smart_home.domain.door.AccessEvent
import zhb.company.smart_home.domain.door.AccessMethod
import zhb.company.smart_home.ui.components.ActionTile
import zhb.company.smart_home.ui.format.Durations
import zhb.company.smart_home.ui.theme.AppTheme

/** "Ulazna vrata · zaključano"; a tap asks before it unlocks. */
@Composable
internal fun DoorTile(door: DoorState, onIntent: (DoorIntent) -> Unit, modifier: Modifier = Modifier) {
    ActionTile(
        Icons.Outlined.DoorFront,
        stringResource(R.string.home_front_door),
        onClick = { onIntent(DoorIntent.RequestUnlock) },
        modifier = modifier,
        detail = stringResource(
            when {
                !door.online -> R.string.home_node_offline_tile
                door.open == true -> R.string.home_door_open
                !door.readerOk -> R.string.home_door_reader_down
                door.open == null -> R.string.gate_unknown
                else -> R.string.home_door_locked
            },
        ),
    )
}

@Composable
internal fun UnlockDialog(door: DoorState, onIntent: (DoorIntent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onIntent(DoorIntent.DismissUnlock) },
        title = { Text(stringResource(R.string.home_unlock_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.home_unlock_text))
                if (!door.readerOk) Text(stringResource(R.string.home_door_reader_down_long), color = AppTheme.status.warning)
                door.lastAccess?.let {
                    Text(lastAccessText(it, door.lastAccessSecondsAgo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onIntent(DoorIntent.ConfirmUnlock) }) { Text(stringResource(R.string.home_unlock_confirm)) } },
        dismissButton = { OutlinedButton(onClick = { onIntent(DoorIntent.DismissUnlock) }) { Text(stringResource(R.string.home_cancel)) } },
    )
}

/** "Poslednji ulaz: Stefan (kartica), pre 12 min" / "Odbijena nepoznata kartica …3344, pre 2 min". */
@Composable
private fun lastAccessText(event: AccessEvent, secondsAgo: Long?): String {
    val who = when (event.method) {
        AccessMethod.TAG ->
            if (event.granted) stringResource(R.string.home_door_by_tag, event.name ?: "…${event.uidEnd.orEmpty()}")
            else stringResource(R.string.home_door_denied_tag, event.uidEnd.orEmpty())
        AccessMethod.BUTTON -> stringResource(R.string.home_door_by_button)
        AccessMethod.APP -> stringResource(R.string.home_door_by_app)
        AccessMethod.PHONE ->
            if (event.granted) stringResource(R.string.home_door_by_phone, event.name ?: "…${event.uidEnd.orEmpty()}")
            else stringResource(R.string.home_door_denied_phone, event.uidEnd.orEmpty())
        null -> stringResource(R.string.home_door_by_unknown)
    }
    val ago = secondsAgo?.let { stringResource(R.string.home_door_ago, Durations.compact(it)) }
    return stringResource(if (event.granted) R.string.home_door_last else R.string.home_door_last_denied, listOfNotNull(who, ago).joinToString(", "))
}
