package zhb.company.smart_home.ui.home

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fence
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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

/** "Kapije" on the home screen; nothing until the TMT bridge has reported a gate. */
@Composable
fun HomeGates(viewModel: GatesViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    GatesContent(state, viewModel::onIntent)
    state.selected?.let { GateDialog(it, it.id in state.sending, viewModel::onIntent) }
}

@Composable
private fun GatesContent(state: GatesState, onIntent: (GatesIntent) -> Unit) {
    if (state.gates.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.gate_section))
        TileGrid(
            columns = adaptiveColumns(state.gates.size.coerceAtMost(3)),
            tiles = state.gates.map { gate ->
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

/** "zatvorena", "otvara se · 40 %", "zaustavljena · 60 %", "nema veze". */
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
        GatePhase.UNKNOWN -> stringResource(R.string.gate_unknown)
    }
}

/** Controls for one gate. Stays open while the gate moves, so its progress is visible. */
@Composable
private fun GateDialog(gate: GateState, sending: Boolean, onIntent: (GatesIntent) -> Unit) {
    val enabled = gate.online && !sending
    fun send(c: GateCommand) = onIntent(GatesIntent.Send(gate.id, c))
    AlertDialog(
        onDismissRequest = { onIntent(GatesIntent.Dismiss) },
        title = { Text(gate.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (sending) stringResource(R.string.gate_sending) else gateStatus(gate),
                    style = MaterialTheme.typography.titleMedium,
                )
                gate.position?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth()) }
                // All controls stay available whatever the shown state, as in the TMT app: a state
                // that is late or wrong must never lock the gate out (2026-12-14, stopped at 80 %).
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val m = Modifier.weight(1f)
                    FilledTonalButton(onClick = { send(GateCommand.OPEN) }, enabled = enabled && gate.phase != GatePhase.OPEN, modifier = m) {
                        Text(stringResource(R.string.gate_do_open))
                    }
                    FilledTonalButton(onClick = { send(GateCommand.CLOSE) }, enabled = enabled && gate.phase != GatePhase.CLOSED, modifier = m) {
                        Text(stringResource(R.string.gate_do_close))
                    }
                }
                if (gate.phase.moving) {
                    Button(onClick = { send(GateCommand.STOP) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.gate_stop))
                    }
                } else {
                    OutlinedButton(onClick = { send(GateCommand.STOP) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.gate_stop))
                    }
                }
                OutlinedButton(
                    onClick = { send(GateCommand.PEDESTRIAN) },
                    enabled = enabled && gate.phase == GatePhase.CLOSED,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.gate_pedestrian))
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

// ---- previews ------------------------------------------------------------------------------------

private val PreviewGates = GatesState(
    gates = listOf(
        GateState("dvoriste", "Dvorište", GatePhase.OPENING, 40, online = true),
        GateState("plac", "Plac", GatePhase.CLOSED, 0, online = true),
        GateState("treca", "Garaža", GatePhase.UNKNOWN, null, online = false),
    ),
)

@androidx.compose.ui.tooling.preview.Preview(name = "Gates")
@Composable
private fun GatesPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { GatesContent(PreviewGates) {} }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Gate dialog - opening")
@Composable
private fun GateDialogPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        GateDialog(PreviewGates.gates[0], sending = false) {}
    }
}
