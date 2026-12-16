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
import zhb.company.smart_home.domain.climate.AcChange
import zhb.company.smart_home.domain.climate.AcJson
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.domain.model.Reading
import zhb.company.smart_home.ui.command.awaitNodeState
import zhb.company.smart_home.ui.format.Readings
import kotlinx.coroutines.flow.first
import zhb.company.smart_home.data.local.LastAcStore
import zhb.company.smart_home.domain.climate.AcState

/** Room climate: ground floor (Node 4), upper floor (Node 8) and the three air conditioners upstairs. */
class HouseViewModel(
    repository: SmartHomeRepository,
    private val acs: AcRepository,
    private val lastAc: LastAcStore,
) : ViewModel() {

    /** What the user asked for and the bridge's state does not show yet. */
    private val requested = MutableStateFlow<Map<AcUnit, AcChange>>(emptyMap())
    private val message = MutableStateFlow<HouseMessage?>(null)
    /** Null until the user picks a unit or [chooseFirstAc] settles on one. */
    private val selectedAc = MutableStateFlow<AcUnit?>(null)
    /** The user has picked a unit or used its controls. */
    private var touched = false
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

    val state: StateFlow<HouseState> = combine(rooms, acs.states, requested, message, selectedAc) { (ground, upper), states, asked, msg, selected ->
        HouseState(
            ground = ground,
            upper = upper,
            acs = AcUnit.entries.map { unit ->
                val change = asked[unit]
                AcUi(unit, states[unit]?.let { s -> change?.applyTo(s) ?: s }, pending = change != null)
            },
            selectedAc = selected ?: AcUnit.entries.first(),
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HouseState())

    init {
        viewModelScope.launch { chooseFirstAc() }
    }

    /**
     * The unit shown first: one that is running, else the last one picked. It is chosen only once,
     * so the controls never change under the user's finger when a unit is switched on or off.
     */
    private suspend fun chooseFirstAc() {
        val last = lastAc.lastAc()?.let(AcUnit::byId) ?: AcUnit.entries.first()
        fun running(states: Map<AcUnit, AcState>) = AcUnit.entries.firstOrNull { states[it]?.let { s -> s.online && s.power } == true }
        // Until the units have reported, show the last one without settling on it.
        if (!selectedAc.compareAndSet(null, last)) return
        val states = acs.states.first { running(it) != null || it.size == AcUnit.entries.size }
        if (!touched) running(states)?.let { selectedAc.value = it }
    }

    fun onIntent(intent: HouseIntent) {
        when (intent) {
            is HouseIntent.SelectAc -> {
                touched = true
                selectedAc.value = intent.unit
                viewModelScope.launch { lastAc.saveLastAc(intent.unit.id) }
            }
            is HouseIntent.ChangeAc -> if (!intent.change.isEmpty) {
                touched = true
                merge(intent.unit, intent.change)
                viewModelScope.launch { run(intent.unit, intent.change) }
            }
            is HouseIntent.SetAcTarget -> {
                touched = true
                setTarget(intent.unit, intent.target.coerceIn(AcJson.TARGET_MIN, AcJson.TARGET_MAX))
            }
            HouseIntent.MessageShown -> message.value = null
        }
    }

    /** A few taps on +/- in a row become one command, sent once the taps stop. */
    private fun setTarget(unit: AcUnit, target: Int) {
        val change = AcChange(target = target)
        merge(unit, change)
        targetJobs[unit]?.cancel()
        targetJobs[unit] = viewModelScope.launch {
            delay(TARGET_SETTLE_MS)
            run(unit, change)
        }
    }

    private suspend fun run(unit: AcUnit, change: AcChange) {
        val outcome = acs.set(unit, change)
        if (outcome is CommandOutcome.Accepted) {
            // The bridge reads the unit again right after the command; wait for that state.
            awaitNodeState(acs.states) { all -> all[unit]?.let(change::isAppliedIn) == true }
        } else {
            message.value = when (outcome) {
                is CommandOutcome.Rejected -> HouseMessage.Rejected(outcome.error)
                CommandOutcome.Timeout -> HouseMessage.Timeout
                else -> HouseMessage.NotConnected
            }
        }
        requested.update { all ->
            val left = all[unit]?.without(change) ?: return@update all
            if (left.isEmpty) all - unit else all + (unit to left)
        }
    }

    private fun merge(unit: AcUnit, change: AcChange) = requested.update { all ->
        all + (unit to ((all[unit] ?: AcChange()).then(change)))
    }

    private companion object {
        const val TARGET_SETTLE_MS = 800L
    }
}
