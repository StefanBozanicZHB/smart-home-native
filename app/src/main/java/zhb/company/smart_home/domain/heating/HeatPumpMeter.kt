package zhb.company.smart_home.domain.heating

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import zhb.company.smart_home.data.history.HistoryDoc
import zhb.company.smart_home.data.history.HistorySeries
import zhb.company.smart_home.data.history.HistorySeriesNames
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.parseJsonObject

/**
 * The last compressor start or stop (`node10/run`, retained). [atUptime] is the node's uptime (s)
 * at that moment; [runSeconds] and [runWh] are set for a stop (the run that ended).
 */
data class CompressorRun(val running: Boolean, val atUptime: Long, val runSeconds: Long?, val runWh: Long?)

/** Compressor today from the RPi day history: run time and starts since local midnight. */
data class CompressorToday(val runMinutes: Int, val starts: Int?)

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
    /** Node uptime (s) from its latest `state`, to tell how long ago [lastRun] was. */
    val uptime: Long? = null,
    val lastRun: CompressorRun? = null,
) {
    /** Minutes since [lastRun] (null if unknown or from before the node's last restart). */
    val minutesSinceLastRun: Long?
        get() {
            val run = lastRun ?: return null
            val up = uptime ?: return null
            return (up - run.atUptime).takeIf { it >= 0 }?.div(60)
        }

    /** Applies one message; [path] is relative to `bozaSub/kuca/node10/`. Other topics change nothing. */
    fun with(path: String, payload: String): HeatPumpMeter = when (path) {
        "power" -> copy(powerW = payload.trim().toDoubleOrNull())
        "energy" -> copy(energyKwh = payload.trim().toDoubleOrNull())
        "state" -> parseJsonObject(payload)?.let { copy(meterOk = it.bool("meter_ok"), running = it.bool("running"), uptime = it.long("up")) } ?: this
        "run" -> parseJsonObject(payload)?.let { o ->
            val running = o.bool("running") ?: return@let null
            val at = o.long("at") ?: return@let null
            copy(lastRun = CompressorRun(running, at, o.long("run_s"), o.long("run_wh")))
        } ?: this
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

        /**
         * Compressor run time and starts since local midnight of [today], from the day document
         * (10-minute points, so up to ~20 min behind). Null without compressor data today.
         */
        fun today(day: HistoryDoc?, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): CompressorToday? = historyToday(day, today, zone)

        /**
         * [today] plus what the history has not caught up with yet: the part of the node's current
         * or last run (`node10/run`) after the end of the day document, and its start if it came
         * after that end. Only that one run is known live; earlier runs since the end of the document
         * appear with the next history update (every 10 min).
         */
        fun today(meter: HeatPumpMeter?, day: HistoryDoc?, today: LocalDate, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): CompressorToday? {
            val base = historyToday(day, today, zone)
            val run = meter?.lastRun ?: return base
            val ago = meter.minutesSinceLastRun ?: return base
            if (meter.meterOk != true) return base
            val eventMs = nowMs - ago * 60_000
            val (startMs, endMs) = if (run.running) {
                if (meter.running != true) return base
                eventMs to nowMs
            } else {
                val s = run.runSeconds ?: return base
                eventMs - s * 1000 to eventMs
            }
            val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val from = maxOf(day?.endMs ?: midnight, midnight)
            val extraMin = ((endMs - maxOf(startMs, from)).coerceAtLeast(0) / 60_000).toInt()
            val extraStart = if (startMs >= from) 1 else 0
            if (extraMin == 0 && extraStart == 0) return base
            if (base == null && startMs < midnight && endMs < midnight) return null
            return CompressorToday(
                runMinutes = (base?.runMinutes ?: 0) + extraMin,
                starts = (base?.starts ?: if (base == null) 0 else null)?.plus(extraStart),
            )
        }

        private fun historyToday(day: HistoryDoc?, today: LocalDate, zone: ZoneId): CompressorToday? {
            day ?: return null
            val run = day[HistorySeriesNames.HEAT_PUMP_RUN] ?: return null
            val starts = day[HistorySeriesNames.HEAT_PUMP_STARTS]
            val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val idx = day.times.indices.filter { day.times[it] >= midnight && Instant.ofEpochMilli(day.times[it]).atZone(zone).toLocalDate() == today }
            val shares = idx.mapNotNull { run.avg.getOrNull(it) }
            if (shares.isEmpty()) return null
            val stepMin = if (day.times.size > 1) (day.times[1] - day.times[0]) / 60_000f else 10f
            val counts = starts?.let { s -> idx.mapNotNull { s.avg.getOrNull(it) } }
            return CompressorToday(
                runMinutes = Math.round(shares.sum() * stepMin),
                starts = counts?.takeIf { it.isNotEmpty() }?.sum()?.let { Math.round(it) },
            )
        }
    }
}
