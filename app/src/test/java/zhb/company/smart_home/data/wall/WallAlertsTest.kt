package zhb.company.smart_home.data.wall

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.data.mqtt.FakeMqttConnector
import zhb.company.smart_home.data.mqtt.NodeStatus
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.remote.dto.MqttClientConfigDto
import zhb.company.smart_home.domain.door.AccessMethod

class WallAlertsTest {
    private var now = 1_000_000L
    private val repo = SmartHomeRepository(MqttConfigSource { Result.success(MqttClientConfigDto()) }, FakeMqttConnector(), Dispatchers.Unconfined)
    private val alerts = WallAlerts(repo, scope = null, clock = { now })

    private val access = "bozaSub/kuca/node3/access"
    private val safe = "bozaSub/kuca/node5/safe_mode"

    @Test
    fun `live door events pop up, retained ones do not`() {
        alerts.onMessage(access, """{"seq":1,"at":100,"result":"granted","method":"tag","name":"Stefan","uid_end":"A1B2"}""", retained = true)
        assertTrue(alerts.alerts.value.isEmpty())
        alerts.onMessage(access, """{"seq":2,"at":200,"result":"granted","method":"tag","name":"Stefan","uid_end":"A1B2"}""", retained = false)
        alerts.onMessage(access, """{"seq":3,"at":210,"result":"denied","method":"tag","uid_end":"FFFF"}""", retained = false)
        val list = alerts.alerts.value
        assertEquals(2, list.size)
        val opened = list[0] as WallAlert.DoorOpened
        assertEquals(AccessMethod.TAG, opened.method)
        assertEquals("Stefan", opened.name)
        assertTrue(list[1] is WallAlert.DoorDenied)
    }

    @Test
    fun `safe mode pops up when it starts, not at startup and not again while active`() {
        alerts.onMessage(safe, """{"active":true,"reason":"startup"}""", retained = false)
        assertTrue(alerts.alerts.value.isEmpty())
        alerts.onMessage(safe, """{"active":false}""", retained = false)
        alerts.onMessage(safe, """{"active":true,"reason":"sensor_offline"}""", retained = false)
        alerts.onMessage(safe, """{"active":true,"reason":"sensor_offline"}""", retained = false)
        assertEquals(listOf<String?>("sensor_offline"), alerts.alerts.value.map { (it as WallAlert.HeatingSafeMode).reason })
    }

    @Test
    fun `retained safe mode is remembered without popping up`() {
        alerts.onMessage(safe, """{"active":true,"reason":"mqtt_down"}""", retained = true)
        alerts.onMessage(safe, """{"active":true,"reason":"mqtt_down"}""", retained = false)
        assertTrue(alerts.alerts.value.isEmpty())
    }

    @Test
    fun `nodes going offline and back, but not from unknown`() {
        alerts.onNodes(mapOf("node4" to NodeStatus.UNKNOWN))
        alerts.onNodes(mapOf("node4" to NodeStatus.OFFLINE))
        assertTrue(alerts.alerts.value.isEmpty())
        alerts.onNodes(mapOf("node4" to NodeStatus.ONLINE))
        alerts.onNodes(mapOf("node4" to NodeStatus.OFFLINE))
        alerts.onNodes(mapOf("node4" to NodeStatus.ONLINE))
        val kinds = alerts.alerts.value.map { it::class.simpleName }
        assertEquals(listOf("NodeBack", "NodeOffline", "NodeBack"), kinds)
    }

    @Test
    fun `alerts expire after their time, warnings later than information`() {
        alerts.onMessage(access, """{"seq":2,"at":200,"result":"granted","method":"button"}""", retained = false)
        alerts.onMessage(access, """{"seq":3,"at":210,"result":"denied","method":"tag"}""", retained = false)
        alerts.expire(now + 10_000)
        assertEquals(listOf("DoorDenied"), alerts.alerts.value.map { it::class.simpleName })
        alerts.expire(now + 31_000)
        assertTrue(alerts.alerts.value.isEmpty())
    }

    @Test
    fun `tapping dismisses one alert`() {
        alerts.onMessage(access, """{"seq":2,"at":200,"result":"granted","method":"app"}""", retained = false)
        alerts.dismiss(alerts.alerts.value.single().id)
        assertTrue(alerts.alerts.value.isEmpty())
    }

    private fun gate(state: String, retained: Boolean = false, id: String = "plac") =
        alerts.onMessage("bozaSub/kuca/kapija/$id/state", """{"state":"$state","position":0,"online":true,"name":"Plac"}""", retained)

    @Test
    fun `a gate pops up once when it starts to open`() {
        gate("closed", retained = true)
        listOf("opening", "opening", "open", "open", "closing", "closed").forEach { gate(it) }
        assertEquals("Plac", (alerts.alerts.value.single() as WallAlert.GateOpening).name)
        gate("opening")
        assertEquals(2, alerts.alerts.value.size)
    }

    @Test
    fun `pedestrian opening is one alert, with or without the motor seen`() {
        gate("closed")
        listOf("opening", "pedestrian").forEach { gate(it) }
        assertEquals(1, alerts.alerts.value.size)
        gate("closed")
        gate("pedestrian")
        assertEquals(2, alerts.alerts.value.size)
    }

    @Test
    fun `retained, first and unknown gate states stay silent`() {
        gate("opening", retained = true)
        gate("opening")
        gate("open")
        gate("unknown")
        gate("open")
        gate("open", id = "dvoriste")
        assertTrue(alerts.alerts.value.isEmpty())
    }
}
