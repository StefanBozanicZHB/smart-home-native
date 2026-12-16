package zhb.company.smart_home.data.wall

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.climate.AcRepository
import zhb.company.smart_home.data.gate.GateRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.wall.VoiceCommand

/**
 * Runs a wall command from the microphone or from a phone (MQTT): radio, news, the LED strip, the
 * air conditioners and the yard gates. Main thread.
 */
class WallActions(
    private val radio: RadioPlayer,
    private val news: NewsReader,
    private val led: LedStrip,
    private val ac: AcRepository,
    private val gates: GateRepository,
    private val scope: CoroutineScope,
) {
    /** False when the command could not be run (a station that is not in the list, no Bluetooth). */
    fun execute(command: VoiceCommand): Boolean = when (command) {
        is VoiceCommand.Ac -> {
            // Sent to the Gree bridge over MQTT; the answer only goes to the log.
            command.units.forEach { unit ->
                scope.launch {
                    val outcome = ac.set(unit, command.power, command.mode, command.target)
                    if (outcome !is CommandOutcome.Accepted) Log.w("WallActions", "AC ${unit.id}: $outcome")
                }
            }
            true
        }
        is VoiceCommand.Gate -> {
            // Sent once to the TMT bridge over MQTT, never repeated; the answer only goes to the log.
            command.gateIds.forEach { id ->
                scope.launch {
                    val outcome = gates.send(id, command.command)
                    if (outcome !is CommandOutcome.Accepted) Log.w("WallActions", "gate $id ${command.command.id}: $outcome")
                }
            }
            true
        }
        is VoiceCommand.Light -> led.setOn(command.on)
        is VoiceCommand.LightColor -> command.color.let { led.setColor(it.red, it.green, it.blue) }
        VoiceCommand.LightEffect -> led.playEffect()
        VoiceCommand.News -> {
            news.toggle()
            true
        }
        VoiceCommand.Pause -> {
            // "stop" ends the news too, and leaves the radio paused.
            if (news.isActive) news.stop()
            radio.execute(command)
        }
        else -> {
            if (news.isActive && command !is VoiceCommand.ChangeVolume && command !is VoiceCommand.SetVolume) news.stop()
            radio.execute(command)
        }
    }
}
