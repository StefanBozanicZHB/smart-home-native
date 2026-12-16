package zhb.company.smart_home.domain.wall

import zhb.company.smart_home.domain.climate.AcMode
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.domain.gate.GateCommand

/** One sentence to say and the command [VoiceCommands] makes of it (checked by a test). */
data class VoiceExample(val phrase: String, val command: VoiceCommand)

/** Groups of voice commands on the help screen; the UI gives each its title and notes. */
enum class VoiceGuideSection { GATES, AC, LIGHT, RADIO, VOLUME, NEWS }

/**
 * Example sentences for the voice commands screen, grouped like the screen shows them. Every
 * phrase is run through [VoiceCommands.parse] in `VoiceGuideTest`, so the list cannot promise
 * something the parser no longer understands.
 */
object VoiceGuide {
    private val ALL_AC = AcUnit.entries.toList()

    val sections: List<Pair<VoiceGuideSection, List<VoiceExample>>> = listOf(
        VoiceGuideSection.GATES to listOf(
            VoiceExample("otvori plac", VoiceCommand.Gate(listOf("plac"), GateCommand.OPEN)),
            VoiceExample("zatvori plac", VoiceCommand.Gate(listOf("plac"), GateCommand.CLOSE)),
            VoiceExample("otvori kapiju u dvorištu", VoiceCommand.Gate(listOf("dvoriste"), GateCommand.OPEN)),
            VoiceExample("zatvori dvorišnu kapiju", VoiceCommand.Gate(listOf("dvoriste"), GateCommand.CLOSE)),
            VoiceExample("zaustavi kapiju plac", VoiceCommand.Gate(listOf("plac"), GateCommand.STOP)),
            VoiceExample("pešački prolaz na placu", VoiceCommand.Gate(listOf("plac"), GateCommand.PEDESTRIAN)),
            VoiceExample("otvori obe kapije", VoiceCommand.Gate(listOf("plac", "dvoriste"), GateCommand.OPEN)),
        ),
        VoiceGuideSection.AC to listOf(
            VoiceExample("upali klimu u spavaćoj sobi na 22", VoiceCommand.Ac(listOf(AcUnit.BEDROOM), power = true, target = 22)),
            VoiceExample("klima veća soba hlađenje", VoiceCommand.Ac(listOf(AcUnit.LARGE_ROOM), mode = AcMode.COOL)),
            VoiceExample("klima manja soba grejanje dvadeset tri", VoiceCommand.Ac(listOf(AcUnit.SMALL_ROOM), mode = AcMode.HEAT, target = 23)),
            VoiceExample("ugasi sve klime", VoiceCommand.Ac(ALL_AC, power = false)),
        ),
        VoiceGuideSection.LIGHT to listOf(
            VoiceExample("upali svetlo", VoiceCommand.Light(on = true)),
            VoiceExample("ugasi svetlo", VoiceCommand.Light(on = false)),
            VoiceExample("svetlo plavo", VoiceCommand.LightColor(StripColor.BLUE)),
            VoiceExample("promeni boju u toplo belo", VoiceCommand.LightColor(StripColor.WARM_WHITE)),
            VoiceExample("šareno", VoiceCommand.LightEffect),
        ),
        VoiceGuideSection.RADIO to listOf(
            VoiceExample("pusti Naxi", VoiceCommand.PlayStation("naxi")),
            VoiceExample("pusti klasiku", VoiceCommand.PlayStation("swissclassic")),
            VoiceExample("sledeća stanica", VoiceCommand.NextStation),
            VoiceExample("pauza", VoiceCommand.Pause),
            VoiceExample("pusti radio", VoiceCommand.Resume),
        ),
        VoiceGuideSection.VOLUME to listOf(
            VoiceExample("glasnije", VoiceCommand.ChangeVolume(2)),
            VoiceExample("mnogo tiše", VoiceCommand.ChangeVolume(-3)),
            VoiceExample("pojačaj za dva", VoiceCommand.ChangeVolume(2)),
            VoiceExample("jačina pet", VoiceCommand.SetVolume(5)),
        ),
        VoiceGuideSection.NEWS to listOf(
            VoiceExample("pročitaj vesti", VoiceCommand.News),
            VoiceExample("šta ima novo", VoiceCommand.News),
        ),
    )
}
