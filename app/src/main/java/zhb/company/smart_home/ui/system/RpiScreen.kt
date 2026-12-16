package zhb.company.smart_home.ui.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.SettingsApplications
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import zhb.company.smart_home.R
import zhb.company.smart_home.domain.rpi.JobHealth
import zhb.company.smart_home.domain.rpi.RpiAssessment
import zhb.company.smart_home.domain.rpi.RpiHealth
import zhb.company.smart_home.domain.rpi.RpiJob
import zhb.company.smart_home.domain.rpi.RpiLevel
import zhb.company.smart_home.domain.rpi.RpiProblem
import zhb.company.smart_home.domain.rpi.RpiService
import zhb.company.smart_home.domain.rpi.RpiSnapshot
import zhb.company.smart_home.domain.rpi.RpiSource
import zhb.company.smart_home.domain.rpi.RpiStatus
import zhb.company.smart_home.domain.rpi.RpiStatusJson
import zhb.company.smart_home.domain.rpi.RpiThresholds
import zhb.company.smart_home.domain.rpi.ServiceHealth
import zhb.company.smart_home.domain.rpi.health
import zhb.company.smart_home.ui.components.AlertBanner
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.StatusChip
import zhb.company.smart_home.ui.components.Tone
import zhb.company.smart_home.ui.components.animatedItem
import zhb.company.smart_home.ui.format.Durations
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.ui.format.Numbers
import zhb.company.smart_home.ui.format.Readings
import zhb.company.smart_home.ui.theme.AppTheme

/** Everything the RPi reports about itself: problems, services, jobs, storage, power and system. */
@Composable
fun RpiScreen(onBack: () -> Unit, viewModel: RpiStatusViewModel = koinViewModel()) {
    RpiAutoRefresh(viewModel)
    val state by viewModel.state.collectAsStateWithLifecycle()
    RpiContent(state, onBack)
}

@Composable
private fun RpiContent(state: RpiUiState, onBack: () -> Unit = {}) {
    val snapshot = state.snapshot
    val now = state.nowMs
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("rpi-header") {
            ScreenHeader(
                title = stringResource(R.string.rpi_title),
                subtitle = snapshot?.let { sourceText(it, now) },
                horizontalPadding = 0.dp,
                onBack = onBack,
            ) {
                state.assessment?.let { val (text, tone) = summaryChip(it); StatusChip(text, tone) }
            }
        }
        if (snapshot == null || state.assessment == null) {
            animatedItem("rpi-empty") { NoDataCard(state) }
            return@LazyColumn
        }
        val status = snapshot.status
        animatedItem("rpi-problems") { ProblemsCard(state.assessment, now) }
        animatedItem("rpi-services") { ServicesCard(status.services) }
        animatedItem("rpi-jobs") { JobsCard(status.jobs, now) }
        animatedItem("rpi-storage") { StorageCard(status, now) }
        animatedItem("rpi-power") { PowerCard(status, now) }
        animatedItem("rpi-system") { SystemInfoCard(status, now) }
        status.atMs?.let { at ->
            animatedItem("rpi-footer") {
                Text(
                    stringResource(R.string.rpi_updated, Readings.updatedAt(at), sourceText(snapshot, now)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---- system screen card --------------------------------------------------------------------------

/** Summary on the system screen: overall chip and a few key lines; opens [RpiScreen]. */
@Composable
fun RpiStatusCard(state: RpiUiState, onClick: () -> Unit) {
    val snapshot = state.snapshot
    val assessment = state.assessment
    DashboardCard(onClick = onClick) {
        CardHeader(Icons.Outlined.DeveloperBoard, stringResource(R.string.rpi_title)) {
            if (assessment != null) {
                val (text, tone) = summaryChip(assessment)
                StatusChip(text, tone)
            } else {
                StatusChip(stringResource(R.string.rpi_no_data), Tone.NEUTRAL)
            }
        }
        if (snapshot == null || assessment == null) {
            CardLine(stringResource(if (state.cloudError != null) R.string.rpi_no_data_error else R.string.rpi_no_data_detail))
            return@DashboardCard
        }
        val now = state.nowMs
        val status = snapshot.status
        // Up to three problems, worst first, so the count in the chip matches what is listed;
        // the remaining lines are the usual vital signs.
        assessment.problems.take(CARD_PROBLEMS).forEach { CardLine(problemText(it, now).first, levelColor(it.level)) }
        if (assessment.problems.size > CARD_PROBLEMS) {
            CardLine(stringResource(R.string.rpi_card_more, assessment.problems.size - CARD_PROBLEMS))
        }
        status.uptimeSeconds?.let { CardLine(stringResource(R.string.rpi_card_uptime, Durations.compact(it))) }
        if (status.services.isNotEmpty()) {
            val running = status.services.count { it.health() == ServiceHealth.OK }
            CardLine(stringResource(R.string.rpi_card_services, running, status.services.size))
        }
        status.disk?.let { d -> if (d.pct != null && d.freeMb != null) CardLine(stringResource(R.string.rpi_card_disk, d.pct, megabytes(d.freeMb.toDouble()))) }
        status.power?.let { if (it.now != true && (it.events24h ?: 0) == 0) CardLine(stringResource(R.string.rpi_card_power_ok)) }
        status.dbCheck?.let { c ->
            val at = c.atMs ?: return@let
            if (c.ok == true) CardLine(stringResource(R.string.rpi_card_db_ok, Readings.updatedAt(at)))
            else if (c.ok == false) CardLine(stringResource(R.string.rpi_card_db_failed, Readings.updatedAt(at)), AppTheme.status.danger)
        }
        Text(sourceText(snapshot, now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CardLine(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color)
}

// ---- cards ---------------------------------------------------------------------------------------

@Composable
private fun NoDataCard(state: RpiUiState) {
    DashboardCard {
        Text(stringResource(R.string.rpi_no_data), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(if (state.cloudError != null) R.string.rpi_no_data_error else R.string.rpi_no_data_detail),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProblemsCard(assessment: RpiAssessment, now: Long) {
    DashboardCard {
        CardHeader(Icons.Outlined.ReportProblem, stringResource(R.string.rpi_section_problems))
        if (assessment.problems.isEmpty()) {
            AlertBanner(Icons.Outlined.CheckCircle, stringResource(R.string.rpi_no_problems), Tone.ACTIVE)
        }
        assessment.problems.forEach { p ->
            val (text, detail) = problemText(p, now)
            AlertBanner(
                if (p.level == RpiLevel.DANGER) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                text,
                p.level.tone(),
                detail = detail,
            )
        }
    }
}

@Composable
private fun ServicesCard(services: List<RpiService>) {
    DashboardCard {
        CardHeader(Icons.Outlined.SettingsApplications, stringResource(R.string.rpi_section_services))
        if (services.isEmpty()) EmptyLine()
        services.forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider()
            val (chip, tone) = when (s.health()) {
                ServiceHealth.OK -> stringResource(R.string.rpi_service_active) to Tone.ACTIVE
                ServiceHealth.TRANSITION -> stringResource(R.string.rpi_service_transition) to Tone.NEUTRAL
                ServiceHealth.STOPPED -> stringResource(R.string.rpi_service_stopped) to Tone.WARNING
                ServiceHealth.FAILED -> stringResource(R.string.rpi_service_failed) to Tone.DANGER
                ServiceHealth.UNKNOWN -> (s.state ?: NO_VALUE) to Tone.NEUTRAL
            }
            val detail = listOfNotNull(
                s.unit.takeIf { s.label != null },
                s.sinceMs?.let { stringResource(R.string.rpi_since, Readings.updatedAt(it)) },
                s.result?.takeIf { it != "success" },
            ).joinToString(" · ")
            ItemRow(s.name, detail, chip, tone)
        }
    }
}

@Composable
private fun JobsCard(jobs: List<RpiJob>, now: Long) {
    DashboardCard {
        CardHeader(Icons.Outlined.Schedule, stringResource(R.string.rpi_section_jobs))
        if (jobs.isEmpty()) EmptyLine()
        jobs.forEachIndexed { i, j ->
            if (i > 0) HorizontalDivider()
            val (chip, tone) = when (j.health()) {
                JobHealth.OK -> stringResource(R.string.rpi_job_ok) to Tone.ACTIVE
                JobHealth.RUNNING -> stringResource(R.string.rpi_job_running) to Tone.NEUTRAL
                JobHealth.TIMER_OFF -> stringResource(R.string.rpi_job_timer_off) to Tone.WARNING
                JobHealth.FAILED -> stringResource(R.string.rpi_job_failed) to Tone.DANGER
                JobHealth.UNKNOWN -> (j.result ?: j.state ?: NO_VALUE) to Tone.NEUTRAL
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ItemRow(j.name, j.unit.takeIf { j.label != null }.orEmpty(), chip, tone)
                j.lastMs?.let { InfoRow(stringResource(R.string.rpi_job_last), timeAgo(it, now)) }
                j.nextMs?.let { InfoRow(stringResource(R.string.rpi_job_next), timeIn(it, now)) }
                j.result?.takeIf { it != "success" }?.let {
                    Text(stringResource(R.string.rpi_job_result, it), style = MaterialTheme.typography.labelMedium, color = AppTheme.status.danger)
                }
            }
        }
    }
}

@Composable
private fun StorageCard(status: RpiStatus, now: Long) {
    val disk = status.disk
    val check = status.dbCheck
    val logger = status.logger
    if (disk == null && status.storageErrors == null && check == null && logger == null) return
    DashboardCard {
        CardHeader(Icons.Outlined.SdStorage, stringResource(R.string.rpi_section_storage))
        disk?.let { d ->
            val value = if (d.pct != null && d.freeMb != null && d.totalMb != null) {
                stringResource(R.string.rpi_disk_value, d.pct, megabytes(d.freeMb.toDouble()), megabytes(d.totalMb.toDouble()))
            } else {
                d.pct?.let { "$it %" } ?: NO_VALUE
            }
            InfoRow(stringResource(R.string.rpi_disk), value, valueColor = warnIf((d.pct ?: 0) >= RpiThresholds.DISK_PCT_WARN))
        }
        status.storageErrors?.let {
            InfoRow(stringResource(R.string.rpi_storage_errors), it.toString(), valueColor = if (it > 0) AppTheme.status.danger else Color.Unspecified)
        }
        check?.let { c ->
            val value = when (c.ok) {
                true -> stringResource(R.string.rpi_db_check_ok)
                false -> c.problems?.let { stringResource(R.string.rpi_db_check_failed, it) } ?: stringResource(R.string.rpi_db_check_failed_unknown)
                null -> NO_VALUE
            }
            InfoRow(stringResource(R.string.rpi_db_check), value, valueColor = if (c.ok == false) AppTheme.status.danger else Color.Unspecified)
            c.atMs?.let {
                val old = (status.atMs ?: now) - it > RpiThresholds.DB_CHECK_OLD_MS
                InfoRow(stringResource(R.string.rpi_db_check_at), timeAgo(it, now), valueColor = warnIf(old))
            }
            c.first?.let { InfoRow(stringResource(R.string.rpi_db_check_first), it) }
        }
        logger?.lastWriteMs?.let {
            val silent = (status.atMs ?: now) - it > RpiThresholds.LOGGER_SILENT_MS
            InfoRow(stringResource(R.string.rpi_logger_last), timeAgo(it, now), valueColor = if (silent) AppTheme.status.danger else Color.Unspecified)
        }
        logger?.dbMb?.let { InfoRow(stringResource(R.string.rpi_logger_db), megabytes(it)) }
    }
}

@Composable
private fun PowerCard(status: RpiStatus, now: Long) {
    val power = status.power ?: return
    DashboardCard {
        CardHeader(Icons.Outlined.Bolt, stringResource(R.string.rpi_section_power))
        power.now?.let {
            InfoRow(
                stringResource(R.string.rpi_power_now),
                stringResource(if (it) R.string.rpi_power_now_low else R.string.rpi_power_now_ok),
                valueColor = warnIf(it),
            )
        }
        power.events24h?.let { InfoRow(stringResource(R.string.rpi_power_events), it.toString(), valueColor = warnIf(it > 0)) }
        power.lastMs?.let { InfoRow(stringResource(R.string.rpi_power_last), timeAgo(it, now)) }
        power.throttled?.let { InfoRow(stringResource(R.string.rpi_power_throttled), yesNo(it)) }
    }
}

@Composable
private fun SystemInfoCard(status: RpiStatus, now: Long) {
    DashboardCard {
        CardHeader(Icons.Outlined.Info, stringResource(R.string.rpi_section_system))
        status.uptimeSeconds?.let { up ->
            val boot = status.bootMs?.let { Readings.updatedAt(it) }
            InfoRow(stringResource(R.string.rpi_uptime), if (boot != null) stringResource(R.string.rpi_uptime_value, Durations.compact(up), boot) else Durations.compact(up))
        }
        status.cpuTempC?.let {
            InfoRow(stringResource(R.string.rpi_cpu_temp), Readings.temperature(it) + " °C", valueColor = warnIf(it >= RpiThresholds.CPU_TEMP_WARN_C))
        }
        if (status.load.isNotEmpty()) InfoRow(stringResource(R.string.rpi_load), status.load.joinToString("  ") { Numbers.decimal(it, 2) })
        status.memory?.let { m ->
            if (m.availMb != null && m.totalMb != null) {
                InfoRow(stringResource(R.string.rpi_memory), stringResource(R.string.rpi_memory_value, megabytes(m.availMb.toDouble()), megabytes(m.totalMb.toDouble())))
            }
        }
        status.clockSynced?.let {
            InfoRow(stringResource(R.string.rpi_clock), stringResource(if (it) R.string.rpi_clock_synced else R.string.rpi_clock_unsynced), valueColor = warnIf(!it))
        }
        status.notifierVersion?.let { InfoRow(stringResource(R.string.rpi_notifier), it) }
        status.host?.let { InfoRow(stringResource(R.string.rpi_host), it, copyable = true) }
    }
}

/** Name and detail on the left, state chip on the right. */
@Composable
private fun ItemRow(title: String, detail: String, chip: String, tone: Tone) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StatusChip(chip, tone)
    }
}

@Composable
private fun EmptyLine() {
    Text(stringResource(R.string.rpi_empty_list), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---- texts ---------------------------------------------------------------------------------------

fun RpiLevel.tone(): Tone = when (this) {
    RpiLevel.OK -> Tone.ACTIVE
    RpiLevel.WARNING -> Tone.WARNING
    RpiLevel.DANGER -> Tone.DANGER
}

@Composable
private fun levelColor(level: RpiLevel): Color = when (level) {
    RpiLevel.OK -> MaterialTheme.colorScheme.onSurfaceVariant
    RpiLevel.WARNING -> AppTheme.status.warning
    RpiLevel.DANGER -> AppTheme.status.danger
}

@Composable
private fun warnIf(condition: Boolean): Color = if (condition) AppTheme.status.warning else Color.Unspecified

/** "Sve u redu", "2 upozorenja" or "1 problem" (problems take precedence). */
@Composable
fun summaryChip(assessment: RpiAssessment): Pair<String, Tone> = when {
    assessment.dangers > 0 -> pluralStringResource(R.plurals.rpi_problems, assessment.dangers, assessment.dangers) to Tone.DANGER
    assessment.warnings > 0 -> pluralStringResource(R.plurals.rpi_warnings, assessment.warnings, assessment.warnings) to Tone.WARNING
    else -> stringResource(R.string.rpi_all_ok) to Tone.ACTIVE
}

/** "uživo" or "iz oblaka, pre 4 min". */
@Composable
private fun sourceText(snapshot: RpiSnapshot, now: Long): String {
    val age = snapshot.status.atMs?.let { Durations.compact((now - it) / 1000) } ?: NO_VALUE
    return when {
        snapshot.source == RpiSource.CLOUD -> stringResource(R.string.rpi_source_cloud, age)
        snapshot.isFresh(now) -> stringResource(R.string.rpi_source_live, age)
        else -> stringResource(R.string.rpi_source_live_old, age)
    }
}

private const val CARD_PROBLEMS = 3

/** A problem as a sentence and an optional detail line. */
@Composable
private fun problemText(p: RpiProblem, now: Long): Pair<String, String?> = when (p) {
    is RpiProblem.Stale -> (p.ageMs?.let { stringResource(R.string.rpi_problem_stale, Durations.compact(it / 1000)) }
        ?: stringResource(R.string.rpi_problem_stale_unknown)) to stringResource(R.string.rpi_problem_stale_detail)
    is RpiProblem.ServiceFailed -> stringResource(R.string.rpi_problem_service_failed, p.service.name) to p.service.sinceMs?.let { stringResource(R.string.rpi_since, Readings.updatedAt(it)) }
    is RpiProblem.ServiceStopped -> stringResource(R.string.rpi_problem_service_stopped, p.service.name) to p.service.sinceMs?.let { stringResource(R.string.rpi_since, Readings.updatedAt(it)) }
    is RpiProblem.JobFailed -> stringResource(R.string.rpi_problem_job_failed, p.job.name) to (p.job.result ?: p.job.state)?.let { stringResource(R.string.rpi_job_result, it) }
    is RpiProblem.JobTimerOff -> stringResource(R.string.rpi_problem_job_timer_off, p.job.name) to null
    is RpiProblem.StorageErrors -> stringResource(R.string.rpi_problem_storage, p.count) to stringResource(R.string.rpi_problem_storage_detail)
    is RpiProblem.DbCheckFailed -> stringResource(R.string.rpi_problem_db_failed) to p.first
    is RpiProblem.DbCheckOld -> (p.ageMs?.let { stringResource(R.string.rpi_problem_db_old, stringResource(R.string.rpi_ago, Durations.compact(it / 1000))) }
        ?: stringResource(R.string.rpi_problem_db_never)) to null
    is RpiProblem.LoggerSilent -> stringResource(R.string.rpi_problem_logger, Durations.compact(p.ageMs / 1000)) to null
    is RpiProblem.Undervoltage -> stringResource(if (p.now) R.string.rpi_problem_undervoltage_now else R.string.rpi_problem_undervoltage, p.events24h) to
        p.lastMs?.let { stringResource(R.string.rpi_problem_undervoltage_last, timeAgo(it, now)) }
    is RpiProblem.DiskFull -> stringResource(R.string.rpi_problem_disk, p.pct) to null
    is RpiProblem.CpuHot -> stringResource(R.string.rpi_problem_cpu, Readings.temperature(p.tempC)) to null
    RpiProblem.ClockUnsynced -> stringResource(R.string.rpi_problem_clock) to null
    is RpiProblem.Alert -> alertLabel(p.alert.key) to p.alert.sinceMs?.let { stringResource(R.string.rpi_problem_alert_since, timeAgo(it, now)) }
}

/** A notifier alert key in words; an unknown key as it is. */
@Composable
fun alertLabel(key: String): String {
    val (name, arg) = key.split(':', limit = 2).let { it[0] to it.getOrNull(1) }
    return when (name) {
        "undervoltage" -> stringResource(R.string.rpi_alert_undervoltage)
        "storage_errors" -> stringResource(R.string.rpi_alert_storage_errors)
        "db_check" -> stringResource(R.string.rpi_alert_db_check)
        "unit_failed" -> stringResource(R.string.rpi_alert_unit_failed, arg ?: NO_VALUE)
        "logger_service" -> stringResource(R.string.rpi_alert_logger_service)
        "logger_mount" -> stringResource(R.string.rpi_alert_logger_mount)
        "logger_stale" -> stringResource(R.string.rpi_alert_logger_stale)
        "logger_disk" -> stringResource(R.string.rpi_alert_logger_disk)
        "clock_unsynced" -> stringResource(R.string.rpi_alert_clock_unsynced)
        "broker_offline" -> stringResource(R.string.rpi_alert_broker_offline)
        "solar_bridge" -> stringResource(R.string.rpi_alert_solar_bridge)
        "solar_inverter" -> stringResource(R.string.rpi_alert_solar_inverter)
        "solar_fault" -> stringResource(R.string.rpi_alert_solar_fault)
        "safe_mode" -> stringResource(R.string.rpi_alert_safe_mode, arg?.let(NodeLabels::of) ?: NO_VALUE)
        "offline" -> stringResource(R.string.rpi_alert_offline, arg?.let(NodeLabels::of) ?: NO_VALUE)
        else -> key
    }
}

@Composable
private fun timeAgo(ms: Long, now: Long): String =
    stringResource(R.string.rpi_time_ago, Readings.updatedAt(ms), Durations.compact((now - ms) / 1000))

@Composable
private fun timeIn(ms: Long, now: Long): String =
    if (ms <= now) Readings.updatedAt(ms) else stringResource(R.string.rpi_time_in, Readings.updatedAt(ms), Durations.compact((ms - now) / 1000))

@Composable
private fun yesNo(value: Boolean): String = stringResource(if (value) R.string.rpi_yes else R.string.rpi_no)

/** 532 → "532 MB", 60300 → "58,9 GB". */
internal fun megabytes(mb: Double): String =
    if (mb >= 1024) Numbers.decimal(mb / 1024) + " GB" else Numbers.decimal(mb, 0) + " MB"

// ---- preview -------------------------------------------------------------------------------------

internal const val PREVIEW_RPI_JSON = """{"v":1,"at_ms":1797446381701,"notifier":"1.13.0","host":"raspberrypi",
 "boot_ms":1797445160000,"uptime_s":1221,"load":[0.52,0.61,0.7],"cpu_temp_c":48.2,
 "mem":{"total_mb":432,"avail_mb":195},
 "disk":{"total_mb":60300,"free_mb":55100,"pct":5},
 "storage_errors":0,"clock_synced":true,
 "power":{"now":false,"events_24h":1,"last_ms":1797445198000,"throttled":true},
 "services":[{"unit":"mosquitto","label":"MQTT broker","kind":"service","state":"active","sub":"running","result":"success","since_ms":1797445168000},
             {"unit":"das-solar","label":"Solarna elektrana","kind":"service","state":"failed","sub":"failed","result":"exit-code","since_ms":1797445300000}],
 "jobs":[{"unit":"das-history","label":"Istorija za grafikone","state":"inactive","result":"success","timer":"active","last_ms":1797445320000,"next_ms":1797445920000},
         {"unit":"mqtt-logger-verify","label":"Provera baze","state":"activating","result":"success","timer":"active","last_ms":1797445499000,"next_ms":1797467100000}],
 "logger":{"last_write_ms":1797446370000,"db_mb":531},
 "db_check":{"at_ms":1797445501164,"ok":true,"problems":0,"first":null},
 "alerts":[{"key":"undervoltage","since_ms":1797445198000},{"key":"offline:node11","since_ms":1796000000000}]}"""

private const val PREVIEW_NOW = 1797446400000L

internal fun previewRpiState(source: RpiSource = RpiSource.LIVE): RpiUiState {
    val status = RpiStatusJson.parse(PREVIEW_RPI_JSON)!!
    val snapshot = RpiSnapshot(status, source)
    return RpiUiState(snapshot, RpiHealth.assess(status, PREVIEW_NOW, snapshot.staleMs), PREVIEW_NOW)
}

@androidx.compose.ui.tooling.preview.Preview(name = "RPi", heightDp = 2000)
@androidx.compose.ui.tooling.preview.Preview(name = "RPi - font 200%", heightDp = 3600, fontScale = 2f)
@Composable
private fun RpiPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { RpiContent(previewRpiState()) }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "RPi card - cloud", heightDp = 300)
@Composable
private fun RpiCardPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { RpiStatusCard(previewRpiState(RpiSource.CLOUD), onClick = {}) }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "RPi - no data", heightDp = 400)
@Composable
private fun RpiNoDataPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { RpiContent(RpiUiState(nowMs = PREVIEW_NOW)) }
    }
}
