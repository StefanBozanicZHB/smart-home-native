package zhb.company.smart_home.domain.gate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GateJsonTest {
    @Test
    fun `state from the bridge`() {
        // plac, 2026-12-14, while opening
        val s = GateJson.parseState(
            "plac",
            """{"state":"opening","position":40,"moving":"opening","battery":null,"online":true,"cloud":true,"name":"Plac","ts":1797283766}""",
        )
        assertEquals(GateState("plac", "Plac", GatePhase.OPENING, 40, online = true, timestamp = 1797283766), s)
        assertEquals(true, s?.phase?.moving)
        assertEquals(GatePhase.PEDESTRIAN, GateJson.parseState("plac", """{"state":"pedestrian","position":0,"online":true}""")?.phase)
    }

    @Test
    fun `older bridge without a name, unknown state, offline`() {
        val s = GateJson.parseState("dvoriste", """{"state":"weird","position":null,"online":false}""")
        assertEquals(GateState("dvoriste", "Dvoriste", GatePhase.UNKNOWN, null, online = false), s)
        assertNull(GateJson.parseState("plac", ""))
        assertNull(GateJson.parseState("plac", """{"position":0}"""))
    }

    @Test
    fun `set command`() {
        assertEquals("""{"cmd":"open","id":"app-1"}""", GateJson.setCommand("app-1", GateCommand.OPEN))
        assertEquals("""{"cmd":"stop","id":"app-2"}""", GateJson.setCommand("app-2", GateCommand.STOP))
        assertEquals("""{"cmd":"ped","id":"app-3"}""", GateJson.setCommand("app-3", GateCommand.PEDESTRIAN))
    }
}
