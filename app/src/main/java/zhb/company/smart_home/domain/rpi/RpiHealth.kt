package zhb.company.smart_home.domain.rpi

/** Overall state of the RPi, worst problem wins. */
enum class RpiLevel { OK, WARNING, DANGER }

/** Every limit the RPi status is judged by, in one place. */
object RpiThresholds {
    /** The notifier publishes every 60 s: three missed documents mean it or the RPi is down. */
    const val MQTT_STALE_MS = 3 * 60_000L

    /** The Firebase copy is written every 5 min. */
    const val CLOUD_STALE_MS = 10 * 60_000L

    /** The logger writes every few seconds; this long without a row means it does not record. */
    const val LOGGER_SILENT_MS = 10 * 60_000L

    /** The database check runs every 6 h (mqtt-logger-verify.timer); 14 h means two missed runs. */
    const val DB_CHECK_OLD_MS = 14 * 60 * 60_000L

    const val DISK_PCT_WARN = 90
    const val CPU_TEMP_WARN_C = 75.0

    /** Notifier alerts that mean data is lost or the house does not work as it should. */
    fun alertLevel(key: String): RpiLevel = when {
        key in DANGER_ALERTS -> RpiLevel.DANGER
        key.startsWith("unit_failed:") || key.startsWith("safe_mode:") -> RpiLevel.DANGER
        else -> RpiLevel.WARNING
    }

    private val DANGER_ALERTS = setOf("storage_errors", "db_check", "logger_service", "logger_mount", "logger_stale", "broker_offline")
}

/** Something wrong on the RPi; the UI turns each into a Serbian sentence. */
sealed interface RpiProblem {
    val level: RpiLevel

    /** The document is older than its source's limit ([ageMs] null: no time in it). */
    data class Stale(val ageMs: Long?) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data class ServiceFailed(val service: RpiService) : RpiProblem { override val level get() = RpiLevel.DANGER }

    /** An always-on service that is stopped. */
    data class ServiceStopped(val service: RpiService) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data class JobFailed(val job: RpiJob) : RpiProblem { override val level get() = RpiLevel.DANGER }

    /** The job's timer is not active, so it will not run again. */
    data class JobTimerOff(val job: RpiJob) : RpiProblem { override val level get() = RpiLevel.WARNING }

    /** ext4 errors on the SD card: the card corrupts data. */
    data class StorageErrors(val count: Int) : RpiProblem { override val level get() = RpiLevel.DANGER }

    data class DbCheckFailed(val problems: Int?, val first: String?) : RpiProblem { override val level get() = RpiLevel.DANGER }

    /** The last database check is older than [RpiThresholds.DB_CHECK_OLD_MS] ([ageMs] null: never ran). */
    data class DbCheckOld(val ageMs: Long?) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data class LoggerSilent(val ageMs: Long) : RpiProblem { override val level get() = RpiLevel.DANGER }

    data class Undervoltage(val now: Boolean, val events24h: Int, val lastMs: Long?) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data class DiskFull(val pct: Int) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data class CpuHot(val tempC: Double) : RpiProblem { override val level get() = RpiLevel.WARNING }

    data object ClockUnsynced : RpiProblem { override val level get() = RpiLevel.WARNING }

    /** A notifier alert not already covered by one of the problems above. */
    data class Alert(val alert: RpiAlert) : RpiProblem { override val level get() = RpiThresholds.alertLevel(alert.key) }
}

data class RpiAssessment(val problems: List<RpiProblem>) {
    val level: RpiLevel get() = problems.maxOfOrNull { it.level } ?: RpiLevel.OK
    val dangers: Int get() = problems.count { it.level == RpiLevel.DANGER }
    val warnings: Int get() = problems.count { it.level == RpiLevel.WARNING }
}

enum class ServiceHealth { OK, TRANSITION, STOPPED, FAILED, UNKNOWN }

enum class JobHealth { OK, RUNNING, TIMER_OFF, FAILED, UNKNOWN }

fun RpiService.health(): ServiceHealth = when (state) {
    "active" -> ServiceHealth.OK
    "activating", "reloading", "deactivating" -> ServiceHealth.TRANSITION
    "failed" -> ServiceHealth.FAILED
    "inactive" -> ServiceHealth.STOPPED
    else -> ServiceHealth.UNKNOWN
}

fun RpiJob.health(): JobHealth = when {
    state == "failed" || (result != null && result != "success") -> JobHealth.FAILED
    state == "activating" -> JobHealth.RUNNING
    timer != null && timer != "active" -> JobHealth.TIMER_OFF
    result == "success" -> JobHealth.OK
    else -> JobHealth.UNKNOWN
}

object RpiHealth {

    /**
     * Problems in [status] at [nowMs], worst first. [staleMs] is the age limit of the document's
     * source ([RpiThresholds.MQTT_STALE_MS] live, [RpiThresholds.CLOUD_STALE_MS] from Firebase).
     * The logger and the database check are judged against the document's own time, so an old
     * document does not also report them as late.
     */
    fun assess(status: RpiStatus, nowMs: Long, staleMs: Long = RpiThresholds.MQTT_STALE_MS): RpiAssessment {
        val p = mutableListOf<RpiProblem>()
        val at = status.atMs
        if (at == null) p += RpiProblem.Stale(null) else if (nowMs - at > staleMs) p += RpiProblem.Stale(nowMs - at)
        val ref = at ?: nowMs

        status.services.forEach { s ->
            when (s.health()) {
                ServiceHealth.FAILED -> p += RpiProblem.ServiceFailed(s)
                ServiceHealth.STOPPED -> p += RpiProblem.ServiceStopped(s)
                else -> Unit
            }
        }
        status.jobs.forEach { j ->
            when (j.health()) {
                JobHealth.FAILED -> p += RpiProblem.JobFailed(j)
                JobHealth.TIMER_OFF -> p += RpiProblem.JobTimerOff(j)
                else -> Unit
            }
        }
        status.storageErrors?.takeIf { it > 0 }?.let { p += RpiProblem.StorageErrors(it) }
        status.dbCheck?.let { c ->
            when {
                c.ok == false -> p += RpiProblem.DbCheckFailed(c.problems, c.first)
                c.atMs == null -> p += RpiProblem.DbCheckOld(null)
                ref - c.atMs > RpiThresholds.DB_CHECK_OLD_MS -> p += RpiProblem.DbCheckOld(ref - c.atMs)
            }
        }
        status.logger?.lastWriteMs?.let { last ->
            if (ref - last > RpiThresholds.LOGGER_SILENT_MS) p += RpiProblem.LoggerSilent(ref - last)
        }
        status.power?.let { pw ->
            val events = pw.events24h ?: 0
            if (pw.now == true || events > 0) p += RpiProblem.Undervoltage(pw.now == true, events, pw.lastMs)
        }
        status.disk?.pct?.takeIf { it >= RpiThresholds.DISK_PCT_WARN }?.let { p += RpiProblem.DiskFull(it) }
        status.cpuTempC?.takeIf { it >= RpiThresholds.CPU_TEMP_WARN_C }?.let { p += RpiProblem.CpuHot(it) }
        if (status.clockSynced == false) p += RpiProblem.ClockUnsynced

        status.alerts.filterNot { covered(it.key, p) }.forEach { p += RpiProblem.Alert(it) }
        return RpiAssessment(p.sortedByDescending { it.level })
    }

    /** Whether a notifier alert says the same as a problem read from the document itself. */
    private fun covered(key: String, problems: List<RpiProblem>): Boolean {
        val unit = key.removePrefix("unit_failed:").takeIf { it != key }
        return problems.any { pr ->
            when (pr) {
                is RpiProblem.Undervoltage -> key == "undervoltage"
                is RpiProblem.StorageErrors -> key == "storage_errors"
                is RpiProblem.DbCheckFailed, is RpiProblem.DbCheckOld -> key == "db_check"
                is RpiProblem.LoggerSilent -> key == "logger_stale"
                is RpiProblem.DiskFull -> key == "logger_disk"
                is RpiProblem.ClockUnsynced -> key == "clock_unsynced"
                is RpiProblem.ServiceFailed -> unit == pr.service.unit
                is RpiProblem.ServiceStopped -> unit == pr.service.unit
                is RpiProblem.JobFailed -> unit == pr.job.unit
                else -> false
            }
        }
    }
}

/** Where the shown document came from. */
enum class RpiSource { LIVE, CLOUD }

/** The document shown and its source; [staleMs] is the source's age limit. */
data class RpiSnapshot(val status: RpiStatus, val source: RpiSource) {
    val staleMs: Long get() = if (source == RpiSource.LIVE) RpiThresholds.MQTT_STALE_MS else RpiThresholds.CLOUD_STALE_MS

    fun isFresh(nowMs: Long): Boolean = status.atMs?.let { nowMs - it <= staleMs } == true

    fun assess(nowMs: Long): RpiAssessment = RpiHealth.assess(status, nowMs, staleMs)

    companion object {
        /**
         * The live document while the app is connected to the broker and it is fresh; otherwise
         * the newer of the live document and the Firebase copy. Null when there is neither.
         */
        fun choose(live: RpiStatus?, cloud: RpiStatus?, connected: Boolean, nowMs: Long): RpiSnapshot? {
            val l = live?.let { RpiSnapshot(it, RpiSource.LIVE) }
            if (connected && l != null && l.isFresh(nowMs)) return l
            val c = cloud?.let { RpiSnapshot(it, RpiSource.CLOUD) }
            if (l == null || c == null) return c ?: l
            return if ((c.status.atMs ?: Long.MIN_VALUE) > (l.status.atMs ?: Long.MIN_VALUE)) c else l
        }
    }
}
