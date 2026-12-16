package zhb.company.smart_home.ui.solar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ElectricMeter
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.SolarPower
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel
import zhb.company.smart_home.R
import zhb.company.smart_home.data.solar.SolarSample
import zhb.company.smart_home.domain.solar.Phases
import zhb.company.smart_home.domain.solar.PvString
import zhb.company.smart_home.domain.solar.SolarPhase
import zhb.company.smart_home.domain.solar.SolarState
import zhb.company.smart_home.ui.components.AlertBanner
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.ChartLine
import zhb.company.smart_home.ui.components.ChartReadout
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.Legend
import zhb.company.smart_home.ui.components.LegendStyle
import zhb.company.smart_home.ui.components.LineChart
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.StatTile
import zhb.company.smart_home.ui.components.StatusChip
import zhb.company.smart_home.ui.components.TileGrid
import zhb.company.smart_home.ui.components.Tone
import zhb.company.smart_home.ui.components.XTick
import zhb.company.smart_home.ui.components.adaptiveColumns
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.ui.history.HistoryAutoLoad
import zhb.company.smart_home.ui.history.HistoryState
import zhb.company.smart_home.ui.history.HistoryViewModel
import zhb.company.smart_home.ui.history.SolarHistoryCard
import zhb.company.smart_home.ui.theme.AppTheme
import zhb.company.smart_home.ui.format.Numbers
import zhb.company.smart_home.ui.components.animatedItem
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore

@Composable
fun SolarScreen(viewModel: SolarViewModel = koinViewModel(), historyViewModel: HistoryViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by historyViewModel.state.collectAsStateWithLifecycle()
    HistoryAutoLoad(historyViewModel, HistoryPeriod.entries.toSet())
    SolarContent(state, history)
}

private typealias Tile = @Composable (Modifier) -> Unit

@Composable
private fun SolarContent(ui: SolarUiState, history: HistoryState = HistoryState()) {
    val s = ui.state
    var technical by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        animatedItem("solar-header") {
            ScreenHeader(
                title = stringResource(R.string.solar_title),
                subtitle = ui.info?.model,
                horizontalPadding = 0.dp,
            ) {
                if (s != null) PhaseChip(s.phase)
            }
        }
        if (ui.bridgeOnline == false) {
            animatedItem("solar-bridge") {
                AlertBanner(
                    Icons.Outlined.CloudOff, stringResource(R.string.solar_bridge_offline), Tone.DANGER,
                    detail = stringResource(R.string.solar_bridge_offline_detail),
                )
            }
        } else if (s != null && !s.online) {
            animatedItem("solar-inverter") {
                AlertBanner(
                    Icons.Outlined.WarningAmber, stringResource(R.string.solar_inverter_offline), Tone.WARNING,
                    detail = stringResource(R.string.solar_inverter_offline_detail, ui.info?.host ?: NO_VALUE),
                )
            }
        }
        s?.alarms?.takeIf { it.isNotEmpty() }?.let { alarms ->
            animatedItem("solar-alarms") {
                AlertBanner(
                    Icons.Outlined.WarningAmber, stringResource(R.string.solar_alarms), Tone.DANGER,
                    detail = alarms.joinToString(", "),
                )
            }
        }
        if (s == null) {
            animatedItem("solar-waiting") {
                DashboardCard {
                    Text(stringResource(R.string.solar_waiting), style = MaterialTheme.typography.bodyMedium)
                }
            }
            return@LazyColumn
        }
        animatedItem("solar-Now") { NowCard(s) }
        animatedItem("solar-Today") { TodayCard(s) }
        animatedItem("solar-SolarHistory") { SolarHistoryCard(history) }
        animatedItem("solar-Chart") { ChartCard(ui.samples) }
        animatedItem("solar-Energy") { EnergyCard(s) }
        // For a fault or curiosity, not for every day; an alarm is always at the top.
        animatedItem("solar-technical") {
            TextButton(onClick = { technical = !technical }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (technical) R.string.solar_technical_hide else R.string.solar_technical_show))
                Icon(if (technical) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
        }
        if (technical) {
            animatedItem("solar-Strings") { StringsCard(s) }
            animatedItem("solar-Inverter") { InverterCard(s, ui.info?.ratedPower) }
            animatedItem("solar-InverterPhases") { InverterPhasesCard(s) }
            animatedItem("solar-Meter") { MeterCard(s) }
        }
        animatedItem("solar-updated") {
            Text(
                stringResource(
                    R.string.solar_updated,
                    s.timestamp?.let { clock(it) } ?: NO_VALUE,
                    ui.info?.host ?: NO_VALUE,
                    ui.info?.bridgeVersion ?: NO_VALUE,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PhaseChip(phase: SolarPhase) {
    val (text, tone) = when (phase) {
        SolarPhase.PRODUCING -> R.string.solar_phase_producing to Tone.ACTIVE
        SolarPhase.LIMITED -> R.string.solar_phase_limited to Tone.WARNING
        SolarPhase.STANDBY -> R.string.solar_phase_standby to Tone.NEUTRAL
        SolarPhase.SHUTDOWN -> R.string.solar_phase_shutdown to Tone.DANGER
        SolarPhase.OFFLINE -> R.string.solar_phase_offline to Tone.DANGER
        SolarPhase.UNKNOWN -> R.string.solar_phase_unknown to Tone.NEUTRAL
    }
    StatusChip(stringResource(text), tone)
}

/** Where the power goes right now, and how much of the production stays in the house. */
@Composable
private fun NowCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.WbSunny, stringResource(R.string.solar_now))
        EnergyFlow(
            pv = s.pvPower,
            house = s.housePower,
            grid = s.gridPower,
            used = s.usedPower ?: s.selfUse?.let { share -> s.acPower?.times(share) },
            pvLabel = stringResource(R.string.solar_pv),
            houseLabel = stringResource(R.string.solar_house),
            gridLabel = when {
                s.gridPower == null -> stringResource(R.string.solar_grid)
                s.gridPower > GRID_IDLE_W -> stringResource(R.string.solar_grid_export)
                s.gridPower < -GRID_IDLE_W -> stringResource(R.string.solar_grid_import)
                else -> stringResource(R.string.solar_grid_idle)
            },
            description = stringResource(R.string.solar_flow_description, power(s.pvPower), power(s.housePower), signedPower(s.gridPower)),
        )
        s.selfUse?.let { share ->
            TileGrid(
                columns = 1,
                tiles = listOf { m ->
                    StatTile(
                        stringResource(R.string.solar_self_use), "${(share * 100).roundToInt()} %", m,
                        detail = stringResource(R.string.solar_self_use_detail),
                    )
                },
            )
        }
    }
}

/** Today's production and consumption split like FusionSolar: where the energy went and came from. */
@Composable
private fun TodayCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.Today, stringResource(R.string.solar_today))
        val t = s.today
        if (t == null) {
            Text(stringResource(R.string.solar_today_missing), style = MaterialTheme.typography.bodyMedium)
            return@DashboardCard
        }
        val status = AppTheme.status
        SplitRing(
            title = stringResource(R.string.solar_today_production),
            total = energy(t.pv),
            first = Triple(stringResource(R.string.solar_today_used), energy(t.used), status.active),
            second = Triple(stringResource(R.string.solar_today_fed), energy(t.exported), status.warm),
            firstShare = t.selfUseShare,
        )
        SplitRing(
            title = stringResource(R.string.solar_today_consumption),
            total = energy(t.house),
            first = Triple(stringResource(R.string.solar_today_from_pv), energy(t.used), status.active),
            second = Triple(stringResource(R.string.solar_today_from_grid), energy(t.imported), status.danger),
            firstShare = t.fromPvShare,
        )
        // A day that did not start at midnight (das-solar started later) says so.
        val since = Instant.ofEpochSecond(t.sinceSeconds).atZone(ZoneId.systemDefault())
        if (since.hour * 60 + since.minute > 15) {
            Text(
                stringResource(R.string.solar_today_since, since.format(CLOCK_SHORT)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Panels and house over the last hour, from the readings this app has received. */
@Composable
private fun ChartCard(samples: List<SolarSample>) {
    DashboardCard {
        CardHeader(Icons.Outlined.Timeline, stringResource(R.string.solar_chart_title))
        if (samples.size < 2) {
            Text(stringResource(R.string.solar_chart_empty), style = MaterialTheme.typography.bodyMedium)
            return@DashboardCard
        }
        val status = AppTheme.status
        val houseColor = status.cold
        val lines = remember(samples, status.warm, houseColor) {
            listOf(
                ChartLine(samples.map { it.pv?.div(1000)?.toFloat() }, status.warm),
                ChartLine(samples.map { it.house?.div(1000)?.toFloat() }, houseColor),
            )
        }
        val ticks = remember(samples) {
            val last = samples.lastIndex
            listOf(XTick(0, clockShort(samples.first().timestamp)), XTick(last, clockShort(samples.last().timestamp)))
        }
        var selected by remember { mutableStateOf<Int?>(null) }
        val shown = selected?.let { samples.getOrNull(it) } ?: samples.last()
        ChartReadout(
            stringResource(
                R.string.solar_chart_readout, clock(shown.timestamp), power(shown.pv), power(shown.house),
                shown.grid?.let { (if (it >= 0) "+" else "−") + power(abs(it)) } ?: NO_VALUE,
            ),
            emphasized = selected != null,
        )
        LineChart(
            lines = lines,
            xTicks = ticks,
            leftFormat = { "${formatKw(it)}" },
            selected = selected,
            onSelect = { selected = it },
            description = stringResource(R.string.solar_chart_title),
        )
        Legend(
            listOf(
                Triple(status.warm, stringResource(R.string.solar_pv), LegendStyle.SOLID),
                Triple(houseColor, stringResource(R.string.solar_house), LegendStyle.SOLID),
            ),
        )
        Text(stringResource(R.string.solar_chart_note), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EnergyCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.Bolt, stringResource(R.string.solar_energy))
        val total = stringResource(R.string.solar_total_detail)
        TileGrid(
            columns = adaptiveColumns(2),
            tiles = listOf(
                { m -> StatTile(stringResource(R.string.solar_yield_today), energy(s.yieldToday), m) },
                { m -> StatTile(stringResource(R.string.solar_yield_total), energy(s.yieldTotal), m) },
                { m -> StatTile(stringResource(R.string.solar_export_total), energy(s.exportTotal), m, detail = total) },
                { m -> StatTile(stringResource(R.string.solar_import_total), energy(s.importTotal), m, detail = total) },
            ),
        )
    }
}

@Composable
private fun StringsCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.SolarPower, stringResource(R.string.solar_strings))
        val tiles = buildList<Tile> {
            listOf(1 to s.pv1, 2 to s.pv2).forEach { (n, pv: PvString) ->
                add { m -> StatTile(stringResource(R.string.solar_string_voltage, n), number(pv.voltage, 1, "V"), m) }
                add { m -> StatTile(stringResource(R.string.solar_string_current, n), number(pv.current, 2, "A"), m) }
                add { m -> StatTile(stringResource(R.string.solar_string_power, n), power(pv.power), m) }
            }
        }
        TileGrid(columns = adaptiveColumns(3), tiles = tiles)
    }
}

@Composable
private fun InverterCard(s: SolarState, rated: Double?) {
    DashboardCard {
        CardHeader(Icons.Outlined.Memory, stringResource(R.string.solar_inverter))
        val tiles = listOf<Tile>(
            { m -> StatTile(stringResource(R.string.solar_ac_power), power(s.acPower), m) },
            { m -> StatTile(stringResource(R.string.solar_efficiency), number(s.efficiency, 1, "%"), m) },
            { m -> StatTile(stringResource(R.string.solar_temperature), number(s.temperature, 1, "°C"), m) },
            { m -> StatTile(stringResource(R.string.solar_insulation), number(s.insulation, 2, "MΩ"), m) },
            { m -> StatTile(stringResource(R.string.solar_reactive), number(s.acReactive, 0, "var"), m) },
            { m -> StatTile(stringResource(R.string.solar_power_factor), number(s.acPowerFactor, 3, ""), m) },
            { m -> StatTile(stringResource(R.string.solar_frequency), number(s.acFrequency, 2, "Hz"), m) },
            { m -> StatTile(stringResource(R.string.solar_rated), power(rated), m) },
            { m ->
                StatTile(
                    stringResource(R.string.solar_status), statusLabel(s), m,
                    detail = s.statusCode?.let { String.format(Locale.ROOT, "0x%04X", it) },
                )
            },
        )
        TileGrid(columns = adaptiveColumns(3), tiles = tiles)
    }
}

@Composable
private fun InverterPhasesCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.Bolt, stringResource(R.string.solar_inverter_phases))
        val tiles = phaseTiles(s.phaseVoltage, R.string.solar_phase_voltage, 1, "V") +
            phaseTiles(s.phaseCurrent, R.string.solar_phase_current, 2, "A") +
            listOf<Tile>(
                { m -> StatTile(stringResource(R.string.solar_phase_voltage, "L1-L2"), number(s.lineVoltage.l1, 1, "V"), m) },
                { m -> StatTile(stringResource(R.string.solar_phase_voltage, "L2-L3"), number(s.lineVoltage.l2, 1, "V"), m) },
                { m -> StatTile(stringResource(R.string.solar_phase_voltage, "L3-L1"), number(s.lineVoltage.l3, 1, "V"), m) },
            )
        TileGrid(columns = adaptiveColumns(3), tiles = tiles)
    }
}

@Composable
private fun MeterCard(s: SolarState) {
    DashboardCard {
        CardHeader(Icons.Outlined.ElectricMeter, stringResource(R.string.solar_meter))
        val tiles = listOf<Tile>(
            { m -> StatTile(stringResource(R.string.solar_meter_power), signedPower(s.gridPower), m) },
            { m -> StatTile(stringResource(R.string.solar_reactive), number(s.gridReactive, 0, "var"), m) },
            { m -> StatTile(stringResource(R.string.solar_power_factor), number(s.gridPowerFactor, 3, ""), m) },
            { m -> StatTile(stringResource(R.string.solar_frequency), number(s.gridFrequency, 2, "Hz"), m) },
            { m ->
                StatTile(
                    stringResource(R.string.solar_meter_status),
                    when (s.meterStatus) {
                        null -> NO_VALUE
                        1 -> stringResource(R.string.solar_meter_ok)
                        else -> stringResource(R.string.solar_meter_not_ok)
                    },
                    m,
                )
            },
        )
        val columns = adaptiveColumns(3)
        TileGrid(columns = columns, tiles = tiles)
        TileGrid(columns = columns, tiles = phaseTiles(s.meterVoltage, R.string.solar_phase_voltage, 1, "V"))
        TileGrid(columns = columns, tiles = phaseTiles(s.meterCurrent, R.string.solar_phase_current, 2, "A", signed = true))
        Text(stringResource(R.string.solar_meter_power_detail), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun phaseTiles(p: Phases, label: Int, decimals: Int, unit: String, signed: Boolean = false): List<Tile> =
    listOf("L1" to p.l1, "L2" to p.l2, "L3" to p.l3).map { (name, v) ->
        val tile: Tile = { m ->
            StatTile(
                stringResource(label, name),
                if (signed && v != null && v > 0) "+" + number(v, decimals, unit) else number(v, decimals, unit),
                m,
            )
        }
        tile
    }

@Composable
private fun statusLabel(s: SolarState): String = when (s.status) {
    null -> NO_VALUE
    "on_grid" -> stringResource(R.string.solar_phase_producing)
    "standby_no_irradiation" -> stringResource(R.string.solar_phase_standby)
    else -> s.status.replace('_', ' ')
}

/** Readings this close to zero count as no exchange with the grid. */
internal const val GRID_IDLE_W = 20.0

/** "457 W", "6.39 kW". */
internal fun power(w: Double?): String = when {
    w == null -> NO_VALUE
    abs(w) < 1000 -> "${w.roundToInt()} W"
    else -> Numbers.decimal(w / 1000, 2) + " kW"
}

/** "+141 W", "−6.39 kW". */
internal fun signedPower(w: Double?): String = when {
    w == null -> NO_VALUE
    w > 0 -> "+" + power(w)
    w < 0 -> "−" + power(-w)
    else -> power(w)
}

/** "11.55 kWh", "41.43 MWh". */
internal fun energy(kwh: Double?): String = when {
    kwh == null -> NO_VALUE
    kwh < 1000 -> Numbers.decimal(kwh, 2) + " kWh"
    else -> Numbers.decimal(kwh / 1000, 2) + " MWh"
}

internal fun number(v: Double?, decimals: Int, unit: String): String =
    if (v == null) NO_VALUE else Numbers.decimal(v, decimals).replace('-', '−') + if (unit.isEmpty()) "" else " $unit"

private fun formatKw(v: Float): String = if (v == v.toInt().toFloat()) "${v.toInt()}" else Numbers.decimal(v)

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
private val CLOCK_SHORT = DateTimeFormatter.ofPattern("HH:mm")

private fun clock(unixSeconds: Long): String = Instant.ofEpochSecond(unixSeconds).atZone(ZoneId.systemDefault()).format(CLOCK)
private fun clockShort(unixSeconds: Long): String = Instant.ofEpochSecond(unixSeconds).atZone(ZoneId.systemDefault()).format(CLOCK_SHORT)
