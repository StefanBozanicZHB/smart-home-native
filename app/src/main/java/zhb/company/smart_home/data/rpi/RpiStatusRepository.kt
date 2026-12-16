package zhb.company.smart_home.data.rpi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.RtdbError
import zhb.company.smart_home.data.remote.RtdbReader
import zhb.company.smart_home.data.remote.toRtdbError
import zhb.company.smart_home.domain.rpi.RpiSnapshot
import zhb.company.smart_home.domain.rpi.RpiSource
import zhb.company.smart_home.domain.rpi.RpiStatus
import zhb.company.smart_home.domain.rpi.RpiStatusJson

/**
 * Health of the Raspberry Pi: the retained `rpi/status` document from `das-notifier` (every 60 s)
 * and, for when the broker cannot be reached or the document stopped coming, its copy in Firebase
 * (`history/v1/rpi`, every 5 min).
 */
class RpiStatusRepository(
    private val mqtt: SmartHomeRepository,
    private val reader: RtdbReader,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _live = MutableStateFlow<RpiStatus?>(null)
    val live: StateFlow<RpiStatus?> = _live.asStateFlow()

    private val _cloud = MutableStateFlow<RpiStatus?>(null)
    val cloud: StateFlow<RpiStatus?> = _cloud.asStateFlow()

    /** The last failed Firebase read; null after a successful one. */
    private val _cloudError = MutableStateFlow<RtdbError?>(null)
    val cloudError: StateFlow<RtdbError?> = _cloudError.asStateFlow()

    private val mutex = Mutex()
    private var cloudFetchedAt: Long? = null

    init {
        mqtt.addMessageListener { topic, payload, _ -> onMessage(topic, payload) }
    }

    internal fun onMessage(topic: String, payload: String) {
        if (topic != RpiStatusJson.TOPIC) return
        // An empty retained message clears the topic.
        _live.value = if (payload.isBlank()) null else RpiStatusJson.parse(payload) ?: _live.value
    }

    /**
     * Reads the Firebase copy unless the live document is enough or the copy was read less than
     * [maxAgeMs] ago.
     */
    suspend fun refreshCloud(maxAgeMs: Long = CLOUD_CACHE_MS) {
        mutex.withLock { refreshLocked(maxAgeMs) }
    }

    private suspend fun refreshLocked(maxAgeMs: Long) {
        val now = clock()
        val connected = mqtt.connectionState.value is MqttConnectionState.Connected
        val live = _live.value?.let { RpiSnapshot(it, RpiSource.LIVE) }
        if (connected && live?.isFresh(now) == true) return
        cloudFetchedAt?.let { if (now - it < maxAgeMs) return }
        runCatching { (reader.get(RpiStatusJson.RTDB_PATH) as? JsonObject)?.let(RpiStatusJson::parse) }
            .onSuccess {
                _cloud.value = it
                _cloudError.value = null
                cloudFetchedAt = now
            }
            .onFailure { _cloudError.value = it.toRtdbError() }
    }

    companion object {
        /** The RPi writes the copy every 5 min; reading it more often than this gains nothing. */
        const val CLOUD_CACHE_MS = 60_000L
    }
}
