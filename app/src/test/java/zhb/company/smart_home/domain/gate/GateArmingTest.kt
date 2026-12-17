package zhb.company.smart_home.domain.gate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GateArmingTest {
    private val openPlac = GateAction("plac", GateCommand.OPEN)
    private val closePlac = GateAction("plac", GateCommand.CLOSE)

    @Test
    fun `one tap only arms, the second sends`() {
        val arming = GateArming(windowMs = 4_000)
        assertFalse(arming.tap(openPlac, now = 0))
        assertEquals(openPlac, arming.armed(now = 1_000))
        assertTrue(arming.tap(openPlac, now = 2_000))
        assertNull(arming.armed(now = 2_000))
        assertFalse(arming.tap(openPlac, now = 2_500)) // after sending it starts over
    }

    @Test
    fun `a late second tap arms again instead of sending`() {
        val arming = GateArming(windowMs = 4_000)
        arming.tap(openPlac, now = 0)
        assertNull(arming.armed(now = 4_001))
        assertFalse(arming.tap(openPlac, now = 4_001))
    }

    @Test
    fun `another button takes over the arming`() {
        val arming = GateArming(windowMs = 4_000)
        arming.tap(openPlac, now = 0)
        assertFalse(arming.tap(closePlac, now = 500))
        assertFalse(arming.tap(openPlac, now = 1_000))
        assertTrue(arming.tap(openPlac, now = 1_500))
    }
}
