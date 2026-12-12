package zhb.company.smart_home.domain.wall

enum class Activity { WALK, RUN, BIKE }

/** Green, yellow, red. */
enum class Fitness { GOOD, FAIR, BAD }

/** What makes it less than good; the worst one is shown. */
enum class Hindrance { AIR, COLD, HEAT, WIND, RAIN, SNOW, DARK, UV }

data class ActivityAdvice(val activity: Activity, val fitness: Fitness, val reason: Hindrance?)

/** The weather now, as the wall knows it. Missing values do not count against an activity. */
data class OutdoorNow(
    val temperature: Double?,
    val windKmh: Double?,
    val gustsKmh: Double?,
    /** Rain in the current hour and in the next two (mm). */
    val rainNowMm: Double?,
    val rainNext2hMm: Double?,
    val snow: Boolean,
    val eaqi: Int?,
    val uvIndex: Double?,
    val daylight: Boolean,
)

/**
 * Is it a good time for a walk, a run or a bike ride? Each factor gives green, yellow or red by its
 * own limits; the worst one wins and is named. The limits are on the cautious side for wind (a
 * run or a ride in 20-30 km/h is no fun) and for air, as a runner or rider breathes far more of it.
 */
object ActivityAdvisor {
    private class Limits(
        val tempGood: ClosedFloatingPointRange<Double>,
        val tempFair: ClosedFloatingPointRange<Double>,
        /** Wind: up to [windGood] green, up to [windFair] yellow; gusts up to [gustsFair] at most yellow. */
        val windGood: Double,
        val windFair: Double,
        val gustsFair: Double,
        val eaqiGood: Int,
        val eaqiFair: Int,
        /** Rain in the current hour: from [rainFair] yellow, from [rainBad] red. */
        val rainFair: Double,
        val rainBad: Double,
    )

    private val LIMITS = mapOf(
        Activity.WALK to Limits(-5.0..30.0, -10.0..34.0, windGood = 25.0, windFair = 40.0, gustsFair = 55.0, eaqiGood = 40, eaqiFair = 60, rainFair = 0.2, rainBad = 2.0),
        Activity.RUN to Limits(0.0..22.0, -5.0..27.0, windGood = 12.0, windFair = 20.0, gustsFair = 35.0, eaqiGood = 20, eaqiFair = 40, rainFair = 0.2, rainBad = 1.0),
        Activity.BIKE to Limits(5.0..27.0, 0.0..31.0, windGood = 10.0, windFair = 18.0, gustsFair = 30.0, eaqiGood = 40, eaqiFair = 60, rainFair = 0.1, rainBad = 0.5),
    )

    fun advise(now: OutdoorNow): List<ActivityAdvice> = Activity.entries.map { advise(it, now) }

    fun advise(activity: Activity, now: OutdoorNow): ActivityAdvice {
        val l = LIMITS.getValue(activity)
        val checks = buildList {
            now.eaqi?.let { add(Hindrance.AIR to grade(it <= l.eaqiGood, it <= l.eaqiFair)) }
            now.temperature?.let { t ->
                val g = grade(t in l.tempGood, t in l.tempFair)
                add((if (t < l.tempGood.start) Hindrance.COLD else Hindrance.HEAT) to g)
            }
            now.windKmh?.let { w ->
                val gusts = now.gustsKmh ?: w
                val g = when {
                    w > l.windFair || gusts > l.gustsFair -> Fitness.BAD
                    w > l.windGood -> Fitness.FAIR
                    else -> Fitness.GOOD
                }
                add(Hindrance.WIND to g)
            }
            now.rainNowMm?.let { r ->
                var g = grade(r < l.rainFair, r < l.rainBad)
                // A ride is planned ahead: rain coming in the next two hours already counts.
                if (activity == Activity.BIKE && g == Fitness.GOOD && (now.rainNext2hMm ?: 0.0) >= l.rainBad) g = Fitness.FAIR
                add(Hindrance.RAIN to g)
            }
            if (now.snow) add(Hindrance.SNOW to if (activity == Activity.BIKE) Fitness.BAD else Fitness.FAIR)
            if (!now.daylight && activity != Activity.WALK) add(Hindrance.DARK to Fitness.FAIR)
            now.uvIndex?.let { if (it >= 8) add(Hindrance.UV to Fitness.FAIR) }
        }
        val worst = checks.maxByOrNull { it.second.ordinal }
        return if (worst == null || worst.second == Fitness.GOOD) ActivityAdvice(activity, Fitness.GOOD, null)
        else ActivityAdvice(activity, worst.second, worst.first)
    }

    private fun grade(good: Boolean, fair: Boolean) = when {
        good -> Fitness.GOOD
        fair -> Fitness.FAIR
        else -> Fitness.BAD
    }
}
