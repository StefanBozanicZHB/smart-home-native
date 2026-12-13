package zhb.company.smart_home.domain.wall

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoonPhaseTest {
    private fun at(iso: String) = MoonPhase.at(Instant.parse(iso).toEpochMilli())

    @Test
    fun `known full and new moons`() {
        // Full moon 2024-01-25 17:54 UTC, new moon 2024-01-11 11:57 UTC (published times).
        val full = at("2024-01-25T17:54:00Z")
        assertEquals(MoonPhaseName.FULL, full.name)
        assertTrue(full.illumination > 0.98)
        val new = at("2024-01-11T11:57:00Z")
        assertEquals(MoonPhaseName.NEW, new.name)
        assertTrue(new.illumination < 0.02)
    }

    @Test
    fun `quarters and the direction of change`() {
        // First quarter 2024-01-18 03:53 UTC, last quarter 2024-02-02 23:18 UTC.
        val first = at("2024-01-18T03:53:00Z")
        assertEquals(MoonPhaseName.FIRST_QUARTER, first.name)
        // The mean month is off by up to about half a day, which near a quarter is ~6 % of the disc.
        assertEquals(0.5, first.illumination, 0.1)
        assertTrue(first.waxing)
        val last = at("2024-02-02T23:18:00Z")
        assertEquals(MoonPhaseName.LAST_QUARTER, last.name)
        assertFalse(last.waxing)
    }

    @Test
    fun `next phase and days to it`() {
        // A day after the new moon of 2024-01-11 the next is the full moon about 13.8 days away.
        val (name, days) = at("2024-01-12T12:00:00Z").next
        assertEquals(MoonPhaseName.FULL, name)
        assertEquals(13.8, days, 1.0)
        val (name2, days2) = at("2024-01-30T12:00:00Z").next
        assertEquals(MoonPhaseName.NEW, name2)
        assertEquals(10.0, days2, 1.5) // next new moon 2024-02-09
    }

    @Test
    fun `fraction stays within one month`() {
        listOf("1990-03-01T00:00:00Z", "2026-12-12T12:00:00Z", "2050-07-01T00:00:00Z").forEach {
            val f = at(it).fraction
            assertTrue(f >= 0.0 && f < 1.0)
        }
    }
}
