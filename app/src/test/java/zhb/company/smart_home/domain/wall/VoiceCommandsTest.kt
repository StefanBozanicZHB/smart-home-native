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
}
