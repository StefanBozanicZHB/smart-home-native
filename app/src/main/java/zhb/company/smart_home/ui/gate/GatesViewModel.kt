package zhb.company.smart_home.ui.gate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import zhb.company.smart_home.R
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.GateState

data class GatesState(
    val gates: List<GateState> = emptyList(),
    /** Gate whose controls are open, if any. */
    val selected: GateState? = null,
    /** Gates with a command on its way to the controller. */
    val sending: Set<String> = emptySet(),
    /** The last command each gate acknowledged from this app, highlighted like in the TMT app. */
    val lastCommand: Map<String, GateCommand> = emptyMap(),
)

sealed interface GatesIntent {
    data class Select(val id: String) : GatesIntent
    data object Dismiss : GatesIntent
    data class Send(val id: String, val command: GateCommand) : GatesIntent
}

/** Yard gates at the top of the yard screen: a tile per gate, controls in a dialog that shows the live state. */
class GatesViewModel(private val repository: GateControl) : ViewModel() {

    private val selectedId = MutableStateFlow<String?>(null)
    private val sending = MutableStateFlow<Set<String>>(emptySet())
    private val lastCommand = MutableStateFlow<Map<String, GateCommand>>(emptyMap())

    private val _messages = Channel<Int>(Channel.BUFFERED)
    /** String resources to show as a toast. */
    val messages = _messages.receiveAsFlow()

    val state: StateFlow<GatesState> = combine(repository.gates, selectedId, sending, lastCommand) { gates, selected, busy, last ->
        GatesState(
            gates = gates.values.sortedBy { it.name.lowercase() },
            selected = selected?.let(gates::get),
            sending = busy,
            lastCommand = last,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GatesState())

    fun onIntent(intent: GatesIntent) {
        when (intent) {
            is GatesIntent.Select -> {
                selectedId.value = intent.id
                repository.refresh(intent.id) // away from home: read the state from the TMT cloud
            }
            GatesIntent.Dismiss -> selectedId.value = null
            is GatesIntent.Send -> send(intent.id, intent.command)
        }
    }

    /** One command at a time per gate; the bridge never repeats it, and neither does the app. */
    private fun send(id: String, command: GateCommand) {
        if (id in sending.value) return
        sending.update { it + id }
        viewModelScope.launch {
            val outcome = repository.send(id, command)
            sending.update { it - id }
            if (outcome is CommandOutcome.Accepted) lastCommand.update { it + (id to command) }
            messageFor(outcome)?.let { _messages.send(it) }
        }
    }

    private fun messageFor(outcome: CommandOutcome): Int? = when (outcome) {
        is CommandOutcome.Accepted -> null
        is CommandOutcome.Rejected -> when {
            outcome.error == GateControl.SIGNED_OUT -> R.string.gate_widget_signed_out
            outcome.error.startsWith("no_ack") -> R.string.gate_msg_no_ack
            outcome.error.startsWith("gate_offline") || outcome.error.startsWith("cloud_offline") -> R.string.gate_msg_offline
            outcome.error.startsWith("ped_only_from_closed") -> R.string.gate_msg_ped_closed
            else -> R.string.gate_msg_rejected
        }
        CommandOutcome.Timeout -> R.string.gate_msg_no_ack
        CommandOutcome.NotConnected -> R.string.heating_msg_not_connected
    }
}
