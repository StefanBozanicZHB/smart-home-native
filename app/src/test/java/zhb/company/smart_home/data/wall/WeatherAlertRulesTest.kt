package zhb.company.smart_home.data.wall

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.domain.wall.DayForecast
import zhb.company.smart_home.domain.wall.Forecast
import zhb.company.smart_home.domain.wall.HourForecast
import zhb.company.smart_home.domain.wall.QuarterForecast
import zhb.company.smart_home.domain.wall.WeatherKind

class WeatherAlertRulesTest {
    private val zone = ZoneId.of("Europe/Belgrade")
    private val min = 60_000L

    private fun at(h: Int, m: Int = 0, day: Int = 13) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()

    /** Rain from [rainFrom] for an hour, quarters around [now]; nights as [night] gives them. */
    private fun forecast(now: Long, rainFrom: Long?, night: (Int) -> Double = { 3.0 }): Forecast {
        val start = now - now % (15 * min) + 15 * min
        val quarters = (0 until 12).map { i ->
            val end = start + i * 15 * min
            val wet = rainFrom != null && end - 15 * min >= rainFrom && end - 15 * min < rainFrom + 60 * min
            QuarterForecast(end, if (wet) 0.5 else 0.0, 0.0)
        }
        val day0 = LocalDate.of(2026, 12, 12).atStartOfDay(zone).toInstant().toEpochMilli()
        val hours = (0 until 72).map { HourForecast(day0 + it * 3_600_000L, night(it), 0.0, WeatherKind.CLEAR) }
        return Forecast(now, 3.0, WeatherKind.CLOUDY, 5.0, hours = hours,
            days = listOf(DayForecast(LocalDate.of(2026, 12, 13), WeatherKind.CLOUDY, 5.0, 0.0, 0.0)), quarters = quarters)
    }

    @Test
    fun `rain pops up once per shower`() {
        val rules = WeatherAlertRules(zone)
        val t0 = at(14, 0)
        val rainAt = t0 + 30 * min
        assertEquals(1, rules.check(forecast(t0, rainAt), t0).size)
        // Still coming, then falling: nothing new.
        assertTrue(rules.check(forecast(t0 + min, rainAt), t0 + min).isEmpty())
        assertTrue(rules.check(forecast(t0 + 40 * min, rainAt), t0 + 40 * min).isEmpty())
        // Three dry hours later a new shower pops up again.
        val t1 = t0 + 4 * 60 * min
        assertEquals(1, rules.check(forecast(t1, t1 + 20 * min), t1).size)
    }

    @Test
    fun `first frost pops up once in the evening, an ordinary frosty night does not`() {
        // Day 12 mild, the night into day 14 down to -2.
        val firstFrost: (Int) -> Double = { h -> if (h in 24 + 18 until 48 + 9) -2.0 else 3.0 }
        val rules = WeatherAlertRules(zone)
        assertTrue(rules.check(forecast(at(17, 0), null, firstFrost), at(17, 0)).isEmpty())
        assertEquals(1, rules.check(forecast(at(18, 5), null, firstFrost), at(18, 5)).size)
        assertTrue(rules.check(forecast(at(21, 0), null, firstFrost), at(21, 0)).isEmpty())

        val frostyAgain: (Int) -> Double = { -3.0 }
        assertTrue(WeatherAlertRules(zone).check(forecast(at(19, 0), null, frostyAgain), at(19, 0)).isEmpty())
    }
}
