package zhb.company.smart_home.ui.solar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SolarPower
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import zhb.company.smart_home.ui.theme.AppTheme
import androidx.compose.animation.core.animateFloatAsState
import zhb.company.smart_home.ui.components.AnimatedNumber
import zhb.company.smart_home.ui.components.Motion

/** Power below this (W) counts as no flow: the line stays gray and still. */
private const val FLOW_IDLE_W = 20.0

private val NodeSize = 52.dp

private const val DASH_DP = 10f
private const val DASH_PERIOD_DP = 18f

/** Dash speed in dp/s: 15 at low power, up to 45 at 6 kW and more; 0 without flow. */
private fun flowSpeed(watts: Double): Float =
    if (watts <= 0) 0f else 15f * (1f + (watts / 3000.0).toFloat().coerceAtMost(2f))

/**
 * Where the power goes right now: panels, house and grid as three nodes with a line between each
 * pair. A line with power on it is colored and its dashes run in the direction of the flow; the
 * faster the more power. Panels -> house is [used], panels -> grid the export, grid -> house the import.
 */
@Composable
fun EnergyFlow(
    pv: Double?,
    house: Double?,
    grid: Double?,
    used: Double?,
    pvLabel: String,
    houseLabel: String,
    gridLabel: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val status = AppTheme.status
    val idle = MaterialTheme.colorScheme.outlineVariant
    val export = grid?.takeIf { it > FLOW_IDLE_W } ?: 0.0
    val import = grid?.takeIf { it < -FLOW_IDLE_W }?.let { -it } ?: 0.0
    val toHouse = used?.takeIf { it > FLOW_IDLE_W } ?: 0.0
    // How far the dashes of each line have moved (dp, within one dash period). Advanced every frame
    // by the line's own speed, so the motion is continuous: no jump at the end of an animation
    // cycle and none when a new reading changes the speed.
    val speeds = rememberUpdatedState(floatArrayOf(flowSpeed(toHouse), flowSpeed(export), flowSpeed(import)))
    val moved = remember { FloatArray(3) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
                    val v = speeds.value
                    for (i in moved.indices) moved[i] = (moved[i] + v[i] * dt) % DASH_PERIOD_DP
                }
                last = now
                frame = now
            }
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(244.dp).semantics { contentDescription = description }) {
        val w = maxWidth
        // Node centers: panels top left, house top right, grid bottom middle; values under each.
        val pvC = Pair(w * 0.18f, 34.dp)
        val houseC = Pair(w * 0.82f, 34.dp)
        val gridC = Pair(w * 0.5f, 158.dp)
        Canvas(modifier = Modifier.fillMaxSize()) {
            fun o(c: Pair<Dp, Dp>) = Offset(c.first.toPx(), c.second.toPx())
            val r = NodeSize.toPx() / 2 + 6.dp.toPx()
            frame // read so that every frame redraws (only the drawing, not the composition)
            fun flow(from: Pair<Dp, Dp>, to: Pair<Dp, Dp>, watts: Double, color: Color, line: Int) {
                val a = o(from)
                val b = o(to)
                val d = b - a
                val len = d.getDistance()
                val u = d / len
                val start = a + u * r
                val end = b - u * r
                val on = watts > 0
                val width = if (on) (2.dp.toPx() + (watts / 1500.0).toFloat().coerceAtMost(4f) * 1.dp.toPx()) else 1.5.dp.toPx()
                val dash = DASH_DP.dp.toPx()
                val gap = (DASH_PERIOD_DP - DASH_DP).dp.toPx()
                drawLine(
                    color = if (on) color else idle,
                    start = start,
                    end = end,
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                    pathEffect = if (on) PathEffect.dashPathEffect(floatArrayOf(dash, gap), -moved[line].dp.toPx()) else null,
                )
            }
            // Green: panels used in the house; orange: fed to the grid; red: taken from the grid.
            flow(pvC, houseC, toHouse, status.active, 0)
            flow(pvC, gridC, export, status.warm, 1)
            flow(gridC, houseC, import, status.danger, 2)
        }
        FlowNode(Icons.Outlined.SolarPower, pvLabel, power(pv), pvC, status.warm)
        FlowNode(Icons.Outlined.Home, houseLabel, power(house), houseC, status.cold)
        FlowNode(
            Icons.Outlined.ElectricalServices, gridLabel,
            when {
                grid == null -> power(null)
                grid > FLOW_IDLE_W -> "↑ " + power(grid)
                grid < -FLOW_IDLE_W -> "↓ " + power(-grid)
                else -> power(abs(grid))
            },
            gridC, if (import > 0) status.danger else if (export > 0) status.warm else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FlowNode(icon: ImageVector, label: String, value: String, center: Pair<Dp, Dp>, tint: Color) {
    val textWidth = 120.dp
    Box(modifier = Modifier.offset(x = center.first - NodeSize / 2, y = center.second - NodeSize / 2)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(NodeSize)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp)) }
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.offset(x = center.first - textWidth / 2, y = center.second + NodeSize / 2 + 4.dp).width(textWidth),
    ) {
        AnimatedNumber(value, Alignment.Center) { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, color = tint) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/**
 * A total split in two (e.g. today's production: used in the house / fed to the grid): a ring with
 * the two shares and the total in the middle, the two parts with their share beside it.
 */
@Composable
fun SplitRing(
    title: String,
    total: String,
    first: Triple<String, String, Color>,
    second: Triple<String, String, Color>,
    firstShare: Double?,
    modifier: Modifier = Modifier,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    // The split moves to a new share instead of jumping; read only while drawing.
    val shownShare = animateFloatAsState(firstShare?.toFloat() ?: 0f, Motion.standard(Motion.LONG_MS), label = "share")
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            SplitPart(first, firstShare, Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
                Canvas(modifier = Modifier.size(96.dp)) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val topLeft = Offset(inset, inset)
                    drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                    if (firstShare != null) {
                        val share = shownShare.value
                        val gap = if (share in 0.01f..0.99f) 4f else 0f
                        val a = 360f * share
                        if (a - gap > 0) drawArc(first.third, -90f + gap / 2, a - gap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        if (360f - a - gap > 0) drawArc(second.third, -90f + a + gap / 2, 360f - a - gap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                // Number and unit on two lines, so "20.80 kWh" stays inside the ring.
                val (number, unit) = total.trim().let { t -> t.substringBeforeLast(' ', t) to t.substringAfterLast(' ', "") }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 14.dp)) {
                    AnimatedNumber(number, Alignment.Center) { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1) }
                    if (unit.isNotEmpty()) {
                        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            SplitPart(second, firstShare?.let { 1 - it }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SplitPart(part: Triple<String, String, Color>, share: Double?, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(horizontal = 4.dp)) {
        AnimatedNumber(part.second, Alignment.Center) { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = part.third, maxLines = 1) }
        Text(part.first, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
        if (share != null) {
            AnimatedNumber("${(share * 100).roundToInt()} %", Alignment.Center) { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
