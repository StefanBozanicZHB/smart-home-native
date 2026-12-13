package zhb.company.smart_home.domain.climate

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.string

/** The Gree air conditioners upstairs, bridged to MQTT by `das-gree` on the RPi (DAS repo, `05_eksperimenti/gree_bridge`). */
enum class AcUnit(val id: String, val label: String) {
    BEDROOM("spavaca", "Spavaća soba"),
    LARGE_ROOM("veca", "Veća soba"),
    SMALL_ROOM("manja", "Manja soba"),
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

/**
 * Retained `bozaSub/kuca/klima/<id>/state`. [roomTemperature] is the unit's own sensor: whole °C,
 * measured at the indoor unit near the ceiling, so only a rough idea of the room.
 */
data class AcState(
    val power: Boolean,
    val mode: AcMode?,
    val target: Int?,
    val roomTemperature: Int?,
    val fan: String?,
    val online: Boolean,
    /** Unix seconds of the bridge's reading. */
    val timestamp: Long?,
)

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
            fan = o.string("fan"),
            online = o.bool("online") ?: true,
            timestamp = o.long("ts"),
        )
    }

    /** `{"power":true,"mode":"heat","target":21,"id":"..."}`; null fields are left out (unchanged). */
    fun setCommand(id: String, power: Boolean? = null, mode: AcMode? = null, target: Int? = null): String = buildJsonObject {
        power?.let { put("power", it) }
        mode?.let { put("mode", it.id) }
        target?.let { put("target", it.coerceIn(TARGET_MIN, TARGET_MAX)) }
        put("id", id)
    }.toString()
}
