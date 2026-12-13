package zhb.company.smart_home.domain.wall

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** When the Moon is above the horizon around a moment: [riseMs] to [setMs] (either may be unknown). */
data class MoonWindow(val riseMs: Long?, val setMs: Long?) {
    fun isUp(nowMs: Long): Boolean = riseMs != null && setMs != null && nowMs in riseMs..setMs
}

/**
 * The Moon's altitude and its rise and set times, computed on the device. A port of the widely used
 * low-precision method (V. Agafonkin's SunCalc, after astronomy formulas by J. Meeus): accurate to a
 * few minutes, plenty for a picture on the wall. Times are found by fitting a parabola through the
 * altitude every hour and finding where it crosses the horizon.
 */
object MoonTimes {
    private const val RAD = Math.PI / 180
    private const val DAY_MS = 86_400_000.0
    private const val J1970 = 2440588.0
    private const val J2000 = 2451545.0
    private val OBLIQUITY = RAD * 23.4397

    /** Altitude of the Moon's centre (radians) above the horizon, with refraction. */
    fun altitude(epochMs: Long, lat: Double, lon: Double): Double {
        val d = epochMs / DAY_MS - 0.5 + J1970 - J2000
        val lw = RAD * -lon
        val phi = RAD * lat
        val l = RAD * (218.316 + 13.176396 * d) + RAD * 6.289 * sin(RAD * (134.963 + 13.064993 * d))
        val b = RAD * 5.128 * sin(RAD * (93.272 + 13.229350 * d))
        val ra = atan2(sin(l) * cos(OBLIQUITY) - tan(b) * sin(OBLIQUITY), cos(l))
        val dec = asin(sin(b) * cos(OBLIQUITY) + cos(b) * sin(OBLIQUITY) * sin(l))
        val h = RAD * (280.16 + 360.9856235 * d) - lw - ra
        val alt = asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(h))
        return alt + refraction(alt)
    }

    private fun refraction(h: Double): Double {
        val hh = if (h < 0) 0.0 else h
        return 0.0002967 / tan(hh + 0.00312536 / (hh + 0.08901179))
    }

    /**
     * Rise and set within the 24 hours after [startMs] (ms; null when it does not happen in that
     * time, which is normal on some days since the Moon is about 50 min later each day).
     */
    fun riseSet(startMs: Long, lat: Double, lon: Double): Pair<Long?, Long?> {
        val hc = 0.133 * RAD // the upper limb touching the horizon
        fun alt(hours: Double) = altitude(startMs + (hours * 3_600_000).toLong(), lat, lon) - hc
        var h0 = alt(0.0)
        var rise: Double? = null
        var set: Double? = null
        var i = 1
        while (i <= 24) {
            val h1 = alt(i.toDouble())
            val h2 = alt(i + 1.0)
            val a = (h0 + h2) / 2 - h1
            val b = (h2 - h0) / 2
            val xe = -b / (2 * a)
            val ye = (a * xe + b) * xe + h1
            val disc = b * b - 4 * a * h1
            var roots = 0
            var x1 = 0.0
            var x2 = 0.0
            if (disc >= 0) {
                val dx = sqrt(disc) / (abs(a) * 2)
                x1 = xe - dx
                x2 = xe + dx
                if (abs(x1) <= 1) roots++
                if (abs(x2) <= 1) roots++
                if (x1 < -1) x1 = x2
            }
            if (roots == 1) {
                if (h0 < 0) rise = i + x1 else set = i + x1
            } else if (roots == 2) {
                rise = i + if (ye < 0) x2 else x1
                set = i + if (ye < 0) x1 else x2
            }
            if (rise != null && set != null) break
            h0 = h2
            i += 2
        }
        fun ms(h: Double?) = h?.let { startMs + (it * 3_600_000).toLong() }
        return ms(rise) to ms(set)
    }

    /**
     * The Moon's time above the horizon that contains [nowMs], or the next one if it is down now:
     * rise and set searched from a day before to two days after.
     */
    fun window(nowMs: Long, lat: Double = SunTimes.LATITUDE, lon: Double = SunTimes.LONGITUDE): MoonWindow {
        val start = nowMs - DAY_MS.toLong()
        val events = (0 until 3).flatMap { day ->
            val (r, s) = riseSet(start + day * DAY_MS.toLong(), lat, lon)
            listOfNotNull(r?.let { it to true }, s?.let { it to false })
        }.distinctBy { it.first / 600_000 }.sortedBy { it.first }
        val up = altitude(nowMs, lat, lon) > 0.133 * RAD
        val rise = if (up) events.lastOrNull { it.second && it.first <= nowMs }?.first
        else events.firstOrNull { it.second && it.first > nowMs }?.first
        val set = rise?.let { r -> events.firstOrNull { !it.second && it.first > r }?.first }
        return MoonWindow(rise, set)
    }
}
