package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityAdvisorTest {
    private val nice = OutdoorNow(
        temperature = 15.0, windKmh = 6.0, gustsKmh = 12.0, rainNowMm = 0.0, rainNext2hMm = 0.0,
        snow = false, eaqi = 15, uvIndex = 3.0, daylight = true,
    )

    private fun advise(a: Activity, now: OutdoorNow) = ActivityAdvisor.advise(a, now)

    @Test
    fun `a mild calm clean day is good for everything`() {
        ActivityAdvisor.advise(nice).forEach {
            assertEquals(Fitness.GOOD, it.fitness)
            assertNull(it.reason)
        }
    }

    @Test
    fun `wind limits are strict for running and cycling`() {
        val windy = nice.copy(windKmh = 22.0, gustsKmh = 30.0)
        assertEquals(Fitness.GOOD, advise(Activity.WALK, windy).fitness)
        assertEquals(ActivityAdvice(Activity.RUN, Fitness.BAD, Hindrance.WIND), advise(Activity.RUN, windy))
        assertEquals(ActivityAdvice(Activity.BIKE, Fitness.BAD, Hindrance.WIND), advise(Activity.BIKE, windy))
        val breezy = nice.copy(windKmh = 15.0, gustsKmh = 22.0)
        assertEquals(Fitness.FAIR, advise(Activity.RUN, breezy).fitness)
        assertEquals(Fitness.FAIR, advise(Activity.BIKE, breezy).fitness)
    }

    @Test
    fun `strong gusts alone make it bad`() {
        val gusty = nice.copy(windKmh = 9.0, gustsKmh = 38.0)
        assertEquals(Fitness.BAD, advise(Activity.BIKE, gusty).fitness)
        assertEquals(Fitness.BAD, advise(Activity.RUN, gusty).fitness)
        assertEquals(Fitness.GOOD, advise(Activity.WALK, gusty).fitness)
    }

    @Test
    fun `moderate air is fine for a walk but not for a run`() {
        val hazy = nice.copy(eaqi = 50)
        assertEquals(Fitness.FAIR, advise(Activity.WALK, hazy).fitness)
        assertEquals(ActivityAdvice(Activity.RUN, Fitness.BAD, Hindrance.AIR), advise(Activity.RUN, hazy))
    }

    @Test
    fun `cold, heat, rain coming and darkness`() {
        assertEquals(ActivityAdvice(Activity.BIKE, Fitness.BAD, Hindrance.COLD), advise(Activity.BIKE, nice.copy(temperature = -2.0)))
        assertEquals(ActivityAdvice(Activity.RUN, Fitness.BAD, Hindrance.HEAT), advise(Activity.RUN, nice.copy(temperature = 29.0)))
        assertEquals(ActivityAdvice(Activity.BIKE, Fitness.FAIR, Hindrance.RAIN), advise(Activity.BIKE, nice.copy(rainNext2hMm = 1.2)))
        assertEquals(ActivityAdvice(Activity.RUN, Fitness.FAIR, Hindrance.DARK), advise(Activity.RUN, nice.copy(daylight = false)))
        assertEquals(Fitness.GOOD, advise(Activity.WALK, nice.copy(daylight = false)).fitness)
    }

    @Test
    fun `missing values do not count`() {
        val unknown = OutdoorNow(null, null, null, null, null, snow = false, eaqi = null, uvIndex = null, daylight = true)
        ActivityAdvisor.advise(unknown).forEach { assertEquals(Fitness.GOOD, it.fitness) }
    }

    @Test
    fun `air levels follow the European index bands`() {
        assertEquals(AirLevel.GOOD, AirLevel.of(18))
        assertEquals(AirLevel.MODERATE, AirLevel.of(55))
        assertEquals(AirLevel.POOR, AirLevel.of(61))
        assertEquals(AirLevel.EXTREMELY_POOR, AirLevel.of(130))
    }

    @Test
    fun `air quality answer is parsed`() {
        val text = """{"current":{"time":1797080400,"european_aqi":18,"pm2_5":4.6,"pm10":6.0,"uv_index":0.30}}"""
        assertEquals(AirQuality(1L, 18, 4.6, 6.0, 0.30), OpenMeteoAir.parse(text, 1L))
        assertNull(OpenMeteoAir.parse("""{"current":{}}""", 1L))
    }
}
