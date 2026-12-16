package zhb.company.smart_home.domain.rpi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RpiStatusTest {

    // das-notifier 1.13.0 example document
    private val example = """{"v":1,"at_ms":1797446381701,"notifier":"1.13.0","host":"raspberrypi",
 "boot_ms":1797445160000,"uptime_s":1221,"load":[0.52,0.61,0.7],"cpu_temp_c":48.2,
 "mem":{"total_mb":432,"avail_mb":195},
 "disk":{"total_mb":60300,"free_mb":55100,"pct":5},
 "storage_errors":0,"clock_synced":true,
 "power":{"now":false,"events_24h":1,"last_ms":1797445198000,"throttled":true},
 "services":[{"unit":"mosquitto","label":"MQTT broker","kind":"service","state":"active","sub":"running","result":"success","since_ms":1797445168000},
             {"unit":"das-solar","label":"Solarna elektrana","kind":"service","state":"failed","sub":"failed","result":"exit-code","since_ms":1797445300000}],
 "jobs":[{"unit":"das-history","label":"Istorija za grafikone","state":"inactive","result":"success","timer":"active","last_ms":1797445320000,"next_ms":1797445920000},
         {"unit":"mqtt-logger-verify","label":"Provera baze","state":"activating","result":"success","timer":"active","last_ms":1797445499000,"next_ms":1797467100000}],
 "logger":{"last_write_ms":1797446370000,"db_mb":531},
 "db_check":{"at_ms":1797445501164,"ok":true,"problems":0,"first":null},
 "alerts":[{"key":"undervoltage","since_ms":1797445198000},{"key":"offline:node11","since_ms":1796000000000}]}"""

    private val at = 1797446381701L

    /** A healthy document at [at], with [extra] fields replacing the defaults. */
    private fun healthy(extra: String = ""): RpiStatus {
        val base = """"at_ms":$at,"storage_errors":0,"clock_synced":true,"cpu_temp_c":45.0,
            "disk":{"pct":10},"power":{"now":false,"events_24h":0,"throttled":false},
            "services":[{"unit":"mosquitto","state":"active"}],
            "jobs":[{"unit":"das-history","state":"inactive","result":"success","timer":"active"}],
            "logger":{"last_write_ms":${at - 5_000}},"db_check":{"at_ms":${at - 3_600_000},"ok":true,"problems":0},"alerts":[]"""
        val o = Json.parseToJsonElement("{$base}").jsonObject + Json.parseToJsonElement("{$extra}").jsonObject
        return RpiStatusJson.parse(kotlinx.serialization.json.JsonObject(o))
    }

    @Test
    fun `example document parses`() {
        val s = RpiStatusJson.parse(example)!!
        assertEquals(at, s.atMs)
        assertEquals("1.13.0", s.notifierVersion)
        assertEquals("raspberrypi", s.host)
        assertEquals(1221L, s.uptimeSeconds)
        assertEquals(listOf(0.52, 0.61, 0.7), s.load)
        assertEquals(48.2, s.cpuTempC!!, 0.0)
        assertEquals(RpiMemory(432, 195), s.memory)
        assertEquals(RpiDisk(60300, 55100, 5), s.disk)
        assertEquals(0, s.storageErrors)
        assertEquals(true, s.clockSynced)
        assertEquals(RpiPower(now = false, events24h = 1, lastMs = 1797445198000, throttled = true), s.power)
        assertEquals(listOf("mosquitto", "das-solar"), s.services.map { it.unit })
        assertEquals("Solarna elektrana", s.services[1].name)
        assertEquals(ServiceHealth.FAILED, s.services[1].health())
        assertEquals(listOf(JobHealth.OK, JobHealth.RUNNING), s.jobs.map { it.health() })
        assertEquals(1797467100000L, s.jobs[1].nextMs)
        assertEquals(531.0, s.logger!!.dbMb!!, 0.0)
        assertEquals(RpiDbCheck(1797445501164, ok = true, problems = 0, first = null), s.dbCheck)
        assertEquals(listOf("undervoltage", "offline:node11"), s.alerts.map { it.key })
    }

    @Test
    fun `missing fields, nulls and unknown fields are tolerated`() {
        val s = RpiStatusJson.parse("""{"at_ms":5,"future":{"x":1},"disk":null,"services":[{"label":"no unit"},{"unit":"a"}],"load":[1,"x"]}""")!!
        assertEquals(5L, s.atMs)
        assertNull(s.disk)
        assertNull(s.power)
        assertEquals(listOf("a"), s.services.map { it.unit })
        assertEquals("a", s.services[0].name)
        assertEquals(listOf(1.0), s.load)
        assertTrue(s.jobs.isEmpty())
        assertTrue(s.alerts.isEmpty())
        assertNull(RpiStatusJson.parse("not json"))
        assertNull(RpiStatusJson.parse("[1,2]"))
        assertEquals(RpiStatus(atMs = null), RpiStatusJson.parse("{}"))
    }

    @Test
    fun `firebase array stored as an object is read in order`() {
        val s = RpiStatusJson.parse("""{"at_ms":1,"alerts":{"1":{"key":"b"},"0":{"key":"a"}}}""")!!
        assertEquals(listOf("a", "b"), s.alerts.map { it.key })
    }

    @Test
    fun `healthy document is ok`() {
        val a = RpiHealth.assess(healthy(), at + 30_000)
        assertEquals(emptyList<RpiProblem>(), a.problems)
        assertEquals(RpiLevel.OK, a.level)
    }

    @Test
    fun `stale document is a warning`() {
        val a = RpiHealth.assess(healthy(), at + 4 * 60_000)
        assertEquals(listOf(RpiProblem.Stale(4 * 60_000L)), a.problems)
        assertEquals(RpiLevel.WARNING, a.level)
        assertEquals(1, a.warnings)
        // The Firebase copy may be older.
        assertEquals(RpiLevel.OK, RpiHealth.assess(healthy(), at + 4 * 60_000, RpiThresholds.CLOUD_STALE_MS).level)
        assertEquals(listOf(RpiProblem.Stale(null)), RpiHealth.assess(RpiStatus(atMs = null), at).problems)
    }

    @Test
    fun `stale document does not also report the logger as silent`() {
        val a = RpiHealth.assess(healthy(), at + 60 * 60_000)
        assertFalse(a.problems.any { it is RpiProblem.LoggerSilent })
    }

    @Test
    fun `failed and stopped services`() {
        val s = healthy(""""services":[{"unit":"das-solar","state":"failed"},{"unit":"das-gree","state":"inactive"},{"unit":"x","state":"activating"}]""")
        val a = RpiHealth.assess(s, at)
        assertEquals(RpiLevel.DANGER, a.level)
        assertEquals(listOf("das-solar"), a.problems.filterIsInstance<RpiProblem.ServiceFailed>().map { it.service.unit })
        assertEquals(listOf("das-gree"), a.problems.filterIsInstance<RpiProblem.ServiceStopped>().map { it.service.unit })
        assertEquals(1, a.dangers)
        assertEquals(1, a.warnings)
    }

    @Test
    fun `failed job and job with timer off`() {
        val s = healthy(
            """"jobs":[{"unit":"das-history","state":"inactive","result":"exit-code","timer":"active"},
                {"unit":"verify","state":"failed","result":"success","timer":"active"},
                {"unit":"backup","state":"inactive","result":"success","timer":"inactive"},
                {"unit":"now","state":"activating","result":"success","timer":"active"}]""",
        )
        val a = RpiHealth.assess(s, at)
        assertEquals(listOf("das-history", "verify"), a.problems.filterIsInstance<RpiProblem.JobFailed>().map { it.job.unit })
        assertEquals(listOf("backup"), a.problems.filterIsInstance<RpiProblem.JobTimerOff>().map { it.job.unit })
        assertEquals(RpiLevel.DANGER, a.level)
    }

    @Test
    fun `storage errors are a danger`() {
        val a = RpiHealth.assess(healthy(""""storage_errors":3"""), at)
        assertEquals(listOf(RpiProblem.StorageErrors(3)), a.problems)
        assertEquals(RpiLevel.DANGER, a.level)
    }

    @Test
    fun `database check failed or old`() {
        val failed = RpiHealth.assess(healthy(""""db_check":{"at_ms":$at,"ok":false,"problems":2,"first":"row 5: bad page"}"""), at)
        assertEquals(listOf(RpiProblem.DbCheckFailed(2, "row 5: bad page")), failed.problems)
        assertEquals(RpiLevel.DANGER, failed.level)
        val old = RpiHealth.assess(healthy(""""db_check":{"at_ms":${at - 15 * 3_600_000L},"ok":true}"""), at)
        assertEquals(listOf(RpiProblem.DbCheckOld(15 * 3_600_000L)), old.problems)
        assertEquals(RpiLevel.WARNING, old.level)
    }

    @Test
    fun `logger silent for more than 10 min is a danger`() {
        val a = RpiHealth.assess(healthy(""""logger":{"last_write_ms":${at - 11 * 60_000}}"""), at)
        assertEquals(listOf(RpiProblem.LoggerSilent(11 * 60_000L)), a.problems)
        assertEquals(RpiLevel.DANGER, a.level)
    }

    @Test
    fun `undervoltage now or in the last 24 h is a warning, throttling alone is not`() {
        val past = RpiHealth.assess(healthy(""""power":{"now":false,"events_24h":2,"last_ms":7,"throttled":true}"""), at)
        assertEquals(listOf(RpiProblem.Undervoltage(now = false, events24h = 2, lastMs = 7)), past.problems)
        assertEquals(RpiLevel.WARNING, past.level)
        val now = RpiHealth.assess(healthy(""""power":{"now":true}"""), at)
        assertEquals(listOf(RpiProblem.Undervoltage(now = true, events24h = 0, lastMs = null)), now.problems)
        assertEquals(RpiLevel.OK, RpiHealth.assess(healthy(""""power":{"now":false,"events_24h":0,"throttled":true}"""), at).level)
    }

    @Test
    fun `disk, cpu temperature and clock`() {
        val a = RpiHealth.assess(healthy(""""disk":{"pct":90},"cpu_temp_c":75.0,"clock_synced":false"""), at)
        assertEquals(setOf(RpiProblem.DiskFull(90), RpiProblem.CpuHot(75.0), RpiProblem.ClockUnsynced), a.problems.toSet())
        assertEquals(3, a.warnings)
    }

    @Test
    fun `alerts already covered by the document are not counted twice`() {
        val s = healthy(
            """"power":{"events_24h":1},"services":[{"unit":"das-solar","state":"failed"}],
               "alerts":[{"key":"undervoltage"},{"key":"unit_failed:das-solar"},{"key":"offline:node11","since_ms":3}]""",
        )
        val a = RpiHealth.assess(s, at)
        assertEquals(1, a.problems.count { it is RpiProblem.Undervoltage })
        assertEquals(listOf("offline:node11"), a.problems.filterIsInstance<RpiProblem.Alert>().map { it.alert.key })
        assertEquals(1, a.dangers)
        assertEquals(2, a.warnings)
    }

    @Test
    fun `unknown and dangerous alert keys`() {
        val a = RpiHealth.assess(healthy(""""alerts":[{"key":"something_new"},{"key":"safe_mode:node5"},{"key":"broker_offline"}]"""), at)
        assertEquals(listOf("safe_mode:node5", "broker_offline", "something_new"), a.problems.map { (it as RpiProblem.Alert).alert.key })
        assertEquals(2, a.dangers)
        assertEquals(1, a.warnings)
        assertEquals(RpiLevel.WARNING, RpiThresholds.alertLevel("something_new"))
    }

    @Test
    fun `problems are sorted worst first`() {
        val a = RpiHealth.assess(healthy(""""clock_synced":false,"storage_errors":1"""), at)
        assertEquals(listOf(RpiLevel.DANGER, RpiLevel.WARNING), a.problems.map { it.level })
    }

    @Test
    fun `live document is used while connected and fresh, otherwise the newer copy`() {
        val live = healthy()
        val cloud = RpiStatus(atMs = at - 4 * 60_000)
        assertEquals(RpiSource.LIVE, RpiSnapshot.choose(live, cloud, connected = true, nowMs = at + 60_000)!!.source)
        // Not connected: the newer document, even if it came over MQTT before the drop.
        assertEquals(RpiSource.LIVE, RpiSnapshot.choose(live, cloud, connected = false, nowMs = at + 60_000)!!.source)
        // Connected, but the live document stopped coming and the cloud has a newer one.
        val newerCloud = RpiStatus(atMs = at + 5 * 60_000)
        assertEquals(RpiSource.CLOUD, RpiSnapshot.choose(live, newerCloud, connected = true, nowMs = at + 6 * 60_000)!!.source)
        assertEquals(RpiSource.CLOUD, RpiSnapshot.choose(null, cloud, connected = true, nowMs = at)!!.source)
        assertEquals(RpiSource.LIVE, RpiSnapshot.choose(live, null, connected = false, nowMs = at)!!.source)
        assertNull(RpiSnapshot.choose(null, null, connected = true, nowMs = at))
    }

    @Test
    fun `cloud copy has a longer stale limit`() {
        val snap = RpiSnapshot(healthy(), RpiSource.CLOUD)
        assertTrue(snap.isFresh(at + 9 * 60_000))
        assertFalse(snap.isFresh(at + 11 * 60_000))
        assertEquals(listOf(RpiProblem.Stale(11 * 60_000L)), snap.assess(at + 11 * 60_000).problems)
    }
}
