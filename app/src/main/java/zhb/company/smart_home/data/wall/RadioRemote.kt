package zhb.company.smart_home.data.wall

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.mqtt.MqttQualityOfService
import zhb.company.smart_home.data.mqtt.OneShotCommand
import zhb.company.smart_home.data.mqtt.SavedBrokers
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.node.NodeCommandClient
import zhb.company.smart_home.data.repository.AuthRepository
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
 * Gate commands do not need the tablet: [GateControl] sends them to the TMT bridge, or straight
 * through the TMT cloud when the house cannot be reached.
 */
class RadioRemote(
    private val mqtt: SmartHomeRepository,
    private val gates: GateControl,
    private val auth: AuthRepository,
    private val brokers: SavedBrokers,
    private val oneShot: OneShotCommand,
    private val answerTimeoutMs: Long = 5_000,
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
                // Linked gates go without the house, so without a sign-in too.
                command is VoiceCommand.Gate -> sendGate(command)
                !auth.hasSavedSession() -> CommandOutcome.NotConnected
                mqtt.connectionState.value is MqttConnectionState.Connected ->
                    client.send(TabletTopics.RADIO_SET) { id -> RadioCommandJson.encode(command, id) }
                else -> {
                    val endpoints = brokers.endpoints() ?: return CommandOutcome.NotConnected
                    oneShot.send(endpoints, TabletTopics.RADIO_SET, TabletTopics.RESULT, answerTimeoutMs) { id -> RadioCommandJson.encode(command, id) }
                }
            }
        } finally {
            busy.set(false)
        }
    }

    /** Each gate once, in order; the first one that is not accepted is the outcome. */
    private suspend fun sendGate(command: VoiceCommand.Gate): CommandOutcome {
        var last: CommandOutcome = CommandOutcome.NotConnected
        for (gateId in command.gateIds) {
            last = gates.send(gateId, command.command)
            if (last !is CommandOutcome.Accepted) return last
        }
        return last
    }
}
