package zhb.company.smart_home.ui.house

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.climate.AcRepository
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.climate.AcJson
import zhb.company.smart_home.domain.climate.AcMode
import zhb.company.smart_home.domain.climate.AcState
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.domain.model.Reading
import zhb.company.smart_home.ui.command.awaitNodeState
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.ui.format.Readings

/** Room climate: ground floor (Node 4), upper floor (Node 8) and the three air conditioners upstairs. */
class HouseViewModel(repository: SmartHomeRepository, private val acs: AcRepository) : ViewModel() {

    /** What the user asked for and is not yet confirmed by the bridge's state. */
    private data class Requested(val power: Boolean? = null, val mode: AcMode? = null, val target: Int? = null)

    private val requested = MutableStateFlow<Map<AcUnit, Requested>>(emptyMap())
    private val message = MutableStateFlow<HouseMessage?>(null)
    private val targetJobs = mutableMapOf<AcUnit, Job>()

    private val rooms = repository.state.map { home ->
        Pair(
            RoomUi(
                online = home.isNodeOnline(4),
                temperature = Readings.temperature(home.temperatureLivingRoomDown),
                staleSince = home.staleSince(Reading.GROUND_TEMPERATURE),
                humidity = Readings.percent(home.humidityLivingRoomDown),
            ),
            RoomUi(
                online = home.isNodeOnline(8),
                temperature = Readings.temperature(home.temperatureLivingRoomUp),
                staleSince = home.staleSince(Reading.UPPER_TEMPERATURE),
                humidity = Readings.percent(home.humidityLivingRoomUp),
            ),
        )
    }

    val state: StateFlow<HouseState> = combine(rooms, acs.states, requested, message) { (ground, upper), states, asked, msg ->
        HouseState(
            ground = ground,
            upper = upper,
            acs = AcUnit.entries.map { unit -> acUi(unit, states[unit], asked[unit]) },
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HouseState())

    fun onIntent(intent: HouseIntent) {
        when (intent) {
            is HouseIntent.SetAcPower -> send(intent.unit, Requested(power = intent.on)) { acs.set(intent.unit, power = intent.on) }
            is HouseIntent.SetAcMode -> send(intent.unit, Requested(mode = intent.mode)) { acs.set(intent.unit, mode = intent.mode) }
            is HouseIntent.SetAcTarget -> setTarget(intent.unit, intent.target.coerceIn(AcJson.TARGET_MIN, AcJson.TARGET_MAX))
            HouseIntent.MessageShown -> message.value = null
        }
    }

    /** A few taps on +/- in a row become one command, sent once the taps stop. */
    private fun setTarget(unit: AcUnit, target: Int) {
        merge(unit, Requested(target = target))
        targetJobs[unit]?.cancel()
        targetJobs[unit] = viewModelScope.launch {
            delay(TARGET_SETTLE_MS)
            run(unit, Requested(target = target)) { acs.set(unit, target = target) }
        }
    }

    private fun send(unit: AcUnit, change: Requested, block: suspend () -> CommandOutcome) {
        merge(unit, change)
        viewModelScope.launch { run(unit, change, block) }
    }

    private suspend fun run(unit: AcUnit, change: Requested, block: suspend () -> CommandOutcome) {
        val outcome = block()
        if (outcome is CommandOutcome.Accepted) {
            // The bridge reads the unit again right after the command; wait for that state.
            awaitNodeState(acs.states) { applied(it[unit], change) }
        } else {
            message.value = when (outcome) {
                is CommandOutcome.Rejected -> HouseMessage.Rejected(outcome.error)
                CommandOutcome.Timeout -> HouseMessage.Timeout
                else -> HouseMessage.NotConnected
            }
        }
        clear(unit, change)
    }

    private fun merge(unit: AcUnit, change: Requested) = requested.update { all ->
        val old = all[unit] ?: Requested()
        all + (unit to Requested(change.power ?: old.power, change.mode ?: old.mode, change.target ?: old.target))
    }

    /** Drops only the fields of [change] that still hold its values (a newer tap keeps its own). */
    private fun clear(unit: AcUnit, change: Requested) = requested.update { all ->
        val old = all[unit] ?: return@update all
        val left = Requested(
            power = old.power.takeUnless { change.power != null && it == change.power },
            mode = old.mode.takeUnless { change.mode != null && it == change.mode },
            target = old.target.takeUnless { change.target != null && it == change.target },
        )
        if (left == Requested()) all - unit else all + (unit to left)
    }

    private fun applied(s: AcState?, change: Requested) = s != null &&
        (change.power == null || s.power == change.power) &&
        (change.mode == null || s.mode == change.mode) &&
        (change.target == null || s.target == change.target)

    private fun acUi(unit: AcUnit, s: AcState?, asked: Requested?) = AcUi(
        unit = unit,
        known = s != null,
        online = s?.online == true,
        power = asked?.power ?: s?.power ?: false,
        mode = asked?.mode ?: s?.mode,
        target = asked?.target ?: s?.target,
        roomTemperature = s?.roomTemperature?.toString() ?: NO_VALUE,
        pending = asked != null,
    )

    private companion object {
        const val TARGET_SETTLE_MS = 800L
    }
}
