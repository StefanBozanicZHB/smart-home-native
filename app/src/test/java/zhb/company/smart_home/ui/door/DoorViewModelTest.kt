package zhb.company.smart_home.ui.door

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.data.door.Node3Repository
import zhb.company.smart_home.data.mqtt.FakeMqttConnector
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.remote.dto.MqttClientConfigDto

@OptIn(ExperimentalCoroutinesApi::class)
class DoorViewModelTest {

    private class Fixture(scope: TestScope) {
        val connector = FakeMqttConnector()
        val mqtt = SmartHomeRepository(
            MqttConfigSource { Result.success(MqttClientConfigDto(mqttServer = "broker", mqttPort = "1883")) },
            connector,
            UnconfinedTestDispatcher(scope.testScheduler),
        )
        val vm = DoorViewModel(mqtt, Node3Repository(mqtt, scope.backgroundScope, newId = { "d1" }))
        fun node3(topic: String, payload: String) = mqtt.handleMessage("bozaSub/kuca/node3/$topic", payload, retained = true)
        val opens get() = connector.lastConnection?.published.orEmpty().count { it.topic == "bozaSub/kuca/node3/door/open" }
    }

    private fun TestScope.fixture(): Fixture {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return Fixture(this).also { f -> backgroundScope.launch { f.vm.state.collect {} } }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the door opens only after the confirmation, and once`() = runTest {
        val f = fixture()
        f.mqtt.connect("token")
        f.node3("status", "online")
        f.node3("state", """{"seq":8,"up":480,"lock":"locked","tags":12,"reader_ok":true}""")
        runCurrent()
        assertEquals(false, f.vm.state.value.open)

        f.vm.onIntent(DoorIntent.ConfirmUnlock) // nothing was asked
        f.vm.onIntent(DoorIntent.RequestUnlock)
        runCurrent()
        assertTrue(f.vm.state.value.confirmUnlock)
        assertEquals(0, f.opens)

        f.vm.onIntent(DoorIntent.ConfirmUnlock)
        f.vm.onIntent(DoorIntent.ConfirmUnlock)
        runCurrent()
        assertEquals(1, f.opens)
        assertFalse(f.vm.state.value.confirmUnlock)
    }

    @Test
    fun `an offline door does not ask`() = runTest {
        val f = fixture()
        f.mqtt.connect("token")
        f.node3("status", "offline")
        runCurrent()
        f.vm.onIntent(DoorIntent.RequestUnlock)
        runCurrent()
        assertFalse(f.vm.state.value.confirmUnlock)
        assertEquals(0, f.opens)
    }
}
