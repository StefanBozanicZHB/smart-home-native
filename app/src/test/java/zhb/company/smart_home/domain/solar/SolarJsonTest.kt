package zhb.company.smart_home.domain.solar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SolarJsonTest {

    // das-solar 1.0.0, 2026-12-15 17:01, after sunset (heat pump running)
    private val evening = """{"pv1_v":0.0,"pv1_a":0.0,"pv2_v":0.0,"pv2_a":0.0,"pv_w":0,"grid_v_ab":0.0,"grid_v_bc":0.0,""" +
        """"grid_v_ca":0.0,"grid_v_a":0.0,"grid_v_b":0.0,"grid_v_c":0.0,"grid_a_a":0.0,"grid_a_b":0.0,"grid_a_c":0.0,""" +
        """"ac_w":0,"ac_var":0,"ac_pf":0.0,"ac_hz":0.0,"efficiency":0.0,"temp_c":0.0,"insulation_mohm":3.0,""" +
        """"status_code":40960,"yield_total_kwh":41433.33,"yield_today_kwh":20.05,"meter_status":1,"meter_v_a":231.5,""" +
        """"meter_v_b":229.5,"meter_v_c":230.0,"meter_a_a":-9.24,"meter_a_b":-7.69,"meter_a_c":-11.49,"grid_w":-6270,""" +
        """"grid_var":-1531,"grid_pf":0.958,"grid_hz":50.0,"export_total_kwh":23579.89,"import_total_kwh":48285.76,""" +
        """"status":"standby_no_irradiation","house_w":6270,"online":true,"ts":1797350491}"""

    @Test
    fun `evening state from the bridge`() {
        val s = SolarJson.parseState(evening)!!
        assertEquals(SolarPhase.STANDBY, s.phase)
        assertEquals(-6270.0, s.gridPower!!, 0.0)
        assertEquals(6270.0, s.housePower!!, 0.0)
        assertEquals(20.05, s.yieldToday!!, 0.0)
        assertEquals(Phases(231.5, 229.5, 230.0), s.meterVoltage)
        assertEquals(Phases(-9.24, -7.69, -11.49), s.meterCurrent)
        assertEquals(40960, s.statusCode)
        assertEquals(1797350491L, s.timestamp)
        assertNull("nothing produced, no self-use share", s.selfUse)
    }

    @Test
    fun `daytime self use and phases`() {
        val s = SolarJson.parseState("""{"ac_w":457,"grid_w":141,"pv1_v":400.0,"pv1_a":1.2,"status":"on_grid","online":true}""")!!
        assertEquals(SolarPhase.PRODUCING, s.phase)
        assertEquals(316.0 / 457.0, s.selfUse!!, 1e-9)
        assertEquals(480.0, s.pv1.power!!, 1e-9)
        assertNull(s.pv2.power)
        assertEquals(1.0, SolarJson.parseState("""{"ac_w":3000,"grid_w":-500,"online":true}""")!!.selfUse!!, 0.0)
        assertEquals(SolarPhase.LIMITED, SolarPhase.of(true, "on_grid_power_limited"))
        assertEquals(SolarPhase.SHUTDOWN, SolarPhase.of(true, "shutdown_fault"))
    }

    @Test
    fun `daily totals from das-solar 1_1`() {
        // FusionSolar, 2026-12-16 at 9:21: 2.04 kWh produced, 0.35 fed to grid, 16.98 taken
        val s = SolarJson.parseState(
            """{"ac_w":3350,"grid_w":-2370,"pv_used_w":3350,"today_since":1797375600,"pv_today_kwh":2.04,""" +
                """"export_today_kwh":0.35,"import_today_kwh":16.98,"used_today_kwh":1.69,"house_today_kwh":18.67,"online":true}""",
        )!!
        val t = s.today!!
        assertEquals(18.67, t.house, 0.0)
        assertEquals(1.69 / 2.04, t.selfUseShare!!, 1e-9)
        assertEquals(1.69 / 18.67, t.fromPvShare!!, 1e-9)
        assertEquals(3350.0, s.usedPower!!, 0.0)
        assertNull("1.0 bridge: no daily fields", SolarJson.parseState("""{"online":true,"pv_today_kwh":1.0}""")!!.today)
    }

    @Test
    fun `fast state on top of detail from das-solar 1_2`() {
        val detail = """{"pv_w":400,"house_w":900,"grid_w":-500,"house_today_kwh":19.4,"today_since":1,"pv_today_kwh":2.8,""" +
            """"export_today_kwh":0.7,"import_today_kwh":17.3,"used_today_kwh":2.1,"temp_c":38.8,"alarms":[],"online":true,"ts":100}"""
        val state = """{"pv_w":2300,"ac_w":2250,"grid_w":-2800,"house_w":5050,"pv_used_w":2250,"status":"on_grid","online":true,"ts":160}"""
        val s = SolarJson.merge(state, detail)!!
        assertEquals(2300.0, s.pvPower!!, 0.0)
        assertEquals(5050.0, s.housePower!!, 0.0)
        assertEquals(38.8, s.temperature!!, 0.0)
        assertEquals(19.4, s.today!!.house, 0.0)
        assertEquals(emptyList<String>(), s.alarms)
        assertEquals(160L, s.timestamp)
        val off = SolarJson.merge("""{"online":false,"ts":200}""", detail)!!
        assertEquals(SolarPhase.OFFLINE, off.phase)
        assertNull("offline: no stale detail", off.temperature)
        assertEquals(38.8, SolarJson.merge(null, detail)!!.temperature!!, 0.0)
        assertEquals(listOf("Grid Loss (2032)"), SolarJson.merge(state, """{"alarms":["Grid Loss (2032)"],"online":true}""")!!.alarms)
    }

    @Test
    fun `offline and broken payloads`() {
        val s = SolarJson.parseState("""{"online":false,"ts":1}""")!!
        assertEquals(SolarPhase.OFFLINE, s.phase)
        assertNull(s.pvPower)
        assertNull(SolarJson.parseState(""))
        assertNull(SolarJson.parseState("""{"pv_w":5}"""))
        assertEquals(
            SolarInfo("SUN2000-8KTL-M1", 8000.0, "192.168.0.25", "1.0.0"),
            SolarJson.parseInfo("""{"model":"SUN2000-8KTL-M1","rated_w":8000,"host":"192.168.0.25","unit":1,"bridge":"1.0.0","ts":1}"""),
        )
    }
}
