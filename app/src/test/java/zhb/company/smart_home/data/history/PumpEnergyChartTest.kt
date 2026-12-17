package zhb.company.smart_home.data.history

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PumpEnergyChartTest {
    private val zone = ZoneId.of("Europe/Belgrade")

    @Test
    fun `hourly kWh from the mean power, only what was measured`() {
        val start = 1_800_000_000_000L / 3_600_000L * 3_600_000L
        val times = (0 until 12).map { start + it * 600_000L }
        // hour 1: 6 points at 3000 W -> 3 kWh; hour 2: two points at 6000 W -> 2 kWh
        val w = List(6) { 3000f } + listOf(6000f, 6000f, null, null, null, null)
        val day = HistoryDoc(HistoryPeriod.DAY, times, times.last() + 600_000L, mapOf("hp_w" to HistorySeries("W", "", w)), null)
        val data = HistoryCharts.pumpEnergy(HistoryPeriod.DAY, day, null)!!
        assertEquals(BarUnit.KWH, data.barUnit)
        assertEquals(3f, data.bars[0]!!, 1e-4f)
        assertEquals(2f, data.bars[1]!!, 1e-4f)
    }

    @Test
    fun `daily kWh and kWh per degree-day from the month document`() {
        val times = (0 until 30).map { LocalDate.of(2026, 12, 1).plusDays(it.toLong()).atStartOfDay(zone).toInstant().toEpochMilli() }
        // meter installed on day 28: earlier days have no energy
        val kwh = List<Float?>(27) { null } + listOf(10f, 20f, 30f)
        val month = HistoryDoc(
            HistoryPeriod.MONTH, times, times.last() + 86_400_000L,
            mapOf("hp_kwh" to HistorySeries("kWh", "", kwh), "outdoor_t" to HistorySeries("C", "", List(30) { 8f })),
            null,
        )
        val week = HistoryCharts.pumpEnergy(HistoryPeriod.WEEK, null, month)!!
        assertEquals(listOf(null, null, null, null, 10f, 20f, 30f), week.bars)
        val dd = HistoryCharts.kwhPerDegreeDay(month, 7)!!
        // only day 29: day 28 is the installation day, day 30 is today (still running)
        assertEquals(20f, dd.runHours, 1e-4f)
        assertEquals(10f, dd.degreeDays, 1e-4f)
        assertEquals(2f, dd.ratio!!, 1e-4f)
        assertNull(HistoryCharts.pumpEnergy(HistoryPeriod.MONTH, null, null))
    }
}
