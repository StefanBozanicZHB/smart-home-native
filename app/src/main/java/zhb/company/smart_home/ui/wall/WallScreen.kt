package zhb.company.smart_home.ui.wall

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsBike
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Fence
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import zhb.company.smart_home.data.wall.RadioPlayer
import zhb.company.smart_home.data.wall.NewsReader
import zhb.company.smart_home.data.wall.NewsState
import zhb.company.smart_home.data.wall.VoiceControl
import zhb.company.smart_home.data.wall.WallAlert
import zhb.company.smart_home.data.wall.WallAlerts
import zhb.company.smart_home.domain.door.AccessMethod
import zhb.company.smart_home.data.wall.WallActions
import zhb.company.smart_home.domain.wall.VoiceCommand
import zhb.company.smart_home.data.wall.VoiceState
import zhb.company.smart_home.data.wall.RadioStations
import kotlin.math.roundToInt
import zhb.company.smart_home.R
import zhb.company.smart_home.data.wall.WallProblem
import zhb.company.smart_home.data.wall.WeatherRepository
import zhb.company.smart_home.domain.heating.HeatPumpStatus
import zhb.company.smart_home.domain.wall.Activity
import zhb.company.smart_home.domain.wall.ActivityAdvice
import zhb.company.smart_home.domain.wall.AirLevel
import zhb.company.smart_home.domain.wall.AirQuality
import zhb.company.smart_home.domain.wall.Fitness
import zhb.company.smart_home.domain.wall.Forecast
import zhb.company.smart_home.domain.wall.MoonPhase
import zhb.company.smart_home.domain.wall.FrostNotice
import zhb.company.smart_home.domain.wall.RainNotice
import zhb.company.smart_home.domain.wall.MoonPhaseName
import zhb.company.smart_home.domain.wall.MoonTimes
import zhb.company.smart_home.domain.wall.SunTimes
import zhb.company.smart_home.domain.wall.WallSolar
import zhb.company.smart_home.domain.wall.WeatherKind
import zhb.company.smart_home.ui.format.NO_VALUE
import zhb.company.smart_home.ui.format.Readings
import zhb.company.smart_home.ui.components.AnimatedNumber

/**
 * The wall display (`docs/wall_display.md`): the time first, then the forecast and the house.
 * Landscape, laid out for a 960x600 dp tablet. [onOpenApp] goes to the normal screens.
 */
@Composable
fun WallScreen(darkTheme: Boolean, night: Boolean, onOpenApp: () -> Unit, viewModel: WallViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = if (darkTheme) WallColors.Dark else WallColors.Light
    // Roboto Condensed for every text on the wall (the system font, nothing to bundle); latin script.
    CompositionLocalProvider(
        LocalWallColors provides colors,
        androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(fontFamily = Condensed)),
    ) {
        Box(Modifier.fillMaxSize().background(colors.bg)) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(5f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClockPanel()
                    WeatherPanel(state.forecast, state.outdoor, state.nowMs, state.air, state.activities, state.rain, state.frost, Modifier.weight(1f))
                }
                Column(Modifier.weight(6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoomsPanel(state.rooms)
                    // Winter: the heating; out of season (summer) the yard, pool and sprinklers.
                    val heating = state.heating
                    if (heating != null && !heating.outOfSeason) HeatingPanel(heating, state.nowMs)
                    else YardPanel(state.yard, Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioPanel(Modifier.weight(1f).fillMaxHeight())
                        SunPanel(
                            yardLights = state.yard?.let { it.neonOn || it.lampOn } == true,
                            heating = state.heating?.status is HeatPumpStatus.Running,
                            fountain = state.yard?.fountainOn == true,
                            poolPump = state.yard?.poolPump == true,
                            sprinklers = state.yard?.wateringNow == true,
                            solar = state.solar,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    Footer(state, onOpenApp)
                }
            }
            // Night: everything a little darker on top of the low window brightness.
            if (night) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            AlertsOverlay(Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        }
    }
}

// ---------------------------------------------------------------- building blocks

@Composable
private fun Panel(modifier: Modifier = Modifier, padding: Int = 14, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalWallColors.current
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.panel)
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(horizontal = (padding + 2).dp, vertical = padding.dp),
        content = content,
    )
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        color = LocalWallColors.current.muted,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        maxLines = 1,
    )
}

@Composable
private fun Head(label: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier.border(1.dp, color, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 2.dp),
    )
}

/** A label and value row with a thin line above it (none above the first). */
@Composable
private fun KeyValue(key: String, value: String, first: Boolean, valueColor: Color = LocalWallColors.current.fg) {
    val c = LocalWallColors.current
    if (!first) Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(key, color = c.muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            AnimatedNumber(value, Alignment.CenterEnd) {
                Text(it, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Big(text: String, size: TextUnit, color: Color = LocalWallColors.current.fg, unit: String? = null, light: Boolean = false) {
    val c = LocalWallColors.current
    // A degree sign sits up at the top of the digits, like a superscript; other units on the baseline.
    val superscript = unit == "°"
    Row(verticalAlignment = if (superscript) Alignment.Top else Alignment.Bottom) {
        AnimatedNumber(text) { Text(it, color = color, style = TextStyle(fontFamily = if (light) CondensedLight else Condensed, fontSize = size, lineHeight = size)) }
        if (unit != null) {
            Text(
                unit,
                color = c.muted,
                style = TextStyle(fontFamily = Condensed, fontSize = size * if (superscript) 0.55f else 0.45f, lineHeight = size * 0.55f),
                modifier = if (superscript) Modifier.padding(start = 1.dp) else Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- left: clock

/** The clock panel; only the digits change every second, the date once a day. */
@Composable
private fun ClockPanel() {
    Panel(Modifier.fillMaxWidth(), padding = 10) {
        ClockDigits()
        DateLine()
    }
}

/** The only part that recomposes every second. */
@Composable
private fun ClockDigits() {
    val c = LocalWallColors.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000 - now % 1_000)
        }
    }
    val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${time.hour}:${two(time.minute)}", color = c.fg, style = ClockStyle)
        Text(two(time.second), color = c.muted, style = SecondsStyle, modifier = Modifier.padding(start = 8.dp, bottom = 14.dp))
    }
}

/** Weekday, day, month and year; re-checked every minute, recomposed only when the day changes. */
@Composable
private fun DateLine() {
    val c = LocalWallColors.current
    var date by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            date = LocalDate.now()
        }
    }
    val weekdays = stringArrayResource(R.array.wall_weekdays)
    val months = stringArrayResource(R.array.wall_months)
    Text(
        "${weekdays[date.dayOfWeek.value % 7]}, ${date.dayOfMonth}. ${months[date.monthValue - 1]} ${date.year}.",
        color = c.fg,
        fontSize = 20.sp,
        modifier = Modifier.padding(bottom = 2.dp),
    )
}

private val ClockStyle = TextStyle(fontFamily = CondensedLight, fontSize = 116.sp, lineHeight = 116.sp)
private val SecondsStyle = TextStyle(fontFamily = Condensed, fontSize = 30.sp)

/** Two digits without String.format (a Formatter per call): 7 → "07". */
private fun two(n: Int) = if (n < 10) "0$n" else n.toString()

private fun hm(t: ZonedDateTime) = "${t.hour}:${two(t.minute)}"

private fun hm(ms: Long) = hm(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

// ---------------------------------------------------------------- left: outside and forecast

@Composable
private fun WeatherPanel(
    forecast: Forecast?,
    outdoor: WallOutdoor,
    nowMs: Long,
    air: AirQuality?,
    activities: List<ActivityAdvice>,
    rain: RainNotice?,
    frost: FrostNotice?,
    modifier: Modifier,
) {
    val c = LocalWallColors.current
    val today = LocalDate.now()
    Panel(modifier.fillMaxWidth()) {
        // No title: the space goes to the hourly chart. The source is named in the status strip.
        val forecastAge = forecast?.let { nowMs - it.fetchedMs }?.takeIf { it > WeatherRepository.OLD_MS }
        Row(verticalAlignment = Alignment.CenterVertically) {
            forecast?.currentKind?.let { WeatherIcon(it, Modifier.size(50.dp)) }
            Spacer(Modifier.width(12.dp))
            val measured = outdoor.measured != NO_VALUE
            if (measured) {
                Big("${outdoor.measured}°", 56.sp, color = if (outdoor.staleSinceMs != null) c.muted else c.fg)
            } else {
                // No reading from Node 2: a dash, and the forecast's temperature in muted text.
                Row(verticalAlignment = Alignment.Bottom) {
                    Big("–", 56.sp)
                    forecast?.currentTemperature?.let {
                        Text(" ${Readings.temperature(it)}°", color = c.muted, style = TextStyle(fontFamily = Condensed, fontSize = 26.sp), modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                forecast?.currentKind?.let { Text(weatherText(it), color = c.fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                val parts = buildList {
                    // Only an old reading is worth a word; a fresh one needs no label.
                    if (outdoor.staleSinceMs != null) add(stringResource(R.string.wall_measured_stale, hm(outdoor.staleSinceMs)))
                }
                if (parts.isNotEmpty()) Text(parts.joinToString(" · "), color = c.muted, fontSize = 12.sp, maxLines = 2)
                // Rain within the hour and frost tonight, in the cool colour (a hard frost stands out).
                rain?.let { Text(rainText(it), color = c.cool, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                frost?.let { Text(frostText(it), color = if (it.hard) c.accent else c.cool, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                // Only when the forecast could not be refreshed for a while.
                forecastAge?.let { Text(stringResource(R.string.wall_forecast_old, it / 3_600_000), color = c.accent, fontSize = 12.sp, maxLines = 1) }
            }
            forecast?.windKmh?.let { WindBlock(it, forecast.windDirection, forecast.windGustsKmh) }
        }
        if (air != null || activities.isNotEmpty()) AirAndActivities(air, activities)
        if (forecast == null) {
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.wall_forecast_none), color = c.muted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            return@Panel
        }
        val hour = nowMs / Forecast.HOUR_MS
        val hours = remember(forecast, hour) { forecast.nextHours(hour * Forecast.HOUR_MS) }
        HourlyChart(hours, stringResource(R.string.wall_now), Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp))
        Spacer(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(c.line))
        val shortDays = stringArrayResource(R.array.wall_weekdays_short)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            forecast.daysFrom(today).forEach { d ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (d.date == today) stringResource(R.string.wall_today) else shortDays[d.date.dayOfWeek.value % 7],
                        color = c.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    )
                    WeatherIcon(d.kind, Modifier.padding(vertical = 2.dp).size(30.dp))
                    Row {
                        Text("${Math.round(d.max)}° ", color = c.fg, style = TextStyle(fontFamily = Condensed, fontSize = 17.sp))
                        Text("${Math.round(d.min)}°", color = c.muted, style = TextStyle(fontFamily = Condensed, fontSize = 17.sp))
                    }
                    Text(
                        if (d.precipitationMm >= 0.5) stringResource(R.string.wall_rain_mm, Math.round(d.precipitationMm)) else "",
                        color = c.cool, fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

/** Wind on its own, large enough to read across the room: speed, where it comes from, gusts. */
@Composable
private fun WindBlock(kmh: Double, direction: Double?, gusts: Double?) {
    val c = LocalWallColors.current
    val directions = stringArrayResource(R.array.wall_wind_directions)
    Column(horizontalAlignment = Alignment.End) {
        Text(stringResource(R.string.wall_wind_label), color = c.muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Big("${Math.round(kmh)}", 30.sp, color = if (kmh >= WIND_STRONG_KMH) c.accent else c.fg, unit = " km/h")
            direction?.let {
                // An arrow where the wind blows to; the compass name for screen readers.
                WindArrow(
                    it, c.fg,
                    Modifier.padding(start = 6.dp, bottom = 4.dp).size(22.dp)
                        .semantics { contentDescription = directions[((it / 45.0).roundToInt() % 8 + 8) % 8] },
                )
            }
        }
        gusts?.takeIf { it >= kmh + 5 }?.let {
            Text(stringResource(R.string.wall_wind_gusts, Math.round(it)), color = if (it >= WIND_STRONG_KMH) c.accent else c.muted, fontSize = 12.sp)
        }
    }
}

/** Air quality (EAQI band, PM2.5, PM10) and whether it is a time for a walk, a run or a ride. */
@Composable
private fun AirAndActivities(air: AirQuality?, activities: List<ActivityAdvice>) {
    val c = LocalWallColors.current
    val levels = stringArrayResource(R.array.wall_air_levels)
    val reasons = stringArrayResource(R.array.wall_activity_reasons)
    val names = stringArrayResource(R.array.wall_activities)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val level = air?.level
            Row(verticalAlignment = Alignment.Bottom) {
                Text(stringResource(R.string.wall_air) + " ", color = c.muted, fontSize = 13.sp)
                Text(
                    level?.let { levels[it.ordinal] } ?: NO_VALUE,
                    color = when (level) {
                        null -> c.muted
                        AirLevel.GOOD, AirLevel.FAIR -> c.ok
                        AirLevel.MODERATE -> c.accent
                        else -> c.bad
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            if (air != null) {
                Text(
                    listOfNotNull(
                        air.pm25?.let { "PM2.5 ${Math.round(it)}" },
                        air.pm10?.let { "PM10 ${Math.round(it)}" },
                        air.eaqi?.let { "EAQI $it" },
                    ).joinToString(" · "),
                    color = c.muted, fontSize = 11.sp, maxLines = 1,
                )
            }
        }
        activities.forEach { a ->
            val color = when (a.fitness) {
                Fitness.GOOD -> c.ok
                Fitness.FAIR -> c.accent
                Fitness.BAD -> c.bad
            }
            // As wide as its word, so the last one ends at the same edge as the wind above.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    when (a.activity) {
                        Activity.WALK -> Icons.AutoMirrored.Outlined.DirectionsWalk
                        Activity.RUN -> Icons.AutoMirrored.Outlined.DirectionsRun
                        Activity.BIKE -> Icons.AutoMirrored.Outlined.DirectionsBike
                    },
                    contentDescription = names[a.activity.ordinal],
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
                Text(a.reason?.let { reasons[it.ordinal] } ?: stringResource(R.string.wall_activity_ok), color = color, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 1)
            }
        }
    }
}

/** From about 40 km/h the wind is worth noticing (moves branches, garden furniture). */
private const val WIND_STRONG_KMH = 40.0

@Composable
private fun weatherText(kind: WeatherKind): String = stringResource(
    when (kind) {
        WeatherKind.CLEAR -> R.string.wall_weather_clear
        WeatherKind.PARTLY -> R.string.wall_weather_partly
        WeatherKind.CLOUDY -> R.string.wall_weather_cloudy
        WeatherKind.FOG -> R.string.wall_weather_fog
        WeatherKind.DRIZZLE -> R.string.wall_weather_drizzle
        WeatherKind.RAIN -> R.string.wall_weather_rain
        WeatherKind.SHOWERS -> R.string.wall_weather_showers
        WeatherKind.SNOW -> R.string.wall_weather_snow
        WeatherKind.THUNDER -> R.string.wall_weather_thunder
    },
)

// ---------------------------------------------------------------- right: rooms

@Composable
private fun RoomsPanel(rooms: List<WallRoom>) {
    val c = LocalWallColors.current
    // No "Sobe" title: the room names say it, and the space goes to the panels below.
    Panel(Modifier.fillMaxWidth(), padding = 12) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            rooms.forEach { room ->
                Column(Modifier.weight(1f)) {
                    Label(stringResource(room.name))
                    val stale = room.staleSinceMs != null
                    val valueColor = if (stale) c.muted else c.fg
                    // Humidity large too (in winter the heating dries the air), a step below the temperature.
                    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Big(room.temperature, 40.sp, color = valueColor, unit = "°")
                        Big(room.humidity, 28.sp, color = valueColor, unit = " %")
                    }
                    val comfort = humidityComfort(room.humidity)
                    Text(
                        if (stale) stringResource(R.string.wall_stale_since, hm(room.staleSinceMs!!))
                        else comfort?.let { stringResource(it.first) }.orEmpty(),
                        color = if (stale) c.accent else comfort?.second ?: c.muted,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Indoor humidity in words: below 35 % dry, above 60 % humid (common comfort range for a home). */
@Composable
private fun humidityComfort(humidity: String): Pair<Int, Color>? {
    val c = LocalWallColors.current
    val h = humidity.toIntOrNull() ?: return null
    return when {
        h < 35 -> R.string.wall_humidity_dry to c.accent
        h > 60 -> R.string.wall_humidity_wet to c.cool
        else -> R.string.wall_humidity_ok to c.ok
    }
}

// ---------------------------------------------------------------- right: sun

/** Sunrise and sunset large, the day length, and how long until the next one. Updated every minute. */
@Composable
private fun SunPanel(
    yardLights: Boolean,
    heating: Boolean,
    fountain: Boolean,
    poolPump: Boolean,
    sprinklers: Boolean,
    solar: WallSolar,
    modifier: Modifier,
    radio: RadioPlayer = koinInject(),
) {
    val c = LocalWallColors.current
    val radioPlaying = radio.state.collectAsStateWithLifecycle().value.playing
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000)
        }
    }
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val sun = remember(date) { SunTimes.of(date, zone) }
    val yesterday = remember(date) { SunTimes.of(date.minusDays(1), zone) }
    val tomorrow = remember(date) { SunTimes.of(date.plusDays(1), zone) }
    val moon = remember(now / 3_600_000) { MoonPhase.at(now) }
    // The Moon's rise and set, recomputed every 10 minutes.
    val moonPath = remember(now / 600_000) { MoonTimes.window(now).let { SkyPath(it.riseMs, it.setMs) } }
    val phases = stringArrayResource(R.array.wall_moon_phases)
    if (sun == null) {
        Panel(modifier, padding = 12) { Head(stringResource(R.string.wall_sun)) }
        return
    }
    val rise = sun.sunrise.toInstant().toEpochMilli()
    val set = sun.sunset.toInstant().toEpochMilli()
    val night = now !in rise..set
    val sunPath = SkyPath(rise, set)
    val twilight = (1f - minOf(kotlin.math.abs(now - rise), kotlin.math.abs(now - set)) / TWILIGHT_MS.toFloat()).coerceIn(0f, 1f)
    val scene = SkyScene(
        nowMs = now,
        night = night,
        main = if (night) moonPath else sunPath,
        moon = moon,
        dayMoon = if (night) null else moonPath,
        twilight = twilight,
        yardLights = yardLights,
        heating = heating,
        fountain = fountain,
        radio = radioPlaying,
        poolPump = poolPump,
        sprinklers = sprinklers,
        solar = solar,
    )
    Panel(modifier, padding = 12) {
        Head(stringResource(R.string.wall_sun)) {
            MoonIcon(moon, Modifier.size(16.dp))
            // By day the phase; at night the Moon on the arc shows it, so the header looks ahead.
            val (next, days) = moon.next
            Text(
                " " + if (!night) phases[moon.name.ordinal] + " · " + Math.round(moon.illumination * 100) + " %"
                else nextPhaseText(next, days),
                color = c.muted, fontSize = 12.sp, maxLines = 1,
            )
        }
        SkyArc(scene, Modifier.fillMaxWidth().weight(1f))
        if (!night) {
            ArcTimes(hm(sun.sunrise), c.accent, stringResource(R.string.wall_sun_sets_in, untilText(set - now)), hm(sun.sunset), c.warm)
            DayLength(sun.dayLength.toMinutes(), yesterday?.dayLength?.toMinutes())
        } else {
            val w = moonPath
            ArcTimes(
                w.riseMs?.let(::hm) ?: NO_VALUE, c.fg,
                when {
                    w.isUp(now) && w.setMs != null -> stringResource(R.string.wall_moon_sets_in, untilText(w.setMs - now))
                    w.riseMs != null && w.riseMs > now -> stringResource(R.string.wall_moon_rises_in, untilText(w.riseMs - now))
                    else -> ""
                },
                w.setMs?.let(::hm) ?: NO_VALUE, c.muted,
            )
            val nextSunrise = if (now < rise) sun.sunrise else tomorrow?.sunrise
            SmallCentered(nextSunrise?.let { stringResource(R.string.wall_sunrise_at, hm(it)) }.orEmpty())
        }
    }
}

/** How close sunrise or sunset has to be for the warm twilight sky. */
private const val TWILIGHT_MS = 45 * 60_000L

/** "dan traje 8 h 51 min · +1 min od juče", the change green while the days grow. */
@Composable
private fun DayLength(minutes: Long, yesterdayMinutes: Long?) {
    val c = LocalWallColors.current
    val change = yesterdayMinutes?.let { minutes - it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.wall_day_length, minutes / 60, minutes % 60), color = c.muted, fontSize = 12.sp)
        if (change != null) {
            Text(
                " · " + stringResource(R.string.wall_day_change, if (change > 0) "+$change" else "$change"),
                color = if (change > 0) c.ok else c.muted, fontSize = 12.sp,
            )
        }
    }
}

/** "pun mesec za 9 dana", "mlad mesec sutra", "pun mesec danas". */
@Composable
private fun nextPhaseText(next: MoonPhaseName, days: Double): String {
    val name = stringResource(if (next == MoonPhaseName.FULL) R.string.wall_moon_full else R.string.wall_moon_new)
    val d = Math.round(days).toInt()
    return when {
        d <= 0 -> stringResource(R.string.wall_moon_today, name)
        d == 1 -> stringResource(R.string.wall_moon_tomorrow, name)
        else -> pluralStringResource(R.plurals.wall_moon_in_days, d, name, d)
    }
}

/** Rise time, a sentence in the middle, set time, under the arc. */
@Composable
private fun ArcTimes(rise: String, riseColor: Color, middle: String, set: String, setColor: Color) {
    val c = LocalWallColors.current
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
        Big(rise, 24.sp, color = riseColor)
        Text(
            middle, color = c.fg, fontSize = 12.sp, lineHeight = 13.sp, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).padding(bottom = 2.dp),
        )
        Big(set, 24.sp, color = setColor)
    }
}

@Composable
private fun SmallCentered(text: String) {
    Text(
        text, color = LocalWallColors.current.muted, fontSize = 12.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "1 h 5 min", "45 min"; a number never parts from its unit at a line break. */
private fun untilText(ms: Long): String {
    val minutes = (ms + 59_999) / 60_000
    return if (minutes >= 60) "${minutes / 60}\u00A0h ${minutes % 60}\u00A0min" else "$minutes\u00A0min"
}

// ---------------------------------------------------------------- right: heating

@Composable
private fun HeatingPanel(h: WallHeating, nowMs: Long) {
    val c = LocalWallColors.current
    val zone = ZoneId.systemDefault()
    val dayStart = remember(nowMs / 3_600_000) { LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli() }
    Panel(Modifier.fillMaxWidth()) {
        Head(stringResource(R.string.wall_heating)) {
            when (val s = h.status) {
                is HeatPumpStatus.Running -> Pill(
                    s.minutes?.let { stringResource(R.string.wall_heating_running_for, it) } ?: stringResource(R.string.wall_heating_running),
                    c.warm,
                )
                is HeatPumpStatus.SafeMode -> Pill(stringResource(R.string.wall_heating_safe), c.accent)
                HeatPumpStatus.Unknown -> Pill(NO_VALUE, c.muted)
                else -> Pill(stringResource(R.string.wall_heating_idle), c.ok)
            }
        }
        val total = h.today.totalMinutes
        Row(verticalAlignment = Alignment.Bottom) {
            Big(if (total >= 60) "${total / 60} h ${total % 60}" else "$total", 34.sp)
            Text(
                " " + stringResource(R.string.wall_heating_min_today),
                color = c.muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 3.dp),
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.padding(bottom = 4.dp)) {
                Text(pluralStringResource(R.plurals.wall_heating_cycles, h.today.cycles, h.today.cycles) + " · ", color = c.muted, fontSize = 13.sp)
                AnimatedNumber(stringResource(R.string.wall_heating_flow, h.flowTemp)) { Text(it, color = c.muted, fontSize = 13.sp) }
            }
        }
        RunStrip(h.today.runs, dayStart, nowMs, Modifier.padding(top = 10.dp).fillMaxWidth().height(20.dp).clip(RoundedCornerShape(5.dp)))
        // Each hour under its place on the strip (equal columns would pull 6 and 18 towards the middle).
        Box(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            listOf(0, 6, 12, 18, 24).forEach { h ->
                Text("$h", color = c.muted, fontSize = 11.sp, modifier = Modifier.align(BiasAlignment(h / 12f - 1f, 0f)))
            }
        }
    }
}

/** "07:52" today, "juče 18:05", or "24. 11. 18:05". */
@Composable
private fun dayTime(ms: Long, nowMs: Long): String {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(ms).atZone(zone)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val time = "${two(at.hour)}:${two(at.minute)}"
    return when (at.toLocalDate()) {
        today -> time
        today.minusDays(1) -> stringResource(R.string.wall_yesterday, time)
        else -> "${at.dayOfMonth}. ${at.monthValue}. $time"
    }
}

// ---------------------------------------------------------------- right: yard

@Composable
private fun YardPanel(yard: WallYard?, modifier: Modifier) {
    val c = LocalWallColors.current
    Panel(modifier) {
        Head(stringResource(R.string.wall_yard))
        if (yard == null) return@Panel
        @Composable
        fun light(on: Boolean, at: String?) = when {
            on -> stringResource(R.string.wall_on)
            at != null -> at
            else -> NO_VALUE
        }
        val lights = "${light(yard.neonOn, yard.neonAt)} / ${light(yard.lampOn, yard.lampAt)}"
        KeyValue(stringResource(R.string.wall_yard_lights), lights, first = true)
        KeyValue(
            stringResource(R.string.wall_yard_fountain),
            when {
                yard.fountainOn == true -> stringResource(R.string.wall_on)
                yard.fountainAt != null -> stringResource(R.string.wall_yard_starts_at, yard.fountainAt)
                yard.fountainOn == false -> stringResource(R.string.wall_off)
                else -> NO_VALUE
            },
            first = false,
        )
        KeyValue(
            stringResource(R.string.wall_yard_sprinklers),
            when {
                yard.wateringNow -> stringResource(R.string.wall_sprinklers_now)
                yard.wateringOff -> stringResource(R.string.wall_off)
                yard.wateringPaused -> stringResource(R.string.wall_sprinklers_paused)
                yard.nextWatering != null -> when (yard.nextWatering.inDays) {
                    0 -> stringResource(R.string.wall_sprinklers_today, yard.nextWatering.time)
                    1 -> stringResource(R.string.wall_sprinklers_tomorrow, yard.nextWatering.time)
                    else -> pluralStringResource(R.plurals.irrigation_next_in_days, yard.nextWatering.inDays, yard.nextWatering.inDays, yard.nextWatering.time)
                }
                else -> NO_VALUE
            },
            first = false,
            valueColor = if (yard.wateringNow) c.cool else c.fg,
        )
        KeyValue(
            stringResource(R.string.wall_yard_pool),
            if (yard.poolTemperature == NO_VALUE) NO_VALUE else "${yard.poolTemperature}°",
            first = false,
            valueColor = if (yard.poolStaleSinceMs != null) c.muted else c.fg,
        )
    }
}

// ---------------------------------------------------------------- right: radio

/** Internet radio: station buttons, play/pause, media volume down/up and what is playing. */
@Composable
private fun RadioPanel(
    modifier: Modifier,
    radio: RadioPlayer = koinInject(),
    voice: VoiceControl = koinInject(),
    news: NewsReader = koinInject(),
    actions: WallActions = koinInject(),
) {
    val c = LocalWallColors.current
    val r by radio.state.collectAsStateWithLifecycle()
    val v by voice.state.collectAsStateWithLifecycle()
    val n by news.state.collectAsStateWithLifecycle()
    // Once per showing: the volume may have been changed with the tablet's buttons.
    SideEffect(Unit) { radio.refreshVolume() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val askMic = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice.listen() else voice.permissionDenied()
    }
    fun onMic() {
        when {
            v is VoiceState.Listening -> voice.cancel()
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED -> voice.listen()
            else -> askMic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    Panel(modifier, padding = 10) {
        // Three stations per row; the panel has room for two rows.
        RadioStations.ALL.chunked(3).forEachIndexed { row, stations ->
            Row(Modifier.fillMaxWidth().padding(top = if (row == 0) 0.dp else 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                stations.forEach { st ->
                    val selected = r.station?.id == st.id && r.playing
                    Text(
                        st.name,
                        color = if (selected) c.bg else c.fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) c.accent else Color.Transparent)
                            .border(1.dp, if (selected) c.accent else c.line, RoundedCornerShape(50))
                            .clickable { actions.execute(if (selected) VoiceCommand.Pause else VoiceCommand.PlayStation(st.id)) }
                            .padding(vertical = 7.dp),
                    )
                }
                // Keep the buttons the same width in a shorter last row.
                repeat(3 - stations.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        // News: the RTS headlines read aloud (the radio pauses meanwhile).
        val reading = news.isActive
        Row(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(if (reading) c.cool else Color.Transparent)
                .border(1.dp, if (reading) c.cool else c.line, RoundedCornerShape(50))
                .clickable { actions.execute(VoiceCommand.News) }
                .padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Newspaper, contentDescription = null, tint = if (reading) c.bg else c.fg, modifier = Modifier.size(16.dp))
            Text(
                " " + stringResource(if (reading) R.string.wall_news_stop else R.string.wall_news),
                color = if (reading) c.bg else c.fg,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.execute(if (r.playing) VoiceCommand.Pause else VoiceCommand.Resume) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (r.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (r.playing) R.string.wall_radio_pause else R.string.wall_radio_play),
                    tint = if (r.playing) c.accent else c.fg,
                    modifier = Modifier.size(34.dp),
                )
            }
            val listening = v is VoiceState.Listening
            IconButton(onClick = ::onMic, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = stringResource(R.string.wall_voice_listen),
                    tint = if (listening) c.bg else c.fg,
                    modifier = Modifier.clip(CircleShape).background(if (listening) c.accent else Color.Transparent).padding(6.dp).size(26.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = radio::volumeDown, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.VolumeDown, contentDescription = stringResource(R.string.wall_radio_volume_down), tint = c.muted)
            }
            Text("${r.volume}", color = c.muted, fontSize = 14.sp, modifier = Modifier.width(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = radio::volumeUp, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.VolumeUp, contentDescription = stringResource(R.string.wall_radio_volume_up), tint = c.muted)
            }
        }
        // The voice command first (while listening and a few seconds after), then the news, else what is playing.
        val voiceLine = voiceText(v) ?: newsText(n)
        val line = when {
            voiceLine != null -> voiceLine
            !r.playing -> null
            r.failed -> stringResource(R.string.wall_radio_failed)
            r.buffering -> stringResource(R.string.wall_radio_connecting)
            else -> r.title
        }
        Text(
            line.orEmpty(),
            color = if (voiceLine != null) c.fg else if (r.failed) c.accent else c.muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun newsText(n: NewsState): String? = when (n) {
    NewsState.Idle -> null
    NewsState.Loading -> stringResource(R.string.wall_news_loading)
    is NewsState.Reading -> "${n.index + 1}/${n.count} · ${n.headline}"
    is NewsState.Failed -> stringResource(
        when (n.reason) {
            NewsState.Reason.NO_VOICE -> R.string.wall_news_no_voice
            NewsState.Reason.NO_NEWS -> R.string.wall_news_none
            NewsState.Reason.NETWORK -> R.string.wall_news_network
        },
    )
}

@Composable
private fun voiceText(v: VoiceState): String? = when (v) {
    VoiceState.Idle -> null
    is VoiceState.Listening -> if (v.heard.isBlank()) stringResource(R.string.wall_voice_listening) else "„${v.heard}“"
    is VoiceState.Done -> if (v.command != null) "✓ „${v.heard}“" else stringResource(R.string.wall_voice_not_understood, v.heard)
    is VoiceState.Failed -> stringResource(
        when (v.reason) {
            VoiceState.Reason.NO_SPEECH -> R.string.wall_voice_no_speech
            VoiceState.Reason.NETWORK -> R.string.wall_voice_network
            VoiceState.Reason.NO_PERMISSION -> R.string.wall_voice_no_permission
            VoiceState.Reason.BUSY, VoiceState.Reason.UNAVAILABLE -> R.string.wall_voice_unavailable
        },
    )
}

// ---------------------------------------------------------------- pop-up alerts

/** Short messages at the top of the wall (door, heating safe mode, nodes); a tap closes one. */
@Composable
private fun AlertsOverlay(modifier: Modifier, alerts: WallAlerts = koinInject()) {
    val list by alerts.alerts.collectAsStateWithLifecycle()
    // Runs only while something is shown; restarted when the list goes from empty to not empty.
    if (list.isNotEmpty()) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                alerts.expire()
            }
        }
    }
    Column(modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { a -> key(a.id) { AlertCard(a) { alerts.dismiss(a.id) } } }
    }
}

/** "Kiša za 25 min", "Kiša počinje", "Kiša još 40 min", "Pada sneg". Short: it shares the row with the wind. */
@Composable
private fun rainText(r: RainNotice): String = when (r) {
    is RainNotice.Soon ->
        if (r.inMs < 5 * 60_000L) stringResource(if (r.snow) R.string.wall_snow_starting else R.string.wall_rain_starting)
        else stringResource(if (r.snow) R.string.wall_snow_soon else R.string.wall_rain_soon, untilText(r.inMs))
    is RainNotice.Now -> r.stopsInMs?.let { stringResource(if (r.snow) R.string.wall_snow_left else R.string.wall_rain_left, untilText(it)) }
        ?: stringResource(if (r.snow) R.string.wall_snow_now else R.string.wall_rain_now)
}

/** "Noćas mraz, do -4°" (whole degrees: a forecast is not that precise). */
@Composable
private fun frostText(f: FrostNotice): String = stringResource(R.string.wall_frost_tonight, Math.round(f.minTemperature).toString())

@Composable
private fun AlertCard(a: WallAlert, onDismiss: () -> Unit) {
    val c = LocalWallColors.current
    val (color, icon) = when (a) {
        is WallAlert.DoorOpened -> c.ok to Icons.Outlined.MeetingRoom
        is WallAlert.GateOpening -> c.ok to Icons.Outlined.Fence
        is WallAlert.DoorDenied -> c.accent to Icons.Outlined.MeetingRoom
        is WallAlert.HeatingSafeMode -> c.warm to Icons.Outlined.LocalFireDepartment
        is WallAlert.NodeOffline -> c.accent to Icons.Outlined.WifiOff
        is WallAlert.NodeBack -> c.ok to Icons.Outlined.Wifi
        is WallAlert.RainSoon -> c.cool to if (a.snow) Icons.Outlined.AcUnit else Icons.Outlined.Umbrella
        is WallAlert.Frost -> (if (a.hard) c.accent else c.cool) to Icons.Outlined.AcUnit
    }
    val title = when (a) {
        is WallAlert.DoorOpened -> stringResource(R.string.wall_alert_door_opened)
        is WallAlert.GateOpening -> stringResource(R.string.wall_alert_gate_opening, a.name)
        is WallAlert.DoorDenied -> stringResource(if (a.method == AccessMethod.PHONE) R.string.wall_alert_door_denied_phone else R.string.wall_alert_door_denied)
        is WallAlert.HeatingSafeMode -> stringResource(R.string.wall_alert_safe_mode)
        is WallAlert.NodeOffline -> stringResource(R.string.wall_alert_node_offline, a.label)
        is WallAlert.NodeBack -> stringResource(R.string.wall_alert_node_back, a.label)
        is WallAlert.RainSoon -> rainText(RainNotice.Soon(a.inMs, a.snow))
        is WallAlert.Frost -> frostText(FrostNotice(a.minTemperature, a.lowAtMs, firstFrost = false, hard = a.hard))
    }
    val detail = when (a) {
        is WallAlert.DoorOpened -> when (a.method) {
            AccessMethod.BUTTON -> stringResource(R.string.wall_access_button)
            AccessMethod.APP -> stringResource(R.string.wall_access_app)
            AccessMethod.TAG -> a.name?.let { stringResource(R.string.wall_access_card, it) } ?: stringResource(R.string.wall_access_card_unnamed)
            AccessMethod.PHONE -> a.name?.let { stringResource(R.string.wall_access_phone, it) } ?: stringResource(R.string.wall_access_phone_unnamed)
            null -> null
        }
        is WallAlert.DoorDenied -> stringResource(R.string.wall_alert_door_denied_detail)
        is WallAlert.HeatingSafeMode -> zhb.company.smart_home.ui.heating.safeModeText(a.reason)
        is WallAlert.NodeOffline -> stringResource(R.string.wall_alert_node_offline_detail)
        is WallAlert.NodeBack, is WallAlert.GateOpening -> null
        is WallAlert.RainSoon -> if (a.skipWatering) stringResource(R.string.wall_alert_rain_watering) else null
        is WallAlert.Frost -> stringResource(
            if (a.hard) R.string.wall_alert_frost_hard else R.string.wall_alert_frost_first,
            hm(a.lowAtMs),
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.panel)
            .border(2.dp, color, RoundedCornerShape(14.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = c.fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = c.muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(hm(a.atMs), color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

// ---------------------------------------------------------------- bottom strip

@Composable
private fun Footer(state: WallState, onOpenApp: () -> Unit) {
    val c = LocalWallColors.current
    val f = state.footer
    Panel(Modifier.fillMaxWidth(), padding = 4) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val problem = state.problem
                if (problem != null) {
                    Dot(c.accent)
                    Text(problemText(problem), color = c.accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Status(f.nodesOnline == f.nodesTotal, stringResource(R.string.wall_nodes_online, f.nodesOnline, f.nodesTotal))
                    Status(f.connected, stringResource(if (f.connected) R.string.wall_broker else R.string.wall_broker_down))
                }
                f.battery?.let { b ->
                    Status(
                        b.charging || b.percent >= 40,
                        stringResource(if (b.charging) R.string.wall_battery_charging else R.string.wall_battery, b.percent),
                    )
                }
            }
            // Open-Meteo's data is CC BY 4.0: the source stays on screen.
            Text(stringResource(R.string.wall_forecast_source), color = c.muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(end = 4.dp))
            IconButton(onClick = onOpenApp, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.wall_open_app), tint = c.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun Status(ok: Boolean, text: String) {
    val c = LocalWallColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(if (ok) c.ok else c.accent)
        Text(text, color = c.muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.padding(end = 5.dp).size(7.dp).clip(CircleShape).background(color))
}

@Composable
private fun problemText(p: WallProblem) = stringResource(
    when (p) {
        WallProblem.NOT_SIGNED_IN -> R.string.wall_problem_signed_out
        WallProblem.NO_NETWORK -> R.string.wall_problem_network
        WallProblem.NO_BROKER -> R.string.wall_problem_broker
    },
)
