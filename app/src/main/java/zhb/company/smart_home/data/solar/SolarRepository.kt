package zhb.company.smart_home.data.solar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.domain.solar.SolarInfo
import zhb.company.smart_home.domain.solar.SolarJson
import zhb.company.smart_home.domain.solar.SolarState

/** One reading kept for the live chart: Unix seconds and powers in W (null while unknown). */
data class SolarSample(val timestamp: Long, val pv: Double?, val house: Double?, val grid: Double?)

/**
 * The solar plant: the latest state from the `das-solar` bridge on the RPi (`solar/state`, the
 * powers, retained, every 10 s, merged with `solar/detail`, everything else, every 60 s), what
 * the bridge knows about the inverter (`solar/info`) and whether the bridge itself runs
 * (`solar/bridge`). The last [keepSeconds] of readings stay in memory for a live
 * chart; longer history belongs to the logger on the RPi.
 */
class SolarRepository(
    mqtt: SmartHomeRepository,
    private val keepSeconds: Long = 3600,
) {
    private val _state = MutableStateFlow<SolarState?>(null)
    val state: StateFlow<SolarState?> = _state.asStateFlow()

    private val _info = MutableStateFlow<SolarInfo?>(null)
    val info: StateFlow<SolarInfo?> = _info.asStateFlow()

    /** null until the bridge's retained status arrives. */
    private val _bridgeOnline = MutableStateFlow<Boolean?>(null)
    val bridgeOnline: StateFlow<Boolean?> = _bridgeOnline.asStateFlow()

    private val _samples = MutableStateFlow<List<SolarSample>>(emptyList())
    val samples: StateFlow<List<SolarSample>> = _samples.asStateFlow()

    private var lastState: String? = null
    private var lastDetail: String? = null

    init {
        mqtt.addMessageListener { topic, payload, _ -> onMessage(topic, payload) }
    }

    internal fun onMessage(topic: String, payload: String) {
        when (topic) {
            SolarJson.STATE -> {
                lastState = payload
                val s = SolarJson.merge(lastState, lastDetail)
                _state.value = s
                if (s != null) addSample(s)
            }
            SolarJson.DETAIL -> {
                lastDetail = payload
                _state.value = SolarJson.merge(lastState, lastDetail)
            }
            SolarJson.INFO -> _info.value = SolarJson.parseInfo(payload)
            SolarJson.BRIDGE -> _bridgeOnline.value = when (payload.trim()) {
                "online" -> true
                "offline" -> false
                else -> null
            }
        }
    }

    private fun addSample(s: SolarState) {
        val ts = s.timestamp ?: return
        _samples.update { list ->
            // The retained message arrives again on every reconnect: keep one sample per reading.
            if (list.lastOrNull()?.let { it.timestamp >= ts } == true) return@update list
            (list + SolarSample(ts, s.pvPower, s.housePower, s.gridPower)).dropWhile { it.timestamp < ts - keepSeconds }
        }
    }
}
