package zhb.company.smart_home.domain.climate

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.string

/** The Gree air conditioners upstairs, bridged to MQTT by `das-gree` on the RPi (DAS repo, `05_eksperimenti/gree_bridge`). */
enum class AcUnit(val id: String, val label: String, val shortLabel: String) {
    BEDROOM("spavaca", "Spavaća soba", "Spavaća"),
    LARGE_ROOM("veca", "Veća soba", "Veća"),
    SMALL_ROOM("manja", "Manja soba", "Manja"),
    ;

    companion object {
        fun byId(id: String): AcUnit? = entries.firstOrNull { it.id == id }
    }
}

enum class AcMode(val id: String) {
    AUTO("auto"), COOL("cool"), DRY("dry"), FAN("fan"), HEAT("heat");

    companion object {
        fun byId(id: String?): AcMode? = entries.firstOrNull { it.id == id }
    }
}

/** Fan speed; [level] 0 = auto, 1-5 = low to high. */
enum class AcFan(val id: String, val level: Int) {
    AUTO("auto", 0), LOW("low", 1), MEDIUM_LOW("medium_low", 2), MEDIUM("medium", 3), MEDIUM_HIGH("medium_high", 4), HIGH("high", 5);

    companion object {
        fun byId(id: String?): AcFan? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Louver positions as the Gree protocol has them: 0 still, 1 swinging, 2-6 fixed (up-down: top to
 * bottom; left-right: left to right), and up-down 7-11 swinging over part of the range.
 */
object AcSwing {
    const val STILL = 0
    const val SWING = 1
    const val FIXED_FIRST = 2
    const val FIXED_LAST = 6
    const val UD_MAX = 11
    const val LR_MAX = 6

    fun isFixed(v: Int?) = v != null && v in FIXED_FIRST..FIXED_LAST
    fun isSwinging(v: Int?) = v == SWING || (v != null && v > FIXED_LAST)
}

/**
 * Retained `bozaSub/kuca/klima/<id>/state`. [roomTemperature] is the unit's own sensor: whole °C,
 * measured at the indoor unit near the ceiling, so only a rough idea of the room.
 */
data class AcState(
    val power: Boolean,
    val mode: AcMode?,
    val target: Int?,
    val roomTemperature: Int?,
    val fan: AcFan? = null,
    val quiet: Boolean = false,
    val turbo: Boolean = false,
    val swingUd: Int? = null,
    val swingLr: Int? = null,
    val light: Boolean = false,
    val health: Boolean = false,
    val sleep: Boolean = false,
    /** Keeps 8 °C (heating only). */
    val heat8: Boolean = false,
    /** X-Fan: dries the coil after switching off (cooling and drying only). */
    val xfan: Boolean = false,
    /** SE energy saving (cooling only). */
    val saving: Boolean = false,
    val online: Boolean = true,
    /** Unix seconds of the bridge's reading. */
    val timestamp: Long? = null,
)

/** A change to some settings of a unit; null = unchanged. */
data class AcChange(
    val power: Boolean? = null,
    val mode: AcMode? = null,
    val target: Int? = null,
    val fan: AcFan? = null,
    val quiet: Boolean? = null,
    val turbo: Boolean? = null,
    val swingUd: Int? = null,
    val swingLr: Int? = null,
    val light: Boolean? = null,
    val health: Boolean? = null,
    val sleep: Boolean? = null,
    val heat8: Boolean? = null,
    val xfan: Boolean? = null,
    val saving: Boolean? = null,
) {
    val isEmpty: Boolean get() = this == AcChange()

    /** This change with [newer]'s fields on top. */
    fun then(newer: AcChange) = AcChange(
        newer.power ?: power, newer.mode ?: mode, newer.target ?: target, newer.fan ?: fan, newer.quiet ?: quiet,
        newer.turbo ?: turbo, newer.swingUd ?: swingUd, newer.swingLr ?: swingLr, newer.light ?: light,
        newer.health ?: health, newer.sleep ?: sleep, newer.heat8 ?: heat8, newer.xfan ?: xfan, newer.saving ?: saving,
    )

    /** Drops the fields that [done] set to the same value (a newer request keeps its own). */
    fun without(done: AcChange): AcChange {
        fun <T> keep(mine: T?, theirs: T?) = mine.takeUnless { theirs != null && it == theirs }
        return AcChange(
            keep(power, done.power), keep(mode, done.mode), keep(target, done.target), keep(fan, done.fan),
            keep(quiet, done.quiet), keep(turbo, done.turbo), keep(swingUd, done.swingUd), keep(swingLr, done.swingLr),
            keep(light, done.light), keep(health, done.health), keep(sleep, done.sleep), keep(heat8, done.heat8),
            keep(xfan, done.xfan), keep(saving, done.saving),
        )
    }

    fun applyTo(s: AcState) = s.copy(
        power = power ?: s.power, mode = mode ?: s.mode, target = target ?: s.target, fan = fan ?: s.fan,
        quiet = quiet ?: s.quiet, turbo = turbo ?: s.turbo, swingUd = swingUd ?: s.swingUd, swingLr = swingLr ?: s.swingLr,
        light = light ?: s.light, health = health ?: s.health, sleep = sleep ?: s.sleep, heat8 = heat8 ?: s.heat8,
        xfan = xfan ?: s.xfan, saving = saving ?: s.saving,
    )

    /** The unit's state already shows every field of this change. */
    fun isAppliedIn(s: AcState) = applyTo(s) == s
}

object AcJson {
    const val BASE = "bozaSub/kuca/klima/"
    const val RESULT = "result"
    const val TARGET_MIN = 16
    const val TARGET_MAX = 30

    fun stateTopic(unit: AcUnit) = "$BASE${unit.id}/state"
    fun setTopic(unit: AcUnit) = "$BASE${unit.id}/set"

    fun parseState(payload: String): AcState? {
        val o = parseJsonObject(payload) ?: return null
        return AcState(
            power = o.bool("power") ?: return null,
            mode = AcMode.byId(o.string("mode")),
            target = o.int("target"),
            roomTemperature = o.int("room"),
            fan = AcFan.byId(o.string("fan")),
            quiet = o.bool("quiet") ?: false,
            turbo = o.bool("turbo") ?: false,
            // Before das-gree had swing_ud only "swing" (true/false) was reported.
            swingUd = o.int("swing_ud") ?: o.bool("swing")?.let { if (it) AcSwing.SWING else AcSwing.STILL },
            swingLr = o.int("swing_lr"),
            light = o.bool("light") ?: false,
            health = o.bool("health") ?: false,
            sleep = o.bool("sleep") ?: false,
            heat8 = o.bool("heat8") ?: false,
            xfan = o.bool("xfan") ?: false,
            saving = o.bool("saving") ?: false,
            online = o.bool("online") ?: true,
            timestamp = o.long("ts"),
        )
    }

    /** `{"power":true,"mode":"heat","target":21,"id":"..."}`; only the fields of [change]. */
    fun setCommand(id: String, change: AcChange): String = buildJsonObject {
        change.power?.let { put("power", it) }
        change.mode?.let { put("mode", it.id) }
        change.target?.let { put("target", it.coerceIn(TARGET_MIN, TARGET_MAX)) }
        change.fan?.let { put("fan", it.id) }
        change.quiet?.let { put("quiet", it) }
        change.turbo?.let { put("turbo", it) }
        change.swingUd?.let { put("swing_ud", it.coerceIn(0, AcSwing.UD_MAX)) }
        change.swingLr?.let { put("swing_lr", it.coerceIn(0, AcSwing.LR_MAX)) }
        change.light?.let { put("light", it) }
        change.health?.let { put("health", it) }
        change.sleep?.let { put("sleep", it) }
        change.heat8?.let { put("heat8", it) }
        change.xfan?.let { put("xfan", it) }
        change.saving?.let { put("saving", it) }
        put("id", id)
    }.toString()

    fun setCommand(id: String, power: Boolean? = null, mode: AcMode? = null, target: Int? = null): String =
        setCommand(id, AcChange(power = power, mode = mode, target = target))
}
