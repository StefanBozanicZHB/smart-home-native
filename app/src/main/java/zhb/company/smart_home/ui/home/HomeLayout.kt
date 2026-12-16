package zhb.company.smart_home.ui.home

/** Blocks of the home screen, in display order. Which ones appear depends on device state. */
enum class HomeSection {
    /** Large heating card: room temperature vs target per zone, pump. */
    HEATING_HERO,

    /** Large yard card: outdoor reading, sprinklers, (later) soil moisture. */
    GARDEN_HERO,

    ROOM_TEMPS,

    /** Solar plant: power now, today's production, exchange with the grid. */
    SOLAR,

    /** One line "Grejanje · isključeno" while the main switch is off. */
    HEATING_ROW,

    /** One line for the sprinklers while nothing outdoor is active. */
    SPRINKLERS_ROW,

    /** One line naming the air conditioners that run; only while there are any. */
    ACS_ON_ROW,

    /** One line naming the yard devices that are on; only while there are any. */
    DEVICES_ON_ROW,
    GOODNIGHT,
}

/** Device state the home layout depends on. */
data class HomeSignals(
    val heatingMainSwitch: Boolean,
    val sprinklerAuto: Boolean,
    val sprinklerRunning: Boolean,
    val devicesOn: Boolean = false,
    val acsOn: Boolean = false,
)

/**
 * Chooses what is large on the home screen from the season settings, not from the calendar:
 * - heating main switch on → large heating card, otherwise a single line;
 * - sprinklers on auto or running → large yard card (summer), otherwise a line;
 * - both active (spring/autumn) → both large, heating first.
 * Lights, fountain, pool and the front door are on the yard tab, not here. Alerts are not part of this list: they always come first.
 */
object HomeLayout {
    fun sections(s: HomeSignals): List<HomeSection> {
        val outdoorSeason = s.sprinklerAuto || s.sprinklerRunning
        return buildList {
            if (s.heatingMainSwitch) add(HomeSection.HEATING_HERO)
            if (outdoorSeason) add(HomeSection.GARDEN_HERO)
            add(HomeSection.ROOM_TEMPS)
            add(HomeSection.SOLAR)
            if (!s.heatingMainSwitch) add(HomeSection.HEATING_ROW)
            if (!outdoorSeason) add(HomeSection.SPRINKLERS_ROW)
            // Near the end, so that coming and going they do not move the rows above.
            if (s.acsOn) add(HomeSection.ACS_ON_ROW)
            if (s.devicesOn) add(HomeSection.DEVICES_ON_ROW)
            add(HomeSection.GOODNIGHT)
        }
    }
}
