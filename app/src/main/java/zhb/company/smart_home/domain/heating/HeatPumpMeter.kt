package zhb.company.smart_home.domain.heating

import java.time.LocalDate
import zhb.company.smart_home.data.history.HistorySeries
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.parseJsonObject

/**
 * The electricity meter of the heat pump circuit (Node 10, Schneider iEM3150), from its retained
 * topics. [powerW] and [energyKwh] (the counter on the meter's display) are null while the node
 * has withdrawn them (no valid reading for 2 min). [running]: the compressor really draws power;
 * Node 5 only knows that its relay is closed.
 */
data class HeatPumpMeter(
    val powerW: Double? = null,
    val energyKwh: Double? = null,
    val meterOk: Boolean? = null,
    val running: Boolean? = null,
) {
    /** Applies one message; [path] is relative to `bozaSub/kuca/node10/`. Other topics change nothing. */
    fun with(path: String, payload: String): HeatPumpMeter = when (path) {
        "power" -> copy(powerW = payload.trim().toDoubleOrNull())
        "energy" -> copy(energyKwh = payload.trim().toDoubleOrNull())
        "state" -> parseJsonObject(payload)?.let { copy(meterOk = it.bool("meter_ok"), running = it.bool("running")) } ?: this
        else -> this
    }

    companion object {
        /**
         * kWh since local midnight: the live counter minus its midnight value, which the RPi writes
         * with the day history ([HistorySeries.base]). Null when that value is missing or from
         * another day (the first minutes after midnight), or the counter is lower (meter replaced).
         */
        fun todayKwh(energyKwh: Double?, history: HistorySeries?, today: LocalDate): Double? {
            val base = history?.base ?: return null
            if (energyKwh == null || history.baseDay != today) return null
            return (energyKwh - base).takeIf { it >= 0 }
        }
    }
}
