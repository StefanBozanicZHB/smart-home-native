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
        assertEquals(AcState(true, AcMode.HEAT, 21, 21, fan = AcFan.AUTO, swingUd = 0, light = true, online = true, timestamp = 1797201493), s)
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
    fun `changes merge, apply and clear`() {
        val s = AcState(false, AcMode.HEAT, 21, 22)
        val asked = AcChange(power = true).then(AcChange(target = 23, health = true))
        assertEquals(AcChange(power = true, target = 23, health = true), asked)
        assertEquals(true, asked.isAppliedIn(asked.applyTo(s)))
        assertEquals(false, asked.isAppliedIn(s))
        assertEquals(AcChange(target = 23), asked.without(AcChange(power = true, health = true)))
        // A newer target (23) stays when an older one (22) is confirmed.
        assertEquals(AcChange(target = 23), asked.without(AcChange(target = 22, power = true, health = true)))
        assertEquals(
            """{"fan":"high","swing_ud":4,"sleep":true,"id":"x"}""",
            AcJson.setCommand("x", AcChange(fan = AcFan.HIGH, swingUd = 4, sleep = true)),
        )
    }

    @Test
    fun topics() {
        assertEquals("bozaSub/kuca/klima/spavaca/set", AcJson.setTopic(AcUnit.BEDROOM))
        assertEquals("bozaSub/kuca/klima/manja/state", AcJson.stateTopic(AcUnit.SMALL_ROOM))
    }
}
