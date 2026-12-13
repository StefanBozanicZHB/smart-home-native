package zhb.company.smart_home.data.wall

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import zhb.company.smart_home.domain.wall.AirQuality
import zhb.company.smart_home.domain.wall.Forecast
import zhb.company.smart_home.domain.wall.OpenMeteo
import zhb.company.smart_home.domain.wall.OpenMeteoAir
import zhb.company.smart_home.domain.wall.WallLocation

/**
 * The forecast and the air quality for the wall display, from Open-Meteo, for [WallLocation].
 * Refreshed every [REFRESH_MS]; a failed request keeps the last good answer, which is also kept in
 * [cacheFile] (and `air.json` next to it) so a restart of the tablet does not start empty.
 */
class WeatherRepository(
    private val httpClient: HttpClient,
    private val cacheFile: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _forecast = MutableStateFlow<Forecast?>(null)
    val forecast: StateFlow<Forecast?> = _forecast.asStateFlow()

    private val _air = MutableStateFlow<AirQuality?>(null)
    val air: StateFlow<AirQuality?> = _air.asStateFlow()

    private val airFile = File(cacheFile.parentFile, "air.json")
    private val mutex = Mutex()
    private var lastAttemptMs = Long.MIN_VALUE / 2
    private var cacheLoaded = false

    /** Fetches both again when the last answer (or the last failed attempt) is old enough. */
    suspend fun refreshIfDue() = mutex.withLock {
        if (!cacheLoaded) {
            cacheLoaded = true
            withContext(Dispatchers.IO) {
                read(cacheFile)?.let { OpenMeteo.parse(it, cacheFile.lastModified()) }?.let { _forecast.value = it }
                read(airFile)?.let { OpenMeteoAir.parse(it, airFile.lastModified()) }?.let { _air.value = it }
            }
        }
        val now = clock()
        // Due when either is missing or older than REFRESH_MS (no MIN_VALUE: now - MIN_VALUE overflows).
        val forecastAt = _forecast.value?.fetchedMs
        val airAt = _air.value?.fetchedMs
        val fresh = forecastAt != null && airAt != null && now - minOf(forecastAt, airAt) < REFRESH_MS
        if (fresh) return@withLock
        if (now - lastAttemptMs < RETRY_MS) return@withLock
        lastAttemptMs = now
        fetch(OpenMeteo.url(WallLocation.LATITUDE, WallLocation.LONGITUDE), "forecast")?.let { text ->
            OpenMeteo.parse(text, now)?.let {
                _forecast.value = it
                withContext(Dispatchers.IO) { runCatching { cacheFile.writeText(text) } }
            }
        }
        fetch(OpenMeteoAir.url(WallLocation.LATITUDE, WallLocation.LONGITUDE), "air")?.let { text ->
            OpenMeteoAir.parse(text, now)?.let {
                _air.value = it
                withContext(Dispatchers.IO) { runCatching { airFile.writeText(text) } }
            }
        }
    }

    private suspend fun fetch(url: String, what: String): String? = runCatching {
        val response = httpClient.get(url)
        if (response.status.isSuccess()) response.bodyAsText() else error("HTTP ${response.status.value}")
    }.onFailure { e ->
        runCatching { android.util.Log.w("WeatherRepository", "$what failed: ${e.javaClass.simpleName}: ${e.message}") }
    }.getOrNull()

    private fun read(file: File): String? = runCatching { file.readText() }.getOrNull()

    companion object {
        /** Every 15 minutes, so "rain in 25 min" stays close to the latest forecast run. */
        const val REFRESH_MS = 15 * 60_000L

        /** After a failure, the next try comes this much later. */
        const val RETRY_MS = 5 * 60_000L

        /** A forecast older than this shows its age on the wall. */
        const val OLD_MS = 2 * 60 * 60_000L
    }
}
