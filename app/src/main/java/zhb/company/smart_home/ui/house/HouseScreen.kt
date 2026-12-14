package zhb.company.smart_home.ui.house

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.HolidayVillage
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringArrayResource
import zhb.company.smart_home.domain.climate.AcChange
import zhb.company.smart_home.domain.climate.AcFan
import zhb.company.smart_home.domain.climate.AcState
import zhb.company.smart_home.domain.climate.AcSwing
import zhb.company.smart_home.ui.components.Appearing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import zhb.company.smart_home.R
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.domain.climate.AcJson
import zhb.company.smart_home.domain.climate.AcMode
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.ui.components.ChoiceGroup
import zhb.company.smart_home.ui.components.DeviceTile
import zhb.company.smart_home.ui.components.SectionLabel
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.StatTile
import zhb.company.smart_home.ui.components.StatusChip
import zhb.company.smart_home.ui.components.TileGrid
import zhb.company.smart_home.ui.components.Tone
import zhb.company.smart_home.ui.components.adaptiveColumns
import zhb.company.smart_home.ui.history.AcHistoryCard
import zhb.company.smart_home.ui.history.ClimateHistoryCard
import zhb.company.smart_home.ui.history.HistoryAutoLoad
import zhb.company.smart_home.ui.history.HistoryState
import zhb.company.smart_home.ui.history.HistoryViewModel

@Composable
fun HouseScreen(viewModel: HouseViewModel = koinViewModel(), historyViewModel: HistoryViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by historyViewModel.state.collectAsStateWithLifecycle()
    HistoryAutoLoad(historyViewModel, HistoryPeriod.entries.toSet())
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        val text = when (message) {
            is HouseMessage.Rejected -> resources.getString(R.string.house_ac_msg_rejected, message.error)
            HouseMessage.Timeout -> resources.getString(R.string.house_ac_msg_timeout)
            HouseMessage.NotConnected -> resources.getString(R.string.heating_msg_not_connected)
        }
        viewModel.onIntent(HouseIntent.MessageShown)
        snackbar.showSnackbar(text)
    }
    Box(modifier = Modifier.fillMaxSize()) {
        HouseContent(state, viewModel::onIntent, history)
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun HouseContent(state: HouseState, onIntent: (HouseIntent) -> Unit = {}, history: HistoryState = HistoryState()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenHeader(title = stringResource(R.string.menu_house_combined), horizontalPadding = 0.dp) }
        item { RoomCard(Icons.Outlined.Weekend, stringResource(R.string.home_room_ground), state.ground) }
        item { RoomCard(Icons.Outlined.Chair, stringResource(R.string.home_room_upper), state.upper) }
        item { ClimateHistoryCard(history) }
        item { SectionLabel(stringResource(R.string.house_ac_section)) }
        state.acs.forEach { ac -> item(key = ac.unit.id) { AcCard(ac, onIntent) } }
        item { AcHistoryCard(history) }
    }
}

@Composable
private fun RoomCard(icon: ImageVector, title: String, room: RoomUi) {
    DashboardCard {
        CardHeader(icon, title) {
            if (!room.online) StatusChip(stringResource(R.string.home_node_offline_tile), Tone.DANGER)
        }
        val tiles = buildList<@Composable (Modifier) -> Unit> {
            add { m -> StatTile(stringResource(R.string.house_temperature), "${room.temperature}°", m, staleSince = room.staleSince) }
            add { m -> StatTile(stringResource(R.string.house_humidity), stringResource(R.string.home_humidity, room.humidity), m) }
            room.extras.forEach { extra -> add { m -> StatTile(stringResource(extra.label), extra.value, m) } }
        }
        TileGrid(columns = adaptiveColumns(tiles.size), tiles = tiles)
    }
}

/**
 * One air conditioner: its own room reading, on/off, the set temperature and the mode; "Više
 * opcija" opens the rest the Gree+ app has (fan, louvers, switches). The timer is not here: it
 * lives in Gree's cloud, not in the unit.
 */
@Composable
private fun AcCard(ac: AcUi, onIntent: (HouseIntent) -> Unit) {
    val s = ac.state
    val usable = ac.known && ac.online
    fun change(c: AcChange) = onIntent(HouseIntent.ChangeAc(ac.unit, c))
    var expanded by rememberSaveable(ac.unit) { mutableStateOf(false) }
    DashboardCard {
        CardHeader(Icons.Outlined.AcUnit, ac.unit.label) {
            when {
                !ac.known -> StatusChip(stringResource(R.string.house_ac_no_data), Tone.NEUTRAL)
                !ac.online -> StatusChip(stringResource(R.string.house_ac_offline), Tone.DANGER)
                s?.power == true -> StatusChip(stringResource(modeLabel(s.mode ?: AcMode.AUTO)), Tone.ACTIVE)
            }
        }
        TileGrid(
            columns = 2,
            tiles = listOf(
                { m -> StatTile(stringResource(R.string.house_ac_room), "${ac.roomTemperature}°", m, detail = stringResource(R.string.house_ac_room_detail)) },
                { m ->
                    DeviceTile(
                        Icons.Outlined.PowerSettingsNew,
                        stringResource(R.string.house_ac_power),
                        on = s?.power == true,
                        onToggle = { change(AcChange(power = it)) },
                        modifier = m,
                        enabled = usable,
                        disabledReason = stringResource(if (ac.known) R.string.house_ac_offline else R.string.house_ac_no_data),
                    )
                },
            ),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.house_ac_target), style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.weight(1f))
            val target = s?.target
            FilledTonalIconButton(
                onClick = { target?.let { onIntent(HouseIntent.SetAcTarget(ac.unit, it - 1)) } },
                enabled = usable && target != null && target > AcJson.TARGET_MIN,
            ) { Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.house_ac_colder)) }
            Text(
                target?.let { "$it°" } ?: "--",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 64.dp),
            )
            FilledTonalIconButton(
                onClick = { target?.let { onIntent(HouseIntent.SetAcTarget(ac.unit, it + 1)) } },
                enabled = usable && target != null && target < AcJson.TARGET_MAX,
            ) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.house_ac_warmer)) }
        }
        // All five modes, as in Gree+: too long for one segmented row, so a grid of three.
        ChoiceGroup(
            options = MODES.map { it to stringResource(modeLabel(it)) },
            selected = s?.mode,
            onSelect = { mode -> mode?.let { change(AcChange(mode = it)) } },
            enabled = usable,
            grid = true,
            columns = 3,
        )
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (expanded) R.string.house_ac_less else R.string.house_ac_more))
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        }
        Appearing(expanded && s != null) {
            if (s != null) AcMoreOptions(s, usable, ::change)
        }
    }
}

@Composable
private fun AcMoreOptions(s: AcState, usable: Boolean, change: (AcChange) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.house_ac_fan))
        ChoiceGroup(
            options = AcFan.entries.map { it to if (it == AcFan.AUTO) stringResource(R.string.house_ac_mode_auto) else it.level.toString() },
            selected = s.fan,
            // A speed of its own ends quiet and turbo, as on the remote.
            onSelect = { fan -> fan?.let { change(AcChange(fan = it, quiet = false, turbo = false)) } },
            enabled = usable,
        )
        TileGrid(
            columns = 2,
            tiles = listOf(
                { m ->
                    DeviceTile(Icons.Outlined.VolumeDown, stringResource(R.string.house_ac_quiet), s.quiet, { change(AcChange(quiet = it, turbo = if (it) false else null)) }, m, enabled = usable)
                },
                { m ->
                    DeviceTile(Icons.Outlined.Bolt, stringResource(R.string.house_ac_turbo), s.turbo, { change(AcChange(turbo = it, quiet = if (it) false else null)) }, m, enabled = usable)
                },
            ),
        )
        SectionLabel(stringResource(R.string.house_ac_swing_ud))
        SwingChoice(s.swingUd, usable, R.array.house_ac_positions_ud) { change(AcChange(swingUd = it)) }
        SectionLabel(stringResource(R.string.house_ac_swing_lr))
        SwingChoice(s.swingLr, usable, R.array.house_ac_positions_lr) { change(AcChange(swingLr = it)) }
        SectionLabel(stringResource(R.string.house_ac_extras))
        val heating = s.mode == AcMode.HEAT
        val cooling = s.mode == AcMode.COOL
        val drying = s.mode == AcMode.DRY
        TileGrid(
            columns = adaptiveColumns(2),
            tiles = listOf(
                { m -> DeviceTile(Icons.Outlined.Lightbulb, stringResource(R.string.house_ac_light), s.light, { change(AcChange(light = it)) }, m, enabled = usable) },
                { m -> DeviceTile(Icons.Outlined.Park, stringResource(R.string.house_ac_health), s.health, { change(AcChange(health = it)) }, m, enabled = usable) },
                { m -> DeviceTile(Icons.Outlined.Bedtime, stringResource(R.string.house_ac_sleep), s.sleep, { change(AcChange(sleep = it)) }, m, enabled = usable) },
                { m ->
                    DeviceTile(
                        Icons.Outlined.HolidayVillage, stringResource(R.string.house_ac_heat8), s.heat8, { change(AcChange(heat8 = it)) }, m,
                        detail = stringResource(R.string.house_ac_heat8_detail),
                        enabled = usable && heating, disabledReason = stringResource(R.string.house_ac_only_heat),
                    )
                },
                { m ->
                    DeviceTile(
                        Icons.Outlined.Air, stringResource(R.string.house_ac_xfan), s.xfan, { change(AcChange(xfan = it)) }, m,
                        detail = stringResource(R.string.house_ac_xfan_detail),
                        enabled = usable && (cooling || drying), disabledReason = stringResource(R.string.house_ac_only_cool_dry),
                    )
                },
                { m ->
                    DeviceTile(
                        Icons.Outlined.Savings, stringResource(R.string.house_ac_saving), s.saving, { change(AcChange(saving = it)) }, m,
                        enabled = usable && cooling, disabledReason = stringResource(R.string.house_ac_only_cool),
                    )
                },
            ),
        )
    }
}

/**
 * Louvers: still, swinging, or one fixed position. A partial swing set on the remote (up-down
 * 7-11) counts as swinging.
 */
@Composable
private fun SwingChoice(value: Int?, enabled: Boolean, positionsRes: Int, onChange: (Int) -> Unit) {
    val kind = when {
        AcSwing.isFixed(value) -> SwingKind.FIXED
        AcSwing.isSwinging(value) -> SwingKind.SWING
        value == null -> null
        else -> SwingKind.STILL
    }
    ChoiceGroup(
        options = listOf(
            SwingKind.STILL to stringResource(R.string.house_ac_swing_still),
            SwingKind.SWING to stringResource(R.string.house_ac_swing_on),
            SwingKind.FIXED to stringResource(R.string.house_ac_swing_fixed),
        ),
        selected = kind,
        onSelect = { k ->
            when (k) {
                SwingKind.STILL -> onChange(AcSwing.STILL)
                SwingKind.SWING -> onChange(AcSwing.SWING)
                // The middle position first; the row below picks another.
                SwingKind.FIXED -> if (kind != SwingKind.FIXED) onChange(AcSwing.FIXED_FIRST + 2)
                null -> Unit
            }
        },
        enabled = enabled,
    )
    if (kind == SwingKind.FIXED) {
        val labels = stringArrayResource(positionsRes)
        ChoiceGroup(
            options = (AcSwing.FIXED_FIRST..AcSwing.FIXED_LAST).map { it to labels[it - AcSwing.FIXED_FIRST] },
            selected = value,
            onSelect = { v -> v?.let(onChange) },
            enabled = enabled,
        )
    }
}

private enum class SwingKind { STILL, SWING, FIXED }

private val MODES = listOf(AcMode.HEAT, AcMode.COOL, AcMode.FAN, AcMode.DRY, AcMode.AUTO)

private fun modeLabel(mode: AcMode): Int = when (mode) {
    AcMode.HEAT -> R.string.house_ac_mode_heat
    AcMode.COOL -> R.string.house_ac_mode_cool
    AcMode.AUTO -> R.string.house_ac_mode_auto
    AcMode.DRY -> R.string.house_ac_mode_dry
    AcMode.FAN -> R.string.house_ac_mode_fan
}

// ---- previews ------------------------------------------------------------------------------------

@androidx.compose.ui.tooling.preview.Preview(name = "House", heightDp = 900)
@androidx.compose.ui.tooling.preview.Preview(name = "House - font 200%", heightDp = 1800, fontScale = 2f)
@Composable
private fun HousePreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface {
            HouseContent(
                HouseState(
                    ground = RoomUi(online = true, temperature = "21.5", humidity = "45"),
                    upper = RoomUi(online = true, temperature = "22.4", humidity = "40"),
                    acs = listOf(
                        AcUi(AcUnit.BEDROOM, AcState(false, AcMode.HEAT, 22, 22)),
                        AcUi(AcUnit.LARGE_ROOM, AcState(true, AcMode.HEAT, 21, 21, fan = AcFan.AUTO, health = true)),
                        AcUi(AcUnit.SMALL_ROOM, AcState(false, AcMode.HEAT, 24, 18, online = false)),
                    ),
                ),
            )
        }
    }
}
