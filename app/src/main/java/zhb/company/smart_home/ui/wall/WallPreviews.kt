package zhb.company.smart_home.ui.wall

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import zhb.company.smart_home.domain.wall.GridFlow
import zhb.company.smart_home.domain.wall.MoonPhase
import zhb.company.smart_home.domain.wall.WallSolar

private const val HOUR = 3_600_000L

/** The sky picture at its real size on the tablet; [busy] switches on everything the house can show. */
@Composable
private fun Scene(hour: Int, solar: WallSolar, busy: Boolean) {
    val night = hour !in 7..16
    SkyArc(
        SkyScene(
            nowMs = hour * HOUR, night = night,
            main = if (night) SkyPath(17 * HOUR, 30 * HOUR) else SkyPath(7 * HOUR, 16 * HOUR),
            moon = MoonPhase.at(1_797_400_000_000L), dayMoon = null, twilight = 0f,
            yardLights = busy, heating = busy, fountain = busy, radio = busy, poolPump = busy, sprinklers = busy,
            solar = solar,
        ),
        Modifier.size(218.dp, 106.dp),
    )
}

@Composable
private fun Scenes(colors: WallColors) = CompositionLocalProvider(LocalWallColors provides colors) {
    Column(Modifier.background(colors.panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(false, true).forEach { busy ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Scene(11, WallSolar(producing = true, grid = GridFlow.TO_GRID), busy)
                Scene(15, WallSolar(producing = true, grid = GridFlow.FROM_GRID), busy)
                Scene(20, WallSolar(grid = GridFlow.FROM_GRID), busy)
                Scene(11, WallSolar(), busy)
            }
        }
    }
}

@Preview(widthDp = 940)
@Composable
private fun SkyArcDarkPreview() = Scenes(WallColors.Dark)

@Preview(widthDp = 940)
@Composable
private fun SkyArcLightPreview() = Scenes(WallColors.Light)
