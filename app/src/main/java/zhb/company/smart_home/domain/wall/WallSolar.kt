package zhb.company.smart_home.domain.wall

import zhb.company.smart_home.domain.solar.SolarState

/** Which way the power goes between the house and the grid. */
enum class GridFlow { TO_GRID, FROM_GRID }

/** What the house on the wall shows of the solar plant; changes only when the picture does. */
data class WallSolar(
    /** The panels give power now. */
    val producing: Boolean = false,
    /** null: about balanced, or not known. */
    val grid: GridFlow? = null,
) {
    companion object {
        /** Less than this from the panels is dusk, not production. */
        const val PRODUCING_W = 50.0

        /** Around zero the direction flips with every appliance: no arrow. */
        const val GRID_IDLE_W = 100.0

        /** The bridge sends every 10 s; an older reading says nothing about now. */
        const val STALE_MS = 3 * 60_000L

        fun of(state: SolarState?, bridgeOnline: Boolean?, nowMs: Long): WallSolar {
            if (state == null || !state.online || bridgeOnline == false) return WallSolar()
            if (state.timestamp == null || nowMs - state.timestamp * 1_000 > STALE_MS) return WallSolar()
            val grid = state.gridPower
            return WallSolar(
                producing = (state.pvPower ?: 0.0) >= PRODUCING_W,
                grid = when {
                    grid == null -> null
                    grid >= GRID_IDLE_W -> GridFlow.TO_GRID
                    grid <= -GRID_IDLE_W -> GridFlow.FROM_GRID
                    else -> null
                },
            )
        }
    }
}
