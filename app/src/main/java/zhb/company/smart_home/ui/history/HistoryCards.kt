package zhb.company.smart_home.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.SolarPower
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.R
import zhb.company.smart_home.data.history.BarUnit
import zhb.company.smart_home.data.history.HistoryCharts
import zhb.company.smart_home.data.history.HistoryDoc
import zhb.company.smart_home.data.history.HistoryMeta
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.data.history.HistoryRepository
import zhb.company.smart_home.data.history.HistorySeries
import zhb.company.smart_home.data.history.HistorySeriesNames
import zhb.company.smart_home.data.remote.RtdbError
import zhb.company.smart_home.ui.components.AvailabilityStrip
import zhb.company.smart_home.ui.components.BarLineChart
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.ChartAxis
import zhb.company.smart_home.ui.components.ChartLine
import zhb.company.smart_home.ui.components.ChartReadout
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.Legend
import zhb.company.smart_home.ui.components.LegendStyle
import zhb.company.smart_home.ui.components.LegendToggle
import zhb.company.smart_home.ui.components.ToggleLegend
import zhb.company.smart_home.ui.components.LineChart
import zhb.company.smart_home.ui.components.PeriodTabs
import zhb.company.smart_home.ui.components.Sparkline
import zhb.company.smart_home.ui.components.XTick
import zhb.company.smart_home.ui.format.Durations
import zhb.company.smart_home.ui.theme.AppTheme
import zhb.company.smart_home.ui.format.Numbers

private val SR = Locale.forLanguageTag("sr-Latn")

@Composable
private fun periodOptions() = listOf(
    HistoryPeriod.DAY to stringResource(R.string.history_24h),
    HistoryPeriod.WEEK to stringResource(R.string.history_7d),
    HistoryPeriod.MONTH to stringResource(R.string.history_30d),
)

/**
 * Home heating card: room temperature over the last 24 hours, shaded where the pump ran, with
 * the target as a dashed line. Shows nothing until there is history.
 */
@Composable
fun RoomTrend(state: HistoryState, zone: String = "ground") {
    val day = state.doc(HistoryPeriod.DAY) ?: return
    val room = day[HistorySeriesNames.room(zone)]?.takeIf { it.hasData } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Sparkline(
            values = room.avg,
            color = AppTheme.status.active,
            shade = day[HistorySeriesNames.PUMP]?.avg,
            reference = day[HistorySeriesNames.target(zone)]?.avg,
            description = stringResource(R.string.history_room_trend_description),
        )
        ChartReadout(stringResource(R.string.history_room_trend_caption))
    }
}

/**
 * Heating screen: room temperature of the zone against its scheduled target, with the periods
 * the pump ran shaded behind (share of each 10 min / hour / day).
 */
@Composable
fun RoomTargetCard(state: HistoryState, zone: String, zoneLabel: String) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var selected by remember(period, zone) { mutableStateOf<Int?>(null) }
    val doc = state.doc(period)
    DashboardCard {
        CardHeader(Icons.AutoMirrored.Outlined.ShowChart, stringResource(R.string.history_room_target_title, zoneLabel)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val room = doc?.get(HistorySeriesNames.room(zone))?.takeIf { it.hasData }
        val target = doc?.get(HistorySeriesNames.target(zone))?.takeIf { it.hasData }
        val pump = doc?.get(HistorySeriesNames.PUMP)
        if (doc == null || room == null) {
            HistoryPlaceholder(state.error, state.isLoading(period))
            return@DashboardCard
        }
        val roomColor = AppTheme.status.warm
        val targetColor = MaterialTheme.colorScheme.onSurfaceVariant
        // Kept across recompositions (a touch on the chart recomposes the card), so the chart is
        // only rebuilt when the data changes.
        val lines = remember(room, target, roomColor, targetColor) {
            listOfNotNull(
                target?.let { ChartLine(it.avg, targetColor, dashed = true) },
                ChartLine(room.avg, roomColor),
            )
        }
        LineChart(
            lines = lines,
            xTicks = rememberXTicks(doc),
            leftFormat = { "${it.toInt()}°" },
            shade = pump?.avg,
            selected = selected,
            onSelect = { selected = it },
            description = stringResource(R.string.history_room_target_title, zoneLabel),
        )
        val i = selected?.takeIf { it in doc.times.indices }
        if (i != null) {
            val parts = listOfNotNull(
                pointLabel(doc.times[i], granularity(period)),
                room.avg[i]?.let { stringResource(R.string.history_room_value, temp(it)) },
                target?.avg?.getOrNull(i)?.let { stringResource(R.string.history_target_value, temp(it)) },
                pump?.avg?.getOrNull(i)?.let { stringResource(R.string.history_pump_share, (it * 100).toInt()) },
            )
            ChartReadout(parts.joinToString(" · "), emphasized = true)
        } else {
            Legend(
                listOfNotNull(
                    Triple(roomColor, stringResource(R.string.history_room), LegendStyle.SOLID),
                    target?.let { Triple(targetColor, stringResource(R.string.history_target), LegendStyle.DASHED) },
                    pump?.takeIf { p -> p.avg.any { (it ?: 0f) > 0f } }?.let { Triple(AppTheme.status.active.copy(alpha = 0.4f), stringResource(R.string.history_pump_ran), LegendStyle.BAR) },
                ),
            )
        }
    }
}

/**
 * Heating screen: temperature difference across the heat pump while it runs. Heating side
 * (supply − return) shows how much heat goes to the house, well side (in − out) how much is taken
 * from the ground water. Shows a placeholder until the pipe sensors report.
 */
@Composable
fun PipeDeltaCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val doc = state.doc(period)
    val (heat, well) = remember(doc) {
        HistoryCharts.delta(doc, HistorySeriesNames.PIPE_SUPPLY, HistorySeriesNames.PIPE_RETURN) to
            HistoryCharts.delta(doc, HistorySeriesNames.PIPE_WELL_IN, HistorySeriesNames.PIPE_WELL_OUT)
    }
    val heatColor = AppTheme.status.warm
    val wellColor = AppTheme.status.cold
    DashboardCard {
        CardHeader(Icons.AutoMirrored.Outlined.ShowChart, stringResource(R.string.history_delta_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        if (doc == null || (heat == null && well == null)) {
            if (doc == null) HistoryPlaceholder(state.error, state.isLoading(period))
            else ChartReadout(stringResource(R.string.history_delta_waiting))
            return@DashboardCard
        }
        val lines = remember(heat, well, heatColor, wellColor) {
            listOfNotNull(heat?.let { ChartLine(it, heatColor) }, well?.let { ChartLine(it, wellColor) })
        }
        LineChart(
            lines = lines,
            xTicks = rememberXTicks(doc),
            leftFormat = { "${formatDelta(it)}°" },
            selected = selected,
            onSelect = { selected = it },
            height = 130.dp,
            description = stringResource(R.string.history_delta_title),
        )
        val i = selected?.takeIf { it in doc.times.indices }
        if (i != null) {
            val parts = listOfNotNull(
                pointLabel(doc.times[i], granularity(period)),
                heat?.getOrNull(i)?.let { stringResource(R.string.history_delta_heat_value, temp(it)) },
                well?.getOrNull(i)?.let { stringResource(R.string.history_delta_well_value, temp(it)) },
            )
            ChartReadout(if (parts.size > 1) parts.joinToString(" · ") else parts.first() + " · " + stringResource(R.string.history_pump_off), emphasized = true)
        } else {
            Legend(
                listOfNotNull(
                    heat?.let { Triple(heatColor, stringResource(R.string.history_delta_heat), LegendStyle.SOLID) },
                    well?.let { Triple(wellColor, stringResource(R.string.history_delta_well), LegendStyle.SOLID) },
                ),
            )
            ChartReadout(stringResource(R.string.history_delta_hint))
        }
    }
}

private fun formatDelta(v: Float) = if (v == kotlin.math.floor(v)) v.toInt().toString() else Numbers.decimal(v)

/** Heating screen: pump run time per hour (24 h) or per day (7 / 30 days) and the outdoor mean. */
@Composable
fun PumpRunCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.WEEK) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val dayDoc = state.doc(HistoryPeriod.DAY)
    val monthDoc = state.doc(HistoryPeriod.MONTH)
    val data = remember(period, dayDoc, monthDoc) { HistoryCharts.pumpRuns(period, dayDoc, monthDoc) }
    DashboardCard {
        CardHeader(Icons.Outlined.BarChart, stringResource(R.string.history_pump_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val loading = state.isLoading(if (period == HistoryPeriod.DAY) HistoryPeriod.DAY else HistoryPeriod.MONTH)
        if (data == null || !data.hasBars) {
            HistoryPlaceholder(state.error, loading)
            return@DashboardCard
        }
        val bars = AppTheme.status.active
        val line = AppTheme.status.cold
        val unit = if (data.barUnit == BarUnit.MINUTES) "min" else "h"
        BarLineChart(
            bars = data.bars,
            line = data.line,
            barColor = bars,
            lineColor = line,
            xTicks = remember(data) { xTicks(data.starts, data.endMs) },
            barFormat = { "${zhb.company.smart_home.ui.components.formatAxis(it)} $unit" },
            lineFormat = { "${it.toInt()}°" },
            selected = selected,
            onSelect = { selected = it },
            description = stringResource(R.string.history_pump_description),
        )
        val i = selected
        if (i != null && i in data.bars.indices) {
            val parts = listOfNotNull(
                pointLabel(data.starts[i], if (data.barUnit == BarUnit.MINUTES) Granularity.HOUR else Granularity.DAY),
                data.bars[i]?.let { runText(it, data.barUnit) } ?: stringResource(R.string.history_no_data),
                data.line[i]?.let { stringResource(R.string.history_outdoor_value, temp(it)) },
            )
            ChartReadout(parts.joinToString(" · "), emphasized = true)
        } else {
            Legend(
                listOf(
                    Triple(bars, stringResource(if (data.barUnit == BarUnit.MINUTES) R.string.history_pump_legend_minutes else R.string.history_pump_legend_hours), LegendStyle.BAR),
                    Triple(line, stringResource(R.string.history_outdoor), LegendStyle.SOLID),
                ),
            )
            val total = data.bars.filterNotNull().sum()
            ChartReadout(stringResource(R.string.history_pump_total, runText(total, data.barUnit)))
            if (period != HistoryPeriod.DAY) {
                val dd = remember(period, monthDoc) { HistoryCharts.hoursPerDegreeDay(monthDoc, if (period == HistoryPeriod.WEEK) 7 else 30) }
                dd?.ratio?.takeIf { dd.runHours > 0f }?.let { r ->
                    ChartReadout(stringResource(R.string.history_degree_days, Numbers.decimal(r, 2), Numbers.decimal(dd.degreeDays, 0)))
                }
            }
        }
    }
}

/**
 * Heat pump electricity from its own meter (Node 10): kWh per hour (24 h) or per day (7 / 30
 * days), with the outdoor mean, so cold days and their cost can be compared.
 */
@Composable
fun PumpEnergyCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.WEEK) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val dayDoc = state.doc(HistoryPeriod.DAY)
    val monthDoc = state.doc(HistoryPeriod.MONTH)
    val data = remember(period, dayDoc, monthDoc) { HistoryCharts.pumpEnergy(period, dayDoc, monthDoc) }
    DashboardCard {
        CardHeader(Icons.Outlined.BarChart, stringResource(R.string.history_hp_energy_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val loading = state.isLoading(if (period == HistoryPeriod.DAY) HistoryPeriod.DAY else HistoryPeriod.MONTH)
        if (data == null || !data.hasBars) {
            HistoryPlaceholder(state.error, loading)
            return@DashboardCard
        }
        val bars = AppTheme.status.warm
        val line = AppTheme.status.cold
        val hourly = period == HistoryPeriod.DAY
        BarLineChart(
            bars = data.bars,
            line = data.line,
            barColor = bars,
            lineColor = line,
            xTicks = remember(data) { xTicks(data.starts, data.endMs) },
            barFormat = { "${zhb.company.smart_home.ui.components.formatAxis(it)} kWh" },
            lineFormat = { "${it.toInt()}°" },
            selected = selected,
            onSelect = { selected = it },
            description = stringResource(R.string.history_hp_energy_description),
        )
        val i = selected
        if (i != null && i in data.bars.indices) {
            val parts = listOfNotNull(
                pointLabel(data.starts[i], if (hourly) Granularity.HOUR else Granularity.DAY),
                data.bars[i]?.let { kwhText(it) } ?: stringResource(R.string.history_no_data),
                data.line[i]?.let { stringResource(R.string.history_outdoor_value, temp(it)) },
            )
            ChartReadout(parts.joinToString(" · "), emphasized = true)
        } else {
            Legend(
                listOf(
                    Triple(bars, stringResource(if (hourly) R.string.history_hp_energy_legend_hour else R.string.history_hp_energy_legend_day), LegendStyle.BAR),
                    Triple(line, stringResource(R.string.history_outdoor), LegendStyle.SOLID),
                ),
            )
            ChartReadout(stringResource(R.string.history_pump_total, kwhText(data.bars.filterNotNull().sum())))
            if (!hourly) {
                val dd = remember(period, monthDoc) { HistoryCharts.kwhPerDegreeDay(monthDoc, if (period == HistoryPeriod.WEEK) 7 else 30) }
                dd?.ratio?.let { r -> ChartReadout(stringResource(R.string.history_hp_energy_per_degree_day, Numbers.decimal(r, 2), Numbers.decimal(dd.degreeDays, 0))) }
            }
            Text(stringResource(R.string.history_hp_energy_note), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "1,9 kWh", "23 kWh". */
private fun kwhText(kwh: Float): String = Numbers.decimal(kwh, if (kwh >= 10f) 0 else 1) + " kWh"

/**
 * House screen: one chart for temperature and one for humidity, each with every place as its
 * own line (same colors in both). Period and the touched point are shared by the two charts.
 */
@Composable
fun ClimateHistoryCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    // Names of hidden places; a saveable list, so it survives rotation and leaving the screen.
    var hidden by rememberSaveable { mutableStateOf(setOf<String>()) }
    val doc = state.doc(period)
    val warm = AppTheme.status.warm
    val active = AppTheme.status.active
    val cold = AppTheme.status.cold
    val colors = remember(warm, active, cold) { mapOf(Place.GROUND to warm, Place.UPPER to active, Place.OUTDOOR to cold) }
    DashboardCard {
        CardHeader(Icons.AutoMirrored.Outlined.ShowChart, stringResource(R.string.history_climate_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val (temps, hums) = remember(doc) {
            Place.entries.mapNotNull { p -> doc?.get(p.temperature)?.takeIf { it.hasData }?.let { p to it } } to
                Place.entries.mapNotNull { p -> p.humidity?.let { doc?.get(it) }?.takeIf { it.hasData }?.let { p to it } }
        }
        if (doc == null || (temps.isEmpty() && hums.isEmpty())) {
            HistoryPlaceholder(state.error, state.isLoading(period))
            return@DashboardCard
        }
        val ticks = rememberXTicks(doc)
        // The visible lines, kept across touches on the charts.
        val tempLines = remember(temps, hidden, colors) { temps.filter { it.first.name !in hidden }.map { (p, s) -> ChartLine(s.avg, colors.getValue(p)) } }
        val humLines = remember(hums, hidden, colors) { hums.filter { it.first.name !in hidden }.map { (p, s) -> ChartLine(s.avg, colors.getValue(p)) } }
        val i = selected?.takeIf { it in doc.times.indices }
        val labels = Place.entries.associateWith { stringResource(it.label) }
        // Tap a place in the legend to hide its lines (e.g. outdoor, which squeezes the indoor ones).
        ToggleLegend(
            Place.entries.filter { p -> temps.any { it.first == p } || hums.any { it.first == p } }.map { p ->
                LegendToggle(colors.getValue(p), labels.getValue(p), p.name !in hidden) {
                    hidden = if (p.name in hidden) hidden - p.name else hidden + p.name
                }
            },
            modifier = Modifier.offset(x = (-8).dp),
        )
        if (i != null) ChartReadout(pointLabel(doc.times[i], granularity(period)), emphasized = true)
        if (temps.isNotEmpty()) {
            SectionCaption(stringResource(R.string.history_temperature_title))
            LineChart(
                lines = tempLines,
                xTicks = ticks,
                leftFormat = { "${it.toInt()}°" },
                selected = i,
                onSelect = { selected = it },
                height = 140.dp,
                description = stringResource(R.string.history_temperature_title),
            )
            if (i != null) ChartReadout(temps.filter { it.first.name !in hidden }.joinToString(" · ") { pair -> labels.getValue(pair.first) + " " + (pair.second.avg.getOrNull(i)?.let(::temp) ?: "–") })
        }
        if (hums.isNotEmpty()) {
            SectionCaption(stringResource(R.string.history_humidity_title))
            LineChart(
                lines = humLines,
                xTicks = ticks,
                leftFormat = { "${it.toInt()} %" },
                leftBounds = HUMIDITY_BOUNDS,
                selected = i,
                onSelect = { selected = it },
                height = 140.dp,
                description = stringResource(R.string.history_humidity_title),
            )
            if (i != null) ChartReadout(hums.filter { it.first.name !in hidden }.joinToString(" · ") { pair -> labels.getValue(pair.first) + " " + humidityText(pair.second.avg.getOrNull(i)) })
        }
        if (period != HistoryPeriod.DAY && i == null) ChartReadout(stringResource(R.string.history_average_hint))
    }
}

/**
 * The upstairs air conditioners: each unit's own room sensor (whole °C at the indoor unit, so only
 * a rough idea of the room) and the share of time it ran. One line per room in both charts.
 */
@Composable
fun AcHistoryCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    var hidden by rememberSaveable { mutableStateOf(setOf<String>()) }
    val doc = state.doc(period)
    val warm = AppTheme.status.warm
    val active = AppTheme.status.active
    val cold = AppTheme.status.cold
    val units = AcUnit.entries
    val colors = remember(warm, active, cold) { mapOf(AcUnit.BEDROOM to warm, AcUnit.LARGE_ROOM to active, AcUnit.SMALL_ROOM to cold) }
    DashboardCard {
        CardHeader(Icons.Outlined.AcUnit, stringResource(R.string.history_ac_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val (temps, runs) = remember(doc) {
            units.mapNotNull { u -> doc?.get(HistorySeriesNames.acRoom(u.id))?.takeIf { it.hasData }?.let { u to it } } to
                units.mapNotNull { u -> doc?.get(HistorySeriesNames.acOn(u.id))?.takeIf { it.hasData }?.let { u to it } }
        }
        if (doc == null || (temps.isEmpty() && runs.isEmpty())) {
            HistoryPlaceholder(state.error, state.isLoading(period))
            return@DashboardCard
        }
        val ticks = rememberXTicks(doc)
        val tempLines = remember(temps, hidden, colors) { temps.filter { it.first.id !in hidden }.map { (u, s) -> ChartLine(s.avg, colors.getValue(u)) } }
        // Share of time on, as percent.
        val runLines = remember(runs, hidden, colors) {
            runs.filter { it.first.id !in hidden }.map { (u, s) -> ChartLine(s.avg.map { v -> v?.times(100f) }, colors.getValue(u)) }
        }
        val i = selected?.takeIf { it in doc.times.indices }
        ToggleLegend(
            units.filter { u -> temps.any { it.first == u } || runs.any { it.first == u } }.map { u ->
                LegendToggle(colors.getValue(u), u.label, u.id !in hidden) {
                    hidden = if (u.id in hidden) hidden - u.id else hidden + u.id
                }
            },
            modifier = Modifier.offset(x = (-8).dp),
        )
        if (i != null) ChartReadout(pointLabel(doc.times[i], granularity(period)), emphasized = true)
        if (temps.isNotEmpty()) {
            SectionCaption(stringResource(R.string.history_ac_temperature))
            LineChart(
                lines = tempLines,
                xTicks = ticks,
                leftFormat = { "${it.toInt()}°" },
                selected = i,
                onSelect = { selected = it },
                height = 140.dp,
                description = stringResource(R.string.history_ac_temperature),
            )
            if (i != null) ChartReadout(temps.filter { it.first.id !in hidden }.joinToString(" · ") { (u, s) -> u.label + " " + (s.avg.getOrNull(i)?.let(::temp) ?: "–") })
        }
        if (runs.isNotEmpty()) {
            SectionCaption(stringResource(R.string.history_ac_running))
            LineChart(
                lines = runLines,
                xTicks = ticks,
                leftFormat = { "${it.toInt()} %" },
                leftBounds = HUMIDITY_BOUNDS,
                selected = i,
                onSelect = { selected = it },
                height = 120.dp,
                description = stringResource(R.string.history_ac_running),
            )
            val visible = runs.filter { it.first.id !in hidden }
            if (i != null) {
                ChartReadout(visible.joinToString(" · ") { (u, s) -> u.label + " " + (s.avg.getOrNull(i)?.let { "${(it * 100).roundToInt()} %" } ?: "–") })
            } else {
                // Hours on in the whole period: share of each point times its length.
                val pointHours = when (period) {
                    HistoryPeriod.DAY -> 1f / 6f
                    HistoryPeriod.WEEK -> 1f
                    HistoryPeriod.MONTH -> 24f
                }
                ChartReadout(
                    stringResource(
                        R.string.history_ac_total,
                        visible.joinToString(" · ") { (u, s) -> u.label + " " + (Numbers.decimal(s.avg.sumOf { (it ?: 0f).toDouble() } * pointHours) + " h") },
                    ),
                )
            }
        }
        if (period != HistoryPeriod.DAY && i == null) ChartReadout(stringResource(R.string.history_average_hint))
    }
}

/**
 * Places in the house charts, with their series in the RPi catalog. Outdoor humidity is not shown:
 * Node 2's humidity element was broken from the first record and `node2-2.0.0` no longer measures it.
 */
enum class Place(val label: Int, val temperature: String, val humidity: String?) {
    GROUND(R.string.home_room_ground, HistorySeriesNames.ROOM_GROUND_T, HistorySeriesNames.ROOM_GROUND_H),
    UPPER(R.string.home_room_upper, HistorySeriesNames.ROOM_UPPER_T, HistorySeriesNames.ROOM_UPPER_H),
    OUTDOOR(R.string.history_outdoor, HistorySeriesNames.OUTDOOR_T, null),
}

@Composable
private fun SectionCaption(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
}

/** System screen: per day over the last 7 days, was the node online the whole time. */
@Composable
fun AvailabilityCard(state: HistoryState, nodes: List<Pair<String, String>>) {
    val month = state.doc(HistoryPeriod.MONTH)
    // Days per node, worked out once per document rather than on every recomposition.
    val byNode = remember(month, nodes) { nodes.associate { (id, _) -> id to HistoryCharts.availability(month, id) } }
    val withData = remember(byNode) { nodes.filter { (id, _) -> byNode[id].orEmpty().any { it.second != null } } }
    var picked by rememberSaveable { mutableStateOf(nodes.firstOrNull()?.first.orEmpty()) }
    // A picked node without history falls back to the first one that has it.
    val node = if (withData.isEmpty() || withData.any { it.first == picked }) picked else withData.first().first
    DashboardCard {
        CardHeader(Icons.Outlined.WifiTethering, stringResource(R.string.history_availability_title))
        // Up to seven nodes with long names: a menu under the header instead of tabs in it.
        if (withData.isNotEmpty()) NodePicker(withData, node, onPick = { picked = it })
        val days = byNode[node].orEmpty()
        if (days.none { it.second != null }) {
            HistoryPlaceholder(state.error, state.isLoading(HistoryPeriod.MONTH))
            return@DashboardCard
        }
        AvailabilityStrip(
            values = days.map { it.second },
            labels = days.map { it.first.format(NARROW_WEEKDAY).uppercase(SR) },
        )
        val known = days.mapNotNull { it.second }
        val avg = known.average() * 100
        val label = nodes.firstOrNull { it.first == node }?.second ?: node
        ChartReadout(stringResource(R.string.history_availability_caption, label, Numbers.decimal(avg)))
    }
}

/**
 * The shown node by name ("Grejanje · node5"); with more than one node it opens a menu of the
 * others. [nodes] are (id, name) pairs.
 */
@Composable
private fun NodePicker(nodes: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = nodes.firstOrNull { it.first == selected } ?: nodes.first()
    val text: @Composable () -> Unit = {
        Text("${current.second} · ${current.first}", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (nodes.size == 1) {
        Box(modifier = Modifier.padding(vertical = 4.dp)) { text() }
        return
    }
    Box {
        TextButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            modifier = Modifier.semantics { contentDescription = "${current.second}, ${current.first}" },
        ) {
            text()
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            nodes.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = { Text(id, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    leadingIcon = if (id == selected) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                    onClick = {
                        onPick(id)
                        open = false
                    },
                )
            }
        }
    }
}

/** "logger radi" and friends for the broker card, from `history/v1/meta`; null = nothing known. */
@Composable
fun loggerStatusText(meta: HistoryMeta?, now: Long = System.currentTimeMillis()): Pair<String, Boolean>? {
    meta ?: return null
    val updated = meta.updatedMs ?: return null
    if (now - updated > HistoryRepository.STALE_MS) {
        return stringResource(R.string.history_rpi_stale, Durations.compact((now - updated) / 1000)) to false
    }
    val last = meta.loggerLastMs ?: return stringResource(R.string.history_logger_empty) to false
    val silent = updated - last
    return if (silent > LOGGER_SILENT_MS) {
        stringResource(R.string.history_logger_silent, Durations.compact(silent / 1000)) to false
    } else {
        stringResource(R.string.history_logger_ok) to true
    }
}

private const val LOGGER_SILENT_MS = 15 * 60_000L

@Composable
private fun HistoryPlaceholder(error: RtdbError?, loading: Boolean) {
    val text = when {
        loading -> R.string.history_loading
        error == RtdbError.PERMISSION_DENIED -> R.string.history_error_permission
        error != null -> R.string.history_error_network
        else -> R.string.history_empty
    }
    ChartReadout(stringResource(text))
}

// --- labels ---------------------------------------------------------------------------------

private enum class Granularity { MINUTE, HOUR, DAY }

private fun granularity(period: HistoryPeriod) = when (period) {
    HistoryPeriod.DAY -> Granularity.MINUTE
    HistoryPeriod.WEEK -> Granularity.HOUR
    HistoryPeriod.MONTH -> Granularity.DAY
}

// Formatters are immutable and thread-safe; made once instead of per label.
private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm", SR)
private val WEEKDAY_TIME = DateTimeFormatter.ofPattern("EEE HH:mm", SR)
private val WEEKDAY_DATE = DateTimeFormatter.ofPattern("EEE d. M.", SR)
private val HOUR = DateTimeFormatter.ofPattern("HH", SR)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", SR)
private val NARROW_WEEKDAY = DateTimeFormatter.ofPattern("EEEEE", SR)
private val DAY_MONTH = DateTimeFormatter.ofPattern("d.M.", SR)

private val HUMIDITY_BOUNDS = 0f..100f

private fun pointLabel(ms: Long, g: Granularity, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(ms).atZone(zone)
    val formatter = when (g) {
        Granularity.MINUTE -> HOUR_MINUTE
        Granularity.HOUR -> WEEKDAY_TIME
        Granularity.DAY -> WEEKDAY_DATE
    }
    return t.format(formatter)
}

/** [xTicks] of [doc], kept until another document arrives. */
@Composable
private fun rememberXTicks(doc: HistoryDoc): List<XTick> = remember(doc) { xTicks(doc.times, doc.endMs) }

/**
 * Labels under the x axis, chosen from the spacing of the points: every 6 hours within a day,
 * midnights (weekday) for hourly points over days, each weekday for up to 7 days, else weekly dates.
 */
fun xTicks(times: List<Long>, endMs: Long, zone: ZoneId = ZoneId.systemDefault()): List<XTick> {
    if (times.isEmpty()) return emptyList()
    val step = if (times.size > 1) times[1] - times[0] else endMs - times[0]
    val span = endMs - times.first()
    val zoned = times.map { Instant.ofEpochMilli(it).atZone(zone) }
    return when {
        step < 3_600_000L * 2 && span <= 26 * 3_600_000L -> zoned.mapIndexedNotNull { i, t ->
            if (t.minute == 0 && t.hour % 6 == 0) XTick(i, t.format(HOUR)) else null
        }
        step < 3_600_000L * 2 -> zoned.mapIndexedNotNull { i, t ->
            if (t.minute == 0 && t.hour == 0) XTick(i, t.format(WEEKDAY)) else null
        }
        times.size <= 7 -> zoned.mapIndexed { i, t -> XTick(i, t.format(WEEKDAY)) }
        else -> zoned.mapIndexedNotNull { i, t ->
            if ((times.size - 1 - i) % 7 == 0) XTick(i, t.format(DAY_MONTH)) else null
        }
    }
}

private fun temp(v: Float) = Numbers.decimal(v) + "°"

private fun humidityText(v: Float?): String = if (v == null) "–" else v.toInt().toString() + " %"

private fun runText(value: Float, unit: BarUnit): String {
    val seconds = when (unit) {
        BarUnit.MINUTES -> (value * 60).toLong()
        BarUnit.HOURS -> (value * 3600).toLong()
        BarUnit.KWH -> return kwhText(value)
    }
    return if (seconds < 60) "0 min" else Durations.compact(seconds - seconds % 60)
}

/**
 * Solar plant over time: panels, house and the part of the house covered by the panels. Day and
 * week show the mean power per point (kW); month shows the energy of each day (kWh) from the
 * bridge's daily counters. Without a selection the readout gives the energy of the whole period.
 */
@Composable
fun SolarHistoryCard(state: HistoryState) {
    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    var hidden by rememberSaveable { mutableStateOf(setOf<String>()) }
    val doc = state.doc(period)
    val daily = period == HistoryPeriod.MONTH
    val pvColor = AppTheme.status.warm
    val houseColor = AppTheme.status.cold
    val usedColor = AppTheme.status.active
    val pvLabel = stringResource(R.string.solar_pv)
    val houseLabel = stringResource(R.string.solar_house)
    val usedLabel = stringResource(R.string.solar_used)
    // (key, series name, label, color)
    val wanted = if (daily) {
        listOf(
            SolarLine("pv", HistorySeriesNames.SOLAR_PV_KWH, pvLabel, pvColor),
            SolarLine("house", HistorySeriesNames.SOLAR_HOUSE_KWH, houseLabel, houseColor),
            SolarLine("used", HistorySeriesNames.SOLAR_USED_KWH, usedLabel, usedColor),
        )
    } else {
        listOf(
            SolarLine("pv", HistorySeriesNames.SOLAR_PV, pvLabel, pvColor),
            SolarLine("house", HistorySeriesNames.SOLAR_HOUSE, houseLabel, houseColor),
            SolarLine("used", HistorySeriesNames.SOLAR_USED, usedLabel, usedColor),
        )
    }
    DashboardCard {
        CardHeader(Icons.Outlined.SolarPower, stringResource(R.string.solar_history_title)) {
            PeriodTabs(periodOptions(), period, { period = it })
        }
        val present = remember(doc, wanted) { wanted.mapNotNull { w -> doc?.get(w.series)?.takeIf { it.hasData }?.let { w to it } } }
        if (doc == null || present.isEmpty()) {
            HistoryPlaceholder(state.error, state.isLoading(period))
            return@DashboardCard
        }
        val ticks = rememberXTicks(doc)
        // Power in kW (the RPi sends W); daily energy stays in kWh.
        val scale = if (daily) 1f else 0.001f
        val lines = remember(present, hidden, scale) {
            present.filter { it.first.key !in hidden }.map { (w, s) -> ChartLine(s.avg.map { v -> v?.times(scale) }, w.color) }
        }
        ToggleLegend(
            present.map { (w, _) -> LegendToggle(w.color, w.label, w.key !in hidden) { hidden = if (w.key in hidden) hidden - w.key else hidden + w.key } },
            modifier = Modifier.offset(x = (-8).dp),
        )
        val i = selected?.takeIf { it in doc.times.indices }
        if (i != null) ChartReadout(pointLabel(doc.times[i], granularity(period)), emphasized = true)
        LineChart(
            lines = lines,
            xTicks = ticks,
            leftFormat = { if (it == it.toInt().toFloat()) "${it.toInt()}" else Numbers.decimal(it) },
            leftBounds = 0f..10_000f,
            selected = i,
            onSelect = { selected = it },
            height = 160.dp,
            description = stringResource(R.string.solar_history_title),
        )
        val visible = present.filter { it.first.key !in hidden }
        if (i != null) {
            ChartReadout(
                visible.joinToString(" · ") { (w, s) ->
                    w.label + " " + (s.avg.getOrNull(i)?.let { v -> if (daily) Numbers.decimal(v) + " kWh" else Numbers.decimal(v / 1000f, 2) + " kW" } ?: "–")
                },
            )
        } else {
            // Energy of the period: daily counters add up; mean power times the length of a point.
            val pointHours = when (period) {
                HistoryPeriod.DAY -> 1f / 6f
                HistoryPeriod.WEEK -> 1f
                HistoryPeriod.MONTH -> 0f
            }
            ChartReadout(
                stringResource(
                    R.string.solar_history_total,
                    visible.joinToString(" · ") { (w, s) ->
                        val kwh = if (daily) s.avg.sumOf { (it ?: 0f).toDouble() } else s.avg.sumOf { (it ?: 0f).toDouble() } * pointHours / 1000.0
                        w.label + " " + (Numbers.decimal(kwh) + " kWh")
                    },
                ),
            )
        }
        Text(
            stringResource(if (daily) R.string.solar_history_note_month else R.string.solar_history_note_power),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class SolarLine(val key: String, val series: String, val label: String, val color: androidx.compose.ui.graphics.Color)
