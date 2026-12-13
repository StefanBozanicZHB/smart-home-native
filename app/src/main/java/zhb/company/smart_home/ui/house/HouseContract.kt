package zhb.company.smart_home.ui.house

import zhb.company.smart_home.domain.climate.AcMode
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
 * One air conditioner upstairs. [power], [mode] and [target] already show a change the user just
 * made while the command is on its way ([pending]).
 */
data class AcUi(
    val unit: AcUnit,
    /** The bridge has reported this unit at all. */
    val known: Boolean = false,
    /** The unit answers the bridge. */
    val online: Boolean = false,
    val power: Boolean = false,
    val mode: AcMode? = null,
    val target: Int? = null,
    /** The unit's own sensor, whole °C. */
    val roomTemperature: String = NO_VALUE,
    val pending: Boolean = false,
)

data class HouseState(
    val ground: RoomUi = RoomUi(),
    val upper: RoomUi = RoomUi(),
    val acs: List<AcUi> = AcUnit.entries.map { AcUi(it) },
    val message: HouseMessage? = null,
)

sealed interface HouseMessage {
    data class Rejected(val error: String) : HouseMessage
    data object Timeout : HouseMessage
    data object NotConnected : HouseMessage
}

sealed interface HouseIntent {
    data class SetAcPower(val unit: AcUnit, val on: Boolean) : HouseIntent
    data class SetAcMode(val unit: AcUnit, val mode: AcMode) : HouseIntent
    data class SetAcTarget(val unit: AcUnit, val target: Int) : HouseIntent
    data object MessageShown : HouseIntent
}
