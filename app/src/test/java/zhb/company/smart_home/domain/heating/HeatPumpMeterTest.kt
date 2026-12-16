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
    fun `energy today is the live counter minus its midnight value`() {
        assertEquals(12.15, HeatPumpMeter.todayKwh(16322.4, series, day)!!, 1e-6)
        assertNull("midnight value of yesterday", HeatPumpMeter.todayKwh(16322.4, series, day.plusDays(1)))
        assertNull("meter replaced", HeatPumpMeter.todayKwh(5.0, series, day))
        assertNull(HeatPumpMeter.todayKwh(null, series, day))
        assertNull(HeatPumpMeter.todayKwh(16322.4, null, day))
    }
}
