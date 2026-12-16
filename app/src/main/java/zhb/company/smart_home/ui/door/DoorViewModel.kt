package zhb.company.smart_home.ui.door

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import zhb.company.smart_home.R
import zhb.company.smart_home.data.door.Node3Repository
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.door.AccessEvent

/** Front door (Node 3): lock state, card reader health and the last access attempt. */
data class DoorState(
    val online: Boolean = false,
    /** null until the node has reported. */
    val open: Boolean? = null,
    /** False when the RC522 card reader stopped answering. */
    val readerOk: Boolean = true,
    val lastAccess: AccessEvent? = null,
    /** How long before the node's last state the attempt happened, if known. */
    val lastAccessSecondsAgo: Long? = null,
    val confirmUnlock: Boolean = false,
)

sealed interface DoorIntent {
    /** Asks for a confirmation first. */
    data object RequestUnlock : DoorIntent
    data object ConfirmUnlock : DoorIntent
    data object DismissUnlock : DoorIntent
}

/** The front door tile, next to the gates on the yard screen. */
class DoorViewModel(repository: SmartHomeRepository, private val node3: Node3Repository) : ViewModel() {

    private val confirm = MutableStateFlow(false)

    private val _messages = Channel<Int>(Channel.BUFFERED)
    /** String resources to show as a toast. */
    val messages = _messages.receiveAsFlow()

    val state: StateFlow<DoorState> = combine(repository.state, node3.snapshot, confirm) { home, door, asking ->
        DoorState(
            online = home.isNodeOnline(3),
            open = door.state?.lockOpen,
            readerOk = door.state?.readerOk != false,
            lastAccess = door.lastAccess,
            lastAccessSecondsAgo = door.lastAccess?.secondsBefore(door.state),
            confirmUnlock = asking,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DoorState())

    fun onIntent(intent: DoorIntent) {
        when (intent) {
            DoorIntent.RequestUnlock -> if (state.value.online) confirm.value = true
            DoorIntent.DismissUnlock -> confirm.value = false
            DoorIntent.ConfirmUnlock -> {
                // A second tap on the closing dialog must not open the door again.
                if (!confirm.compareAndSet(true, false)) return
                viewModelScope.launch {
                    _messages.send(
                        when (node3.openDoor()) {
                            is CommandOutcome.Accepted -> R.string.home_door_opened
                            is CommandOutcome.Rejected -> R.string.garden_msg_failed
                            CommandOutcome.Timeout -> R.string.heating_msg_timeout
                            CommandOutcome.NotConnected -> R.string.heating_msg_not_connected
                        },
                    )
                }
            }
        }
    }
}
