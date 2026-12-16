package zhb.company.smart_home.domain.solar

import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.double
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.string
import zhb.company.smart_home.domain.node.strings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One PV string: voltage, current and their product. */
data class PvString(val voltage: Double?, val current: Double?) {
    val power: Double? get() = if (voltage != null && current != null) voltage * current else null
}

/**
 * Energy since the bridge's daily baseline (local midnight; later on the day das-solar first ran),
 * in kWh: [pv] produced, [exported] fed to the grid, [imported] taken from it, [used] produced and used
 * in the house, [house] the house's consumption ([used] + [imported]). [sinceSeconds] is the baseline.
 */
data class SolarToday(
    val sinceSeconds: Long,
    val pv: Double,
    val exported: Double,
    val imported: Double,
    val used: Double,
    val house: Double,
) {
    /** Share of the production used in the house (FusionSolar "Consumed"), 0..1. */
    val selfUseShare: Double? get() = if (pv > 0) (used / pv).coerceIn(0.0, 1.0) else null
    /** Share of the consumption covered by the panels (FusionSolar "From PV"), 0..1. */
    val fromPvShare: Double? get() = if (house > 0) (used / house).coerceIn(0.0, 1.0) else null
}

/** Three phases of one quantity (L1, L2, L3). */
data class Phases(val l1: Double?, val l2: Double?, val l3: Double?)

/**
 * Retained `bozaSub/kuca/solar/state` from `das-solar` on the RPi (DAS repo,
 * `05_eksperimenti/solar_bridge`): the Huawei SUN2000 inverter and the grid meter behind it,
 * read over Modbus TCP every 10 s. Powers in W, energies in kWh. [gridPower] is positive while
 * the house feeds the grid and negative while it takes from it; [housePower] = [acPower] - [gridPower].
 * When the inverter does not answer, the bridge sends only `online:false`, so every value is null.
 */
data class SolarState(
    val online: Boolean,
    val pvPower: Double? = null,
    val pv1: PvString = PvString(null, null),
    val pv2: PvString = PvString(null, null),
    val acPower: Double? = null,
    val acReactive: Double? = null,
    val acPowerFactor: Double? = null,
    val acFrequency: Double? = null,
    val lineVoltage: Phases = Phases(null, null, null),
    val phaseVoltage: Phases = Phases(null, null, null),
    val phaseCurrent: Phases = Phases(null, null, null),
    val efficiency: Double? = null,
    val temperature: Double? = null,
    val insulation: Double? = null,
    val statusCode: Int? = null,
    val status: String? = null,
    val yieldToday: Double? = null,
    val yieldTotal: Double? = null,
    val meterStatus: Int? = null,
    val meterVoltage: Phases = Phases(null, null, null),
    val meterCurrent: Phases = Phases(null, null, null),
    val gridPower: Double? = null,
    val gridReactive: Double? = null,
    val gridPowerFactor: Double? = null,
    val gridFrequency: Double? = null,
    val exportTotal: Double? = null,
    val importTotal: Double? = null,
    val housePower: Double? = null,
    /** Part of the inverter's output used in the house right now (the rest goes to the grid). */
    val usedPower: Double? = null,
    /** Daily totals (das-solar 1.1+); null with an older bridge or while the inverter is offline. */
    val today: SolarToday? = null,
    /** Active inverter alarms by name (das-solar 1.2+); null when the bridge does not read them. */
    val alarms: List<String>? = null,
    /** Unix seconds of the bridge's reading. */
    val timestamp: Long? = null,
) {
    val phase: SolarPhase get() = SolarPhase.of(online, status)

    /** Share of the inverter's output used in the house right now, 0..1; null while it produces nothing. */
    val selfUse: Double?
        get() {
            val ac = acPower ?: return null
            val grid = gridPower ?: return null
            if (ac <= 0) return null
            return ((ac - grid.coerceAtLeast(0.0)) / ac).coerceIn(0.0, 1.0)
        }
}

/** `bozaSub/kuca/solar/info`: what the bridge read once from the inverter. */
data class SolarInfo(val model: String?, val ratedPower: Double?, val host: String?, val bridgeVersion: String?)

/** What the inverter is doing, from the bridge's `status` (register 32089). */
enum class SolarPhase {
    /** Feeding the grid. */
    PRODUCING,
    /** On grid, but output limited (export limit, derating). */
    LIMITED,
    /** Waiting: no sun (night), starting, grid checks. */
    STANDBY,
    /** Stopped by a fault or a command. */
    SHUTDOWN,
    /** The inverter does not answer the bridge. */
    OFFLINE,
    UNKNOWN,
    ;

    companion object {
        fun of(online: Boolean, status: String?): SolarPhase = when {
            !online -> OFFLINE
            status == null -> UNKNOWN
            status == "on_grid" -> PRODUCING
            status.startsWith("on_grid_") -> LIMITED
            status.startsWith("standby") || status == "starting" -> STANDBY
            status.startsWith("shutdown") -> SHUTDOWN
            else -> UNKNOWN
        }
    }
}

object SolarJson {
    const val BASE = "bozaSub/kuca/solar/"
    const val STATE = "${BASE}state"
    /** das-solar 1.2+: everything else, every 60 s and on a change of status or alarms. */
    const val DETAIL = "${BASE}detail"
    const val INFO = "${BASE}info"
    const val BRIDGE = "${BASE}bridge"

    fun parseState(payload: String): SolarState? = parseJsonObject(payload)?.let(::parse)

    /**
     * The fast `state` (powers, every 10 s) on top of the last `detail` (every 60 s). While the
     * inverter does not answer, `state` alone: the last detail would show old values as current.
     * An older bridge sends everything in `state` and no detail.
     */
    fun merge(state: String?, detail: String?): SolarState? {
        val s = state?.let(::parseJsonObject)
        val d = detail?.let(::parseJsonObject)
        if (s == null) return d?.let(::parse)
        if ((s["online"] as? JsonPrimitive)?.content == "false" || d == null) return parse(s)
        return parse(JsonObject(d + s))
    }

    private fun parse(o: JsonObject): SolarState? {
        val online = o.bool("online") ?: return null
        fun d(key: String) = o.double(key)
        fun phases(prefix: String) = Phases(d("${prefix}a"), d("${prefix}b"), d("${prefix}c"))
        return SolarState(
            online = online,
            pvPower = d("pv_w"),
            pv1 = PvString(d("pv1_v"), d("pv1_a")),
            pv2 = PvString(d("pv2_v"), d("pv2_a")),
            acPower = d("ac_w"),
            acReactive = d("ac_var"),
            acPowerFactor = d("ac_pf"),
            acFrequency = d("ac_hz"),
            lineVoltage = Phases(d("grid_v_ab"), d("grid_v_bc"), d("grid_v_ca")),
            phaseVoltage = phases("grid_v_"),
            phaseCurrent = phases("grid_a_"),
            efficiency = d("efficiency"),
            temperature = d("temp_c"),
            insulation = d("insulation_mohm"),
            statusCode = o.int("status_code"),
            status = o.string("status"),
            yieldToday = d("yield_today_kwh"),
            yieldTotal = d("yield_total_kwh"),
            meterStatus = o.int("meter_status"),
            meterVoltage = phases("meter_v_"),
            meterCurrent = phases("meter_a_"),
            gridPower = d("grid_w"),
            gridReactive = d("grid_var"),
            gridPowerFactor = d("grid_pf"),
            gridFrequency = d("grid_hz"),
            exportTotal = d("export_total_kwh"),
            importTotal = d("import_total_kwh"),
            housePower = d("house_w"),
            usedPower = d("pv_used_w"),
            today = o.long("today_since")?.let { since ->
                SolarToday(
                    sinceSeconds = since,
                    pv = d("pv_today_kwh") ?: return@let null,
                    exported = d("export_today_kwh") ?: return@let null,
                    imported = d("import_today_kwh") ?: return@let null,
                    used = d("used_today_kwh") ?: return@let null,
                    house = d("house_today_kwh") ?: return@let null,
                )
            },
            alarms = o.strings("alarms"),
            timestamp = o.long("ts"),
        )
    }

    fun parseInfo(payload: String): SolarInfo? {
        val o = parseJsonObject(payload) ?: return null
        return SolarInfo(o.string("model"), o.double("rated_w"), o.string("host"), o.string("bridge"))
    }
}
