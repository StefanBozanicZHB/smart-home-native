package zhb.company.smart_home.ui.solar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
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

/** Power below this (W) counts as no flow: the line stays gray and still. */
private const val FLOW_IDLE_W = 20.0

private val NodeSize = 52.dp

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
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "flowPhase",
    )
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(244.dp).semantics { contentDescription = description }) {
        val w = maxWidth
        // Node centers: panels top left, house top right, grid bottom middle; values under each.
        val pvC = Pair(w * 0.18f, 34.dp)
        val houseC = Pair(w * 0.82f, 34.dp)
        val gridC = Pair(w * 0.5f, 158.dp)
        Canvas(modifier = Modifier.fillMaxSize()) {
            fun o(c: Pair<Dp, Dp>) = Offset(c.first.toPx(), c.second.toPx())
            val r = NodeSize.toPx() / 2 + 6.dp.toPx()
            fun flow(from: Pair<Dp, Dp>, to: Pair<Dp, Dp>, watts: Double, color: Color) {
                val a = o(from)
                val b = o(to)
                val d = b - a
                val len = d.getDistance()
                val u = d / len
                val start = a + u * r
                val end = b - u * r
                val on = watts > 0
                val width = if (on) (2.dp.toPx() + (watts / 1500.0).toFloat().coerceAtMost(4f) * 1.dp.toPx()) else 1.5.dp.toPx()
                val dash = 10.dp.toPx()
                val gap = 8.dp.toPx()
                // More power, faster dashes (one to three periods per cycle).
                val speed = if (on) 1f + (watts / 3000.0).toFloat().coerceAtMost(2f) else 0f
                drawLine(
                    color = if (on) color else idle,
                    start = start,
                    end = end,
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                    pathEffect = if (on) PathEffect.dashPathEffect(floatArrayOf(dash, gap), -(phase * speed * (dash + gap))) else null,
                )
            }
            // Green: panels used in the house; orange: fed to the grid; red: taken from the grid.
            flow(pvC, houseC, toHouse, status.active)
            flow(pvC, gridC, export, status.warm)
            flow(gridC, houseC, import, status.danger)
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
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, color = tint)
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
                    val share = firstShare?.toFloat()
                    if (share != null) {
                        val gap = if (share in 0.01f..0.99f) 4f else 0f
                        val a = 360f * share
                        if (a - gap > 0) drawArc(first.third, -90f + gap / 2, a - gap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        if (360f - a - gap > 0) drawArc(second.third, -90f + a + gap / 2, 360f - a - gap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                Text(total, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            SplitPart(second, firstShare?.let { 1 - it }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SplitPart(part: Triple<String, String, Color>, share: Double?, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(horizontal = 4.dp)) {
        Text(part.second, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = part.third, maxLines = 1)
        Text(part.first, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
        if (share != null) {
            Text("${(share * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
