package zhb.company.smart_home.ui.house

import zhb.company.smart_home.domain.climate.AcChange
import zhb.company.smart_home.domain.climate.AcState
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.ui.format.NO_VALUE

/**
 * One room with its sensor node. Temperature and humidity come from every room node today;
 * [extras] holds whatever a node adds later (e.g. presence from the LD2410 radar planned for
 * Node 8) without changing the screen's structure.
 */
data class RoomUi(
    val online: Boolean = false,
    val temperature: String = NO_VALUE,
    /** Last update of the temperature when it stopped updating, else null. */
    val staleSince: Long? = null,
    val humidity: String = NO_VALUE,
    val extras: List<RoomReading> = emptyList(),
)

/** An extra reading shown as one more tile: a label resource and a ready-to-show value. */
data class RoomReading(@androidx.annotation.StringRes val label: Int, val value: String)

/**
 * One air conditioner upstairs. [state] already shows a change the user just made while the
 * command is on its way ([pending]); null until the bridge has reported the unit.
 */
data class AcUi(
    val unit: AcUnit,
    val state: AcState? = null,
    val pending: Boolean = false,
) {
    val known: Boolean get() = state != null
    /** The unit answers the bridge. */
    val online: Boolean get() = state?.online == true
    /** Running now; the last known state of a unit that does not answer does not count. */
    val on: Boolean get() = online && state?.power == true
    /** The unit's own sensor, whole °C. */
    val roomTemperature: String get() = state?.roomTemperature?.toString() ?: NO_VALUE
}

data class HouseState(
    val ground: RoomUi = RoomUi(),
    val upper: RoomUi = RoomUi(),
    val acs: List<AcUi> = AcUnit.entries.map { AcUi(it) },
    /** The air conditioner whose controls are shown. */
    val selectedAc: AcUnit = AcUnit.entries.first(),
    val message: HouseMessage? = null,
)

sealed interface HouseMessage {
    data class Rejected(val error: String) : HouseMessage
    data object Timeout : HouseMessage
    data object NotConnected : HouseMessage
}

sealed interface HouseIntent {
    /** Show the controls of this unit; sends nothing to it. */
    data class SelectAc(val unit: AcUnit) : HouseIntent
    /** Any settings at once (power, mode, fan, louvers, switches). */
    data class ChangeAc(val unit: AcUnit, val change: AcChange) : HouseIntent
    /** The set temperature: a few taps in a row become one command. */
    data class SetAcTarget(val unit: AcUnit, val target: Int) : HouseIntent
    data object MessageShown : HouseIntent
}
