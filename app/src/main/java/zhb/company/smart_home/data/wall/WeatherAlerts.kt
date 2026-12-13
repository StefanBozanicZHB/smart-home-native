package zhb.company.smart_home.data.wall

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.garden.Node1Repository
import zhb.company.smart_home.domain.wall.Forecast
import zhb.company.smart_home.domain.wall.FrostNotice
import zhb.company.smart_home.domain.wall.RainNotice
import zhb.company.smart_home.domain.wall.WeatherWarnings

/**
 * Decides when the weather is worth a pop-up, so the wall does not nag: rain once per shower (only
 * after two dry hours), and frost once per evening from 18 h, only for the first frost after a mild
 * night or for a hard one (in winter almost every night is below zero; the weather panel shows those).
 */
class WeatherAlertRules(private val zone: ZoneId = ZoneId.systemDefault()) {
    private var lastWetMs: Long? = null
    private var frostShownFor: LocalDate? = null

    sealed interface Pop {
        data class Rain(val notice: RainNotice.Soon) : Pop
        data class Frost(val notice: FrostNotice) : Pop
    }

    fun check(forecast: Forecast, nowMs: Long): List<Pop> = buildList {
        val rain = WeatherWarnings.rain(forecast, nowMs)
        if (rain != null) {
            val dryBefore = lastWetMs?.let { nowMs - it > DRY_GAP_MS } ?: true
            if (rain is RainNotice.Soon && dryBefore) add(Pop.Rain(rain))
            lastWetMs = nowMs
        }
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        if (now.toLocalTime() >= FROST_FROM) {
            val frost = WeatherWarnings.frost(forecast, nowMs, zone)
            val night = now.toLocalDate()
            if (frost != null && (frost.firstFrost || frost.hard) && frostShownFor != night) {
                frostShownFor = night
                add(Pop.Frost(frost))
            }
        }
    }

    companion object {
        const val DRY_GAP_MS = 2 * 60 * 60_000L
        val FROST_FROM: LocalTime = LocalTime.of(18, 0)
    }
}

/** Runs [WeatherAlertRules] once a minute on the latest forecast and shows what it finds. */
class WeatherAlerts(
    private val weather: WeatherRepository,
    private val node1: Node1Repository,
    private val alerts: WallAlerts,
    scope: CoroutineScope,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val rules = WeatherAlertRules(zone)

    init {
        scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                weather.forecast.value?.let { f -> rules.check(f, now).forEach { show(it, now) } }
                delay(60_000 - now % 60_000)
            }
        }
    }

    private fun show(pop: WeatherAlertRules.Pop, now: Long) = when (pop) {
        is WeatherAlertRules.Pop.Rain -> alerts.show { id, at ->
            WallAlert.RainSoon(id, at, pop.notice.inMs, pop.notice.snow, !pop.notice.snow && wateringSoon(now))
        }
        is WeatherAlertRules.Pop.Frost -> alerts.show { id, at ->
            WallAlert.Frost(id, at, pop.notice.minTemperature, pop.notice.atMs, pop.notice.hard)
        }
    }

    /** The sprinklers run now or start within [WATERING_AHEAD_MS]. */
    private fun wateringSoon(now: Long): Boolean {
        val s = node1.snapshot.value.state ?: return false
        if (s.run != null) return true
        val next = s.next ?: return false
        if (next.inDays != 0 || s.auto == false || s.paused == true) return false
        val start = runCatching { LocalTime.parse(next.time) }.getOrNull() ?: return false
        val startMs = LocalDate.now(zone).atTime(start).atZone(zone).toInstant().toEpochMilli()
        return startMs in now..now + WATERING_AHEAD_MS
    }

    companion object {
        const val WATERING_AHEAD_MS = 3 * 60 * 60_000L
    }
}
