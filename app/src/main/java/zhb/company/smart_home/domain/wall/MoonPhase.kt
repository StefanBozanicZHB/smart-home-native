package zhb.company.smart_home.domain.wall

import kotlin.math.cos

/** The named phases, in order through the lunar month. */
enum class MoonPhaseName { NEW, WAXING_CRESCENT, FIRST_QUARTER, WAXING_GIBBOUS, FULL, WANING_GIBBOUS, LAST_QUARTER, WANING_CRESCENT }

/**
 * The Moon's phase at a moment: [fraction] of the lunar month (0 = new, 0.5 = full), the lit part of
 * the disc [illumination] (0..1), and whether it is [waxing]. Computed on the device from the mean
 * synodic month and a known new moon, accurate to about half a day: enough for a picture and a name.
 */
data class MoonPhase(val fraction: Double, val illumination: Double, val name: MoonPhaseName) {
    val waxing: Boolean get() = fraction < 0.5

    /** The next full moon while waxing, else the next new moon, and in how many days. */
    val next: Pair<MoonPhaseName, Double>
        get() = if (waxing) MoonPhaseName.FULL to (0.5 - fraction) * SYNODIC_DAYS
        else MoonPhaseName.NEW to (1.0 - fraction) * SYNODIC_DAYS

    companion object {
        /** Mean length of the lunar month, days. */
        const val SYNODIC_DAYS = 29.530588853

        /** A new moon: 2000-01-06 18:14 UTC (Unix ms). */
        private const val NEW_MOON_MS = 947_182_440_000L

        fun at(epochMs: Long): MoonPhase {
            val days = (epochMs - NEW_MOON_MS) / 86_400_000.0
            val f = ((days / SYNODIC_DAYS) % 1.0 + 1.0) % 1.0
            val lit = (1 - cos(2 * Math.PI * f)) / 2
            // Quarters and full/new get a window of about ±1 day around their moment.
            val name = when {
                f < 0.034 || f >= 0.966 -> MoonPhaseName.NEW
                f < 0.216 -> MoonPhaseName.WAXING_CRESCENT
                f < 0.284 -> MoonPhaseName.FIRST_QUARTER
                f < 0.466 -> MoonPhaseName.WAXING_GIBBOUS
                f < 0.534 -> MoonPhaseName.FULL
                f < 0.716 -> MoonPhaseName.WANING_GIBBOUS
                f < 0.784 -> MoonPhaseName.LAST_QUARTER
                else -> MoonPhaseName.WANING_CRESCENT
            }
            return MoonPhase(f, lit, name)
        }
    }
}
