package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Test
import zhb.company.smart_home.domain.solar.SolarState

class WallSolarTest {
    private val now = 1_000_000_000L
    private fun state(pv: Double?, grid: Double?, online: Boolean = true, ageS: Long = 5) =
        SolarState(online = online, pvPower = pv, gridPower = grid, timestamp = now / 1_000 - ageS)

    @Test
    fun `positive grid power goes to the grid, negative comes from it`() {
        assertEquals(WallSolar(true, GridFlow.TO_GRID), WallSolar.of(state(3000.0, 1400.0), true, now))
        assertEquals(WallSolar(true, GridFlow.FROM_GRID), WallSolar.of(state(300.0, -800.0), true, now))
        assertEquals(WallSolar(false, GridFlow.FROM_GRID), WallSolar.of(state(0.0, -800.0), null, now))
    }

    @Test
    fun `no arrow around zero or without the meter`() {
        assertEquals(WallSolar(true, null), WallSolar.of(state(900.0, 60.0), true, now))
        assertEquals(WallSolar(true, null), WallSolar.of(state(900.0, -60.0), true, now))
        assertEquals(WallSolar(true, null), WallSolar.of(state(900.0, null), true, now))
    }

    @Test
    fun `nothing is shown from an old reading, a silent inverter or a stopped bridge`() {
        assertEquals(WallSolar(), WallSolar.of(null, null, now))
        assertEquals(WallSolar(), WallSolar.of(state(3000.0, 1400.0, ageS = 600), true, now))
        assertEquals(WallSolar(), WallSolar.of(state(3000.0, 1400.0, online = false), true, now))
        assertEquals(WallSolar(), WallSolar.of(state(3000.0, 1400.0), false, now))
    }
}
