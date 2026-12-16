package zhb.company.smart_home.domain.gate

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.string

/**
 * Where a gate is. [OPENING]/[CLOSING] while the motor runs; [PARTIAL] stopped in between;
 * [PEDESTRIAN] opened for walking through (the controller then reports position 0).
 */
enum class GatePhase(val id: String) {
    OPENING("opening"), CLOSING("closing"), OPEN("open"), CLOSED("closed"), PARTIAL("partial"), PEDESTRIAN("pedestrian"), UNKNOWN("unknown");

    val moving: Boolean get() = this == OPENING || this == CLOSING

    companion object {
        fun byId(id: String?): GatePhase = entries.firstOrNull { it.id == id } ?: UNKNOWN
    }
}

/** [PEDESTRIAN] opens partly, for walking through; the bridge allows it only from closed. */
enum class GateCommand(val id: String) { OPEN("open"), CLOSE("close"), STOP("stop"), PEDESTRIAN("ped") }

/**
 * Retained `bozaSub/kuca/kapija/<id>/state` from the TMT bridge on the RPi (DAS repo,
 * `05_eksperimenti/tmt_bridge`), which reaches the gates through the TMT Chow cloud.
 * Gates are not fixed in the app: every id the bridge reports shows up.
 *
 * [position] is 0 closed .. 100 open. While closing the controller sends no position, so it
 * stays at the last value until the gate is closed.
 */
data class GateState(
    val id: String,
    val name: String,
    val phase: GatePhase,
    val position: Int?,
    /** The bridge has its cloud connection and the cloud says the controller is connected. */
    val online: Boolean,
    /** Unix seconds of the bridge's state. */
    val timestamp: Long? = null,
    /**
     * Read by the phone straight from the TMT cloud, because the bridge is out of reach (away from
     * home): a snapshot, not followed live like the bridge's state.
     */
    val direct: Boolean = false,
)

object GateJson {
    const val BASE = "bozaSub/kuca/kapija/"
    const val RESULT = "result"
    /** Retained `online` / `offline` (the bridge's Last Will). */
    const val BRIDGE = "bridge"

    fun setTopic(id: String) = "$BASE$id/set"

    fun parseState(id: String, payload: String): GateState? {
        val o = parseJsonObject(payload) ?: return null
        val phase = o.string("state") ?: return null
        return GateState(
            id = id,
            name = o.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: id.replaceFirstChar { it.uppercase() },
            phase = GatePhase.byId(phase),
            position = o.int("position"),
            online = o.bool("online") ?: false,
            timestamp = o.long("ts"),
        )
    }

    /** `{"cmd":"open","id":"..."}` */
    fun setCommand(id: String, command: GateCommand): String = buildJsonObject {
        put("cmd", command.id)
        put("id", id)
    }.toString()
}
