package zhb.company.smart_home.ui.gate

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Fence
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import zhb.company.smart_home.R
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.GatePhase
import zhb.company.smart_home.domain.gate.GateState
import zhb.company.smart_home.ui.components.ActionTile
import zhb.company.smart_home.ui.components.SectionLabel
import zhb.company.smart_home.ui.components.TileGrid
import zhb.company.smart_home.ui.components.adaptiveColumns
import zhb.company.smart_home.ui.door.DoorIntent
import zhb.company.smart_home.ui.door.DoorState
import zhb.company.smart_home.ui.door.DoorTile
import zhb.company.smart_home.ui.door.DoorViewModel
import zhb.company.smart_home.ui.door.UnlockDialog

/**
 * "Vrata i kapije" at the top of the yard screen: the front door, then the gates the TMT bridge has
 * reported. The door does not depend on the bridge, so it is there from the start.
 */
@Composable
fun GateCards(viewModel: GatesViewModel = koinViewModel(), doorViewModel: DoorViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val door by doorViewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    LaunchedEffect(Unit) {
        doorViewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    GatesContent(state, door, viewModel::onIntent, doorViewModel::onIntent)
    if (door.confirmUnlock) UnlockDialog(door, doorViewModel::onIntent)
    state.selected?.let { GateDialog(it, it.id in state.sending, state.lastCommand[it.id], viewModel::onIntent) }
}

@Composable
private fun GatesContent(state: GatesState, door: DoorState, onIntent: (GatesIntent) -> Unit, onDoorIntent: (DoorIntent) -> Unit) {
    val count = state.gates.size + 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.gate_section))
        TileGrid(
            // Four tiles go two by two instead of leaving one alone in the second row.
            columns = adaptiveColumns(if (count == 4) 2 else count.coerceAtMost(3)),
            tiles = listOf<@Composable (Modifier) -> Unit>({ m -> DoorTile(door, onDoorIntent, m) }) + state.gates.map { gate ->
                { m: Modifier ->
                    ActionTile(
                        Icons.Outlined.Fence, gate.name,
                        onClick = { onIntent(GatesIntent.Select(gate.id)) },
                        modifier = m,
                        detail = gateStatus(gate),
                    )
                }
            },
        )
    }
}

/** "zatvorena", "otvara se · 40 %", "otvorena za pešake", "zaustavljena · 60 %", "nema veze". */
@Composable
private fun gateStatus(gate: GateState): String {
    if (!gate.online) return stringResource(R.string.gate_offline)
    val pos = gate.position
    return when (gate.phase) {
        GatePhase.CLOSED -> stringResource(R.string.gate_closed)
        GatePhase.OPEN -> stringResource(R.string.gate_open)
        // Closing sends no position, so only opening shows a percentage.
        GatePhase.OPENING -> if (pos != null && pos > 0) stringResource(R.string.gate_opening_at, pos) else stringResource(R.string.gate_opening)
        GatePhase.CLOSING -> stringResource(R.string.gate_closing)
        GatePhase.PARTIAL -> if (pos != null) stringResource(R.string.gate_partial_at, pos) else stringResource(R.string.gate_partial)
        GatePhase.PEDESTRIAN -> stringResource(R.string.gate_pedestrian_open)
        GatePhase.UNKNOWN -> stringResource(R.string.gate_unknown)
    }
}

/**
 * Controls for one gate, laid out like the TMT app: four buttons that are always available
 * (a late or wrong state must never lock the gate out, e.g. after a pedestrian opening the
 * controller reports position 0). The last command sent from here is highlighted.
 * Stays open while the gate moves, so its progress is visible.
 */
@Composable
private fun GateDialog(gate: GateState, sending: Boolean, last: GateCommand?, onIntent: (GatesIntent) -> Unit) {
    val enabled = gate.online && !sending
    AlertDialog(
        onDismissRequest = { onIntent(GatesIntent.Dismiss) },
        title = { Text(gate.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (sending) stringResource(R.string.gate_sending) else gateStatus(gate),
                    style = MaterialTheme.typography.titleMedium,
                )
                val shown = if (gate.phase == GatePhase.PEDESTRIAN) null else gate.position
                shown?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth()) }
                val buttons = listOf(
                    Triple(GateCommand.OPEN, Icons.Outlined.Key, R.string.gate_do_open),
                    Triple(GateCommand.CLOSE, Icons.Outlined.Lock, R.string.gate_do_close),
                    Triple(GateCommand.STOP, Icons.Outlined.Pause, R.string.gate_stop),
                    Triple(GateCommand.PEDESTRIAN, Icons.AutoMirrored.Outlined.DirectionsWalk, R.string.gate_pedestrian),
                )
                buttons.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (command, icon, label) ->
                            GateButton(
                                icon, stringResource(label),
                                highlighted = command == last || (command == GateCommand.STOP && gate.phase.moving),
                                enabled = enabled,
                                onClick = { onIntent(GatesIntent.Send(gate.id, command)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.gate_via_cloud),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onIntent(GatesIntent.Dismiss) }) { Text(stringResource(R.string.gate_done)) } },
    )
}

@Composable
private fun GateButton(icon: ImageVector, label: String, highlighted: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 6.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
    val m = modifier.height(72.dp)
    if (highlighted) {
        FilledTonalButton(onClick = onClick, enabled = enabled, modifier = m) { content() }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = m) { content() }
    }
}

// ---- previews ------------------------------------------------------------------------------------

private val PreviewGates = GatesState(
    gates = listOf(
        GateState("dvoriste", "Dvorište", GatePhase.OPENING, 40, online = true),
        GateState("plac", "Plac", GatePhase.PEDESTRIAN, 0, online = true),
        GateState("treca", "Garaža", GatePhase.UNKNOWN, null, online = false),
    ),
)

@androidx.compose.ui.tooling.preview.Preview(name = "Gates", widthDp = 360)
@Composable
private fun GatesPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                GatesContent(PreviewGates.copy(gates = PreviewGates.gates.take(2)), DoorState(online = true, open = false, readerOk = false), {}, {})
                GatesContent(PreviewGates, DoorState(online = true, open = false), {}, {})
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Gate dialog - opening")
@Composable
private fun GateDialogPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        GateDialog(PreviewGates.gates[0], sending = false, last = GateCommand.OPEN) {}
    }
}
