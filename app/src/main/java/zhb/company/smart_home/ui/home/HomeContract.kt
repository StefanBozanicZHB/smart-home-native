package zhb.company.smart_home.ui.home

import zhb.company.smart_home.domain.heating.HeatPumpStatus
import zhb.company.smart_home.domain.model.Reading
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.domain.solar.SolarPhase
import zhb.company.smart_home.ui.house.AcUi

/** Something wrong right now; shown at the top of the home screen until it is resolved. */
sealed interface HomeAlert {
    data object NotConnected : HomeAlert

    /** The connection dropped and the app is reconnecting by itself. */
    data class Reconnecting(val attempt: Int) : HomeAlert
    data class NodeOffline(val label: String, val lastWill: Boolean) : HomeAlert

    /** Heating is in safe mode (pump off); [reason] is the firmware reason code. */
    data class HeatingSafeMode(val reason: String?) : HomeAlert
}

data class ZoneSummary(
    val id: String,
    val roomTemp: String,
    val target: String?,
    val demand: Boolean,
)

data class HeatingSummary(
    val online: Boolean = false,
    val status: HeatPumpStatus = HeatPumpStatus.Unknown,
    val mainSwitch: Boolean = false,
    val pump: Boolean = false,
    val flowTemp: String = NO_VALUE,
    val zones: List<ZoneSummary> = emptyList(),
)

/** The solar plant in brief; the details are on its own tab. */
data class SolarSummary(
    /** null until the first reading arrives. */
    val phase: SolarPhase? = null,
    val pvPower: Double? = null,
    val todayKwh: Double? = null,
    /** Positive while the house feeds the grid, negative while it takes from it. */
    val gridPower: Double? = null,
    val alarm: Boolean = false,
)

data class HomeState(
    val connected: Boolean = false,
    val alerts: List<HomeAlert> = emptyList(),
    val sections: List<HomeSection> = HomeLayout.sections(
        HomeSignals(false, false, false),
    ),
    val heating: HeatingSummary = HeatingSummary(),
    val solar: SolarSummary = SolarSummary(),

    val outdoorTemp: String = NO_VALUE,
    val groundTemp: String = NO_VALUE,
    val groundHumidity: String = NO_VALUE,
    val upperTemp: String = NO_VALUE,
    val upperHumidity: String = NO_VALUE,
    /** Readings that stopped updating, with the time of their last update. */
    val staleSince: Map<Reading, Long> = emptyMap(),

    val sprinklerAuto: Boolean = false,
    /** Next scheduled start ("HH:MM", node time), "--:--" if none. */
    val sprinklerStartTime: String = "--:--",
    /** Sprinkler zone running now (1-6), null if none. */
    val sprinklerRunningZone: Int? = null,


    val devicesOnList: List<String> = emptyList(),
    /** Air conditioners running now; "Laku noć" does not switch these off. */
    val acsOn: List<AcUi> = emptyList(),
    val showDevicesOnDialog: Boolean = false,
)

sealed interface HomeIntent {
    data object TurnHeatingOn : HomeIntent
    data object ShowDevicesOnDialog : HomeIntent
    data object DismissDevicesOnDialog : HomeIntent
    data object Goodnight : HomeIntent
}

sealed interface HomeEffect {
    data class ShowToast(@androidx.annotation.StringRes val messageRes: Int) : HomeEffect

    /** "Laku noć" sent switch-off commands that [devices] did not confirm. */
    data class GoodnightIncomplete(val devices: List<zhb.company.smart_home.domain.GoodNightDevice>) : HomeEffect
}
