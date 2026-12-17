package zhb.company.smart_home.data.heating

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.domain.heating.HeatPumpMeter

/** Node 10, the heat pump's electricity meter. It only measures, so there are no commands here. */
class Node10Repository(mqtt: SmartHomeRepository) {
    /** null until the node is heard (not installed yet). */
    private val _meter = MutableStateFlow<HeatPumpMeter?>(null)
    val meter: StateFlow<HeatPumpMeter?> = _meter.asStateFlow()

    init {
        mqtt.addMessageListener { topic, payload, _ -> onMessage(topic, payload) }
    }

    internal fun onMessage(topic: String, payload: String) {
        if (!topic.startsWith(BASE)) return
        val path = topic.removePrefix(BASE)
        if (path !in TOPICS) return
        _meter.update { (it ?: HeatPumpMeter()).with(path, payload) }
    }

    companion object {
        const val NODE_ID = "node10"
        private const val BASE = "bozaSub/kuca/$NODE_ID/"
        private val TOPICS = setOf("power", "energy", "state", "run")
    }
}
