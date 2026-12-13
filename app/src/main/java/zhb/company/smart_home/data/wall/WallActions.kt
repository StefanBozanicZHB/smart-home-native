package zhb.company.smart_home.data.wall

import zhb.company.smart_home.domain.wall.VoiceCommand

/** Runs a wall command from the microphone or from a phone (MQTT): radio, news and the LED strip. Main thread. */
class WallActions(private val radio: RadioPlayer, private val news: NewsReader, private val led: LedStrip) {
    /** False when the command could not be run (a station that is not in the list, no Bluetooth). */
    fun execute(command: VoiceCommand): Boolean = when (command) {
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
