package zhb.company.smart_home.domain.wall

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import zhb.company.smart_home.domain.node.parseJsonObject

/** Where the forecast and the air quality are asked for: Batajnica, two decimals (about 1 km). */
object WallLocation {
    const val LATITUDE = 44.90
    const val LONGITUDE = 20.28
}

/** European Air Quality Index bands (EEA): good up to 20, fair 40, moderate 60, poor 80, very poor 100. */
enum class AirLevel { GOOD, FAIR, MODERATE, POOR, VERY_POOR, EXTREMELY_POOR;

    companion object {
        fun of(eaqi: Int): AirLevel = when {
            eaqi <= 20 -> GOOD
            eaqi <= 40 -> FAIR
            eaqi <= 60 -> MODERATE
            eaqi <= 80 -> POOR
            eaqi <= 100 -> VERY_POOR
            else -> EXTREMELY_POOR
        }
    }
}

/** Current air quality from Open-Meteo's model (CAMS Europe), not a measurement at the house. */
data class AirQuality(val fetchedMs: Long, val eaqi: Int?, val pm25: Double?, val pm10: Double?, val uvIndex: Double?) {
    val level: AirLevel? get() = eaqi?.let(AirLevel::of)
}

/** Open-Meteo air quality API (`air-quality-api.open-meteo.com`, no key, CC BY 4.0). */
object OpenMeteoAir {
    fun url(lat: Double, lon: Double): String =
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.2f&longitude=%.2f".format(java.util.Locale.US, lat, lon) +
            "&current=european_aqi,pm2_5,pm10,uv_index&timezone=auto&timeformat=unixtime"

    fun parse(text: String, fetchedMs: Long): AirQuality? {
        val current = parseJsonObject(text)?.get("current") as? JsonObject ?: return null
        fun d(key: String) = (current[key] as? JsonPrimitive)?.doubleOrNull
        val aqi = (current["european_aqi"] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
        if (aqi == null && d("pm2_5") == null) return null
        return AirQuality(fetchedMs, aqi, d("pm2_5"), d("pm10"), d("uv_index"))
    }
}
