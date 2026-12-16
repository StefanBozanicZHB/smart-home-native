package zhb.company.smart_home.domain.rpi

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import zhb.company.smart_home.domain.node.bool
import zhb.company.smart_home.domain.node.double
import zhb.company.smart_home.domain.node.int
import zhb.company.smart_home.domain.node.long
import zhb.company.smart_home.domain.node.obj
import zhb.company.smart_home.domain.node.parseJsonObject
import zhb.company.smart_home.domain.node.string

/** One always-on systemd service on the RPi (broker, bridges, logger, notifier). */
data class RpiService(
    val unit: String,
    val label: String?,
    val kind: String?,
    /** systemd ActiveState: active, activating, reloading, inactive, failed, deactivating. */
    val state: String?,
    val sub: String?,
    val result: String?,
    val sinceMs: Long?,
) {
    val name: String get() = label ?: unit
}

/** A periodic job (systemd service started by a timer): history export, DB check, backups. */
data class RpiJob(
    val unit: String,
    val label: String?,
    val state: String?,
    /** Result of the last run: success, exit-code, timeout, ... */
    val result: String?,
    /** ActiveState of the job's timer; anything but "active" means the job will not run again. */
    val timer: String?,
    val lastMs: Long?,
    val nextMs: Long?,
) {
    val name: String get() = label ?: unit
}

data class RpiMemory(val totalMb: Long?, val availMb: Long?)

data class RpiDisk(val totalMb: Long?, val freeMb: Long?, val pct: Int?)

/**
 * Supply voltage: [now] under-voltage right now, [events24h] under-voltage events in the last
 * 24 h, [lastMs] the last one, [throttled] whether the firmware throttled the CPU since boot.
 */
data class RpiPower(val now: Boolean?, val events24h: Int?, val lastMs: Long?, val throttled: Boolean?)

/** The MQTT logger's SQLite database: last row written and its size. */
data class RpiLogger(val lastWriteMs: Long?, val dbMb: Double?)

/** The nightly database integrity check: [first] is the first problem it found. */
data class RpiDbCheck(val atMs: Long?, val ok: Boolean?, val problems: Int?, val first: String?)

/** An alert the notifier currently holds open (it has already sent the push for it). */
data class RpiAlert(val key: String, val sinceMs: Long?)

/**
 * `bozaSub/kuca/rpi/status` from `das-notifier` on the RPi (DAS repo, `05_eksperimenti/notifier`,
 * `rpi_status.py`): retained, every 60 s; the same document goes to Firebase RTDB
 * `history/v1/rpi` every 5 min. Every field may be missing; lists may be empty.
 */
data class RpiStatus(
    /** When the notifier built the document (RPi clock). */
    val atMs: Long?,
    val notifierVersion: String? = null,
    val host: String? = null,
    val bootMs: Long? = null,
    val uptimeSeconds: Long? = null,
    /** Load average over 1, 5 and 15 min. */
    val load: List<Double> = emptyList(),
    val cpuTempC: Double? = null,
    val memory: RpiMemory? = null,
    val disk: RpiDisk? = null,
    /** ext4 errors counted on the SD card since boot. */
    val storageErrors: Int? = null,
    val clockSynced: Boolean? = null,
    val power: RpiPower? = null,
    val services: List<RpiService> = emptyList(),
    val jobs: List<RpiJob> = emptyList(),
    val logger: RpiLogger? = null,
    val dbCheck: RpiDbCheck? = null,
    val alerts: List<RpiAlert> = emptyList(),
)

object RpiStatusJson {
    const val TOPIC = "bozaSub/kuca/rpi/status"

    /** The Firebase copy, next to the history documents. */
    const val RTDB_PATH = "history/v1/rpi"

    /** Null when the payload is not a JSON object. */
    fun parse(payload: String): RpiStatus? = parseJsonObject(payload)?.let(::parse)

    fun parse(o: JsonObject): RpiStatus = RpiStatus(
        atMs = o.long("at_ms"),
        notifierVersion = o.string("notifier"),
        host = o.string("host"),
        bootMs = o.long("boot_ms"),
        uptimeSeconds = o.long("uptime_s"),
        load = items(o["load"]).mapNotNull { (it as? JsonPrimitive)?.let(::number) },
        cpuTempC = o.double("cpu_temp_c"),
        memory = o.obj("mem")?.let { RpiMemory(it.long("total_mb"), it.long("avail_mb")) },
        disk = o.obj("disk")?.let { RpiDisk(it.long("total_mb"), it.long("free_mb"), it.int("pct")) },
        storageErrors = o.int("storage_errors"),
        clockSynced = o.bool("clock_synced"),
        power = o.obj("power")?.let { RpiPower(it.bool("now"), it.int("events_24h"), it.long("last_ms"), it.bool("throttled")) },
        services = objects(o["services"]).mapNotNull { s ->
            RpiService(
                unit = s.string("unit") ?: return@mapNotNull null,
                label = s.string("label"),
                kind = s.string("kind"),
                state = s.string("state"),
                sub = s.string("sub"),
                result = s.string("result"),
                sinceMs = s.long("since_ms"),
            )
        },
        jobs = objects(o["jobs"]).mapNotNull { j ->
            RpiJob(
                unit = j.string("unit") ?: return@mapNotNull null,
                label = j.string("label"),
                state = j.string("state"),
                result = j.string("result"),
                timer = j.string("timer"),
                lastMs = j.long("last_ms"),
                nextMs = j.long("next_ms"),
            )
        },
        logger = o.obj("logger")?.let { RpiLogger(it.long("last_write_ms"), it.double("db_mb")) },
        dbCheck = o.obj("db_check")?.let { RpiDbCheck(it.long("at_ms"), it.bool("ok"), it.int("problems"), it.string("first")) },
        alerts = objects(o["alerts"]).mapNotNull { a -> RpiAlert(a.string("key") ?: return@mapNotNull null, a.long("since_ms")) },
    )

    /**
     * Elements of a list. Firebase stores an array as an object with keys "0", "1", ... and
     * returns it that way when an element is missing, so both forms are accepted.
     */
    private fun items(e: JsonElement?): List<JsonElement> = when (e) {
        is JsonArray -> e
        is JsonObject -> e.entries.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }.map { it.value }
        else -> emptyList()
    }

    private fun objects(e: JsonElement?): List<JsonObject> = items(e).filterIsInstance<JsonObject>()

    private fun number(p: JsonPrimitive): Double? =
        if (p.isString) null else p.content.toDoubleOrNull()
}
