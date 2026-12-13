package zhb.company.smart_home.domain.wall

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.primitive
import zhb.company.smart_home.domain.node.string

/**
 * Radio commands for the wall tablet over MQTT, in the nodes' API style: `tablet1/radio/set` with
 * `{"action":"play","station":"naxi","id":"..."}` (also `pause`, `resume`, `next`,
 * `volume` with `steps` or `level`, `news`, `light` with `on`, `color` (a [StripColor] id) or `"effect":"fade"`), answered on `tablet1/result` with
 * `{"cmd":"radio/set","id":"...","ok":true}`.
 */
object RadioCommandJson {
    const val COMMAND = "radio/set"

    fun encode(command: VoiceCommand, id: String): String = buildJsonObject {
        when (command) {
            is VoiceCommand.PlayStation -> {
                put("action", "play")
                put("station", command.stationId)
            }
            VoiceCommand.Resume -> put("action", "resume")
            VoiceCommand.Pause -> put("action", "pause")
            VoiceCommand.NextStation -> put("action", "next")
            is VoiceCommand.ChangeVolume -> {
                put("action", "volume")
                put("steps", command.steps)
            }
            is VoiceCommand.SetVolume -> {
                put("action", "volume")
                put("level", command.level)
            }
            VoiceCommand.News -> put("action", "news")
            is VoiceCommand.Light -> {
                put("action", "light")
                put("on", command.on)
            }
            is VoiceCommand.LightColor -> {
                put("action", "light")
                put("color", command.color.id)
            }
            VoiceCommand.LightEffect -> {
                put("action", "light")
                put("effect", "fade")
            }
        }
        put("id", id)
    }.toString()

    /** The command id (as sent, may be null) and the command, or null when malformed. */
    fun decode(payload: String): Pair<String?, VoiceCommand?>? {
        val o = parseJsonObject(payload) ?: return null
        val id = o.primitive("id")?.content
        val command = when (o.string("action")) {
            "play" -> o.string("station")?.let { VoiceCommand.PlayStation(it) }
            "resume" -> VoiceCommand.Resume
            "pause" -> VoiceCommand.Pause
            "next" -> VoiceCommand.NextStation
            "news" -> VoiceCommand.News
            "light" -> when {
                o.string("effect") == "fade" -> VoiceCommand.LightEffect
                o.string("color") != null -> o.string("color")?.let(StripColor::byId)?.let { VoiceCommand.LightColor(it) }
                else -> o.primitive("on")?.content?.toBooleanStrictOrNull()?.let { VoiceCommand.Light(it) }
            }
            "volume" -> o.int("level")?.let { VoiceCommand.SetVolume(it) } ?: o.int("steps")?.let { VoiceCommand.ChangeVolume(it) }
            else -> null
        }
        return id to command
    }

    fun result(id: String?, ok: Boolean, error: String? = null): String = buildJsonObject {
        put("cmd", COMMAND)
        if (id != null) put("id", id)
        put("ok", ok)
        if (error != null) put("error", error)
    }.toString()
}
