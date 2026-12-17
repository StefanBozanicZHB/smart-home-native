package zhb.company.smart_home.data.gate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.gate.tmt.TmtDirect
import zhb.company.smart_home.data.gate.tmt.TmtGate
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.OneShotCommand
import zhb.company.smart_home.data.mqtt.MqttEndpoint
import zhb.company.smart_home.data.mqtt.SavedBrokers
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.GateJson
import zhb.company.smart_home.domain.gate.GatePhase
import zhb.company.smart_home.domain.gate.GateState
import zhb.company.smart_home.domain.gate.TmtProtocol

/** Whether the home broker may be reachable at all: over Wi-Fi, Ethernet or a VPN, not over mobile data alone. */
fun interface HomeNetwork {
    fun mayReachHome(): Boolean
}

class AndroidHomeNetwork(private val context: Context) : HomeNetwork {
    override fun mayReachHome(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return listOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_ETHERNET, NetworkCapabilities.TRANSPORT_VPN)
            .any(caps::hasTransport)
    }
}

/**
 * The gates from wherever they can be reached. At home (or over the VPN) through the TMT bridge on
 * the RPi, as before; when the house cannot be reached, straight through the TMT cloud with this
 * phone's certificates ([TmtGates], read from Firebase after sign-in), so the gates open from anywhere
 * with internet, even with the RPi down.
 *
 * A command goes out exactly once: it falls back to the direct way only when the house did not take
 * it at all (no connection), never after a bridge that got it stayed silent.
 */
class GateControl(
    private val mqtt: SmartHomeRepository,
    private val bridge: GateRepository,
    private val tmtGates: TmtGates,
    private val direct: TmtDirect,
    /** The saved house brokers ([SavedBrokers]). */
    private val brokers: suspend () -> List<MqttEndpoint>?,
    private val oneShot: OneShotCommand,
    private val network: HomeNetwork,
    private val scope: CoroutineScope,
    /** Gates move only for a signed-in user (widgets and voice included). */
    private val signedIn: suspend () -> Boolean,
    /** The bridge answers once the controller acknowledged (about 1.5 s, up to 10 s). */
    private val bridgeAnswerTimeoutMs: Long = 12_000,
    /** A whole run takes about 25 s; then the direct state is read again. */
    private val refreshAfterMs: Long = 30_000,
) {
    private val directStates = MutableStateFlow<Map<String, GateState>>(emptyMap())
    private val refreshing = ConcurrentHashMap.newKeySet<String>()

    /**
     * The bridge's gates, plus linked gates the bridge does not report (away from home): those from
     * what the phone last read from the cloud, or "unknown" until read.
     */
    val gates: StateFlow<Map<String, GateState>> = combine(
        bridge.gates, bridge.bridgeOnline, mqtt.connectionState, tmtGates.gates, directStates,
    ) { fromBridge, bridgeOnline, connection, linked, read ->
        val live = connection is MqttConnectionState.Connected && bridgeOnline != false
        // Away from home the bridge's last states are old: a linked gate shows what the phone read itself.
        val shown = if (live) fromBridge else fromBridge - linked.map { it.id }.toSet()
        shown + linked.filter { it.id !in shown }.associate { gate ->
            gate.id to (read[gate.id] ?: GateState(gate.id, gate.name, GatePhase.UNKNOWN, null, online = true, direct = true))
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    suspend fun send(id: String, command: GateCommand): CommandOutcome {
        if (!signedIn()) return CommandOutcome.Rejected(SIGNED_OUT)
        val linked = tmtGates.get(id)
        if (mqtt.connectionState.value is MqttConnectionState.Connected) {
            // Connected to the house: the bridge, unless it is known to be down or does not know this gate.
            if (servedByBridge(id) || linked == null) return bridge.send(id, command)
            return sendDirect(linked, command)
        }
        if (network.mayReachHome()) {
            val endpoints = brokers()
            if (endpoints != null) {
                val outcome = oneShot.send(endpoints, GateJson.setTopic(id), GateJson.BASE + GateJson.RESULT, bridgeAnswerTimeoutMs) { cmdId ->
                    GateJson.setCommand(cmdId, command)
                }
                if (outcome != CommandOutcome.NotConnected || linked == null) return outcome
            }
        }
        return linked?.let { sendDirect(it, command) } ?: CommandOutcome.NotConnected
    }

    /** Reads a linked gate's state from the cloud when the bridge does not report it. */
    fun refresh(id: String) {
        if (servedByBridge(id) || !refreshing.add(id)) return
        scope.launch {
            try {
                val gate = tmtGates.get(id) ?: return@launch
                val status = direct.status(gate)
                directStates.update { states ->
                    val known = states[id] ?: GateState(id, gate.name, GatePhase.UNKNOWN, null, online = true, direct = true)
                    states + (id to if (status == null) known else known.copy(
                        phase = TmtProtocol.phaseOf(status),
                        position = status.position,
                        online = status.connected != false,
                    ))
                }
            } finally {
                refreshing.remove(id)
            }
        }
    }

    private fun servedByBridge(id: String): Boolean =
        mqtt.connectionState.value is MqttConnectionState.Connected && bridge.bridgeOnline.value != false && id in bridge.gates.value

    private suspend fun sendDirect(gate: TmtGate, command: GateCommand): CommandOutcome {
        val outcome = direct.send(gate, command)
        if (outcome is CommandOutcome.Accepted) {
            directStates.update { states ->
                val known = states[gate.id] ?: GateState(gate.id, gate.name, GatePhase.UNKNOWN, null, online = true, direct = true)
                states + (gate.id to known.copy(phase = TmtProtocol.phaseAfter(command), online = true))
            }
            scope.launch {
                delay(refreshAfterMs)
                refresh(gate.id)
            }
        }
        return outcome
    }

    companion object {
        /** [send] refused: nobody is signed in on this phone. */
        const val SIGNED_OUT = "signed_out"
    }
}
