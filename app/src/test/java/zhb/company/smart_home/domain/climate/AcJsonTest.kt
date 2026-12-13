package zhb.company.smart_home.domain.climate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AcJsonTest {
    @Test
    fun `state from the bridge`() {
        val s = AcJson.parseState(
            """{"power":true,"mode":"heat","target":21,"room":21,"fan":"auto","swing":false,"light":true,"turbo":false,"quiet":false,"online":true,"ts":1797201493}""",
        )
        assertEquals(AcState(true, AcMode.HEAT, 21, 21, "auto", true, 1797201493), s)
        assertEquals(false, AcJson.parseState("""{"power":false,"online":false}""")?.online)
        assertNull(AcJson.parseState(""))
        assertNull(AcJson.parseState("""{"mode":"heat"}"""))
    }

    @Test
    fun `set command leaves out what does not change`() {
        assertEquals("""{"power":true,"target":22,"id":"a-1"}""", AcJson.setCommand("a-1", power = true, target = 22))
        assertEquals("""{"mode":"cool","id":"a-2"}""", AcJson.setCommand("a-2", mode = AcMode.COOL))
        assertEquals("""{"target":30,"id":"a-3"}""", AcJson.setCommand("a-3", target = 35))
    }

    @Test
    fun topics() {
        assertEquals("bozaSub/kuca/klima/spavaca/set", AcJson.setTopic(AcUnit.BEDROOM))
        assertEquals("bozaSub/kuca/klima/manja/state", AcJson.stateTopic(AcUnit.SMALL_ROOM))
    }
}
