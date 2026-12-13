package zhb.company.smart_home.domain.wall

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherWarningsTest {
    private val zone = ZoneId.of("Europe/Belgrade")
    private val q = 15 * 60_000L
    private val now = LocalDateTime.of(2026, 12, 13, 14, 5).atZone(zone).toInstant().toEpochMilli()
    /** The quarter now is in ends at 14:15. */
    private val firstEnd = now + 10 * 60_000L

    private fun forecast(mm: List<Double>, snow: List<Double> = mm.map { 0.0 }, hours: List<HourForecast> = listOf(HourForecast(now, 5.0, 0.0, WeatherKind.CLOUDY))) =
        Forecast(
            fetchedMs = now, currentTemperature = 5.0, currentKind = WeatherKind.CLOUDY, windKmh = 5.0,
            hours = hours, days = listOf(DayForecast(LocalDate.of(2026, 12, 13), WeatherKind.CLOUDY, 6.0, 1.0, 0.0)),
            quarters = mm.indices.map { QuarterForecast(firstEnd + it * q, mm[it], snow[it]) },
        )

    @Test
    fun `rain in the third quarter starts in 25 minutes`() {
        val r = WeatherWarnings.rain(forecast(listOf(0.0, 0.0, 0.4, 0.6)), now)
        assertEquals(RainNotice.Soon(25 * 60_000L, snow = false), r)
    }

    @Test
    fun `rain now says when it stops`() {
        val r = WeatherWarnings.rain(forecast(listOf(0.3, 0.5, 0.2, 0.0, 0.0)), now)
        assertEquals(RainNotice.Now(40 * 60_000L, snow = false), r)
    }

    @Test
    fun `a few drops or rain later than an hour are not announced`() {
        assertNull(WeatherWarnings.rain(forecast(listOf(0.05, 0.0, 0.0, 0.0)), now))
        assertNull(WeatherWarnings.rain(forecast(listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.8)), now))
    }

    @Test
    fun `snow is told apart from rain`() {
        val r = WeatherWarnings.rain(forecast(listOf(0.0, 0.7), snow = listOf(0.0, 0.5)), now)
        assertTrue(r is RainNotice.Soon && r.snow)
    }

    @Test
    fun `old quarters from a stale forecast are ignored`() {
        assertNull(WeatherWarnings.rain(forecast(listOf(0.5, 0.5)), now + 3 * 60 * 60_000L))
    }

    private fun hourly(fromDay: LocalDate, temps: (Int) -> Double) = (0 until 48).map { h ->
        HourForecast(fromDay.atStartOfDay(zone).toInstant().toEpochMilli() + h * 3_600_000L, temps(h), 0.0, WeatherKind.CLEAR)
    }

    @Test
    fun `frost tonight after a mild night is the first frost`() {
        // Yesterday mild (+3 at night), tonight down to -2 at 6 h.
        val hours = hourly(LocalDate.of(2026, 12, 12)) { h -> if (h < 24) 3.0 else if (h == 30) -2.0 else 1.0 }
        val evening = LocalDateTime.of(2026, 12, 12, 19, 0).atZone(zone).toInstant().toEpochMilli()
        val f = WeatherWarnings.frost(forecast(emptyList(), hours = hours), evening, zone)!!
        assertEquals(-2.0, f.minTemperature, 0.0)
        assertTrue(f.firstFrost)
        assertFalse(f.hard)
    }

    @Test
    fun `frost after a frosty night is not the first, hard below -8`() {
        val hours = hourly(LocalDate.of(2026, 12, 12)) { h -> if (h == 30) -9.0 else -3.0 }
        val evening = LocalDateTime.of(2026, 12, 12, 21, 0).atZone(zone).toInstant().toEpochMilli()
        val f = WeatherWarnings.frost(forecast(emptyList(), hours = hours), evening, zone)!!
        assertFalse(f.firstFrost)
        assertTrue(f.hard)
    }

    @Test
    fun `no frost line by day or on a mild night`() {
        val cold = hourly(LocalDate.of(2026, 12, 12)) { -3.0 }
        val noon = LocalDateTime.of(2026, 12, 13, 12, 0).atZone(zone).toInstant().toEpochMilli()
        assertNull(WeatherWarnings.frost(forecast(emptyList(), hours = cold), noon, zone))
        val mild = hourly(LocalDate.of(2026, 12, 12)) { 2.0 }
        val evening = LocalDateTime.of(2026, 12, 12, 20, 0).atZone(zone).toInstant().toEpochMilli()
        assertNull(WeatherWarnings.frost(forecast(emptyList(), hours = mild), evening, zone))
    }
}
