package zhb.company.smart_home.ui.house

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
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.data.climate.AcRepository
import zhb.company.smart_home.data.local.LastAcStore
import zhb.company.smart_home.data.mqtt.FakeMqttConnector
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.remote.dto.MqttClientConfigDto
import zhb.company.smart_home.domain.climate.AcUnit

@OptIn(ExperimentalCoroutinesApi::class)
class HouseViewModelTest {

    private class FakeStore(var id: String?) : LastAcStore {
        override suspend fun lastAc() = id
        override suspend fun saveLastAc(id: String) { this.id = id }
    }

    private class Fixture(scope: TestScope, last: String?) {
        val connector = FakeMqttConnector()
        val mqtt = SmartHomeRepository(
            MqttConfigSource { Result.success(MqttClientConfigDto(mqttServer = "broker", mqttPort = "1883")) },
            connector,
            UnconfinedTestDispatcher(scope.testScheduler),
        )
        val store = FakeStore(last)
        val vm = HouseViewModel(mqtt, AcRepository(mqtt), store)
        val selected get() = vm.state.value.selectedAc

        fun ac(unit: AcUnit, on: Boolean, online: Boolean = true) =
            mqtt.handleMessage("bozaSub/kuca/klima/${unit.id}/state", """{"online":$online,"power":$on,"mode":"heat","target":21,"room":20}""", retained = true)
    }

    private fun TestScope.fixture(last: String?): Fixture {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return Fixture(this, last).also { f -> backgroundScope.launch { f.vm.state.collect {} } }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a running unit is shown first and stays shown when it is switched off`() = runTest {
        val f = fixture(last = "manja")
        runCurrent()
        assertEquals(AcUnit.SMALL_ROOM, f.selected)
        f.ac(AcUnit.BEDROOM, on = false)
        f.ac(AcUnit.LARGE_ROOM, on = true)
        runCurrent()
        assertEquals(AcUnit.LARGE_ROOM, f.selected)

        f.ac(AcUnit.LARGE_ROOM, on = false)
        f.ac(AcUnit.BEDROOM, on = true)
        runCurrent()
        assertEquals(AcUnit.LARGE_ROOM, f.selected)
    }

    @Test
    fun `with nothing running the last picked unit stays, also when one is switched on later`() = runTest {
        val f = fixture(last = "manja")
        f.ac(AcUnit.BEDROOM, on = true, online = false) // an old state does not count as running
        f.ac(AcUnit.LARGE_ROOM, on = false)
        f.ac(AcUnit.SMALL_ROOM, on = false)
        runCurrent()
        f.ac(AcUnit.LARGE_ROOM, on = true)
        runCurrent()
        assertEquals(AcUnit.SMALL_ROOM, f.selected)
    }

    @Test
    fun `picking a unit is remembered, wins over a running one and sends nothing`() = runTest {
        val f = fixture(last = null)
        f.mqtt.connect("token")
        assertEquals(AcUnit.BEDROOM, f.selected)
        f.vm.onIntent(HouseIntent.SelectAc(AcUnit.SMALL_ROOM))
        f.ac(AcUnit.LARGE_ROOM, on = true)
        runCurrent()
        assertEquals(AcUnit.SMALL_ROOM, f.selected)
        assertEquals("manja", f.store.id)
        assertTrue(f.connector.lastConnection?.published.orEmpty().isEmpty())
    }
}
