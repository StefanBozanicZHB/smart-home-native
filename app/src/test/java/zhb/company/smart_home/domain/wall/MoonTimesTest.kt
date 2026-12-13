package zhb.company.smart_home.domain.wall

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoonTimesTest {
    private val zone = ZoneId.of("Europe/Belgrade")
    private val lat = SunTimes.LATITUDE
    private val lon = SunTimes.LONGITUDE
    private val horizon = 0.133 * Math.PI / 180

    private fun midnight(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `at the computed rise and set the Moon is on the horizon`() {
        val (rise, set) = MoonTimes.riseSet(midnight(2026, 12, 13), lat, lon)
        listOfNotNull(rise, set).forEach { t ->
            // Within about a tenth of a degree (the parabola fit), a minute's motion of the Moon.
            assertEquals(horizon, MoonTimes.altitude(t, lat, lon), 0.002)
        }
        assertTrue(rise != null || set != null)
    }

    @Test
    fun `the Moon rises about 50 minutes later each day`() {
        val r1 = MoonTimes.riseSet(midnight(2026, 12, 20), lat, lon).first
        val r2 = MoonTimes.riseSet(midnight(2026, 12, 21), lat, lon).first
        assertNotNull(r1)
        assertNotNull(r2)
        val lateMin = (r2!! - r1!! - 86_400_000L) / 60_000.0
        assertTrue("moonrise later by $lateMin min", lateMin in 20.0..90.0)
    }

    @Test
    fun `full moon rises around sunset`() {
        // Full moon 2024-01-25 18:54 local; it rises in the evening, near sunset (about 16:50 in Belgrade).
        val (rise, _) = MoonTimes.riseSet(midnight(2024, 1, 25), lat, lon)
        val hour = java.time.Instant.ofEpochMilli(rise!!).atZone(zone).hour
        assertTrue("rise at $hour h", hour in 15..18)
    }

    @Test
    fun `window contains now while the Moon is up`() {
        val start = midnight(2024, 1, 25)
        val now = start + 22 * 3_600_000L // 22:00 on a full moon night: the Moon is up
        val w = MoonTimes.window(now, lat, lon)
        assertTrue(w.isUp(now))
        assertTrue(w.setMs!! > now)
    }
}
