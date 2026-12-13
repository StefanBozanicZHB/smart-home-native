package zhb.company.smart_home.domain.wall

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Rain (or snow) now or within the next hour, from the 15 minute forecast. */
sealed interface RainNotice {
    val snow: Boolean

    /** Starts in [inMs] (0 = this quarter hour). */
    data class Soon(val inMs: Long, override val snow: Boolean) : RainNotice

    /** Falling now; stops in [stopsInMs], or null when it goes on past the forecast's few hours. */
    data class Now(val stopsInMs: Long?, override val snow: Boolean) : RainNotice
}

/**
 * Frost tonight: the lowest forecast temperature [minTemperature] at [atMs] between now and the
 * next morning. [firstFrost] when last night stayed above zero (the first cold night after warmer
 * days), [hard] when it goes down to [HARD_FROST] or lower.
 */
data class FrostNotice(val minTemperature: Double, val atMs: Long, val firstFrost: Boolean, val hard: Boolean)

object WeatherWarnings {
    /** Less than this in 15 minutes is a few drops, not rain. */
    const val WET_MM = 0.1

    /** How far ahead rain is announced. */
    const val RAIN_AHEAD_MS = 60 * 60_000L

    /** Frost below this; and "hard" frost at or below [HARD_FROST]. */
    const val FROST = 0.0
    const val HARD_FROST = -8.0

    /** The night lasts until this hour in the morning. */
    private val MORNING: LocalTime = LocalTime.of(9, 0)

    /** The frost line shows from this hour in the evening until [MORNING]. */
    private val EVENING: LocalTime = LocalTime.of(15, 0)

    private const val QUARTER_MS = 15 * 60_000L

    fun rain(forecast: Forecast, nowMs: Long): RainNotice? {
        // Quarters that have not ended yet; the first one is the one now is in.
        val ahead = forecast.quarters.filter { it.endMs > nowMs }
        if (ahead.isEmpty() || ahead.first().endMs - QUARTER_MS > nowMs + QUARTER_MS) return null
        fun wet(q: QuarterForecast) = q.precipitationMm >= WET_MM
        // Snow when at least about half of it falls as snow (1 cm of snow is roughly 0.7 mm of water).
        fun snow(q: QuarterForecast) = q.snowfallCm > 0 && q.snowfallCm >= q.precipitationMm * 0.5
        val first = ahead.first()
        if (wet(first)) {
            val dry = ahead.firstOrNull { !wet(it) }
            return RainNotice.Now(dry?.let { (it.endMs - QUARTER_MS - nowMs).coerceAtLeast(0) }, snow(first))
        }
        val next = ahead.firstOrNull(::wet) ?: return null
        val inMs = (next.endMs - QUARTER_MS - nowMs).coerceAtLeast(0)
        return if (inMs <= RAIN_AHEAD_MS) RainNotice.Soon(inMs, snow(next)) else null
    }

    /**
     * Frost between now and the next [MORNING], shown in the evening and at night only (from
     * [EVENING]); null when the night stays above [FROST].
     */
    fun frost(forecast: Forecast, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): FrostNotice? {
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val time = now.toLocalTime()
        if (time >= MORNING && time < EVENING) return null
        val morning = (if (time < MORNING) now.toLocalDate() else now.toLocalDate().plusDays(1))
            .atTime(MORNING).atZone(zone).toInstant().toEpochMilli()
        val tonight = forecast.hours.filter { it.atMs + Forecast.HOUR_MS > nowMs && it.atMs < morning }
        val coldest = tonight.minByOrNull { it.temperature } ?: return null
        if (coldest.temperature >= FROST) return null
        // Last night: the same stretch one day earlier (the forecast starts yesterday at midnight).
        val lastMorning = morning - 24 * Forecast.HOUR_MS
        val lastNight = forecast.hours.filter { it.atMs >= lastMorning - 15 * Forecast.HOUR_MS && it.atMs < lastMorning }
        val lastMin = lastNight.minOfOrNull { it.temperature }
        return FrostNotice(
            minTemperature = coldest.temperature,
            atMs = coldest.atMs,
            firstFrost = lastMin != null && lastMin >= FROST,
            hard = coldest.temperature <= HARD_FROST,
        )
    }
}
