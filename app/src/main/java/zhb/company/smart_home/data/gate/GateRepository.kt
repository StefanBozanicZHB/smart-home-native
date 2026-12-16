package zhb.company.smart_home.data.gate

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.node.NodeCommandClient
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.GateJson
import zhb.company.smart_home.domain.gate.GateState

/**
 * The yard gates: their state from the TMT bridge on the RPi (`kapija/<id>/state`, retained,
 * on every change and every 30 s) and commands answered on `kapija/result`. The bridge answers
 * ok once the controller acknowledged the command (about 1.5 s); the movement follows in state.
 */
class GateRepository(
    private val mqtt: SmartHomeRepository,
    commandTimeoutMs: Long = 15_000,
    newId: () -> String = NodeCommandClient.defaultIdGenerator(),
) {
    private val _gates = MutableStateFlow<Map<String, GateState>>(emptyMap())
    val gates: StateFlow<Map<String, GateState>> = _gates.asStateFlow()

    private val _bridgeOnline = MutableStateFlow<Boolean?>(null)
    /** The bridge's retained `kapija/bridge`; null until heard. */
    val bridgeOnline: StateFlow<Boolean?> = _bridgeOnline.asStateFlow()

    private val commands = NodeCommandClient(mqtt, commandTimeoutMs, newId)

    init {
        mqtt.addMessageListener { topic, payload, _ -> onMessage(topic, payload) }
    }

    suspend fun send(id: String, command: GateCommand): CommandOutcome =
        commands.send(GateJson.setTopic(id)) { cmdId -> GateJson.setCommand(cmdId, command) }

    internal fun onMessage(topic: String, payload: String) {
        if (!topic.startsWith(GateJson.BASE)) return
        val path = topic.substring(GateJson.BASE.length)
        if (path == GateJson.RESULT) return commands.onResult(payload)
        if (path == GateJson.BRIDGE) {
            _bridgeOnline.value = payload.trim() == "online"
            return
        }
        val parts = path.split('/')
        if (parts.size != 2 || parts[1] != "state") return
        val id = parts[0]
        val state = GateJson.parseState(id, payload)
        _gates.update { if (state == null) it - id else it + (id to state) }
    }
}
