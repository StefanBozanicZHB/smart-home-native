package zhb.company.smart_home.data.climate

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.node.NodeCommandClient
import zhb.company.smart_home.domain.climate.AcChange
import zhb.company.smart_home.domain.climate.AcJson
import zhb.company.smart_home.domain.climate.AcMode
import zhb.company.smart_home.domain.climate.AcState
import zhb.company.smart_home.domain.climate.AcUnit

/**
 * The upstairs air conditioners: their state from the Gree bridge on the RPi
 * (`klima/<id>/state`, retained, every 30 s) and commands answered on `klima/result`.
 */
class AcRepository(
    private val mqtt: SmartHomeRepository,
    commandTimeoutMs: Long = 10_000,
    newId: () -> String = NodeCommandClient.defaultIdGenerator(),
) {
    private val _states = MutableStateFlow<Map<AcUnit, AcState>>(emptyMap())
    val states: StateFlow<Map<AcUnit, AcState>> = _states.asStateFlow()

    private val commands = NodeCommandClient(mqtt, commandTimeoutMs, newId)

    init {
        mqtt.addMessageListener { topic, payload, _ -> onMessage(topic, payload) }
    }

    /** Only the fields given change; the others stay as they are on the unit. */
    suspend fun set(unit: AcUnit, power: Boolean? = null, mode: AcMode? = null, target: Int? = null): CommandOutcome =
        set(unit, AcChange(power = power, mode = mode, target = target))

    suspend fun set(unit: AcUnit, change: AcChange): CommandOutcome =
        commands.send(AcJson.setTopic(unit)) { id -> AcJson.setCommand(id, change) }

    internal fun onMessage(topic: String, payload: String) {
        if (!topic.startsWith(AcJson.BASE)) return
        val path = topic.substring(AcJson.BASE.length)
        if (path == AcJson.RESULT) return commands.onResult(payload)
        val parts = path.split('/')
        if (parts.size != 2 || parts[1] != "state") return
        val unit = AcUnit.byId(parts[0]) ?: return
        val state = AcJson.parseState(payload)
        _states.update { if (state == null) it - unit else it + (unit to state) }
    }
}
