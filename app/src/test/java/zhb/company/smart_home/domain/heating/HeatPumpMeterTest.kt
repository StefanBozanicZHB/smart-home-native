package zhb.company.smart_home.domain.heating

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import zhb.company.smart_home.data.history.HistoryParser
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.data.history.HistorySeriesNames

class HeatPumpMeterTest {
    private val day = LocalDate.of(2026, 12, 16)

    /** As written by `das_history.py` 1.7.0. */
    private val series = HistoryParser.parse(
        HistoryPeriod.DAY,
        Json.parseToJsonElement(
            """{"count":2,"start_ms":0,"step_ms":600000,"series":{"hp_kwh":{"unit":"kWh","label":"x","avg":"1.5,2.25","base":"16310.25","base_day":"2026-12-16"}}}""",
        ).jsonObject,
    )!![HistorySeriesNames.HEAT_PUMP_KWH]

    @Test
    fun `reads the node topics and withdrawn values`() {
        val m = HeatPumpMeter()
            .with("power", "4850").with("energy", "16372.400")
            .with("state", """{"seq":1,"meter_ok":true,"last":"ok","running":true}""")
        assertEquals(HeatPumpMeter(4850.0, 16372.4, meterOk = true, running = true), m)
        assertNull(m.with("power", "").powerW)
        assertEquals(m, m.with("state", "garbage"))
    }

    @Test
    fun `last run and minutes since, only within the same boot`() {
        val m = HeatPumpMeter()
            .with("state", """{"up":5000,"meter_ok":true,"running":false}""")
            .with("run", """{"seq":3,"at":4100,"running":false,"p":12,"e_wh":16406000,"run_s":1320,"run_wh":1900}""")
        assertEquals(CompressorRun(false, 4100, 1320, 1900), m.lastRun)
        assertEquals(15L, m.minutesSinceLastRun)
        assertNull("node restarted since", m.with("state", """{"up":60}""").minutesSinceLastRun)
        assertEquals(m, m.with("run", """{"running":true}"""))
    }

    @Test
    fun `compressor today from the day document`() {
        val zone = java.time.ZoneId.of("Europe/Belgrade")
        val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val times = (-2 until 4).map { midnight + it * 600_000L }
        val doc = zhb.company.smart_home.data.history.HistoryDoc(
            HistoryPeriod.DAY, times, times.last() + 600_000L,
            mapOf(
                "hp_run" to zhb.company.smart_home.data.history.HistorySeries("bool", "", listOf(1f, 1f, 0.5f, 1f, null, 0f)),
                "hp_starts" to zhb.company.smart_home.data.history.HistorySeries("count", "", listOf(3f, 1f, 1f, 0f, null, 0f)),
            ),
            null,
        )
        assertEquals(CompressorToday(runMinutes = 15, starts = 1), HeatPumpMeter.today(doc, day, zone))
        assertNull(HeatPumpMeter.today(doc, day.plusDays(1), zone))
    }

    @Test
    fun `today adds the run the history has not caught up with`() {
        val zone = java.time.ZoneId.of("Europe/Belgrade")
        val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
        // history: 00:00-00:20, compressor ran 15 min, 1 start
        val times = (0 until 2).map { midnight + it * 600_000L }
        val doc = zhb.company.smart_home.data.history.HistoryDoc(
            HistoryPeriod.DAY, times, times.last() + 600_000L,
            mapOf(
                "hp_run" to zhb.company.smart_home.data.history.HistorySeries("bool", "", listOf(1f, 0.5f)),
                "hp_starts" to zhb.company.smart_home.data.history.HistorySeries("count", "", listOf(1f, 0f)),
            ),
            null,
        )
        val now = midnight + 40 * 60_000L
        // started at 00:30 (10 min ago), still running: +10 min, +1 start
        val running = HeatPumpMeter(meterOk = true, running = true, uptime = 1000, lastRun = CompressorRun(true, 400, null, null))
        assertEquals(CompressorToday(25, 2), HeatPumpMeter.today(running, doc, day, now, zone))
        // a run 00:15-00:35 that ended 5 min ago: only the 15 min after the history (00:20), no new start
        val stopped = HeatPumpMeter(meterOk = true, running = false, uptime = 1000, lastRun = CompressorRun(false, 700, 1200, 1500))
        assertEquals(CompressorToday(30, 1), HeatPumpMeter.today(stopped, doc, day, now, zone))
        // no history yet today
        assertEquals(CompressorToday(10, 1), HeatPumpMeter.today(running, null, day, now, zone))
        // meter not answering: history only
        assertEquals(CompressorToday(15, 1), HeatPumpMeter.today(running.copy(meterOk = false), doc, day, now, zone))
    }

    @Test
    fun `energy today is the live counter minus its midnight value`() {
        assertEquals(12.15, HeatPumpMeter.todayKwh(16322.4, series, day)!!, 1e-6)
        assertNull("midnight value of yesterday", HeatPumpMeter.todayKwh(16322.4, series, day.plusDays(1)))
        assertNull("meter replaced", HeatPumpMeter.todayKwh(5.0, series, day))
        assertNull(HeatPumpMeter.todayKwh(null, series, day))
        assertNull(HeatPumpMeter.todayKwh(16322.4, null, day))
    }
}
