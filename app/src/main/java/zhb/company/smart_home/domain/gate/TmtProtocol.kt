package zhb.company.smart_home.domain.gate

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** What the controller last reported to the cloud (the AWS IoT shadow, or `ACK RS:` while moving). */
data class TmtStatus(
    /** The cloud says the controller is connected; null if the shadow does not say. */
    val connected: Boolean?,
    /** 0 closed .. 100 open; null if unknown. */
    val position: Int?,
    val operating: Boolean?,
    /** Direction while [operating]. */
    val opening: Boolean?,
)

/**
 * The TMT Chow cloud, as the phone talks to it directly (without the RPi bridge). The same protocol
 * as the bridge (DAS repo, `05_eksperimenti/tmt_bridge/tmt.py`), which was taken from the
 * unofficial Home Assistant integration Mqbretrofit/ha-tmt-chow and written anew.
 *
 * The phone's certificates come from the bridge's setup tool (`das_tmt_setup.py --app-json [--from-bridge]`); the
 * commands go over MQTT on AWS IoT (`<endpoint>:8883`, TLS with the gate's certificate):
 * `<uuid>/wbt01Rx` command, `<uuid>/wbt01Tx` answer, `$aws/things/<uuid>/shadow/get[/accepted]` state.
 */
object TmtProtocol {
    const val MQTT_PORT = 8883
    const val SOURCE_TAG = "P9999999"

    fun commandTopic(uuid: String) = "$uuid/wbt01Rx"
    fun answerTopic(uuid: String) = "$uuid/wbt01Tx"
    fun shadowGetTopic(uuid: String) = "\$aws/things/$uuid/shadow/get"
    fun shadowAcceptedTopic(uuid: String) = "\$aws/things/$uuid/shadow/get/accepted"

    private fun controllerCommand(command: GateCommand) = when (command) {
        GateCommand.OPEN -> "FULL OPEN"
        GateCommand.CLOSE -> "FULL CLOSE"
        GateCommand.STOP -> "STOP"
        GateCommand.PEDESTRIAN -> "PED OPEN"
    }

    /** `c=FULL OPEN;src=P9999999` */
    fun commandPayload(command: GateCommand): String = "c=${controllerCommand(command)};src=$SOURCE_TAG"

    /** The answer on `wbt01Tx` that confirms [command], e.g. `ACK FULL OPEN`. */
    fun expectedAck(command: GateCommand): String = "ACK ${controllerCommand(command)}"

    /** Null while the answer is about something else (other commands, `ACK RS:` status). */
    fun answerTo(command: GateCommand, text: String): Boolean? = when {
        text.contains(expectedAck(command)) -> true
        text.contains("NAK") -> false
        else -> null
    }

    // ---- state -------------------------------------------------------------------------------

    /** `reported` of a shadow document; keys in lower case, `_` as a space (`dev status`). */
    fun shadowReported(doc: JsonObject): Map<String, JsonElement>? {
        val state = doc["state"] as? JsonObject ?: ((doc["current"] as? JsonObject)?.get("state") as? JsonObject)
        val reported = state?.get("reported") as? JsonObject ?: return null
        return reported.mapKeys { (k, _) -> k.lowercase().replace('_', ' ') }
    }

    fun statusFromShadow(doc: JsonObject): TmtStatus? {
        val reported = shadowReported(doc) ?: return null
        val connected = (reported["connected"] as? JsonPrimitive)?.let { p ->
            p.booleanOrNull ?: p.contentOrNull?.lowercase()?.let { it == "true" }
        }
        val dev = (reported["dev status"] as? JsonPrimitive)?.contentOrNull?.let(::decodeDevStatus)
        return TmtStatus(connected, dev?.position, dev?.operating, dev?.opening)
    }

    /** `DEV STATUS` "xx,BB,FF,PP[;...]" in hex: FF bit 0x40 motor runs; PP & 0x7F position, bit 0x80 opening. */
    fun decodeDevStatus(text: String): TmtStatus? {
        val f = text.substringBefore(';').split(',')
        if (f.size < 4) return null
        fun hex(s: String) = s.trim().toIntOrNull(16)?.takeIf { it in 0..255 }
        val flags = hex(f[2])
        val pos = hex(f[3])
        return TmtStatus(
            connected = null,
            position = pos?.let { normalizePosition(it and 0x7F) },
            operating = flags?.let { it and 0x40 != 0 },
            opening = pos?.let { it and 0x80 != 0 },
        )
    }

    fun normalizePosition(v: Int): Int = when (val p = v.coerceIn(0, 100)) {
        in 0..5 -> 0
        in 95..100 -> 100
        else -> p
    }

    /** The gate's phase from a status the phone read itself (no history, unlike the bridge). */
    fun phaseOf(status: TmtStatus): GatePhase = when {
        status.operating == true && status.opening != null -> if (status.opening) GatePhase.OPENING else GatePhase.CLOSING
        status.position == null -> GatePhase.UNKNOWN
        status.position == 0 -> GatePhase.CLOSED
        status.position == 100 -> GatePhase.OPEN
        else -> GatePhase.PARTIAL
    }

    /** What a gate does right after the controller acknowledged [command]. */
    fun phaseAfter(command: GateCommand): GatePhase = when (command) {
        GateCommand.OPEN -> GatePhase.OPENING
        GateCommand.CLOSE -> GatePhase.CLOSING
        GateCommand.STOP -> GatePhase.PARTIAL
        GateCommand.PEDESTRIAN -> GatePhase.PEDESTRIAN
    }

}
