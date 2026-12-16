package zhb.company.smart_home.data.wall

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import zhb.company.smart_home.data.mqtt.BrokerCache
import zhb.company.smart_home.data.mqtt.MqttConnectionListener
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.MqttConnector
import zhb.company.smart_home.data.mqtt.MqttEndpoint
import zhb.company.smart_home.data.mqtt.MqttQualityOfService
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.mqtt.toEndpoints
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.node.NodeCommandClient
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.gate.GateRepository
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.domain.gate.GateJson
import zhb.company.smart_home.domain.node.NodeCommandResult
import zhb.company.smart_home.domain.wall.RadioCommandJson
import zhb.company.smart_home.domain.wall.VoiceCommand

/** Topics of the wall tablet's radio API (see [RadioCommandJson]). */
object TabletTopics {
    const val BASE = "bozaSub/kuca/tablet1/"
    const val RADIO_SET = "${BASE}radio/set"
    const val RESULT = "${BASE}result"
}

/**
 * Tablet side: runs radio commands that arrive on `tablet1/radio/set` and answers on
 * `tablet1/result`. Only the device in wall mode answers; on phones it stays silent.
 */
class RadioCommandServer(
    private val mqtt: SmartHomeRepository,
    private val actions: WallActions,
    private val wallMode: WallMode,
    private val scope: CoroutineScope,
) {
    private val main = Handler(Looper.getMainLooper())

    init {
        mqtt.addMessageListener { topic, payload, retained ->
            if (topic != TabletTopics.RADIO_SET || retained || !wallMode.isOn) return@addMessageListener
            val (id, command) = RadioCommandJson.decode(payload) ?: (null to null)
            // ExoPlayer and the audio manager are used on the main thread.
            main.post {
                val ok = command != null && actions.execute(command)
                val error = when {
                    command == null -> "bad_command"
                    !ok && (command is VoiceCommand.Light || command is VoiceCommand.LightColor || command == VoiceCommand.LightEffect) -> "no_bluetooth"
                    !ok -> "unknown_station"
                    else -> null
                }
                scope.launch {
                    mqtt.publish(TabletTopics.RESULT, RadioCommandJson.result(id, ok, error), qos = MqttQualityOfService.AT_LEAST_ONCE)
                }
            }
        }
    }
}

/**
 * Phone side: sends one radio command to the wall tablet and waits for its answer, like the door
 * widget does for the door: over the app's connection when it is connected, otherwise over one
 * short connection to the saved broker, subscribed only to `tablet1/result`.
 *
 * Gate commands do not need the tablet: they go straight to the TMT bridge (`kapija/<id>/set`,
 * answered on `kapija/result`) the same two ways.
 */
class RadioRemote(
    private val mqtt: SmartHomeRepository,
    private val gates: GateRepository,
    private val auth: AuthRepository,
    private val brokers: BrokerCache,
    private val configSource: MqttConfigSource,
    private val connector: MqttConnector,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val answerTimeoutMs: Long = 5_000,
    /** The bridge answers once the controller acknowledged (about 1.5 s, up to 10 s). */
    private val gateAnswerTimeoutMs: Long = 12_000,
    private val newId: () -> String = NodeCommandClient.defaultIdGenerator(),
) {
    private val busy = AtomicBoolean(false)
    private val client = NodeCommandClient(mqtt, answerTimeoutMs, newId)

    init {
        mqtt.addMessageListener { topic, payload, _ -> if (topic == TabletTopics.RESULT) client.onResult(payload) }
    }

    /** Null while a previous command is still on its way. */
    suspend fun send(command: VoiceCommand): CommandOutcome? {
        if (!busy.compareAndSet(false, true)) return null
        return try {
            when {
                !auth.hasSavedSession() -> CommandOutcome.NotConnected
                command is VoiceCommand.Gate -> sendGate(command)
                mqtt.connectionState.value is MqttConnectionState.Connected ->
                    client.send(TabletTopics.RADIO_SET) { id -> RadioCommandJson.encode(command, id) }
                else -> {
                    val endpoints = brokers.load() ?: fetchBrokers() ?: return CommandOutcome.NotConnected
                    withContext(ioDispatcher) {
                        sendOnce(endpoints, TabletTopics.RADIO_SET, TabletTopics.RESULT) { id -> RadioCommandJson.encode(command, id) }
                    }
                }
            }
        } finally {
            busy.set(false)
        }
    }

    /** Each gate once, in order; the first one that is not accepted is the outcome. */
    private suspend fun sendGate(command: VoiceCommand.Gate): CommandOutcome {
        val connected = mqtt.connectionState.value is MqttConnectionState.Connected
        val endpoints = if (connected) null else brokers.load() ?: fetchBrokers() ?: return CommandOutcome.NotConnected
        var last: CommandOutcome = CommandOutcome.NotConnected
        for (gateId in command.gateIds) {
            last = if (endpoints == null) {
                gates.send(gateId, command.command)
            } else {
                withContext(ioDispatcher) {
                    sendOnce(endpoints, GateJson.setTopic(gateId), GateJson.BASE + GateJson.RESULT, gateAnswerTimeoutMs) { id ->
                        GateJson.setCommand(id, command.command)
                    }
                }
            }
            if (last !is CommandOutcome.Accepted) return last
        }
        return last
    }

    private suspend fun fetchBrokers(): List<MqttEndpoint>? {
        val token = auth.idTokenResult().getOrNull() ?: return null
        val endpoints = configSource.fetchMqttClientConfig(token).getOrNull()?.toEndpoints()?.takeIf { it.isNotEmpty() } ?: return null
        brokers.save(endpoints)
        return endpoints
    }

    /** Called on the IO dispatcher: [MqttConnector.connect] blocks. */
    private suspend fun sendOnce(
        endpoints: List<MqttEndpoint>,
        setTopic: String,
        resultTopic: String,
        timeoutMs: Long = answerTimeoutMs,
        payload: (id: String) -> String,
    ): CommandOutcome {
        val id = newId()
        val answer = CompletableDeferred<NodeCommandResult>()
        val listener = object : MqttConnectionListener {
            override fun onMessage(topic: String, payload: String, retained: Boolean) {
                if (topic != resultTopic) return
                NodeCommandResult.parse(payload)?.takeIf { it.id == id }?.let { answer.complete(it) }
            }
            override fun onConnected() = Unit
            override fun onDisconnected(cause: String?) = Unit
        }
        for (endpoint in endpoints) {
            val connection = connector.connect(endpoint, resultTopic, listener) ?: continue
            try {
                if (!connection.publish(setTopic, payload(id), false, MqttQualityOfService.AT_LEAST_ONCE)) {
                    return CommandOutcome.NotConnected
                }
                val result = withTimeoutOrNull(timeoutMs) { answer.await() } ?: return CommandOutcome.Timeout
                return if (result.ok) CommandOutcome.Accepted(result.rev, result.saved) else CommandOutcome.Rejected(result.error.orEmpty())
            } finally {
                connection.disconnect()
            }
        }
        return CommandOutcome.NotConnected
    }
}
