package zhb.company.smart_home.ui.wall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.garden.Node1Repository
import zhb.company.smart_home.data.garden.Node2Repository
import zhb.company.smart_home.data.garden.Node6Repository
import zhb.company.smart_home.data.heating.Node5Repository
import zhb.company.smart_home.data.history.HistoryDoc
import zhb.company.smart_home.data.history.HistoryPeriod
import zhb.company.smart_home.data.history.HistoryRepository
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.NodeStatus
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.solar.SolarRepository
import zhb.company.smart_home.data.wall.TabletBattery
import zhb.company.smart_home.data.wall.TabletReporter
import zhb.company.smart_home.data.wall.WallMode
import zhb.company.smart_home.data.wall.WallProblem
import zhb.company.smart_home.data.wall.WeatherRepository
import zhb.company.smart_home.domain.heating.HeatPumpStatus
import zhb.company.smart_home.domain.model.Reading
import zhb.company.smart_home.domain.model.SmartHomeState
import zhb.company.smart_home.domain.garden.NextStart
import zhb.company.smart_home.domain.wall.ActivityAdvice
import zhb.company.smart_home.domain.wall.ActivityAdvisor
import zhb.company.smart_home.domain.wall.AirQuality
import zhb.company.smart_home.domain.wall.Forecast
import zhb.company.smart_home.domain.wall.OutdoorNow
import zhb.company.smart_home.domain.wall.SunTimes
import zhb.company.smart_home.domain.wall.WallSolar
import zhb.company.smart_home.domain.wall.WeatherKind
import zhb.company.smart_home.domain.wall.FrostNotice
import zhb.company.smart_home.domain.wall.RainNotice
import zhb.company.smart_home.domain.wall.WeatherWarnings
import zhb.company.smart_home.domain.wall.HeatingDay
import zhb.company.smart_home.domain.wall.HeatingToday
import zhb.company.smart_home.ui.format.Readings
import zhb.company.smart_home.ui.system.NodeLabels

/** One room tile: temperature and humidity as shown, and since when it is stale (null = current). */
data class WallRoom(val name: Int, val temperature: String, val humidity: String, val staleSinceMs: Long?)

data class WallOutdoor(
    /** Measured by Node 2, "--" when missing. */
    val measured: String,
    val staleSinceMs: Long?,
)

data class WallHeating(
    val status: HeatPumpStatus,
    val flowTemp: String,
    val today: HeatingToday,
    /** Out of season the wall shows the yard instead of the heating. */
    val outOfSeason: Boolean,
)

data class WallYard(
    val neonOn: Boolean,
    val neonAt: String?,
    val lampOn: Boolean,
    val lampAt: String?,
    val fountainOn: Boolean?,
    val fountainAt: String?,
    val poolTemperature: String,
    val poolStaleSinceMs: Long?,
    /** Sprinklers (Node 1): a run is going on now. */
    val wateringNow: Boolean,
    /** Pool pump (Node 6) running. */
    val poolPump: Boolean = false,
    /** Automatic watering switched off, or paused (e.g. after rain). */
    val wateringOff: Boolean,
    val wateringPaused: Boolean,
    /** The next scheduled start, when there is one. */
    val nextWatering: NextStart?,
)

data class WallFooter(val nodesOnline: Int, val nodesTotal: Int, val connected: Boolean, val battery: TabletBattery?)

data class WallState(
    val nowMs: Long = System.currentTimeMillis(),
    val outdoor: WallOutdoor = WallOutdoor("--", null),
    val forecast: Forecast? = null,
    val rooms: List<WallRoom> = emptyList(),
    val heating: WallHeating? = null,
    val yard: WallYard? = null,
    val solar: WallSolar = WallSolar(),
    val footer: WallFooter = WallFooter(0, NodeLabels.ACTIVE.size, false, null),
    val problem: WallProblem? = null,
    val air: AirQuality? = null,
    /** Walk, run, bike: green, yellow or red now, with the main reason. */
    val activities: List<ActivityAdvice> = emptyList(),
    /** Rain or snow now or within the hour (15 minute forecast). */
    val rain: RainNotice? = null,
    /** Frost tonight, in the evening and at night only. */
    val frost: FrostNotice? = null,
)

/** Everything on the wall screen, refreshed by the house state and once a minute. */
class WallViewModel(
    mqtt: SmartHomeRepository,
    node1: Node1Repository,
    node2: Node2Repository,
    node5: Node5Repository,
    node6: Node6Repository,
    weather: WeatherRepository,
    reporter: TabletReporter,
    wallMode: WallMode,
    solar: SolarRepository,
    private val history: HistoryRepository,
) : ViewModel() {

    private val day = MutableStateFlow<HistoryDoc?>(null)
    private val month = MutableStateFlow<HistoryDoc?>(null)
    private val monthLoaded = MutableStateFlow(false)

    init {
        // The RPi writes the day history every 10 min; the month one hourly.
        viewModelScope.launch {
            while (isActive) {
                history.get(HistoryPeriod.DAY).onSuccess { day.value = it }
                history.get(HistoryPeriod.MONTH, maxAgeMs = 60 * 60_000L).onSuccess { month.value = it; monthLoaded.value = true }
                delay(HistoryRepository.MAX_AGE_MS)
            }
        }
    }

    private val minute: Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(60_000 - now % 60_000)
        }
    }

    private val house = combine(mqtt.state, mqtt.connectionState, node5.snapshot, minute) { s, c, h, now -> Quad(s, c, h, now) }
    private val yard = combine(node1.snapshot, node2.state, node6.state) { n1, n2, n6 -> Triple(n1, n2, n6) }
    // Only what the picture shows, so the readings every 10 s do not rebuild the whole wall.
    private val solarNow = combine(solar.state, solar.bridgeOnline, minute) { s, online, _ ->
        WallSolar.of(s, online, System.currentTimeMillis())
    }.distinctUntilChanged()

    private val extras = combine(
        combine(weather.forecast, weather.air) { f, a -> f to a },
        reporter.battery, wallMode.problem, day, combine(month, monthLoaded) { m, l -> m to l },
    ) { fa, b, p, d, m ->
        Extras(fa.first, b, p, d, m.first, m.second, fa.second)
    }

    val state: StateFlow<WallState> = combine(house, yard, extras, solarNow) { (home, conn, heat, now), (n1, n2, n6), x, sun ->
        val connected = conn is MqttConnectionState.Connected
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val nowTime = java.time.LocalTime.now(zone).let { "%02d:%02d".format(it.hour, it.minute) }

        val status = HeatPumpStatus.from(connected, heat.config, heat.live, heat.pump, heat.safeMode)
        val runningSince = (status as? HeatPumpStatus.Running)?.minutes?.let { now - it * 60_000 }
        val lastRunDay = HeatingDay.lastRunDay(x.month, zone)

        WallState(
            nowMs = now,
            outdoor = WallOutdoor(
                measured = Readings.temperature(home.temperatureOutdoor),
                staleSinceMs = home.staleSince(Reading.OUTDOOR_TEMPERATURE),
            ),
            forecast = x.forecast,
            rooms = rooms(home),
            heating = WallHeating(
                status = status,
                flowTemp = Readings.temperature(heat.live?.pipes?.supply),
                today = HeatingDay.today(x.day, dayStart, now, runningSince),
                outOfSeason = HeatingDay.outOfSeason(
                    mainSwitchOn = heat.config?.mainSwitch ?: heat.live?.mainSwitch,
                    running = heat.live?.pump == true,
                    lastRunDay = lastRunDay,
                    monthKnown = x.monthLoaded,
                    today = today,
                ),
            ),
            yard = WallYard(
                neonOn = n2?.neon == true,
                neonAt = n2?.today?.get("neon")?.on?.takeIf { it > nowTime },
                lampOn = n2?.lamp == true,
                lampAt = n2?.today?.get("lamp")?.on?.takeIf { it > nowTime },
                fountainOn = n1.state?.fountain?.pump,
                fountainAt = n1.state?.fountain?.today?.get("pump")?.on?.takeIf { it > nowTime },
                poolTemperature = Readings.temperature(home.temperaturePool),
                poolStaleSinceMs = home.staleSince(Reading.POOL_TEMPERATURE),
                wateringNow = n1.state?.run != null,
                poolPump = n6?.pump == true,
                wateringOff = n1.state?.auto == false,
                wateringPaused = n1.state?.paused == true,
                nextWatering = n1.state?.next,
            ),
            solar = sun,
            footer = WallFooter(
                nodesOnline = NodeLabels.ACTIVE.count { home.nodeStatus(it) == NodeStatus.ONLINE },
                nodesTotal = NodeLabels.ACTIVE.size,
                connected = connected,
                battery = x.battery,
            ),
            problem = x.problem,
            air = x.air,
            activities = activities(home, x.forecast, x.air, now),
            rain = x.forecast?.let { WeatherWarnings.rain(it, now) },
            frost = x.forecast?.let { WeatherWarnings.frost(it, now, zone) },
        )
    }
        // Built off the main thread: every house update (MQTT) recomputes it, and the tablet is slow.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WallState())

    private fun rooms(home: SmartHomeState): List<WallRoom> = listOf(
        WallRoom(R_UPPER, Readings.temperature(home.temperatureLivingRoomUp), Readings.percent(home.humidityLivingRoomUp), home.staleSince(Reading.UPPER_TEMPERATURE)),
        WallRoom(R_GROUND, Readings.temperature(home.temperatureLivingRoomDown), Readings.percent(home.humidityLivingRoomDown), home.staleSince(Reading.GROUND_TEMPERATURE)),
    )

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
    /** The inputs of [ActivityAdvisor]: the measured temperature when there is one, the rest from the forecast. */
    private fun activities(home: SmartHomeState, forecast: Forecast?, air: AirQuality?, now: Long): List<ActivityAdvice> {
        if (forecast == null && air == null) return emptyList()
        val hours = forecast?.nextHours(now, 3).orEmpty()
        val zone = ZoneId.systemDefault()
        val sun = SunTimes.of(LocalDate.now(zone), zone)
        val daylight = sun == null || now in sun.sunrise.toInstant().toEpochMilli()..sun.sunset.toInstant().toEpochMilli()
        return ActivityAdvisor.advise(
            OutdoorNow(
                temperature = home.temperatureOutdoor.toDoubleOrNull() ?: forecast?.currentTemperature,
                windKmh = forecast?.windKmh,
                gustsKmh = forecast?.windGustsKmh,
                rainNowMm = hours.firstOrNull()?.precipitationMm,
                rainNext2hMm = hours.drop(1).takeIf { it.isNotEmpty() }?.sumOf { it.precipitationMm },
                snow = forecast?.currentKind == WeatherKind.SNOW,
                eaqi = air?.eaqi,
                uvIndex = air?.uvIndex,
                daylight = daylight,
            ),
        )
    }

    private data class Extras(
        val forecast: Forecast?,
        val battery: TabletBattery?,
        val problem: WallProblem?,
        val day: HistoryDoc?,
        val month: HistoryDoc?,
        val monthLoaded: Boolean,
        val air: AirQuality?,
    )

    private companion object {
        val R_UPPER = zhb.company.smart_home.R.string.wall_room_upper
        val R_GROUND = zhb.company.smart_home.R.string.wall_room_ground
    }
}
