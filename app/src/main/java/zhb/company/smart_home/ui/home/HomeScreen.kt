package zhb.company.smart_home.ui.home

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DoorFront
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import zhb.company.smart_home.R
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.data.notifications.NotificationInbox
import zhb.company.smart_home.domain.GoodNightDevice
import zhb.company.smart_home.domain.model.Reading
import zhb.company.smart_home.ui.components.staleValueColor
import zhb.company.smart_home.ui.format.staleText
import androidx.compose.ui.graphics.Color
import zhb.company.smart_home.ui.components.AlertBanner
import zhb.company.smart_home.ui.components.BigValue
import zhb.company.smart_home.ui.components.CardHeader
import zhb.company.smart_home.ui.components.CompactRow
import zhb.company.smart_home.ui.components.DashboardCard
import zhb.company.smart_home.ui.components.ScreenHeader
import zhb.company.smart_home.ui.components.StatTile
import zhb.company.smart_home.ui.components.StatusChip
import zhb.company.smart_home.ui.components.TileGrid
import zhb.company.smart_home.ui.components.Tone
import zhb.company.smart_home.ui.components.adaptiveColumns
import zhb.company.smart_home.ui.components.animatedItem
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.ui.heating.HeatPumpStatusLine
import zhb.company.smart_home.ui.history.HistoryAutoLoad
import zhb.company.smart_home.ui.history.HistoryState
import zhb.company.smart_home.ui.history.HistoryViewModel
import zhb.company.smart_home.ui.history.RoomTrend
import zhb.company.smart_home.ui.theme.AppTheme
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.abs
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import zhb.company.smart_home.domain.solar.SolarPhase
import zhb.company.smart_home.ui.components.AnimatedText
import zhb.company.smart_home.ui.solar.GRID_IDLE_W
import zhb.company.smart_home.ui.solar.PhaseChip
import zhb.company.smart_home.ui.solar.energy
import zhb.company.smart_home.ui.solar.power

@Composable
fun HomeScreen(
    onOpenHeating: () -> Unit,
    onOpenGarden: () -> Unit,
    onOpenHouse: () -> Unit,
    onOpenSolar: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    viewModel: HomeViewModel = koinViewModel(),
    inbox: NotificationInbox = koinInject(),
    historyViewModel: HistoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by historyViewModel.state.collectAsStateWithLifecycle()
    val inboxEntries by inbox.entries.collectAsStateWithLifecycle()
    val toLabel = remember(inboxEntries) { inboxEntries.count { it.needsLabel } }
    val now by rememberMinuteClock()
    // Only the winter heating card has a chart.
    if (HomeSection.HEATING_HERO in state.sections) HistoryAutoLoad(historyViewModel, setOf(HistoryPeriod.DAY))
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowToast -> Toast.makeText(context, effect.messageRes, Toast.LENGTH_SHORT).show()
                is HomeEffect.GoodnightIncomplete -> {
                    val names = effect.devices.joinToString(", ") { resources.getString(goodNightLabel(it)) }
                    Toast.makeText(context, resources.getString(R.string.goodnight_toast_failed, names), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    HomeContent(state, viewModel::onIntent, onOpenHeating, onOpenGarden, onOpenHouse, now, history = history, toLabel = toLabel, onOpenNotifications = onOpenNotifications, onOpenSolar = onOpenSolar)

    if (state.showDevicesOnDialog) DevicesOnDialog(state.devicesOnList) { viewModel.onIntent(HomeIntent.DismissDevicesOnDialog) }
    if (state.showUnlockConfirm) UnlockDialog(state.frontDoor, viewModel::onIntent)
}

@Composable
private fun HomeContent(
    state: HomeState,
    onIntent: (HomeIntent) -> Unit,
    onOpenHeating: () -> Unit,
    onOpenGarden: () -> Unit,
    onOpenHouse: () -> Unit,
    now: LocalDateTime,
    history: HistoryState = HistoryState(),
    toLabel: Int = 0,
    onOpenNotifications: () -> Unit = {},
    onOpenSolar: () -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Keys keep the scroll position anchored when a block above appears or disappears.
        animatedItem("header") { HomeHeader(state.connected, now, toLabel, onOpenNotifications) }
        state.alerts.forEach { alert -> animatedItem(alertKey(alert)) { HomeAlertBanner(alert) } }
        state.sections.forEach { section ->
            animatedItem(section.name) {
                when (section) {
                    HomeSection.HEATING_HERO -> HeatingHeroCard(state.heating, onOpenHeating, history)
                    HomeSection.GARDEN_HERO -> GardenHeroCard(state, onOpenGarden)
                    HomeSection.ROOM_TEMPS -> RoomTemps(state, showOutdoor = HomeSection.GARDEN_HERO !in state.sections)
                    HomeSection.SOLAR -> SolarCard(state.solar, onOpenSolar)
                    HomeSection.FRONT_DOOR -> FrontDoorRow(state, onIntent)
                    HomeSection.HEATING_ROW -> CompactRow(
                        icon = Icons.Outlined.LocalFireDepartment,
                        text = stringResource(R.string.home_heating_off_row),
                        onClick = onOpenHeating,
                        actionLabel = stringResource(R.string.home_heating_turn_on).takeIf { state.heating.online },
                        onAction = { onIntent(HomeIntent.TurnHeatingOn) },
                    )
                    HomeSection.SPRINKLERS_ROW -> CompactRow(
                        icon = Icons.Outlined.WaterDrop,
                        text = stringResource(R.string.home_sprinklers_off_row),
                        onClick = onOpenGarden,
                    )
                    HomeSection.DEVICES_ON_ROW -> CompactRow(
                        icon = Icons.Outlined.PowerSettingsNew,
                        text = stringResource(R.string.home_on_now, devicesOnText(state.devicesOnList)),
                        onClick = onOpenGarden,
                    )
                    HomeSection.GOODNIGHT -> CompactRow(
                        icon = Icons.Outlined.Bedtime,
                        text = stringResource(R.string.goodnight_title),
                        onClick = { onIntent(HomeIntent.ShowDevicesOnDialog) },
                        actionLabel = stringResource(R.string.home_goodnight_button),
                        onAction = { onIntent(HomeIntent.Goodnight) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(connected: Boolean, now: LocalDateTime, toLabel: Int = 0, onOpenNotifications: () -> Unit = {}) {
    val greeting = stringResource(
        when (now.hour) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..17 -> R.string.home_greeting_day
            else -> R.string.home_greeting_evening
        },
    )
    val date = now.format(HEADER_DATE).replaceFirstChar { it.titlecase(SR) }
    ScreenHeader(title = greeting, subtitle = date, horizontalPadding = 0.dp) {
        BadgedBox(
            badge = { if (toLabel > 0) Badge { Text(toLabel.toString()) } },
            modifier = Modifier.padding(end = 4.dp),
        ) {
            IconButton(onClick = onOpenNotifications) {
                Icon(Icons.Outlined.Notifications, contentDescription = stringResource(R.string.inbox_title))
            }
        }
        StatusChip(
            text = stringResource(if (connected) R.string.home_connected else R.string.home_disconnected),
            tone = if (connected) Tone.ACTIVE else Tone.DANGER,
        )
    }
}

private fun goodNightLabel(device: GoodNightDevice): Int = when (device) {
    GoodNightDevice.FOUNTAIN_PUMP -> R.string.garden_fountain_pump
    GoodNightDevice.FOUNTAIN_LIGHT -> R.string.garden_fountain_light
    GoodNightDevice.WATERING -> R.string.garden_sprinklers
    GoodNightDevice.NEON -> R.string.garden_led_strip
    GoodNightDevice.LAMP -> R.string.garden_bulb
    GoodNightDevice.POOL_PUMP -> R.string.home_pool_pump
    GoodNightDevice.POOL_HEATING -> R.string.home_pool_heating
}

private val SR = Locale.forLanguageTag("sr-Latn")
private val HEADER_DATE = DateTimeFormatter.ofPattern("EEEE, HH:mm", SR)

/**
 * The current time for the header ("subota, 21:35"), moved on at the start of every minute, so the
 * clock keeps going without other updates and the header recomposes once a minute at most.
 */
@Composable
private fun rememberMinuteClock(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val now = LocalDateTime.now()
        value = now
        delay(60_000L - now.second * 1_000L - now.nano / 1_000_000L)
    }
}

/** Stable per alert (not per reconnect attempt), so the list does not jump while it updates. */
private fun alertKey(alert: HomeAlert): String = when (alert) {
    is HomeAlert.NodeOffline -> "alert:offline:${alert.label}"
    else -> "alert:${alert::class.simpleName}"
}

@Composable
private fun HomeAlertBanner(alert: HomeAlert) {
    when (alert) {
        HomeAlert.NotConnected -> AlertBanner(
            Icons.Outlined.CloudOff,
            stringResource(R.string.home_alert_not_connected),
            Tone.DANGER,
            detail = stringResource(R.string.home_alert_not_connected_detail),
        )
        is HomeAlert.Reconnecting -> AlertBanner(
            Icons.Outlined.CloudOff,
            stringResource(R.string.home_alert_reconnecting),
            Tone.WARNING,
            detail = if (alert.attempt > 1) stringResource(R.string.home_alert_reconnecting_attempt, alert.attempt) else null,
        )
        is HomeAlert.NodeOffline -> AlertBanner(
            Icons.Outlined.WarningAmber,
            stringResource(if (alert.lastWill) R.string.home_alert_node_last_will else R.string.home_alert_node_offline, alert.label),
            Tone.WARNING,
        )
        is HomeAlert.HeatingSafeMode -> AlertBanner(
            Icons.Outlined.WarningAmber,
            stringResource(R.string.home_alert_safe_mode),
            Tone.WARNING,
            detail = alert.reason,
        )
    }
}

@Composable
private fun zoneLabel(id: String): String = when (id) {
    "ground" -> stringResource(R.string.home_room_ground)
    "upper" -> stringResource(R.string.home_room_upper)
    else -> id
}

@Composable
private fun HeatingHeroCard(heating: HeatingSummary, onOpen: () -> Unit, history: HistoryState = HistoryState()) {
    DashboardCard(onClick = onOpen) {
        CardHeader(Icons.Outlined.LocalFireDepartment, stringResource(R.string.home_heating))
        HeatPumpStatusLine(heating.status)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            heating.zones.ifEmpty { listOf(ZoneSummary("ground", NO_VALUE, null, false)) }.forEach { zone ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(zoneLabel(zone.id), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BigValue("${zone.roomTemp}°")
                    val detail = listOfNotNull(
                        zone.target?.let { stringResource(R.string.home_target, it) },
                        stringResource(R.string.home_demand).takeIf { zone.demand },
                    ).joinToString(" · ")
                    if (detail.isNotEmpty()) {
                        Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.home_flow, heating.flowTemp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RoomTrend(history)
    }
}

@Composable
private fun GardenHeroCard(state: HomeState, onOpen: () -> Unit) {
    DashboardCard(onClick = onOpen) {
        CardHeader(Icons.Outlined.Grass, stringResource(R.string.home_tab_garden)) {
            val running = state.sprinklerRunningZone
            when {
                running != null -> StatusChip(stringResource(R.string.home_sprinklers_running, running), Tone.ACTIVE)
                state.sprinklerAuto -> StatusChip(stringResource(R.string.home_sprinklers_auto), Tone.ACTIVE)
                else -> StatusChip(stringResource(R.string.home_sprinklers_manual), Tone.NEUTRAL)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.home_outdoor), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val stale = state.staleSince[Reading.OUTDOOR_TEMPERATURE]
                BigValue("${state.outdoorTemp}°", color = if (stale != null) staleValueColor() else Color.Unspecified)
                if (stale != null) Text(staleText(stale), style = MaterialTheme.typography.labelMedium, color = AppTheme.status.warning)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.home_next_watering), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigValue(if (state.sprinklerAuto) state.sprinklerStartTime else stringResource(R.string.home_sprinklers_manual_value))
            }
        }
    }
}

@Composable
private fun RoomTemps(state: HomeState, showOutdoor: Boolean) {
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        // In summer the yard card already shows the outdoor reading.
        val stale = state.staleSince
        if (showOutdoor) add { m -> StatTile(stringResource(R.string.home_outdoor), "${state.outdoorTemp}°", m, staleSince = stale[Reading.OUTDOOR_TEMPERATURE]) }
        add { m ->
            StatTile(
                stringResource(R.string.home_room_ground), "${state.groundTemp}°", m,
                detail = stringResource(R.string.home_humidity, state.groundHumidity), staleSince = stale[Reading.GROUND_TEMPERATURE],
            )
        }
        add { m ->
            StatTile(
                stringResource(R.string.home_room_upper), "${state.upperTemp}°", m,
                detail = stringResource(R.string.home_humidity, state.upperHumidity), staleSince = stale[Reading.UPPER_TEMPERATURE],
            )
        }
    }
    TileGrid(columns = adaptiveColumns(tiles.size), tiles = tiles)
}

/** "LED traka, pumpa bazena": every device here is in the yard, so the place is left out. */
private fun devicesOnText(devices: List<String>): String = devices
    .map { it.removeSuffix(" (dvorište)") }
    .mapIndexed { i, name -> if (i == 0 || name.startsWith("LED")) name else name.replaceFirstChar(Char::lowercase) }
    .joinToString(", ")

/** What the panels make now and made today, and whether the house takes from the grid or feeds it. */
@Composable
private fun SolarCard(solar: SolarSummary, onOpen: () -> Unit) {
    DashboardCard(onClick = onOpen) {
        CardHeader(Icons.Outlined.WbSunny, stringResource(R.string.solar_title)) {
            if (solar.alarm) StatusChip(stringResource(R.string.solar_alarms), Tone.DANGER) else solar.phase?.let { PhaseChip(it) }
        }
        val grid = solar.gridPower
        val gridLabel = when {
            grid == null -> R.string.solar_grid
            grid > GRID_IDLE_W -> R.string.home_solar_export
            grid < -GRID_IDLE_W -> R.string.home_solar_import
            else -> R.string.solar_grid_idle
        }
        TileGrid(
            columns = adaptiveColumns(3),
            tiles = listOf(
                { m -> SolarValue(stringResource(R.string.home_solar_now), power(solar.pvPower), m) },
                { m -> SolarValue(stringResource(R.string.solar_today), energy(solar.todayKwh), m) },
                { m -> SolarValue(stringResource(gridLabel), power(grid?.let(::abs)), m) },
            ),
        )
    }
}

@Composable
private fun SolarValue(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        // A small unit, so that three values fit side by side on a narrow phone ("38.40 kWh").
        val unit = MaterialTheme.typography.labelMedium.toSpanStyle()
        AnimatedText(value) {
            val text = buildAnnotatedString {
                append(it.substringBeforeLast(' '))
                if (' ' in it) withStyle(unit) { append(" " + it.substringAfterLast(' ')) }
            }
            Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** The lock, one tap (and a confirmation) away; the other devices are on their own tabs. */
@Composable
private fun FrontDoorRow(state: HomeState, onIntent: (HomeIntent) -> Unit) {
    val status = when {
        !state.doorNodeOnline -> stringResource(R.string.home_node_offline_tile)
        state.frontDoor.open -> stringResource(R.string.home_door_open)
        !state.frontDoor.readerOk -> stringResource(R.string.home_door_reader_down)
        else -> null
    }
    val unlock = { if (state.doorNodeOnline) onIntent(HomeIntent.RequestUnlockFrontDoor) }
    CompactRow(
        icon = Icons.Outlined.DoorFront,
        text = listOfNotNull(stringResource(R.string.home_front_door), status).joinToString(" · "),
        onClick = unlock,
        actionLabel = stringResource(R.string.home_unlock_confirm).takeIf { state.doorNodeOnline },
        onAction = unlock,
    )
}

@Composable
private fun DevicesOnDialog(devices: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        title = { Text(stringResource(R.string.home_devices_on)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (devices.isEmpty()) Text(stringResource(R.string.home_nothing_on)) else devices.forEach { Text(it) }
            }
        },
    )
}

@Composable
private fun UnlockDialog(door: FrontDoorUi, onIntent: (HomeIntent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onIntent(HomeIntent.DismissUnlockFrontDoor) },
        title = { Text(stringResource(R.string.home_unlock_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.home_unlock_text))
                if (!door.readerOk) Text(stringResource(R.string.home_door_reader_down_long), color = AppTheme.status.warning)
                door.lastAccess?.let {
                    Text(lastAccessText(it, door.lastAccessSecondsAgo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onIntent(HomeIntent.ConfirmUnlockFrontDoor) }) { Text(stringResource(R.string.home_unlock_confirm)) } },
        dismissButton = { OutlinedButton(onClick = { onIntent(HomeIntent.DismissUnlockFrontDoor) }) { Text(stringResource(R.string.home_cancel)) } },
    )
}

/** "Poslednji ulaz: Stefan (kartica), pre 12 min" / "Odbijena nepoznata kartica …3344, pre 2 min". */
@Composable
private fun lastAccessText(event: zhb.company.smart_home.domain.door.AccessEvent, secondsAgo: Long?): String {
    val who = when (event.method) {
        zhb.company.smart_home.domain.door.AccessMethod.TAG ->
            if (event.granted) stringResource(R.string.home_door_by_tag, event.name ?: "…${event.uidEnd.orEmpty()}")
            else stringResource(R.string.home_door_denied_tag, event.uidEnd.orEmpty())
        zhb.company.smart_home.domain.door.AccessMethod.BUTTON -> stringResource(R.string.home_door_by_button)
        zhb.company.smart_home.domain.door.AccessMethod.APP -> stringResource(R.string.home_door_by_app)
        zhb.company.smart_home.domain.door.AccessMethod.PHONE ->
            if (event.granted) stringResource(R.string.home_door_by_phone, event.name ?: "…${event.uidEnd.orEmpty()}")
            else stringResource(R.string.home_door_denied_phone, event.uidEnd.orEmpty())
        null -> stringResource(R.string.home_door_by_unknown)
    }
    val ago = secondsAgo?.let { stringResource(R.string.home_door_ago, zhb.company.smart_home.ui.format.Durations.compact(it)) }
    return stringResource(if (event.granted) R.string.home_door_last else R.string.home_door_last_denied, listOfNotNull(who, ago).joinToString(", "))
}

// ---- previews ------------------------------------------------------------------------------------

private val PreviewWinter = HomeState(
    connected = true,
    alerts = listOf(HomeAlert.NodeOffline("Ulazna vrata", lastWill = false)),
    sections = HomeLayout.sections(HomeSignals(true, false, false, devicesOn = true)),
    solar = SolarSummary(SolarPhase.STANDBY, 0.0, 20.05, -6270.0),
    heating = HeatingSummary(
        online = true, mainSwitch = true, pump = true, flowTemp = "34.3",
        status = zhb.company.smart_home.domain.heating.HeatPumpStatus.Running(minutes = 12, demand = true, minRunLeftMinutes = null),
        zones = listOf(ZoneSummary("ground", "21.5", "21.5", true)),
    ),
    outdoorTemp = "3.5", groundTemp = "21.5", groundHumidity = "45", upperTemp = "22.4", upperHumidity = "40",
    doorNodeOnline = false,
    devicesOnList = listOf("LED traka (dvorište)"),
)

private val PreviewSummer = HomeState(
    connected = true,
    sections = HomeLayout.sections(HomeSignals(false, true, false, devicesOn = true)),
    solar = SolarSummary(SolarPhase.PRODUCING, 6420.0, 38.4, 5130.0),
    heating = HeatingSummary(online = true, mainSwitch = false),
    outdoorTemp = "31.2", groundTemp = "25.1", groundHumidity = "52", upperTemp = "26.8", upperHumidity = "48",
    sprinklerAuto = true, sprinklerStartTime = "05:30",
    doorNodeOnline = true,
    devicesOnList = listOf("LED traka (dvorište)", "Pumpa bazena"),
)

@androidx.compose.ui.tooling.preview.Preview(name = "Home - winter", heightDp = 900)
@androidx.compose.ui.tooling.preview.Preview(name = "Home - winter, font 200%", heightDp = 1800, fontScale = 2f)
@Composable
private fun HomeWinterPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = false) {
        Surface { HomeContent(PreviewWinter, {}, {}, {}, {}, LocalDateTime.of(2026, 11, 19, 21, 35)) }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Home - summer (dark)", heightDp = 900, widthDp = 360)
@Composable
private fun HomeSummerPreview() {
    zhb.company.smart_home.ui.theme.SmartHomeTheme(darkTheme = true) {
        Surface { HomeContent(PreviewSummer, {}, {}, {}, {}, LocalDateTime.of(2027, 7, 10, 18, 10)) }
    }
}
