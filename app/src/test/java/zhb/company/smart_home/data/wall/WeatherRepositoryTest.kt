package zhb.company.smart_home.data.wall

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WeatherRepositoryTest {
    private val forecastJson = """{"current":{"temperature_2m":5.0,"weather_code":3,"wind_speed_10m":10.0},
        "hourly":{"time":[1797080400],"temperature_2m":[5.0],"precipitation":[0.0],"weather_code":[3]},
        "daily":{"time":[1797030000],"weather_code":[3],"temperature_2m_max":[7.0],"temperature_2m_min":[1.0],"precipitation_sum":[0.0]}}"""
    private val airJson = """{"current":{"european_aqi":18,"pm2_5":4.6,"pm10":6.0,"uv_index":0.3}}"""

    @Test
    fun `fetches both on the first call with nothing cached, then waits`() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            respond(if (request.url.host.startsWith("air-quality")) airJson else forecastJson)
        }
        val dir = Files.createTempDirectory("wall").toFile()
        val repo = WeatherRepository(HttpClient(engine), File(dir, "forecast.json"), clock = { 2_000_000_000_000L })
        repo.refreshIfDue()
        assertNotNull(repo.forecast.value)
        assertEquals(18, repo.air.value?.eaqi)
        assertEquals(2, calls)
        repo.refreshIfDue()
        assertEquals(2, calls)
    }
}
