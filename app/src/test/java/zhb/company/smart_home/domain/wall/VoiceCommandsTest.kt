package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import zhb.company.smart_home.domain.wall.VoiceCommand.ChangeVolume
import zhb.company.smart_home.domain.wall.VoiceCommand.NextStation
import zhb.company.smart_home.domain.wall.VoiceCommand.Pause
import zhb.company.smart_home.domain.wall.VoiceCommand.PlayStation
import zhb.company.smart_home.domain.wall.VoiceCommand.Resume
import zhb.company.smart_home.domain.wall.VoiceCommand.SetVolume

class VoiceCommandsTest {
    private fun p(text: String) = VoiceCommands.parse(text)

    @Test
    fun `stations by name, also misheard and in Cyrillic`() {
        assertEquals(PlayStation("naxi"), p("Pusti Naxi"))
        assertEquals(PlayStation("naxi"), p("pusti naksi radio"))
        assertEquals(PlayStation("naxi"), p("пусти накси"))
        assertEquals(PlayStation("play"), p("Prebaci na Play radio"))
        assertEquals(PlayStation("play"), p("pusti plej"))
        assertEquals(PlayStation("radios"), p("Pusti Radio S"))
        assertEquals(PlayStation("radios"), p("radio es"))
        assertEquals(PlayStation("tdi"), p("pusti TDI"))
        assertEquals(PlayStation("tdi"), p("pusti te de i"))
        assertEquals(PlayStation("hitfm"), p("Pusti Hit FM"))
        assertEquals(PlayStation("hitfm"), p("prebaci na hit"))
        assertEquals(PlayStation("swissclassic"), p("pusti Swiss Classic"))
        assertEquals(PlayStation("swissclassic"), p("pusti klasičnu muziku"))
        assertEquals(PlayStation("swissclassic"), p("pusti klasiku"))
    }

    @Test
    fun `news`() {
        assertEquals(VoiceCommand.News, p("Pročitaj vesti"))
        assertEquals(VoiceCommand.News, p("pusti vesti"))
        assertEquals(VoiceCommand.News, p("šta ima novo"))
    }

    @Test
    fun `pause and stop`() {
        assertEquals(Pause, p("pauza"))
        assertEquals(Pause, p("Ugasi radio"))
        assertEquals(Pause, p("isključi"))
        assertEquals(Pause, p("стоп"))
    }

    @Test
    fun `play again and next station`() {
        assertEquals(Resume, p("pusti radio"))
        assertEquals(Resume, p("Uključi muziku"))
        assertEquals(NextStation, p("sledeća stanica"))
        assertEquals(NextStation, p("promeni stanicu"))
    }

    @Test
    fun `volume steps and levels`() {
        assertEquals(ChangeVolume(2), p("glasnije"))
        assertEquals(ChangeVolume(3), p("još glasnije"))
        assertEquals(ChangeVolume(-2), p("Tiše"))
        assertEquals(ChangeVolume(-2), p("smanji zvuk"))
        assertEquals(SetVolume(8), p("pojačaj na 8"))
        assertEquals(SetVolume(5), p("jačina pet"))
        assertEquals(ChangeVolume(-3), p("smanji za tri"))
    }

    @Test
    fun `unrelated speech is not a command`() {
        assertNull(p(""))
        assertNull(p("kakvo je vreme sutra"))
    }

    @Test
    fun `the first understood alternative wins`() {
        assertEquals(PlayStation("naxi"), VoiceCommands.parse(listOf("kakvo vreme", "pusti naxi", "pauza")))
    }

    @Test
    fun `the LED strip on and off, without touching the radio`() {
        assertEquals(VoiceCommand.Light(on = true), p("Upali svetlo"))
        assertEquals(VoiceCommand.Light(on = true), p("uključi LED traku"))
        assertEquals(VoiceCommand.Light(on = true), p("упали светло"))
        assertEquals(VoiceCommand.Light(on = true), p("pali lampice"))
        assertEquals(VoiceCommand.Light(on = false), p("Ugasi svetlo"))
        assertEquals(VoiceCommand.Light(on = false), p("isključi traku"))
        assertEquals(VoiceCommand.Light(on = false), p("угаси светла"))
        // Without a light word these stay radio commands.
        assertEquals(Pause, p("ugasi"))
        assertEquals(Resume, p("upali"))
        // A light word without a verb is not a command.
        assertNull(p("svetlo"))
    }

    @Test
    fun `LED strip colors and the changing colors`() {
        assertEquals(VoiceCommand.LightColor(StripColor.RED), p("crveno svetlo"))
        assertEquals(VoiceCommand.LightColor(StripColor.BLUE), p("upali plavo svetlo"))
        assertEquals(VoiceCommand.LightColor(StripColor.GREEN), p("промени боју у зелено"))
        assertEquals(VoiceCommand.LightColor(StripColor.YELLOW), p("žuto svetlo"))
        assertEquals(VoiceCommand.LightColor(StripColor.PURPLE), p("ljubičasto svetlo"))
        assertEquals(VoiceCommand.LightColor(StripColor.WARM_WHITE), p("toplo belo svetlo"))
        assertEquals(VoiceCommand.LightColor(StripColor.WHITE), p("belo svetlo"))
        assertEquals(VoiceCommand.LightEffect, p("šareno svetlo"))
        assertEquals(VoiceCommand.LightEffect, p("duga"))
        assertEquals(VoiceCommand.LightEffect, p("neka se boje menjaju"))
        assertEquals(VoiceCommand.Light(on = false), p("ugasi crveno svetlo"))
        // A color without a light word is not a command.
        assertNull(p("plavo"))
    }

    @Test
    fun `air conditioners by room`() {
        val bedroom = listOf(zhb.company.smart_home.domain.climate.AcUnit.BEDROOM)
        val large = listOf(zhb.company.smart_home.domain.climate.AcUnit.LARGE_ROOM)
        val small = listOf(zhb.company.smart_home.domain.climate.AcUnit.SMALL_ROOM)
        val heat = zhb.company.smart_home.domain.climate.AcMode.HEAT
        val cool = zhb.company.smart_home.domain.climate.AcMode.COOL
        assertEquals(VoiceCommand.Ac(bedroom, power = true, target = 22), p("Upali klimu u spavaćoj sobi na 22"))
        assertEquals(VoiceCommand.Ac(bedroom, power = true, target = 22), p("упали климу у спаваћој на двадесет два"))
        assertEquals(VoiceCommand.Ac(small, power = false), p("ugasi klimu u manjoj sobi"))
        assertEquals(VoiceCommand.Ac(large, mode = cool), p("klima u većoj sobi hlađenje"))
        assertEquals(VoiceCommand.Ac(large, power = true, mode = heat, target = 21), p("uključi klimu u velikoj sobi grejanje 21 stepen"))
        assertEquals(VoiceCommand.Ac(small, target = 19), p("klima u maloj na devetnaest"))
        assertEquals(VoiceCommand.Ac(zhb.company.smart_home.domain.climate.AcUnit.entries.toList(), power = false), p("ugasi sve klime"))
        // A room is required, and something to do.
        assertNull(p("upali klimu"))
        assertNull(p("klima u spavaćoj"))
        // "ugasi" without "klima" stays the radio.
        assertEquals(Pause, p("ugasi"))
    }

    @Test
    fun `yard gates by name`() {
        val open = zhb.company.smart_home.domain.gate.GateCommand.OPEN
        val close = zhb.company.smart_home.domain.gate.GateCommand.CLOSE
        val stop = zhb.company.smart_home.domain.gate.GateCommand.STOP
        val ped = zhb.company.smart_home.domain.gate.GateCommand.PEDESTRIAN
        assertEquals(VoiceCommand.Gate(listOf("plac"), open), p("Otvori kapiju plac"))
        assertEquals(VoiceCommand.Gate(listOf("plac"), open), p("otvori plac"))
        assertEquals(VoiceCommand.Gate(listOf("dvoriste"), close), p("zatvori kapiju u dvorištu"))
        assertEquals(VoiceCommand.Gate(listOf("dvoriste"), close), p("затвори капију у дворишту"))
        assertEquals(VoiceCommand.Gate(listOf("plac"), stop), p("zaustavi kapiju na placu"))
        assertEquals(VoiceCommand.Gate(listOf("plac"), ped), p("otvori plac za pešake"))
        assertEquals(VoiceCommand.Gate(listOf("dvoriste"), ped), p("pešački prolaz dvorišna kapija"))
        assertEquals(VoiceCommand.Gate(listOf("plac", "dvoriste"), close), p("zatvori obe kapije"))
        // A gate and what to do are both required.
        assertNull(p("otvori kapiju"))
        assertNull(p("kapija plac"))
        assertNull(p("pešački obe kapije"))
        // "dvorište" without a gate word stays the light; "stani" without a gate stays the radio.
        assertEquals(VoiceCommand.Light(on = true), p("upali svetlo u dvorištu"))
        assertEquals(Pause, p("stani"))
    }
}
