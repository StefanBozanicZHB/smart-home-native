package zhb.company.smart_home.ui.home

/** Blocks of the home screen, in display order. Which ones appear depends on device state. */
enum class HomeSection {
    /** Large heating card: room temperature vs target per zone, pump. */
    HEATING_HERO,

    /** Large yard card: outdoor reading, sprinklers, (later) soil moisture. */
    GARDEN_HERO,

    ROOM_TEMPS,
    DEVICES,

    /** Yard gates (TMT bridge); empty until the bridge reports a gate. */
    GATES,

    /** One line "Grejanje · isključeno" while the main switch is off. */
    HEATING_ROW,

    /** One line for the sprinklers while nothing outdoor is active. */
    SPRINKLERS_ROW,
    GOODNIGHT,
}

/** Device state the home layout depends on. */
data class HomeSignals(
    val heatingMainSwitch: Boolean,
    val sprinklerAuto: Boolean,
    val sprinklerRunning: Boolean,
)

/**
 * Chooses what is large on the home screen from the season settings, not from the calendar:
 * - heating main switch on → large heating card, otherwise a single line;
 * - sprinklers on auto or running → large yard card (summer), otherwise a line;
 * - both active (spring/autumn) → both large, heating first.
 * Switches on the home screen itself (lights, fountain, pool) do not change the layout, so a tap
 * never moves the tile under the finger. Alerts are not part of this list: they always come first.
 */
object HomeLayout {
    fun sections(s: HomeSignals): List<HomeSection> {
        val outdoorSeason = s.sprinklerAuto || s.sprinklerRunning
        return buildList {
            if (s.heatingMainSwitch) add(HomeSection.HEATING_HERO)
            if (outdoorSeason) add(HomeSection.GARDEN_HERO)
            add(HomeSection.ROOM_TEMPS)
            add(HomeSection.DEVICES)
            add(HomeSection.GATES)
            if (!s.heatingMainSwitch) add(HomeSection.HEATING_ROW)
            if (!outdoorSeason) add(HomeSection.SPRINKLERS_ROW)
            add(HomeSection.GOODNIGHT)
        }
    }
}
