package zhb.company.smart_home.data.gate

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.data.gate.tmt.TmtDirect
import zhb.company.smart_home.data.gate.tmt.TmtGate
import zhb.company.smart_home.data.gate.tmt.TmtGateStore
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.local.SecretCipher
import zhb.company.smart_home.data.mqtt.FakeMqttConnector
import zhb.company.smart_home.data.mqtt.MqttEndpoint
import zhb.company.smart_home.data.mqtt.OneShotCommand
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.remote.dto.MqttClientConfigDto
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.GatePhase
import zhb.company.smart_home.domain.gate.TmtStatus

@OptIn(ExperimentalCoroutinesApi::class)
class GateControlTest {

    private class MemoryStore : TmtGateStore {
        var sealed: String? = null
        override suspend fun sealedTmtGates() = sealed
        override suspend fun saveSealedTmtGates(sealed: String) { this.sealed = sealed }
        override suspend fun clearTmtGates() { sealed = null }
    }

    private object PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(sealed: String) = sealed
    }

    private class RecordingDirect(var answer: CommandOutcome = CommandOutcome.Accepted(null)) : TmtDirect {
        val sent = mutableListOf<Pair<String, GateCommand>>()
        override suspend fun status(gate: TmtGate) = TmtStatus(connected = true, position = 0, operating = false, opening = null)
        override suspend fun send(gate: TmtGate, command: GateCommand): CommandOutcome {
            sent += gate.id to command
            return answer
        }
    }

    private class Fixture(scope: TestScope, homeReachable: Boolean, unreachable: Set<String> = emptySet(), val linkedGate: Boolean = true) {
        val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        val appConnector = FakeMqttConnector()
        val mqtt = SmartHomeRepository(
            MqttConfigSource { Result.success(MqttClientConfigDto(mqttServer = "broker", mqttPort = "1883")) },
            appConnector,
            dispatcher,
        )
        val bridge = GateRepository(mqtt, newId = { "g1" })
        val tmtGates = TmtGates(MemoryStore(), PlainCipher, { null }, scope.backgroundScope)
        var signedIn = true
        val direct = RecordingDirect()
        val shortConnector = FakeMqttConnector(unreachable)
        val control = GateControl(
            mqtt = mqtt, bridge = bridge, tmtGates = tmtGates, direct = direct,
            brokers = { listOf(MqttEndpoint("192.168.0.100", 1883)) },
            oneShot = OneShotCommand(shortConnector, newId = { "o1" }, io = dispatcher),
            network = HomeNetwork { homeReachable },
            scope = scope.backgroundScope,
            bridgeAnswerTimeoutMs = 1_000,
            signedIn = { signedIn },
        )

        suspend fun link() {
            if (linkedGate) tmtGates.save(listOf(TmtGate("plac", "Plac", "uuid-plac", "iot.example", "cert", "key")))
        }

        fun bridgeState(id: String, state: String) =
            mqtt.handleMessage("bozaSub/kuca/kapija/$id/state", """{"state":"$state","position":0,"online":true,"name":"Plac"}""", retained = true)
    }

    @Test
    fun `at home the command goes to the bridge, not to the cloud`() = runTest {
        val f = Fixture(this, homeReachable = true)
        f.link()
        f.mqtt.connect("token")
        f.mqtt.handleMessage("bozaSub/kuca/kapija/bridge", "online", retained = true)
        f.bridgeState("plac", "closed")
        runCurrent()

        // The bridge answers only through the broker; here it never does, so the send waits in the background.
        backgroundScope.launch { f.control.send("plac", GateCommand.OPEN) }
        runCurrent()
        val published = f.appConnector.lastConnection!!.published.map { it.topic }
        assertTrue("bozaSub/kuca/kapija/plac/set" in published)
        assertEquals(emptyList<Pair<String, GateCommand>>(), f.direct.sent)
    }

    @Test
    fun `on mobile data a linked gate goes straight to the cloud`() = runTest {
        val f = Fixture(this, homeReachable = false)
        f.link()
        val outcome = f.control.send("plac", GateCommand.OPEN)
        assertEquals(CommandOutcome.Accepted(null), outcome)
        assertEquals(listOf("plac" to GateCommand.OPEN), f.direct.sent)
        assertEquals(emptyList<MqttEndpoint>(), f.shortConnector.attempts) // the house is not even tried
        runCurrent()
        val shown = f.control.gates.value.getValue("plac")
        assertTrue(shown.direct)
        assertEquals(GatePhase.OPENING, shown.phase)
    }

    @Test
    fun `on a Wi-Fi without the house it falls back to the cloud once`() = runTest {
        val f = Fixture(this, homeReachable = true, unreachable = setOf("192.168.0.100"))
        f.link()
        assertEquals(CommandOutcome.Accepted(null), f.control.send("plac", GateCommand.CLOSE))
        assertEquals(1, f.shortConnector.attempts.size)
        assertEquals(listOf("plac" to GateCommand.CLOSE), f.direct.sent)
    }

    @Test
    fun `a house that took the command but did not answer is not followed by a second command`() = runTest {
        val f = Fixture(this, homeReachable = true)
        f.link()
        val outcome = f.control.send("plac", GateCommand.OPEN)
        assertEquals(CommandOutcome.Timeout, outcome)
        assertEquals(1, f.shortConnector.lastConnection!!.published.size)
        assertEquals(emptyList<Pair<String, GateCommand>>(), f.direct.sent)
    }

    @Test
    fun `a bridge that is down is passed by for a linked gate`() = runTest {
        val f = Fixture(this, homeReachable = true)
        f.link()
        f.mqtt.connect("token")
        f.bridgeState("plac", "closed")
        f.mqtt.handleMessage("bozaSub/kuca/kapija/bridge", "offline", retained = true)
        runCurrent()
        assertEquals(CommandOutcome.Accepted(null), f.control.send("plac", GateCommand.STOP))
        assertEquals(listOf("plac" to GateCommand.STOP), f.direct.sent)
    }

    @Test
    fun `a build without gates has no way without the house`() = runTest {
        val f = Fixture(this, homeReachable = false, linkedGate = false)
        f.link()
        assertEquals(CommandOutcome.NotConnected, f.control.send("plac", GateCommand.OPEN))
        assertEquals(emptyList<Pair<String, GateCommand>>(), f.direct.sent)
    }

    @Test
    fun `away from home a linked gate is read from the cloud`() = runTest {
        val f = Fixture(this, homeReachable = false)
        f.link()
        runCurrent()
        assertEquals(GatePhase.UNKNOWN, f.control.gates.value.getValue("plac").phase)
        f.control.refresh("plac")
        runCurrent()
        assertEquals(GatePhase.CLOSED, f.control.gates.value.getValue("plac").phase)
    }

    @Test
    fun `nobody signed in, no gate moves`() = runTest {
        val f = Fixture(this, homeReachable = false)
        f.link()
        f.signedIn = false
        assertEquals(CommandOutcome.Rejected(GateControl.SIGNED_OUT), f.control.send("plac", GateCommand.OPEN))
        assertEquals(emptyList<Pair<String, GateCommand>>(), f.direct.sent)
    }
}
