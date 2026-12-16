package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import zhb.company.smart_home.domain.node.NodeCommandResult

class RadioCommandJsonTest {
    private val all = listOf(
        VoiceCommand.PlayStation("naxi"),
        VoiceCommand.Resume,
        VoiceCommand.Pause,
        VoiceCommand.NextStation,
        VoiceCommand.ChangeVolume(-2),
        VoiceCommand.SetVolume(8),
        VoiceCommand.News,
        VoiceCommand.Light(on = true),
        VoiceCommand.Light(on = false),
        VoiceCommand.LightColor(StripColor.BLUE),
        VoiceCommand.LightColor(StripColor.WARM_WHITE),
        VoiceCommand.LightEffect,
        VoiceCommand.Ac(listOf(zhb.company.smart_home.domain.climate.AcUnit.BEDROOM), power = true, target = 22),
        VoiceCommand.Ac(zhb.company.smart_home.domain.climate.AcUnit.entries.toList(), power = false),
        VoiceCommand.Gate(listOf("plac"), zhb.company.smart_home.domain.gate.GateCommand.OPEN),
        VoiceCommand.Gate(listOf("plac", "dvoriste"), zhb.company.smart_home.domain.gate.GateCommand.PEDESTRIAN),
        VoiceCommand.Ac(listOf(zhb.company.smart_home.domain.climate.AcUnit.SMALL_ROOM), mode = zhb.company.smart_home.domain.climate.AcMode.COOL),
    )

    @Test
    fun `every command survives encode and decode with its id`() {
        all.forEach { c -> assertEquals("r-1" to c, RadioCommandJson.decode(RadioCommandJson.encode(c, "r-1"))) }
    }

    @Test
    fun `unknown actions and malformed payloads give no command`() {
        assertEquals("7" to null, RadioCommandJson.decode("""{"action":"dance","id":7}"""))
        assertNull(RadioCommandJson.decode("not json"))
        assertEquals(null to null, RadioCommandJson.decode("""{"action":"play"}"""))
    }

    @Test
    fun `the answer reads like a node answer`() {
        val r = NodeCommandResult.parse(RadioCommandJson.result("r-1", ok = false, error = "unknown_station"))!!
        assertEquals(RadioCommandJson.COMMAND, r.command)
        assertEquals("r-1", r.id)
        assertEquals(false, r.ok)
        assertEquals("unknown_station", r.error)
    }
}
