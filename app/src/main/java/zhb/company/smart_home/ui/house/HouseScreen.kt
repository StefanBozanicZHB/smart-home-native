package zhb.company.smart_home.ui.house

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

/** One air conditioner: its own room reading, on/off, the set temperature and the mode. */
@Composable
private fun AcCard(ac: AcUi, onIntent: (HouseIntent) -> Unit) {
    val usable = ac.known && ac.online
    DashboardCard {
        CardHeader(Icons.Outlined.AcUnit, ac.unit.label) {
            when {
                !ac.known -> StatusChip(stringResource(R.string.house_ac_no_data), Tone.NEUTRAL)
                !ac.online -> StatusChip(stringResource(R.string.house_ac_offline), Tone.DANGER)
                ac.power -> StatusChip(stringResource(modeLabel(ac.mode ?: AcMode.AUTO)), Tone.ACTIVE)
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
                        on = ac.power,
                        onToggle = { onIntent(HouseIntent.SetAcPower(ac.unit, it)) },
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
            val target = ac.target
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
        // The three everyday modes; drying or fan only while the unit is in one (set on the remote).
        val modes = listOf(AcMode.HEAT, AcMode.COOL, AcMode.AUTO) + listOfNotNull(ac.mode?.takeIf { it == AcMode.DRY || it == AcMode.FAN })
        ChoiceGroup(
            options = modes.map { it to stringResource(modeLabel(it)) },
            selected = ac.mode,
            onSelect = { mode -> mode?.let { onIntent(HouseIntent.SetAcMode(ac.unit, it)) } },
            enabled = usable,
        )
    }
}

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
                        AcUi(AcUnit.BEDROOM, known = true, online = true, power = false, mode = AcMode.HEAT, target = 22, roomTemperature = "22"),
                        AcUi(AcUnit.LARGE_ROOM, known = true, online = true, power = true, mode = AcMode.HEAT, target = 21, roomTemperature = "21"),
                        AcUi(AcUnit.SMALL_ROOM, known = true, online = false, power = false, mode = AcMode.HEAT, target = 24, roomTemperature = "18"),
                    ),
                ),
            )
        }
    }
}
