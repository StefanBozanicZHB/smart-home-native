package zhb.company.smart_home.data.wall

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.door.Node3Topics
import zhb.company.smart_home.data.heating.Node5Topics
import zhb.company.smart_home.data.mqtt.NodeStatus
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.domain.door.AccessMethod
import zhb.company.smart_home.domain.door.Node3Json
import zhb.company.smart_home.domain.gate.GateJson
import zhb.company.smart_home.domain.gate.GatePhase
import zhb.company.smart_home.domain.heating.Node5Json
import zhb.company.smart_home.ui.system.NodeLabels

/** One short message that pops up on the wall. */
sealed interface WallAlert {
    val id: Long
    val atMs: Long

    /** Someone came in: by card ([name] when the card is known), the button inside, or the app. */
    data class DoorOpened(override val id: Long, override val atMs: Long, val method: AccessMethod?, val name: String?) : WallAlert

    /** A yard gate starts to open (also for walking through), from any remote, app or voice. */
    data class GateOpening(override val id: Long, override val atMs: Long, val name: String) : WallAlert

    /** A card or phone the door does not know was held to the reader. */
    data class DoorDenied(override val id: Long, override val atMs: Long, val method: AccessMethod?) : WallAlert

    /** The heat pump was switched off by the node's safe mode ([reason] is the firmware code). */
    data class HeatingSafeMode(override val id: Long, override val atMs: Long, val reason: String?) : WallAlert

    data class NodeOffline(override val id: Long, override val atMs: Long, val label: String) : WallAlert

    data class NodeBack(override val id: Long, override val atMs: Long, val label: String) : WallAlert

    /** Rain (or snow) starts in [inMs]; [skipWatering] when the sprinklers run now or within a few hours. */
    data class RainSoon(override val id: Long, override val atMs: Long, val inMs: Long, val snow: Boolean, val skipWatering: Boolean) : WallAlert

    /** Frost tonight down to [minTemperature] at [lowAtMs] ([hard]: a strong one). */
    data class Frost(override val id: Long, override val atMs: Long, val minTemperature: Double, val lowAtMs: Long, val hard: Boolean) : WallAlert
}

/**
 * Events worth a glance on the wall, as they happen (never from retained messages, so a reconnect
 * does not replay old ones): the front door (`node3/access`), the heating's safe mode
 * (`node5/safe_mode`, not the 5 min `startup` after a node restart), the yard gates starting to open
 * (`kapija/<id>/state`) and nodes going offline or coming
 * back. [alerts] holds the ones still on screen, oldest first; each stays [showMs] (warnings longer).
 */
class WallAlerts(
    mqtt: SmartHomeRepository,
    scope: CoroutineScope?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _alerts = MutableStateFlow<List<WallAlert>>(emptyList())
    val alerts: StateFlow<List<WallAlert>> = _alerts.asStateFlow()

    private val ids = AtomicLong()

    /** Safe mode was active in the last live message (only a change to active pops up). */
    @Volatile
    private var safeActive = false

    /** Last known status per active node; only ONLINE ↔ OFFLINE changes count (not UNKNOWN). */
    private var nodes: Map<String, NodeStatus> = emptyMap()

    /** Last known phase per gate ([GatePhase.UNKNOWN] is skipped), from retained messages too. */
    private val gates = mutableMapOf<String, GatePhase>()

    init {
        mqtt.addMessageListener(::onMessage)
        scope?.launch {
            mqtt.state.map { s -> NodeLabels.ACTIVE.associateWith { s.nodeStatus(it) } }
                .distinctUntilChanged()
                .collect(::onNodes)
        }
    }

    /** Shows an alert made elsewhere (the weather); [make] gets the new id and the time. */
    fun show(make: (id: Long, atMs: Long) -> WallAlert) = add(make(next(), clock()))

    fun dismiss(id: Long) = _alerts.update { list -> list.filterNot { it.id == id } }

    /** Drops alerts older than their display time; called by the wall once a second. */
    fun expire(nowMs: Long = clock()) = _alerts.update { list -> list.filter { nowMs - it.atMs < showMs(it) } }

    internal fun onMessage(topic: String, payload: String, retained: Boolean) {
        if (topic.startsWith(GateJson.BASE)) return onGate(topic, payload, retained)
        if (retained) {
            // Remember the state without showing it, so the next live change is compared with it.
            if (topic == SAFE_MODE_TOPIC) Node5Json.parseSafeMode(payload)?.let { safeActive = it.active }
            return
        }
        when (topic) {
            ACCESS_TOPIC -> Node3Json.parseAccess(payload)?.let { e ->
                add(if (e.granted) WallAlert.DoorOpened(next(), clock(), e.method, e.name) else WallAlert.DoorDenied(next(), clock(), e.method))
            }
            SAFE_MODE_TOPIC -> Node5Json.parseSafeMode(payload)?.let { m ->
                val was = safeActive
                safeActive = m.active
                if (m.active && !was && m.reason != STARTUP) add(WallAlert.HeatingSafeMode(next(), clock(), m.reason))
            }
        }
    }

    /**
     * Once per opening: when the motor starts, or when a closed gate is suddenly open (the start was
     * missed). Stopping, closing and the repeats every 30 s stay silent.
     */
    private fun onGate(topic: String, payload: String, retained: Boolean) {
        val id = topic.removePrefix(GateJson.BASE).removeSuffix(GATE_STATE)
        if (!topic.endsWith(GATE_STATE) || id.contains('/')) return
        val gate = GateJson.parseState(id, payload) ?: return
        if (gate.phase == GatePhase.UNKNOWN) return
        val was = gates.put(id, gate.phase)
        if (retained) return
        val starts = gate.phase == GatePhase.OPENING && was != GatePhase.OPENING
        val missed = was == GatePhase.CLOSED && (gate.phase == GatePhase.OPEN || gate.phase == GatePhase.PEDESTRIAN)
        if (starts || missed) add(WallAlert.GateOpening(next(), clock(), gate.name))
    }

    internal fun onNodes(now: Map<String, NodeStatus>) {
        val before = nodes
        nodes = now
        now.forEach { (id, status) ->
            when {
                status == NodeStatus.OFFLINE && before[id] == NodeStatus.ONLINE -> add(WallAlert.NodeOffline(next(), clock(), NodeLabels.of(id)))
                status == NodeStatus.ONLINE && before[id] == NodeStatus.OFFLINE -> add(WallAlert.NodeBack(next(), clock(), NodeLabels.of(id)))
            }
        }
    }

    private fun add(alert: WallAlert) = _alerts.update { (it + alert).takeLast(MAX) }

    private fun next() = ids.incrementAndGet()

    companion object {
        const val MAX = 3
        private const val GATE_STATE = "/state"
        private const val STARTUP = "startup"
        private const val ACCESS_TOPIC = Node3Topics.BASE + Node3Topics.ACCESS
        private const val SAFE_MODE_TOPIC = "bozaSub/kuca/${Node5Topics.REAL}/${Node5Topics.SAFE_MODE}"

        /** Information 8 s; warnings (unknown card, safe mode, node offline) 30 s or until tapped. */
        fun showMs(alert: WallAlert): Long = when (alert) {
            is WallAlert.DoorOpened, is WallAlert.GateOpening, is WallAlert.NodeBack -> 8_000L
            else -> 30_000L
        }
    }
}
