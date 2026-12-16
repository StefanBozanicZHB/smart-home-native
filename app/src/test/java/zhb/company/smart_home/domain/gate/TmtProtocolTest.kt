package zhb.company.smart_home.domain.gate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmtProtocolTest {

    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `commands and their answers`() {
        assertEquals("c=FULL OPEN;src=P9999999", TmtProtocol.commandPayload(GateCommand.OPEN))
        assertEquals("c=PED OPEN;src=P9999999", TmtProtocol.commandPayload(GateCommand.PEDESTRIAN))
        assertEquals(true, TmtProtocol.answerTo(GateCommand.CLOSE, "ACK FULL CLOSE"))
        assertEquals(false, TmtProtocol.answerTo(GateCommand.CLOSE, "NAK"))
        assertNull(TmtProtocol.answerTo(GateCommand.CLOSE, "ACK RS:01,FF,40,32"))
        assertNull(TmtProtocol.answerTo(GateCommand.OPEN, "ACK STOP"))
    }

    @Test
    fun `shadow state`() {
        val status = TmtProtocol.statusFromShadow(json("""{"state":{"reported":{"connected":"true","DEV_STATUS":"01,FF,00,64"}}}"""))!!
        assertEquals(true, status.connected)
        assertEquals(100, status.position)
        assertEquals(GatePhase.OPEN, TmtProtocol.phaseOf(status))

        val moving = TmtProtocol.decodeDevStatus("01,FF,40,B2")!! // 0xB2: opening, 50 %
        assertEquals(50, moving.position)
        assertEquals(GatePhase.OPENING, TmtProtocol.phaseOf(moving))

        val offline = TmtProtocol.statusFromShadow(json("""{"state":{"reported":{"connected":false}}}"""))!!
        assertFalse(offline.connected!!)
        assertEquals(GatePhase.UNKNOWN, TmtProtocol.phaseOf(offline))
        assertNull(TmtProtocol.statusFromShadow(json("""{"state":{}}""")))
    }

    @Test
    fun `positions near the ends count as the ends`() {
        assertTrue(TmtProtocol.normalizePosition(3) == 0 && TmtProtocol.normalizePosition(97) == 100)
        assertEquals(40, TmtProtocol.normalizePosition(40))
    }
}
