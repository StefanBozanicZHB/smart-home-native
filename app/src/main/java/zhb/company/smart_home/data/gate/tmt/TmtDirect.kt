package zhb.company.smart_home.data.gate.tmt

import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.domain.gate.GateCommand
import zhb.company.smart_home.domain.gate.TmtProtocol
import zhb.company.smart_home.domain.gate.TmtStatus
import zhb.company.smart_home.domain.node.parseJsonObject

/** A gate straight through the TMT cloud, without the RPi bridge. */
interface TmtDirect {
    /** What the cloud last heard from the controller; null if the cloud could not be reached. */
    suspend fun status(gate: TmtGate): TmtStatus?

    /**
     * Sends [command] exactly once and waits for the controller's ACK. Answers like the bridge:
     * Rejected `gate_offline`, `ped_only_from_closed`, `no_ack` or `nak: ...`; NotConnected when the
     * cloud could not be reached (nothing was sent).
     */
    suspend fun send(gate: TmtGate, command: GateCommand): CommandOutcome
}

/**
 * [TmtDirect] over one short MQTT connection to AWS IoT per call, with the gate's own certificate:
 * nothing stays connected between taps. The client id differs from the bridge's (`das-<uuid>`), so
 * the phone never pushes the bridge off; calls for one gate wait for each other for the same reason.
 */
class HiveMqTmtDirect(
    private val clientIdPrefix: String = "dasapp-",
    private val connectTimeoutS: Long = 8,
    private val shadowTimeoutMs: Long = 3_000,
    /** The controller acknowledges in about 1.5 s; the bridge waits 10 s too. */
    private val ackTimeoutMs: Long = 10_000,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TmtDirect {

    private val locks = ConcurrentHashMap<String, Mutex>()

    override suspend fun status(gate: TmtGate): TmtStatus? = session(gate) { it.shadow() }

    override suspend fun send(gate: TmtGate, command: GateCommand): CommandOutcome = session(gate) { s ->
        val status = s.shadow()
        when {
            status?.connected == false -> CommandOutcome.Rejected("gate_offline")
            // Like the bridge: a pedestrian opening only from a gate known to be closed.
            command == GateCommand.PEDESTRIAN && (status?.position != 0 || status.operating == true) ->
                CommandOutcome.Rejected("ped_only_from_closed")
            else -> s.command(command)
        }
    } ?: CommandOutcome.NotConnected

    private inner class Session(val gate: TmtGate, val client: Mqtt3AsyncClient, val messages: Channel<Pair<String, String>>) {

        suspend fun shadow(): TmtStatus? {
            val accepted = TmtProtocol.shadowAcceptedTopic(gate.uuid)
            client.publishWith().topic(TmtProtocol.shadowGetTopic(gate.uuid)).payload("{}".toByteArray()).qos(MqttQos.AT_MOST_ONCE).send()
            return withTimeoutOrNull(shadowTimeoutMs) {
                var message = messages.receive()
                while (message.first != accepted) message = messages.receive()
                parseJsonObject(message.second)?.let(TmtProtocol::statusFromShadow)
            }
        }

        suspend fun command(command: GateCommand): CommandOutcome {
            while (messages.tryReceive().isSuccess) Unit // only answers to this command count
            val answers = TmtProtocol.answerTopic(gate.uuid)
            client.publishWith()
                .topic(TmtProtocol.commandTopic(gate.uuid))
                .payload(TmtProtocol.commandPayload(command).toByteArray(Charsets.UTF_8))
                .qos(MqttQos.AT_MOST_ONCE) // like the bridge: never delivered twice
                .send()
                .get(connectTimeoutS, TimeUnit.SECONDS)
            val answer = withTimeoutOrNull(ackTimeoutMs) {
                var ok: Boolean? = null
                var text = ""
                while (ok == null) {
                    val (topic, payload) = messages.receive()
                    if (topic == answers) {
                        text = payload
                        ok = TmtProtocol.answerTo(command, payload)
                    }
                }
                if (ok) CommandOutcome.Accepted(rev = null) else CommandOutcome.Rejected("nak: $text")
            }
            return answer ?: CommandOutcome.Rejected("no_ack")
        }
    }

    /** Null when the cloud could not be reached or refused the connection. */
    private suspend fun <T> session(gate: TmtGate, block: suspend (Session) -> T): T? =
        locks.getOrPut(gate.uuid) { Mutex() }.withLock {
            withContext(io) {
                val messages = Channel<Pair<String, String>>(Channel.UNLIMITED)
                val client = try {
                    connect(gate, messages)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Why (no internet, TLS, not authorized); never the key.
                    val cause = e.cause ?: e
                    runCatching { android.util.Log.w("TmtDirect", "${gate.id}: ${cause.javaClass.simpleName}: ${cause.message}") }
                    return@withContext null
                }
                try {
                    block(Session(gate, client, messages))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runCatching { android.util.Log.w("TmtDirect", "${gate.id}: ${e.javaClass.simpleName}: ${e.message}") }
                    null
                } finally {
                    client.disconnect()
                    messages.close()
                }
            }
        }

    private fun connect(gate: TmtGate, messages: Channel<Pair<String, String>>): Mqtt3AsyncClient {
        val client = Mqtt3Client.builder()
            .identifier(clientIdPrefix + gate.uuid)
            .serverHost(gate.endpoint)
            .serverPort(TmtProtocol.MQTT_PORT)
            .sslConfig()
            .keyManagerFactory(TmtCredentials.keyManagerFactory(gate.certificatePem, gate.privateKey))
            .applySslConfig()
            .buildAsync()
        try {
            client.connectWith().cleanSession(true).keepAlive(30).send().get(connectTimeoutS, TimeUnit.SECONDS)
            for (topic in listOf(TmtProtocol.answerTopic(gate.uuid), TmtProtocol.shadowAcceptedTopic(gate.uuid))) {
                client.subscribeWith()
                    .topicFilter(topic)
                    .qos(MqttQos.AT_MOST_ONCE)
                    .callback { messages.trySend(it.topic.toString() to String(it.payloadAsBytes, Charsets.UTF_8)) }
                    .send()
                    .get(connectTimeoutS, TimeUnit.SECONDS)
            }
        } catch (e: Exception) {
            client.disconnect()
            throw e
        }
        return client
    }
}
