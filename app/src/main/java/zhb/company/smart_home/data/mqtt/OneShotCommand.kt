package zhb.company.smart_home.data.mqtt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.node.NodeCommandClient
import zhb.company.smart_home.data.remote.MqttConfigSource
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.domain.node.NodeCommandResult

/** The brokers of the last sign-in: the saved ones, or read again from the Firebase config. */
class SavedBrokers(
    private val auth: AuthRepository,
    private val cache: BrokerCache,
    private val configSource: MqttConfigSource,
) {
    suspend fun endpoints(): List<MqttEndpoint>? = cache.load() ?: fetch()

    private suspend fun fetch(): List<MqttEndpoint>? {
        val token = auth.idTokenResult().getOrNull() ?: return null
        val endpoints = configSource.fetchMqttClientConfig(token).getOrNull()?.toEndpoints()?.takeIf { it.isNotEmpty() } ?: return null
        cache.save(endpoints)
        return endpoints
    }
}

/**
 * One command over one short broker connection, for when the app is not connected (widgets,
 * voice): connects to the first broker that answers, subscribed only to [resultTopic], publishes,
 * waits for the answer with the same id and disconnects.
 */
class OneShotCommand(
    private val connector: MqttConnector,
    private val newId: () -> String = NodeCommandClient.defaultIdGenerator(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** NotConnected means it was not sent: no broker answered, or the client refused the message. */
    suspend fun send(
        endpoints: List<MqttEndpoint>,
        setTopic: String,
        resultTopic: String,
        timeoutMs: Long,
        payload: (id: String) -> String,
    ): CommandOutcome = withContext(io) {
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
            // connect() blocks, hence the IO dispatcher.
            val connection = connector.connect(endpoint, resultTopic, listener) ?: continue
            try {
                if (!connection.publish(setTopic, payload(id), false, MqttQualityOfService.AT_LEAST_ONCE)) {
                    return@withContext CommandOutcome.NotConnected
                }
                val result = withTimeoutOrNull(timeoutMs) { answer.await() } ?: return@withContext CommandOutcome.Timeout
                return@withContext if (result.ok) CommandOutcome.Accepted(result.rev, result.saved) else CommandOutcome.Rejected(result.error.orEmpty())
            } finally {
                connection.disconnect()
            }
        }
        CommandOutcome.NotConnected
    }
}
