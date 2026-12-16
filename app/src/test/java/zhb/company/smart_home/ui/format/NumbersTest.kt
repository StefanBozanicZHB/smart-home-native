package zhb.company.smart_home.ui.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumbersTest {

    @Test
    fun `numbers are shown with a decimal comma`() {
        assertEquals("22,5", Numbers.decimal(22.46))
        assertEquals("-0,50", Numbers.decimal(-0.5, 2))
    }

    @Test
    fun `the magnitude is the first number in the text, in base units`() {
        assertEquals(22.5, Numbers.magnitude("cilj 22,5° · traži toplotu")!!, 1e-9)
        assertEquals(-141.0, Numbers.magnitude("−141 W")!!, 1e-9)
        assertEquals(-0.5, Numbers.magnitude("-0,5°")!!, 1e-9)
        assertTrue("950 W -> 1,02 kW is a rise", Numbers.magnitude("1,02 kW")!! > Numbers.magnitude("950 W")!!)
        assertTrue(Numbers.magnitude("41,4 MWh")!! > Numbers.magnitude("999,00 kWh")!!)
        assertEquals(47.0, Numbers.magnitude("47 %")!!, 1e-9)
    }

    @Test
    fun `no magnitude without a number or for a time of day`() {
        assertNull(Numbers.magnitude(NO_VALUE))
        assertNull(Numbers.magnitude("isključena"))
        assertNull(Numbers.magnitude("06:00"))
        assertNull(Numbers.magnitude("Sreda, 11:35"))
    }
}
